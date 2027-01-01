package com.flipx.hinge

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class HingeUserService : IUserService.Stub {

    constructor()
    constructor(context: Context) : this() {
        mediaJump = MediaJump(context)
    }

    private var mediaJump: MediaJump? = null

    @Volatile private var watcherThread: Thread? = null
    @Volatile private var watcherProcess: Process? = null
    @Volatile private var appWatcherProcess: Process? = null
    @Volatile private var lastEvent: String = "none"
    @Volatile private var openLauncherPkg: String = ""
    @Volatile private var closeLauncherPkg: String = ""
    @Volatile private var switchRules = SwitchRules()
    @Volatile private var pause = Pause()

    @Volatile private var orientationLockEnabled: Boolean = false
    @Volatile private var screenTimeouts = ScreenTimeouts()
    private val hinge = HingeKeys()
    private val currentlyOpen get() = hinge.isOpen
    private var sensorWatcher: Thread? = null

    /** Guards [hinge], [sensorWatcher] and [owedSwitch], and keeps a flip's whole sequence
     *  (save state, then switch) ahead of any reaction to the app that comes to the front next. */
    private val lock = Any()
    private val owedSwitch = OwedSwitch()

    /** Only touched on the app watcher's thread. */
    private val uncoveredLauncher = UncoveredLauncher()

    @Volatile private var functionKey = FunctionKeyConfig()
    private val functionKeyWatcher = FunctionKeyWatcher(object : FunctionKeyWatcher.Host {
        override fun isFlipxHome() = currentHomeHolder() == FLIPX_PKG
        override fun reclaimHome() {
            Log.i(TAG, "reclaimed home role: ${setHomeHolder(FLIPX_PKG)}")
        }
        override fun blockKey(down: Boolean): Boolean = synchronized(buttonsLock) {
            toBlocker { it.holdFunctionKey(down) }
        }
        override fun onShortPress() = runFunctionKey(functionKey.short(currentlyOpen))
        override fun onLongPress() = runFunctionKey(functionKey.long)
    })

    @Volatile private var hotkeys = HotkeyConfig()
    @Volatile private var shoulderButtons = ShoulderConfig()
    @Volatile private var frontApp: String? = null

    /** The buttons that are remapped at this moment. Both the actions and the blocking follow
     *  this, so a press can't be blocked without its action running. */
    @Volatile private var activeButtons = emptySet<ShoulderButton>()
    private var blocker: IButtonBlocker? = null

    /** Guards [blocker] and changes to [activeButtons]. Separate from [lock], which a flip holds
     *  for its whole sequence. */
    private val buttonsLock = Any()
    private val shoulderPresses = ShoulderPresses()

    /** For slow work that mustn't hold up a key press or a flip. Runs it in order. */
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "flipx-worker").apply { isDaemon = true }
    }

    /** Null when the feature is off. Only touched on [worker]. */
    private var brightness: BrightnessMemory? = null

    /** Null until the screen's state is known, and where the OEM's handling is off. Only touched
     *  on [worker]. */
    private var oemHinge: OemHinge? = null
    @Volatile private var sleepFixes = false // until the app says so
    @Volatile private var screenOn = true

    private val joypad = JoypadReader { line ->
        functionKeyWatcher.onLine(line)
        shoulderPresses.onLine(line)?.let { onShoulderPress(it) }
    }

    override fun destroy() {
        stopWatch()
        // The next daemon would undo it too, but there may not be one.
        runCatching { worker.submit { writeOemHinge(OemHinge.ON) }.get(2, TimeUnit.SECONDS) }
        // Shizuku expects this; otherwise every update leaves an idle daemon behind.
        exitProcess(0)
    }

    override fun startWatch() {
        if (watcherThread != null) return
        // Listen before reading the position, so a flip in between isn't missed.
        val events = runCatching { startHingeEvents() }.getOrNull()
        // Flips made while no daemon was running were missed, so start from the real position.
        val initiallyOpen = readHingeOpen()
        if (initiallyOpen != null) synchronized(lock) { hinge.reset(initiallyOpen) }
        updateActiveButtons()
        val t = Thread({
            // Not on the caller's thread: this waits for the app's main thread to handle a
            // broadcast, and that thread is the one blocked calling us.
            if (initiallyOpen != null) synchronized(lock) {
                writeState(initiallyOpen)
                // After a boot, the launcher in front was chosen by the position saved before it.
                owedSwitch.onFlip(switchedNow = false)
                focusedAppPackage()?.let { onAppShown(it) }
            }
            runWatcher(events)
        }, "flipx-hinge-watcher")
        t.isDaemon = true
        watcherThread = t
        t.start()
        Thread({ runAppWatcher() }, "flipx-app-watcher").apply { isDaemon = true }.start()
        Log.i(TAG, "watcher started, hinge open=$initiallyOpen")
    }

    /** The hinge's position right now, or null if it can't be read. "getevent -p" lists the
     *  device's keys and marks held ones with "*"; KEY_F12 is held while the hinge is closed. */
    private fun readHingeOpen(): Boolean? =
        runShell("/system/bin/getevent", "-p", EVENT_DEVICE)
            ?.let { HINGE_KEY.find(it) }
            ?.let { it.groupValues[1] != "*" }

    override fun stopWatch() {
        watcherProcess?.destroy()
        watcherProcess = null
        appWatcherProcess?.destroy()
        appWatcherProcess = null
        joypad.setRunning(false)
        watcherThread = null
        Log.i(TAG, "watcher stopped")
    }

    override fun isRunning(): Boolean = watcherThread != null

    override fun lastEvent(): String = lastEvent

    override fun setHomeHolder(pkg: String?): Boolean {
        val target = pkg.orEmpty()
        if (target.isEmpty()) return false
        return try {
            val proc = ProcessBuilder(
                "/system/bin/cmd", "role", "add-role-holder",
                "android.app.role.HOME", target
            ).redirectErrorStream(true).start()
            proc.waitFor()
            proc.exitValue() == 0
        } catch (e: Exception) {
            Log.w(TAG, "setHomeHolder failed: ${e.message}")
            false
        }
    }

    override fun currentHomeHolder(): String {
        return try {
            // "cmd role get-role-holders" doesn't exist on Android 12.
            resolveActivity("android.intent.category.HOME")?.substringBefore('/').orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "currentHomeHolder failed: ${e.message}")
            ""
        }
    }

    override fun setLaunchers(openPkg: String?, closePkg: String?) {
        openLauncherPkg = openPkg.orEmpty()
        closeLauncherPkg = closePkg.orEmpty()
        Log.i(TAG, "launchers configured: open='$openLauncherPkg' close='$closeLauncherPkg'")
    }

    override fun setSwitchRules(switchFromApps: Boolean, stay: List<String>?, leave: List<String>?) {
        switchRules = SwitchRules(switchFromApps, stay.orEmpty().toSet(), leave.orEmpty().toSet())
        Log.i(TAG, "switch rules := $switchRules")
        updateActiveButtons()
    }

    override fun setPaused(paused: Boolean, pausedOpen: Boolean) {
        val old = pause
        val new = Pause(if (paused) pausedOpen else null)
        if (new == old) return
        pause = new
        Log.i(TAG, "pause := $new")
        // Not on the caller's thread: that is the app's main thread, and a flip holds the lock
        // while it waits for that thread to handle a broadcast.
        Thread({
            synchronized(lock) {
                owedSwitch.onHomeMoved(old.homePosition(currentlyOpen), new.homePosition(currentlyOpen))
                focusedAppPackage()?.let { onAppShown(it) }
            }
        }, "flipx-pause").apply { isDaemon = true }.start()
    }

    override fun setFunctionKey(enabled: Boolean, shortOpen: String?, shortClosed: String?, longPress: String?) {
        val wasEnabled = functionKey.enabled
        functionKey = FunctionKeyConfig(
            enabled,
            KeyAction.parse(shortOpen, KeyAction.NONE),
            KeyAction.parse(shortClosed, KeyAction.NONE),
            KeyAction.parse(longPress, KeyAction.HOME),
        )
        Log.i(TAG, "function key := $functionKey")
        functionKeyWatcher.enabled = enabled
        functionKeyWatcher.isHotkey = functionKey.isHotkey
        joypad.setRunning(functionKey.enabled || shoulderButtons.enabled)
        // Not on every reconnect: the shoulder buttons may need the blocker, and come later.
        if (enabled != wasEnabled) updateBlockerEnabled()
    }

    override fun setHotkeys(actions: List<String>?) {
        hotkeys = HotkeyConfig.parse(actions)
        Log.i(TAG, "hotkeys := ${hotkeys.encode()}")
    }

    override fun setShoulderButtons(enabled: Boolean, l1: String?, l2: String?, r1: String?, r2: String?) {
        shoulderButtons = ShoulderConfig(
            enabled,
            KeyAction.parse(l1, KeyAction.NONE),
            KeyAction.parse(l2, KeyAction.NONE),
            KeyAction.parse(r1, KeyAction.NONE),
            KeyAction.parse(r2, KeyAction.NONE),
        )
        Log.i(TAG, "shoulder buttons := $shoulderButtons")
        joypad.setRunning(functionKey.enabled || shoulderButtons.enabled)
        updateActiveButtons()
        updateBlockerEnabled()
    }

    private fun updateBlockerEnabled() = worker.execute {
        setBlockerEnabled(functionKey.enabled || shoulderButtons.remapped.isNotEmpty())
    }

    override fun setButtonBlocker(newBlocker: IButtonBlocker?) = synchronized(buttonsLock) {
        blocker = newBlocker
        Log.i(TAG, "button blocker ${if (newBlocker != null) "connected" else "disconnected"}")
        sendActiveButtons()
    }

    /** Turns flipx's accessibility service on or off, which shell may do without asking. */
    private fun setBlockerEnabled(enable: Boolean) {
        val current = runShell("/system/bin/settings", "get", "secure", AccessibilityList.KEY) ?: return
        val list = AccessibilityList.change(current, enable) ?: return
        val ok = if (list.isEmpty()) {
            runShell("/system/bin/settings", "delete", "secure", AccessibilityList.KEY)
        } else {
            runShell("/system/bin/settings", "put", "secure", AccessibilityList.KEY, list)
        }
        Log.i(TAG, "accessibility services: $current -> $list ${if (ok != null) "ok" else "failed"}")
    }

    /** Call after anything that [ShoulderConfig.active] depends on has changed. */
    private fun updateActiveButtons() = synchronized(buttonsLock) {
        val active = shoulderButtons.active(currentlyOpen, frontApp, switchRules)
        if (active == activeButtons) return@synchronized
        activeButtons = active
        Log.i(TAG, "remapped now: $active (front=$frontApp)")
        sendActiveButtons()
    }

    private fun sendActiveButtons() {
        toBlocker { it.block(ShoulderButton.mask(activeButtons)) }
    }

    /** Returns whether there is a blocker to receive it. Call with [buttonsLock]. */
    private fun toBlocker(send: (IButtonBlocker) -> Unit): Boolean = try {
        blocker?.let(send) != null
    } catch (e: RemoteException) {
        // The app process died. Its accessibility service reconnects when Android restarts it.
        blocker = null
        false
    }

    /** Runs on the reader thread, which also carries the function key, so it hands off slow work. */
    private fun onShoulderPress(button: ShoulderButton) {
        if (runHotkey(ComboButton.of(button))) return
        if (button !in activeButtons) return
        Log.i(TAG, "$button pressed in $frontApp")
        val action = shoulderButtons.action(button)
        worker.execute { runKeyAction(action) }
    }

    /** Runs [button]'s hotkey action if the function key is held. Returns whether it did. */
    private fun runHotkey(button: ComboButton): Boolean {
        val config = hotkeys
        return button in config.used && functionKeyWatcher.onButton {
            Log.i(TAG, "function key + $button pressed in $frontApp")
            worker.execute { runKeyAction(config.action(button)) }
        }
    }

    /** Shizuku restarts over the local ADB port, which closes if USB debugging is off, and only
     *  if battery optimization lets it run. */
    override fun prepareShizuku(): Boolean {
        val usb = runShell("/system/bin/settings", "put", "global", "adb_enabled", "1") != null
        val battery = runShell("/system/bin/cmd", "deviceidle", "whitelist", "+$SHIZUKU_PKG") != null
        Log.i(TAG, "Shizuku prepared: usb debugging=$usb battery=$battery")
        return usb && battery
    }

    override fun setScreenTimeouts(enabled: Boolean, openMs: Int, closedMs: Int, originalMs: Int) {
        val old = screenTimeouts
        val new = ScreenTimeouts(enabled, openMs, closedMs, originalMs)
        screenTimeouts = new
        // The app re-sends this on every reconnect. That must not undo a timeout the user has
        // since set in Android's own settings.
        if (new == old) return
        Log.i(TAG, "screen timeouts := $new")
        if (new.enabled) applyScreenTimeout(new.forHinge(currentlyOpen))
        else if (old.enabled) applyScreenTimeout(new.originalMs)
    }

    private fun applyScreenTimeout(ms: Int) {
        if (ms <= 0) return
        val ok = runShell("/system/bin/settings", "put", "system", "screen_off_timeout", ms.toString()) != null
        Log.i(TAG, "screen timeout := $ms ms ${if (ok) "ok" else "failed"}")
    }

    override fun rememberBrightness(enabled: Boolean, levels: String?) = worker.execute {
        if (enabled == (brightness != null)) return@execute
        Log.i(TAG, "remember brightness := $enabled ($levels)")
        brightness = if (enabled) BrightnessMemory.parse(levels) else null
        followBrightness(currentlyOpen)
    }

    /** Saves the brightness for the position the hinge left, and restores the one for [isOpen]. */
    private fun followBrightness(isOpen: Boolean) {
        val old = brightness ?: return
        val current = readBrightness() ?: return
        val new = old.moved(isOpen, current)
        if (new == old) return
        brightness = new
        new.level(isOpen)?.takeIf { it != current }?.let { setBrightness(current, it) }
        // Only the app can keep it across a reboot.
        sendToApp(ACTION_BRIGHTNESS, "--es", EXTRA_BRIGHTNESS, new.encode())
    }

    private fun readBrightness(): Int? =
        runShell("/system/bin/settings", "get", "system", Brightness.KEY)?.toIntOrNull()

    private fun setBrightness(from: Int, to: Int) {
        val ok = runShell("/system/bin/settings", "put", "system", Brightness.KEY, to.toString()) != null
        Log.i(TAG, "brightness: $from -> $to ${if (ok) "ok" else "failed"}")
    }

    /** Not Android's own brightness keys: they open a slider that takes the focus from the app
     *  in front, and keeps it until it's dismissed. */
    private fun stepBrightness(up: Boolean) {
        val current = readBrightness() ?: return
        Brightness.step(current, up)?.let { setBrightness(current, it) }
    }

    /** A press that opens an app takes the user back if that app is in front already. */
    private fun runFunctionKey(action: KeyAction) {
        if (action.type == KeyAction.Type.APP && action.pkg == frontApp) leaveApp(action.pkg)
        else runKeyAction(action)
    }

    /** Goes back to whatever was used before [pkg]. */
    private fun leaveApp(pkg: String) {
        val recents = runShell("/system/bin/dumpsys", "activity", "recents").orEmpty()
        val before = RecentApps.before(pkg, RecentApps.parse(recents))
        Log.i(TAG, "leaving $pkg, before it: $before")
        // The hinge may have moved since a launcher was shown, so Home decides which one it is now.
        val app = before?.takeIf { it.isApp && it.pkg != openLauncherPkg && it.pkg != closeLauncherPkg }
        if (app == null || !showTask(app.id)) goHome()
    }

    /** Does what tapping the task in the recent apps screen does. Opening the app by its icon isn't
     *  the same: RetroArch's leads to its menu, not to the running game. No shell command does this. */
    @SuppressLint("PrivateApi")
    private fun showTask(id: Int): Boolean = try {
        val service = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)!!
        val result = service.javaClass.getMethod("startActivityFromRecents", Int::class.java, Bundle::class.java)
            .invoke(service, id, null) as Int
        Log.i(TAG, "showing task $id: result $result")
        result >= 0
    } catch (e: Exception) {
        // The task may be gone by now.
        Log.w(TAG, "showing task $id failed: ${e.cause ?: e}")
        false
    }

    private fun runKeyAction(action: KeyAction) {
        Log.i(TAG, "button action: ${action.encode()}")
        when (action.type) {
            KeyAction.Type.NONE -> Unit
            KeyAction.Type.HOME -> goHome()
            // Only gets here if the OEM may have opened its own launcher, so replace that.
            KeyAction.Type.HOTKEY -> goHome()
            KeyAction.Type.APP -> {
                // The user asked for this app, so an owed switch mustn't pull them out of it.
                if (action.pkg == openLauncherPkg || action.pkg == closeLauncherPkg) {
                    synchronized(lock) { owedSwitch.settle() }
                }
                launchApp(action.pkg)
            }
            KeyAction.Type.STOP -> {
                mediaKey("STOP")
                mediaKey("PAUSE") // some players ignore STOP
            }
            KeyAction.Type.PLAY_PAUSE -> mediaKey("PLAY_PAUSE")
            KeyAction.Type.NEXT -> mediaKey("NEXT")
            KeyAction.Type.PREVIOUS -> mediaKey("PREVIOUS")
            KeyAction.Type.FORWARD_10 -> jump(JUMP_MS, "FAST_FORWARD")
            KeyAction.Type.BACK_10 -> jump(-JUMP_MS, "REWIND")
            KeyAction.Type.BRIGHTER -> stepBrightness(up = true)
            KeyAction.Type.DIMMER -> stepBrightness(up = false)
        }
    }

    /** Few music apps handle the rewind and fast-forward keys, so they're only the fallback. */
    private fun jump(deltaMs: Long, fallbackKey: String) {
        if (mediaJump?.by(deltaMs) != true) mediaKey(fallbackKey)
    }

    /** Not "cmd media_session dispatch": on Android 12 it throws "packageName may not be empty". */
    private fun mediaKey(name: String) {
        runShell("/system/bin/input", "keyevent", "KEYCODE_MEDIA_$name")
    }

    private fun launchApp(pkg: String) {
        val component = resolveActivity("android.intent.category.LAUNCHER", pkg)
        if (component == null) {
            Log.w(TAG, "can't open $pkg: no launcher activity")
            return
        }
        openApp(component)
    }

    override fun openApp(componentName: String?): Boolean {
        val target = componentName.orEmpty()
        if (target.isEmpty()) return false
        val ok = runShell(
            "/system/bin/am", "start",
            "-a", "android.intent.action.MAIN",
            "-c", "android.intent.category.LAUNCHER",
            "-f", "0x10200000", // NEW_TASK | RESET_TASK_IF_NEEDED
            "-n", target
        ) != null
        if (ok) Log.i(TAG, "opened $target")
        return ok
    }

    /** The "package/activity" that handles MAIN + [category], optionally within [pkg]. */
    private fun resolveActivity(category: String, pkg: String? = null): String? =
        runShell(
            "/system/bin/cmd", "package", "resolve-activity", "--brief",
            "-a", "android.intent.action.MAIN", "-c", category, *listOfNotNull(pkg).toTypedArray()
        )?.lines()?.lastOrNull { it.isNotBlank() }?.trim()?.takeIf { '/' in it }

    /** Runs a command and returns its output, or null if it failed. */
    private fun runShell(vararg args: String): String? = try {
        val proc = ProcessBuilder(*args).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        if (proc.waitFor() == 0) out else {
            Log.w(TAG, "${args.joinToString(" ")} exit=${proc.exitValue()} out=$out")
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "${args.first()} failed: ${e.message}")
        null
    }

    override fun launchComponent(componentName: String?): Boolean {
        val target = componentName.orEmpty()
        if (target.isEmpty()) return false
        return try {
            // Reorder-to-front + single-top: if the target's task already exists, bring
            // it forward without restarting the activity. Prevents the "ES-DE reloads
            // every flip" symptom when both launchers are warm in memory.
            val proc = ProcessBuilder(
                "/system/bin/am", "start",
                "-a", "android.intent.action.MAIN",
                "--activity-reorder-to-front",
                "--activity-single-top",
                "-n", target
            ).redirectErrorStream(true).start()
            proc.waitFor()
            val ok = proc.exitValue() == 0
            if (!ok) {
                val out = proc.inputStream.bufferedReader().readText().trim()
                Log.w(TAG, "am start -n $target exit=${proc.exitValue()} out=$out")
            } else {
                Log.i(TAG, "launched $target")
            }
            ok
        } catch (e: Exception) {
            Log.w(TAG, "launchComponent failed: ${e.message}")
            false
        }
    }

    override fun setOrientationLock(enabled: Boolean) {
        val wasEnabled = orientationLockEnabled
        orientationLockEnabled = enabled
        Log.i(TAG, "orientation lock := $enabled")
        if (enabled) {
            // Apply immediately based on the last known hinge state
            applyRotation(currentlyOpen)
        } else if (wasEnabled) {
            // Restore sensor-based rotation. Skipped if we never locked it: the app sends this
            // on every reconnect and must not undo a rotation lock the user set themselves.
            runWm("user-rotation", "free")
        }
    }

    private fun applyRotation(isOpen: Boolean) {
        // Close: landscape. Open: 90° CCW of close (matches the device's physical
        // pivoted orientation when the hinge is open). Both directions are locked so
        // routed apps don't auto-rotate while the toggle is on.
        val rotation = if (isOpen) ROTATION_OPEN else ROTATION_CLOSE
        runWm("user-rotation", "lock", rotation.toString())
    }

    /** Before [applyRotation], or the screen turns the right way and back again. */
    private fun correctOemRotation(isOpen: Boolean) {
        val current = runShell("/system/bin/settings", "get", "system", OemRotation.KEY)
        val value = OemRotation.correction(current, isOpen) ?: return
        runShell("/system/bin/settings", "put", "system", OemRotation.KEY, value.toString())
        Log.i(TAG, "OEM rotation override: $current -> $value")
    }

    override fun setSleepFixes(enabled: Boolean) {
        sleepFixes = enabled
        Log.i(TAG, "sleep fixes := $enabled")
        worker.execute { followOemHinge() }
    }

    private fun onScreen(on: Boolean) {
        screenOn = on
        worker.execute {
            if (oemHinge == null) {
                oemHinge = OemHinge.parse(runShell("/system/bin/settings", "get", "system", OemHinge.KEY))
            }
            followOemHinge()
        }
    }

    /** Call on [worker] after the screen or the hinge has changed. */
    private fun followOemHinge() {
        val oem = oemHinge ?: return
        val open = currentlyOpen
        oem.wanted(sleepFixes, open, screenOn)?.let { writeOemHinge(it) }
        if (open && !oem.muted && oem.missedOpening(SystemClock.elapsedRealtime())) {
            // The OEM's own key for "look at the hinge again". It reads the sensor and does what
            // the user chose for opening in the device's settings, such as unlocking.
            runShell("/system/bin/input", "keyevent", "KEYCODE_F12")
            Log.i(TAG, "OEM hinge handling: repeated the opening")
        }
    }

    private fun writeOemHinge(value: String) {
        val oem = oemHinge ?: return
        if (oem.muted == (value == OemHinge.MUTED)) return
        val ok = runShell("/system/bin/settings", "put", "system", OemHinge.KEY, value) != null
        if (ok) oem.written(value, SystemClock.elapsedRealtime())
        Log.i(TAG, "OEM hinge handling := $value ${if (ok) "ok" else "failed"}")
    }

    private fun runWm(vararg args: String) {
        try {
            val proc = ProcessBuilder("/system/bin/wm", *args)
                .redirectErrorStream(true).start()
            proc.waitFor()
            if (proc.exitValue() != 0) {
                val out = proc.inputStream.bufferedReader().readText().trim()
                Log.w(TAG, "wm ${args.joinToString(" ")} exit=${proc.exitValue()} out=$out")
            } else {
                Log.i(TAG, "wm ${args.joinToString(" ")} ok")
            }
        } catch (e: Exception) {
            Log.w(TAG, "wm failed: ${e.message}")
        }
    }

    private fun startHingeEvents(): Process =
        ProcessBuilder("/system/bin/getevent", "-t", EVENT_DEVICE)
            .redirectErrorStream(true).start()
            .also { watcherProcess = it }

    /** [started] is a reader that is already running, if there is one. */
    private fun runWatcher(started: Process?) {
        var next = started
        while (watcherThread != null) {
            try {
                val proc = next ?: startHingeEvents()
                next = null
                val reader = BufferedReader(InputStreamReader(proc.inputStream))
                reader.useLines { lines ->
                    for (line in lines) {
                        handle(line)
                        if (watcherThread == null) break
                    }
                }
                proc.waitFor()
            } catch (e: Exception) {
                Log.w(TAG, "watcher iter failed: ${e.message}")
                Thread.sleep(2000)
            }
        }
    }

    /** Follows the system's log of apps coming to the front, to settle an owed switch, and of the
     *  screen going on and off. */
    private fun runAppWatcher() {
        while (watcherThread != null) {
            try {
                // -T 1: start from the end of the log instead of replaying it.
                val proc = ProcessBuilder(
                    "/system/bin/logcat", "-b", "events", "-v", "raw", "-T", "1",
                    "-s", "wm_set_resumed_activity", "wm_create_activity", "screen_toggled"
                ).redirectErrorStream(true).start()
                appWatcherProcess = proc
                // After starting the log, so an app that opens meanwhile isn't missed.
                val focused = findInDisplaysDump(FOCUSED_ACTIVITY)
                uncoveredLauncher.startWith(focused)
                onFrontApp(focused?.substringBefore('/'))
                screenTimes()?.let { onScreen(it.awake) }
                proc.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line == "0" || line == "1") onScreen(line == "1")
                        CREATED.find(line)?.let { uncoveredLauncher.onCreated(it.groupValues[1]) }
                        RESUMED.find(line)?.let {
                            val (activity, reason) = it.destructured
                            val pkg = activity.substringBefore('/')
                            onFrontApp(pkg)
                            onAppShown(pkg)
                            val targets = setOf(openLauncherPkg, closeLauncherPkg)
                            if (uncoveredLauncher.onResumed(activity, reason, targets)) onUncovered(activity)
                        }
                        if (watcherThread == null) break
                    }
                }
                proc.waitFor()
            } catch (e: Exception) {
                Log.w(TAG, "app watcher iter failed: ${e.message}")
            }
            if (watcherThread != null) Thread.sleep(2000)
        }
    }

    private fun onFrontApp(pkg: String?) {
        frontApp = pkg
        updateActiveButtons()
    }

    private fun onAppShown(pkg: String) = synchronized(lock) {
        val open = pause.homePosition(currentlyOpen)
        val target = if (open) openLauncherPkg else closeLauncherPkg
        val other = if (open) closeLauncherPkg else openLauncherPkg
        if (!owedSwitch.isDue(pkg, target, other)) return@synchronized
        if (pause.active) return@synchronized // stays owed until the user resumes
        // The log line may be old by now; only act if that launcher is still the one in front.
        val focused = focusedAppPackage()
        if (focused != pkg) {
            Log.i(TAG, "owed switch still waiting: $pkg was shown but $focused is in front")
            return@synchronized
        }
        owedSwitch.settle()
        Log.i(TAG, "owed switch: $pkg shown, going to $target")
        goHome()
    }

    /** An app closed and [activity] was behind it. If that is a launcher the user didn't pick, go
     *  to the one they did. */
    private fun onUncovered(activity: String) {
        val target = if (pause.homePosition(currentlyOpen)) openLauncherPkg else closeLauncherPkg
        if (target.isEmpty()) return
        val pkg = activity.substringBefore('/')
        if (resolveActivity("android.intent.category.HOME", pkg) != activity) return
        // Otherwise Home leads to some launcher that the user chose in Android's settings.
        if (currentHomeHolder() != FLIPX_PKG) return
        synchronized(lock) {
            // The log line may be old by now.
            if (focusedAppPackage() != pkg) return
            Log.i(TAG, "$activity was behind the app that closed, going to $target")
            goHome()
        }
    }

    private fun handle(rawLine: String) {
        val key = RawKey.parse(rawLine) ?: return
        VOLUME_KEYS[key.code]?.let {
            if (key.value == 1) runHotkey(it)
            return
        }
        // Before anything that waits for the app, so the screen isn't dark for long.
        if (sleepFixes && key.code == KEY_F9 && key.value == 1) worker.execute { wakeScreen() }
        val source = "code=0x${key.code.toString(16)} v=${key.value}"
        synchronized(lock) {
            val changed = when {
                key.code == KEY_F12 && key.value == 1 -> hinge.onPressed()
                key.code == KEY_F12 && key.value == 0 -> hinge.onReleased(screenWasOff(key.timeMs))
                key.code == KEY_F9 && key.value == 1 -> hinge.onWakeKey()
                else -> return
            }
            if (changed) onFlip(source) else Log.i(TAG, "ignored $source: hinge still ${stateName()}")
            if (hinge.stuck) watchSensor()
        }
    }

    /** KEY_F9 wakes the screen by itself, but the kernel can stamp it with the time at which the
     *  device tried to suspend. If that is longer ago than the screen timeout, Android turns the
     *  screen off again at once. */
    private fun wakeScreen() {
        val ok = runShell("/system/bin/input", "keyevent", "KEYCODE_WAKEUP") != null
        Log.i(TAG, "opened from sleep, waking the screen: ${if (ok) "ok" else "failed"}")
    }

    private fun screenWasOff(timeMs: Long): Boolean = screenTimes()?.wasOff(timeMs) ?: false

    private fun screenTimes(): ScreenTimes? =
        runShell("/system/bin/dumpsys", "power")?.let { ScreenTimes.parse(it) }
            ?: null.also { Log.w(TAG, "couldn't read screen times") }

    /** While the hinge key is stuck (see [HingeKeys]), opening the hinge sends no key event.
     *  The sensor's interrupt count still goes up, so follow that until the key works again. */
    private fun watchSensor() {
        if (sensorWatcher != null) return
        val start = sensorCount() ?: return
        sensorWatcher = Thread({
            var last: Long = start
            while (true) {
                Thread.sleep(SENSOR_POLL_MS)
                val moved = sensorCount().let { it != null && it != last }
                // Let a key event for the same movement arrive first; it takes precedence.
                if (moved) Thread.sleep(SENSOR_SETTLE_MS)
                synchronized(lock) {
                    if (!hinge.stuck || watcherThread == null) {
                        sensorWatcher = null
                        return@Thread
                    }
                    if (moved) {
                        last = sensorCount() ?: last
                        // With the screen off, a real opening wakes the device with KEY_F9.
                        if (!screenWasOff(SystemClock.uptimeMillis()) && hinge.onMoved()) onFlip("sensor")
                    }
                }
            }
        }, "flipx-hinge-sensor").apply { isDaemon = true; start() }
    }

    private fun sensorCount(): Long? = try {
        HingeKeys.sensorCount(File("/proc/interrupts").readText())
            ?: null.also { Log.w(TAG, "hinge sensor not found in /proc/interrupts") }
    } catch (e: Exception) {
        Log.w(TAG, "reading /proc/interrupts failed: ${e.message}")
        null
    }

    private fun stateName() = if (currentlyOpen) "open" else "closed"

    /** Reacts to the hinge having moved to its new position. */
    private fun onFlip(source: String) {
        // First, because the unlock on opening from sleep waits for it.
        worker.execute { followOemHinge() }
        updateActiveButtons()
        val isOpen = currentlyOpen
        val action = if (isOpen) ACTION_OPEN else ACTION_CLOSE
        lastEvent = "${System.currentTimeMillis()} $action ($source)"

        writeState(isOpen)
        if (orientationLockEnabled) {
            correctOemRotation(isOpen)
            applyRotation(isOpen)
        }
        broadcast(action)
        // While paused Home doesn't follow the hinge, so this flip only counts on resuming.
        if (pause.active) Log.i(TAG, "autoSwitch skipped: paused")
        else owedSwitch.onFlip(switchedNow = maybeAutoSwitch())
        // After the switch, so it doesn't delay it.
        screenTimeouts.let { if (it.enabled) applyScreenTimeout(it.forHinge(isOpen)) }
        worker.execute { followBrightness(isOpen) }
        Log.i(TAG, "fired $action; state := ${stateName()} ($source)")
    }

    /** If the user is on a configured launcher, or in an app that SwitchRules says to leave,
     *  fire a HOME intent so HomeRouterActivity routes to the launcher for the new state.
     *  Returns whether it did. */
    private fun maybeAutoSwitch(): Boolean {
        val openPkg = openLauncherPkg
        val closePkg = closeLauncherPkg
        if (openPkg.isEmpty() && closePkg.isEmpty()) {
            Log.i(TAG, "autoSwitch skipped: no launchers configured")
            return false
        }
        val foreground = currentForegroundPackage()
        if (foreground == null) {
            Log.w(TAG, "autoSwitch skipped: couldn't read foreground")
            return false
        }
        val launchers = setOf(openPkg, closePkg, FLIPX_PKG)
        val switch = switchRules.shouldSwitch(foreground, launchers)
        Log.i(TAG, "foreground=$foreground onLauncher=${foreground in launchers} switch=$switch (open=$openPkg close=$closePkg)")
        if (switch) goHome()
        return switch
    }

    private fun currentForegroundPackage(): String? = findInDisplaysDump(FOREGROUND)

    /** Like [currentForegroundPackage], but ignores which window has input focus. That lags
     *  behind when an app has only just come to the front. */
    private fun focusedAppPackage(): String? = findInDisplaysDump(FOCUSED_APP)

    private fun findInDisplaysDump(regex: Regex): String? = try {
        // Must be "window displays": plain "dumpsys window" starts with a snapshot of the
        // last ANR (kept for two hours), whose stale focus lines would match first.
        val proc = ProcessBuilder("/system/bin/dumpsys", "window", "displays")
            .redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        proc.waitFor()
        val match = regex.find(out)
        if (match == null) Log.w(TAG, "foreground regex didn't match; dumpsys output begins: ${out.take(200)}")
        match?.groupValues?.get(1)
    } catch (e: Exception) {
        Log.w(TAG, "reading foreground failed: ${e.message}")
        null
    }

    /** Carries the hinge position, because the app may have been killed before it could save the
     *  one from [writeState]. */
    private fun goHome() {
        functionKeyWatcher.recoverHome()
        try {
            ProcessBuilder(
                "/system/bin/am", "start",
                "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.HOME",
                "--ez", EXTRA_OPEN, currentlyOpen.toString()
            ).redirectErrorStream(true).start()
        } catch (e: Exception) {
            Log.w(TAG, "goHome failed: ${e.message}")
        }
    }

    private fun writeState(open: Boolean) = sendToApp(if (open) ACTION_OPEN else ACTION_CLOSE)

    /** Sends [HingeReceiver] a broadcast and waits until it has handled it. */
    private fun sendToApp(action: String, vararg extras: String) {
        try {
            val proc = ProcessBuilder(
                "/system/bin/am", "broadcast",
                "--include-stopped-packages",
                // Without this it queues behind every app's BOOT_COMPLETED, 10 s after a boot.
                "-f", FLAG_RECEIVER_FOREGROUND,
                "-n", "com.flipx.hinge/.HingeReceiver",
                "-a", action, *extras
            ).redirectErrorStream(true).start()
            proc.waitFor()
            if (proc.exitValue() != 0) {
                val out = proc.inputStream.bufferedReader().readText().trim()
                Log.w(TAG, "am broadcast ($action) exit=${proc.exitValue()} out=$out")
            }
        } catch (e: Exception) {
            Log.w(TAG, "sending $action failed: ${e.message}")
        }
    }

    private fun broadcast(action: String) {
        try {
            ProcessBuilder("/system/bin/am", "broadcast", "-a", action)
                .redirectErrorStream(true).start()
        } catch (e: Exception) {
            Log.w(TAG, "external broadcast failed: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "FlipxHinge"
        private const val FLIPX_PKG = "com.flipx.hinge"
        private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

        private val FOREGROUND = Regex("""(?:mCurrentFocus|mFocusedApp)=\S+\{[^}]*\bu\d+\s+(\S+?)/""")
        private val FOCUSED_APP = Regex("""mFocusedApp=\S+\{[^}]*\bu\d+\s+(\S+?)/""")
        private val HINGE_KEY = Regex("""\b0058(\*?)""")
        private val FOCUSED_ACTIVITY = Regex("""mFocusedApp=\S+\{[^}]*\bu\d+\s+(\S+/\S+)""")

        // Lines of the events log: [user,activity,reason] and [user,token,task,activity,...
        private val RESUMED = Regex("""^\[-?\d+,([^,/]+/[^,]+),([^],]+)""")
        private val CREATED = Regex("""^\[-?\d+,\d+,\d+,([^,/]+/[^,]+),""")

        private const val EVENT_DEVICE = "/dev/input/event2"
        private const val KEY_F12 = 0x58
        private const val KEY_F9  = 0x43
        // The volume buttons are on the same device as the hinge.
        private val VOLUME_KEYS = mapOf(0x73 to ComboButton.VOLUME_UP, 0x72 to ComboButton.VOLUME_DOWN)

        private const val FLAG_RECEIVER_FOREGROUND = "0x10000000"

        private const val JUMP_MS = 10_000L

        private const val SENSOR_POLL_MS = 300L
        private const val SENSOR_SETTLE_MS = 200L

        // Hard-coded for the Anbernic RG Rotate.
        // Close: hinge folded, device in landscape grip.
        // Open: hinge pivoted, device rotated 90° CCW from close.
        private const val ROTATION_CLOSE = 1
        private const val ROTATION_OPEN = 0

        const val ACTION_OPEN = "flipx.HINGE_OPEN"
        const val ACTION_CLOSE = "flipx.HINGE_CLOSE"
        const val ACTION_BRIGHTNESS = "flipx.BRIGHTNESS"
        const val EXTRA_BRIGHTNESS = "flipx.brightness"
        const val EXTRA_OPEN = "flipx.hinge_open"
    }
}
