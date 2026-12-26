package com.flipx.hinge

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import rikka.shizuku.Shizuku

object ShizukuBridge {

    private const val TAG = "FlipxHinge"
    private const val PERM_REQ_CODE = 1001

    // Bump on every UserService code change — Shizuku restarts the daemon when the
    // version increments (otherwise it keeps the old loaded class running).
    private const val SERVICE_VERSION = 46

    @Volatile var service: IUserService? = null
        private set

    @Volatile private var appCtx: Context? = null

    private val args by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(
                "com.flipx.hinge",
                HingeUserService::class.java.name
            )
        )
            .daemon(true)
            .processNameSuffix("hinge_watcher")
            .debuggable(false)
            .version(SERVICE_VERSION)
    }

    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                val svc = IUserService.Stub.asInterface(binder)
                service = svc
                Log.i(TAG, "UserService connected")
                // First, or the watcher could switch launchers as it starts.
                appCtx?.let { pushPause(it) }
                runCatching { svc.startWatch() }
                    .onFailure { Log.w(TAG, "startWatch err: ${it.message}") }
                // Sync the user's launcher picks into the daemon's in-memory fields
                // so it can detect "are we on a configured launcher right now."
                appCtx?.let { ctx ->
                    runCatching {
                        svc.setLaunchers(Prefs.openLauncher(ctx), Prefs.closeLauncher(ctx))
                    }.onFailure { Log.w(TAG, "setLaunchers err: ${it.message}") }
                    pushSwitchRules(ctx)
                    pushFunctionKey(ctx)
                    pushHotkeys(ctx)
                    pushShoulderButtons(ctx)
                    pushButtonBlocker()
                    pushScreenTimeouts(ctx)
                    pushBrightness(ctx)
                    pushSleepFixes(ctx)
                    finishShizukuSetup(ctx)
                    // Reapply the orientation-lock preference — wm flag resets across reboots
                    runCatching {
                        svc.setOrientationLock(Prefs.orientationLock(ctx))
                    }.onFailure { Log.w(TAG, "setOrientationLock err: ${it.message}") }
                }
                listener?.onConnected()
            } else {
                Log.w(TAG, "UserService binder invalid")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            Log.i(TAG, "UserService disconnected")
            // Nobody is left to run the actions, so give the buttons back to the apps.
            runCatching {
                ButtonBlocker.current?.binder?.let { it.block(0); it.holdFunctionKey(false) }
            }
            listener?.onDisconnected()
        }
    }

    interface Listener {
        fun onConnected()
        fun onDisconnected()
        fun onPermissionResult(granted: Boolean)
    }

    @Volatile var listener: Listener? = null

    private val permListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == PERM_REQ_CODE) {
            val granted = result == PackageManager.PERMISSION_GRANTED
            listener?.onPermissionResult(granted)
            if (granted) bind()
        }
    }

    /** Called once per process, from [FlipxApp]. */
    fun init(context: Context) {
        appCtx = context.applicationContext
        Shizuku.addRequestPermissionResultListener(permListener)
        Shizuku.addBinderReceivedListenerSticky { bindIfPermitted() }
        Shizuku.addBinderDeadListener {
            service = null
            listener?.onDisconnected()
        }
    }

    /** For background callers: never shows the permission prompt. */
    fun bindIfPermitted() {
        if (hasPermission()) bind()
    }

    fun tryBindOrRequest() {
        if (!Shizuku.pingBinder()) {
            Log.w(TAG, "Shizuku not running")
            return
        }
        if (hasPermission()) bind() else Shizuku.requestPermission(PERM_REQ_CODE)
    }

    fun hasPermission(): Boolean {
        if (!Shizuku.pingBinder()) return false
        return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }

    fun isShizukuAlive(): Boolean = Shizuku.pingBinder()

    /** Push launcher picks to the running daemon, e.g. after the user changes them. */
    fun pushLaunchers(ctx: Context) {
        val svc = service ?: return
        runCatching {
            svc.setLaunchers(Prefs.openLauncher(ctx), Prefs.closeLauncher(ctx))
        }.onFailure { Log.w(TAG, "pushLaunchers err: ${it.message}") }
    }

    /** Push the "switch from inside apps" rules to the running daemon. */
    fun pushSwitchRules(ctx: Context) {
        val svc = service ?: return
        val rules = Prefs.switchRules(ctx)
        runCatching {
            svc.setSwitchRules(rules.switchFromApps, rules.stay.toList(), rules.leave.toList())
        }.onFailure { Log.w(TAG, "setSwitchRules err: ${it.message}") }
    }

    /** Push whether switching is paused to the running daemon. */
    fun pushPause(ctx: Context) {
        val svc = service ?: return
        val pause = Prefs.pause(ctx)
        runCatching { svc.setPaused(pause.active, pause.pausedOpen ?: false) }
            .onFailure { Log.w(TAG, "setPaused err: ${it.message}") }
    }

    /** Push the function key actions to the running daemon. */
    fun pushFunctionKey(ctx: Context) {
        val svc = service ?: return
        val c = Prefs.functionKey(ctx)
        runCatching {
            svc.setFunctionKey(c.enabled, c.shortOpen.encode(), c.shortClosed.encode(), c.long.encode())
        }.onFailure { Log.w(TAG, "setFunctionKey err: ${it.message}") }
    }

    /** Push the function key combinations to the running daemon. */
    fun pushHotkeys(ctx: Context) {
        val svc = service ?: return
        runCatching { svc.setHotkeys(Prefs.hotkeys(ctx).encode()) }
            .onFailure { Log.w(TAG, "setHotkeys err: ${it.message}") }
    }

    /** Push the shoulder button actions to the running daemon. */
    fun pushShoulderButtons(ctx: Context) {
        val svc = service ?: return
        val c = Prefs.shoulderButtons(ctx)
        runCatching {
            svc.setShoulderButtons(c.enabled, c.l1.encode(), c.l2.encode(), c.r1.encode(), c.r2.encode())
        }.onFailure { Log.w(TAG, "setShoulderButtons err: ${it.message}") }
    }

    /** Give the daemon the running accessibility service, or null if there is none. */
    fun pushButtonBlocker() {
        val svc = service ?: return
        runCatching { svc.setButtonBlocker(ButtonBlocker.current?.binder) }
            .onFailure { Log.w(TAG, "setButtonBlocker err: ${it.message}") }
    }

    /** The last part of the Shizuku setup, which only shell may do. */
    private fun finishShizukuSetup(ctx: Context) {
        val svc = service ?: return
        if (!Prefs.shizukuSetupActive(ctx)) return
        runCatching { if (svc.prepareShizuku()) Prefs.setShizukuSetupActive(ctx, false) }
            .onFailure { Log.w(TAG, "prepareShizuku err: ${it.message}") }
    }

    /** Push the screen timeouts to the running daemon, which applies them. */
    fun pushScreenTimeouts(ctx: Context) {
        val svc = service ?: return
        val t = Prefs.screenTimeouts(ctx)
        runCatching {
            svc.setScreenTimeouts(t.enabled, t.openMs, t.closedMs, t.originalMs)
        }.onFailure { Log.w(TAG, "setScreenTimeouts err: ${it.message}") }
    }

    /** Push whether to remember the brightness, and the levels in case the daemon is new. */
    fun pushBrightness(ctx: Context) {
        val svc = service ?: return
        runCatching {
            svc.rememberBrightness(Prefs.rememberBrightness(ctx), Prefs.brightnessMemory(ctx).encode())
        }.onFailure { Log.w(TAG, "rememberBrightness err: ${it.message}") }
    }

    fun pushSleepFixes(ctx: Context) {
        val svc = service ?: return
        runCatching { svc.setSleepFixes(Prefs.sleepFixes(ctx)) }
            .onFailure { Log.w(TAG, "setSleepFixes err: ${it.message}") }
    }

    private fun bind() {
        try {
            Shizuku.bindUserService(args, connection)
        } catch (e: Throwable) {
            Log.e(TAG, "bindUserService failed", e)
        }
    }

    fun unbind() {
        runCatching { Shizuku.unbindUserService(args, connection, true) }
        service = null
    }
}
