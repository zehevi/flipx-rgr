package com.flipx.hinge

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import com.flipx.hinge.databinding.ActivityMainBinding
import com.flipx.hinge.databinding.RowSwitchBinding
import com.flipx.hinge.databinding.RowValueBinding

/** The settings, grouped by hinge position. Every change is saved and sent to the daemon at once. */
class MainActivity : AppCompatActivity(), ShizukuBridge.Listener {

    private lateinit var binding: ActivityMainBinding
    private val timeoutChoices by lazy { TimeoutChoices.load(this) }
    private var resumedAt = 0L
    private val ui = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            renderStatus()
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ShizukuBridge.listener = this
        if (ShizukuBridge.service == null) ShizukuBridge.tryBindOrRequest()

        setUpValues()
        setUpSwitches()
        renderSettings()
    }

    private fun setUpValues() {
        binding.rowStatus.root.setOnClickListener { startActivity(Intent(this, StatusActivity::class.java)) }
        binding.rowStatus.value.setText(R.string.status_more)

        row(binding.rowOpenLauncher, R.string.launcher_label) {
            pickLauncher(R.string.launcher_open_title, Prefs.openLauncher(this)) { Prefs.setOpenLauncher(this, it) }
        }
        row(binding.rowClosedLauncher, R.string.launcher_label) {
            pickLauncher(R.string.launcher_closed_title, Prefs.closeLauncher(this)) { Prefs.setCloseLauncher(this, it) }
        }
        row(binding.rowOpenKey, R.string.key_short_label) {
            pickKeyAction(R.string.key_short_open_title, PRESS_ACTIONS) { c, a -> c.copy(shortOpen = a) }
        }
        row(binding.rowClosedKey, R.string.key_short_label) {
            pickKeyAction(R.string.key_short_closed_title, PRESS_ACTIONS) { c, a -> c.copy(shortClosed = a) }
        }
        for ((button, row) in shoulderRows) {
            row(row, shoulderLabel(button)) {
                pickAction(shoulderLabel(button), PRESS_ACTIONS, R.string.key_action_normal) { action ->
                    saveShoulderButtons { it.with(button, action) }
                }
            }
        }
        for ((button, row) in hotkeyRows) {
            row(row, hotkeyLabel(button)) {
                pickAction(hotkeyLabel(button), PRESS_ACTIONS, R.string.key_action_normal) { action ->
                    saveHotkeys { it.with(button, action) }
                }
            }
        }
        row(binding.rowLongKey, R.string.key_long_label) {
            pickKeyAction(R.string.key_long_label, LONG_PRESS_ACTIONS) { c, a -> c.copy(long = a) }
        }
        row(binding.rowOpenTimeout, R.string.timeout_label) {
            pickTimeout(R.string.timeout_open_title, { it.openMs }) { t, ms -> t.copy(openMs = ms) }
        }
        row(binding.rowClosedTimeout, R.string.timeout_label) {
            pickTimeout(R.string.timeout_closed_title, { it.closedMs }) { t, ms -> t.copy(closedMs = ms) }
        }
        row(binding.rowStayApps, R.string.stay_apps_label) { pickStayApps() }
        binding.rowStayApps.value.text = "›"
    }

    private val shoulderRows by lazy {
        listOf(
            ShoulderButton.L1 to binding.rowL1, ShoulderButton.L2 to binding.rowL2,
            ShoulderButton.R1 to binding.rowR1, ShoulderButton.R2 to binding.rowR2,
        )
    }

    private val hotkeyRows by lazy {
        listOf(
            ComboButton.VOLUME_UP to binding.rowHotkeyVolumeUp,
            ComboButton.VOLUME_DOWN to binding.rowHotkeyVolumeDown,
            ComboButton.L1 to binding.rowHotkeyL1, ComboButton.L2 to binding.rowHotkeyL2,
            ComboButton.R1 to binding.rowHotkeyR1, ComboButton.R2 to binding.rowHotkeyR2,
        )
    }

    private fun hotkeyLabel(button: ComboButton): Int = when {
        button.shoulder != null -> shoulderLabel(button.shoulder)
        button == ComboButton.VOLUME_UP -> R.string.volume_up_label
        else -> R.string.volume_down_label
    }

    private fun shoulderLabel(button: ShoulderButton): Int = when (button) {
        ShoulderButton.L1 -> R.string.l1_label
        ShoulderButton.L2 -> R.string.l2_label
        ShoulderButton.R1 -> R.string.r1_label
        ShoulderButton.R2 -> R.string.r2_label
    }

    private fun setUpSwitches() {
        switch(
            binding.swPause, R.string.pause_label, R.string.pause_note,
            Prefs.pause(this).active
        ) { on ->
            Prefs.setPaused(this, on)
            ShizukuBridge.pushPause(this)
            renderStatus()
        }
        switch(
            binding.swLeaveApps, R.string.leave_apps_label, R.string.leave_apps_note,
            Prefs.switchRules(this).switchFromApps
        ) { on -> saveSwitchRules(Prefs.switchRules(this).copy(switchFromApps = on)) }
        switch(
            binding.swRotation, R.string.rotation_label, R.string.rotation_note,
            Prefs.orientationLock(this)
        ) { on ->
            Prefs.setOrientationLock(this, on)
            applyOrientationLock(on)
        }
        switch(
            binding.swFunctionKey, R.string.key_label, R.string.key_note,
            Prefs.functionKey(this).enabled
        ) { on -> saveFunctionKey { it.copy(enabled = on) } }
        switch(
            binding.swShoulder, R.string.shoulder_label, R.string.shoulder_note,
            Prefs.shoulderButtons(this).enabled
        ) { on -> saveShoulderButtons { it.copy(enabled = on) } }
        switch(
            binding.swTimeout, R.string.timeout_feature_label, R.string.timeout_note,
            Prefs.screenTimeouts(this).enabled
        ) { on ->
            saveScreenTimeouts { if (on) it.turnedOn(TimeoutChoices.current(this)) else it.copy(enabled = false) }
        }
        switch(
            binding.swBrightness, R.string.brightness_label, R.string.brightness_note,
            Prefs.rememberBrightness(this)
        ) { on ->
            Prefs.setRememberBrightness(this, on)
            ShizukuBridge.pushBrightness(this)
        }
        switch(
            binding.swSleepFixes, R.string.sleep_fixes_label, R.string.sleep_fixes_note,
            Prefs.sleepFixes(this)
        ) { on ->
            Prefs.setSleepFixes(this, on)
            ShizukuBridge.pushSleepFixes(this)
        }
    }

    private fun row(row: RowValueBinding, label: Int, onClick: () -> Unit) {
        row.label.setText(label)
        row.root.setOnClickListener { onClick() }
    }

    private fun switch(row: RowSwitchBinding, label: Int, note: Int, on: Boolean, onChange: (Boolean) -> Unit) {
        row.label.setText(label)
        row.note.setText(note)
        // The rows never restore an older position over the saved setting.
        row.toggle.isSaveEnabled = false
        row.toggle.isChecked = on
        row.root.setOnClickListener {
            row.toggle.toggle()
            keepInPlace(row.root) { onChange(row.toggle.isChecked) }
        }
    }

    /** Switches show and hide rows above them. Scroll along, so [view] stays under the finger. */
    private fun keepInPlace(view: View, change: () -> Unit) {
        val onScreen = view.top - binding.scroll.scrollY
        change()
        // Absolute, because the ScrollView may already have scrolled to fit the new height.
        binding.scroll.doOnPreDraw { it.scrollTo(0, view.top - onScreen) }
    }

    private fun renderSettings() {
        val key = Prefs.functionKey(this)
        val hotkeys = Prefs.hotkeys(this)
        val shoulder = Prefs.shoulderButtons(this)
        val timeouts = Prefs.screenTimeouts(this)
        binding.rowOpenLauncher.value.text = Launchers.labelFor(this, Prefs.openLauncher(this))
        binding.rowClosedLauncher.value.text = Launchers.labelFor(this, Prefs.closeLauncher(this))
        binding.rowOpenKey.value.text = actionText(key.shortOpen)
        binding.rowClosedKey.value.text = actionText(key.shortClosed)
        binding.rowLongKey.value.text = actionText(key.long)
        binding.rowOpenTimeout.value.text = TimeoutChoices.label(timeoutChoices, timeouts.openMs)
        binding.rowClosedTimeout.value.text = TimeoutChoices.label(timeoutChoices, timeouts.closedMs)

        for ((button, row) in shoulderRows) {
            row.value.text = actionText(shoulder.action(button), R.string.key_action_normal)
            row.root.isVisible = shoulder.enabled
        }

        for ((button, row) in hotkeyRows) {
            row.value.text = actionText(hotkeys.action(button), R.string.key_action_normal)
            row.root.isVisible = key.isHotkey
        }
        binding.hotkeyHeader.isVisible = key.isHotkey

        for (r in listOf(binding.rowOpenKey, binding.rowClosedKey, binding.rowLongKey)) r.root.isVisible = key.enabled
        for (r in listOf(binding.rowOpenTimeout, binding.rowClosedTimeout)) r.root.isVisible = timeouts.enabled
        binding.rowStayApps.root.isVisible = Prefs.switchRules(this).switchFromApps || shoulder.enabled
    }

    private fun renderStatus() {
        val step = SetupStep.next(this)
        // The tile can change this while the screen is open.
        val paused = Prefs.pause(this).active
        binding.swPause.toggle.isChecked = paused
        // Binding the daemon takes a moment; don't report that as a problem.
        val connecting = step == SetupStep.START_WATCHER &&
            SystemClock.elapsedRealtime() - resumedAt < CONNECT_GRACE_MS
        binding.rowStatus.label.setText(
            when {
                connecting -> R.string.status_connecting
                step != null -> R.string.status_problem
                paused -> R.string.status_paused
                else -> R.string.status_ok
            }
        )
        SetupStep.show(step.takeUnless { connecting }, binding.problem, this)
    }

    override fun onResume() {
        super.onResume()
        resumedAt = SystemClock.elapsedRealtime()
        renderSettings()
        ui.post(refresh)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(refresh)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (ShizukuBridge.listener === this) ShizukuBridge.listener = null
    }

    override fun onConnected() = runOnUiThread { renderStatus() }
    override fun onDisconnected() = runOnUiThread { renderStatus() }
    override fun onPermissionResult(granted: Boolean) = runOnUiThread { renderStatus() }

    // --- saving ---

    private fun saveFunctionKey(change: (FunctionKeyConfig) -> FunctionKeyConfig) {
        Prefs.setFunctionKey(this, change(Prefs.functionKey(this)))
        ShizukuBridge.pushFunctionKey(this)
        renderSettings()
    }

    private fun saveHotkeys(change: (HotkeyConfig) -> HotkeyConfig) {
        Prefs.setHotkeys(this, change(Prefs.hotkeys(this)))
        ShizukuBridge.pushHotkeys(this)
        renderSettings()
    }

    private fun saveShoulderButtons(change: (ShoulderConfig) -> ShoulderConfig) {
        Prefs.setShoulderButtons(this, change(Prefs.shoulderButtons(this)))
        ShizukuBridge.pushShoulderButtons(this)
        renderSettings()
    }

    private fun saveScreenTimeouts(change: (ScreenTimeouts) -> ScreenTimeouts) {
        Prefs.setScreenTimeouts(this, change(Prefs.screenTimeouts(this)))
        ShizukuBridge.pushScreenTimeouts(this)
        renderSettings()
    }

    private fun saveSwitchRules(rules: SwitchRules) {
        Prefs.setSwitchRules(this, rules)
        ShizukuBridge.pushSwitchRules(this)
        renderSettings()
    }

    private fun applyOrientationLock(enabled: Boolean) {
        val svc = ShizukuBridge.service ?: return
        Thread {
            runCatching { svc.setOrientationLock(enabled) }
                .onFailure { e ->
                    runOnUiThread {
                        Toast.makeText(this, "rotation toggle failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
        }.start()
    }

    // --- pickers ---

    /** Offers every launcher and every other app, in separate groups. */
    private fun pickLauncher(title: Int, current: String, save: (String) -> Unit) {
        // Loading the list takes a moment; don't open it twice.
        val rows = listOf(binding.rowOpenLauncher.root, binding.rowClosedLauncher.root)
        rows.forEach { it.isEnabled = false }
        Thread {
            val choices = TargetRows.build(
                getString(R.string.launcher_none),
                Launchers.listHomeApps(this),
                Launchers.listLaunchableApps(this),
            )
            runOnUiThread {
                rows.forEach { it.isEnabled = true }
                if (!isFinishing && !isDestroyed) showLauncherDialog(title, choices, current, save)
            }
        }.start()
    }

    private fun showLauncherDialog(title: Int, rows: List<TargetRow>, current: String, save: (String) -> Unit) {
        val builder = AlertDialog.Builder(this)
        builder
            .setTitle(title)
            .setSingleChoiceItems(
                TargetAdapter(builder.context, rows), TargetRows.indexOf(rows, current)
            ) { dialog, which ->
                (rows[which] as? TargetRow.Choice)?.let {
                    save(it.app.pkg)
                    ShizukuBridge.pushLaunchers(this)
                    renderSettings()
                    dialog.dismiss()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickTimeout(title: Int, get: (ScreenTimeouts) -> Int, set: (ScreenTimeouts, Int) -> ScreenTimeouts) {
        val current = timeoutChoices.indexOfFirst { it.ms == get(Prefs.screenTimeouts(this)) }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(timeoutChoices.map { it.label }.toTypedArray(), current) { dialog, which ->
                saveScreenTimeouts { set(it, timeoutChoices[which].ms) }
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun actionText(action: KeyAction, none: Int = R.string.key_action_none): String =
        if (action.type == KeyAction.Type.APP) Launchers.labelFor(this, action.pkg)
        else getString(actionLabel(action.type, none))

    private fun actionLabel(type: KeyAction.Type, none: Int): Int = when (type) {
        KeyAction.Type.NONE -> none
        KeyAction.Type.HOME -> R.string.key_action_home
        KeyAction.Type.PLAY_PAUSE -> R.string.key_action_play_pause
        KeyAction.Type.STOP -> R.string.key_action_stop
        KeyAction.Type.NEXT -> R.string.key_action_next
        KeyAction.Type.PREVIOUS -> R.string.key_action_previous
        KeyAction.Type.FORWARD_10 -> R.string.key_action_forward_10
        KeyAction.Type.BACK_10 -> R.string.key_action_back_10
        KeyAction.Type.BRIGHTER -> R.string.key_action_brighter
        KeyAction.Type.DIMMER -> R.string.key_action_dimmer
        KeyAction.Type.APP -> R.string.key_action_app
        KeyAction.Type.HOTKEY -> R.string.key_action_hotkey
    }

    private fun pickKeyAction(
        title: Int,
        types: List<KeyAction.Type>,
        set: (FunctionKeyConfig, KeyAction) -> FunctionKeyConfig,
    ) = pickAction(title, types, R.string.key_action_none) { action -> saveFunctionKey { set(it, action) } }

    private fun pickAction(title: Int, types: List<KeyAction.Type>, none: Int, save: (KeyAction) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(types.map { getString(actionLabel(it, none)) }.toTypedArray()) { _, which ->
                val type = types[which]
                if (type == KeyAction.Type.APP) pickApp { pkg -> save(KeyAction(type, pkg)) }
                else save(KeyAction(type))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun pickApp(onPicked: (String) -> Unit) {
        Thread {
            val apps = Launchers.listLaunchableApps(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                AlertDialog.Builder(this)
                    .setTitle(R.string.key_app_title)
                    .setItems(apps.map { it.label }.toTypedArray()) { _, which -> onPicked(apps[which].pkg) }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }.start()
    }

    /** One list of all apps; ticked apps are the ones a flip won't leave. Ticked first. */
    private fun pickStayApps() {
        val row = binding.rowStayApps.root
        row.isEnabled = false // loading the list takes a moment; don't open it twice
        val targets = setOf(Prefs.openLauncher(this), Prefs.closeLauncher(this))
        val buttonsRemapped = Prefs.shoulderButtons(this).enabled
        Thread {
            val rules = Prefs.switchRules(this)
            // A flip always leaves the two targets. But if one is an ordinary app, such as a game,
            // its tick still decides whether it gets the normal shoulder buttons.
            val apps = Launchers.listLaunchableApps(this)
                .filter { it.pkg !in targets || (buttonsRemapped && !Launchers.isHomeApp(this, it.pkg)) }
                .map {
                    if (it.pkg !in targets) it
                    else it.copy(label = getString(R.string.stay_apps_buttons_only, it.label))
                }
                .sortedByDescending { rules.staysIn(it.pkg) } // stable: stays alphabetical
            runOnUiThread {
                row.isEnabled = true
                if (!isFinishing && !isDestroyed) showStayAppsDialog(apps, rules)
            }
        }.start()
    }

    private fun showStayAppsDialog(apps: List<LauncherInfo>, rules: SwitchRules) {
        val checked = BooleanArray(apps.size) { rules.staysIn(apps[it].pkg) }
        AlertDialog.Builder(this)
            .setTitle(R.string.stay_apps_label)
            .setMultiChoiceItems(apps.map { it.label }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val shown = apps.map { it.pkg }.toSet()
                val marked = apps.filterIndexed { i, _ -> checked[i] }.map { it.pkg }.toSet()
                saveSwitchRules(Prefs.switchRules(this).withMarks(shown, marked))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        private const val CONNECT_GRACE_MS = 3000L

        private val PRESS_ACTIONS = listOf(
            KeyAction.Type.APP, KeyAction.Type.PLAY_PAUSE, KeyAction.Type.STOP,
            KeyAction.Type.NEXT, KeyAction.Type.PREVIOUS,
            KeyAction.Type.FORWARD_10, KeyAction.Type.BACK_10,
            KeyAction.Type.BRIGHTER, KeyAction.Type.DIMMER,
            KeyAction.Type.HOME, KeyAction.Type.NONE,
        )
        private val LONG_PRESS_ACTIONS = listOf(KeyAction.Type.APP, KeyAction.Type.HOTKEY, KeyAction.Type.HOME)
    }
}
