package com.flipx.hinge

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.flipx.hinge.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity(), ShizukuBridge.Listener {

    private lateinit var binding: ActivityMainBinding
    private val timeoutChoices by lazy { TimeoutChoices.load(this) }
    private val ui = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ShizukuBridge.listener = this
        if (ShizukuBridge.service == null) ShizukuBridge.tryBindOrRequest()

        binding.btnStop.setOnClickListener { ShizukuBridge.unbind() }
        binding.txtLauncherOpen.setOnClickListener { pickLauncher(true) }
        binding.txtLauncherClose.setOnClickListener { pickLauncher(false) }
        binding.btnMakeHome.setOnClickListener { makeFlipxHome() }

        binding.swForceRotation.isChecked = Prefs.orientationLock(this)
        binding.swForceRotation.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setOrientationLock(this, isChecked)
            applyOrientationLock(isChecked)
        }

        val switchFromApps = Prefs.switchRules(this).switchFromApps
        binding.swSwitchFromApps.isChecked = switchFromApps
        binding.btnStayApps.isEnabled = switchFromApps
        binding.swSwitchFromApps.setOnCheckedChangeListener { _, isChecked ->
            saveSwitchRules(Prefs.switchRules(this).copy(switchFromApps = isChecked))
            binding.btnStayApps.isEnabled = isChecked
        }
        binding.btnStayApps.setOnClickListener { pickStayApps() }

        setUpFunctionKey()
        setUpScreenTimeouts()
    }

    private fun setUpScreenTimeouts() {
        binding.swTimeout.isChecked = Prefs.screenTimeouts(this).enabled
        binding.swTimeout.setOnCheckedChangeListener { _, isChecked ->
            saveScreenTimeouts {
                if (isChecked) it.turnedOn(TimeoutChoices.current(this)) else it.copy(enabled = false)
            }
        }
        binding.txtTimeoutOpen.setOnClickListener {
            pickTimeout(R.string.timeout_open_label, { it.openMs }) { t, ms -> t.copy(openMs = ms) }
        }
        binding.txtTimeoutClosed.setOnClickListener {
            pickTimeout(R.string.timeout_closed_label, { it.closedMs }) { t, ms -> t.copy(closedMs = ms) }
        }
        renderScreenTimeouts()
    }

    private fun saveScreenTimeouts(change: (ScreenTimeouts) -> ScreenTimeouts) {
        Prefs.setScreenTimeouts(this, change(Prefs.screenTimeouts(this)))
        ShizukuBridge.pushScreenTimeouts(this)
        renderScreenTimeouts()
    }

    private fun renderScreenTimeouts() {
        val t = Prefs.screenTimeouts(this)
        for ((view, ms) in listOf(binding.txtTimeoutOpen to t.openMs, binding.txtTimeoutClosed to t.closedMs)) {
            view.text = if (ms > 0) TimeoutChoices.label(timeoutChoices, ms) else getString(R.string.timeout_unset)
            view.isEnabled = t.enabled
            view.alpha = if (t.enabled) 1f else 0.4f
        }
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

    private fun setUpFunctionKey() {
        binding.swFunctionKey.isChecked = Prefs.functionKey(this).enabled
        binding.swFunctionKey.setOnCheckedChangeListener { _, isChecked ->
            saveFunctionKey { it.copy(enabled = isChecked) }
        }
        binding.txtKeyShortOpen.setOnClickListener {
            pickKeyAction(R.string.key_short_open_label, SHORT_PRESS_ACTIONS) { c, a -> c.copy(shortOpen = a) }
        }
        binding.txtKeyShortClosed.setOnClickListener {
            pickKeyAction(R.string.key_short_closed_label, SHORT_PRESS_ACTIONS) { c, a -> c.copy(shortClosed = a) }
        }
        binding.txtKeyLong.setOnClickListener {
            pickKeyAction(R.string.key_long_label, LONG_PRESS_ACTIONS) { c, a -> c.copy(long = a) }
        }
        renderFunctionKey()
    }

    private fun saveFunctionKey(change: (FunctionKeyConfig) -> FunctionKeyConfig) {
        Prefs.setFunctionKey(this, change(Prefs.functionKey(this)))
        ShizukuBridge.pushFunctionKey(this)
        renderFunctionKey()
    }

    private fun renderFunctionKey() {
        val c = Prefs.functionKey(this)
        for ((view, action) in listOf(
            binding.txtKeyShortOpen to c.shortOpen,
            binding.txtKeyShortClosed to c.shortClosed,
            binding.txtKeyLong to c.long,
        )) {
            view.text = if (action.type == KeyAction.Type.APP) Launchers.labelFor(this, action.pkg)
                else getString(actionLabel(action.type))
            view.isEnabled = c.enabled
            view.alpha = if (c.enabled) 1f else 0.4f
        }
    }

    private fun actionLabel(type: KeyAction.Type): Int = when (type) {
        KeyAction.Type.NONE -> R.string.key_action_none
        KeyAction.Type.HOME -> R.string.key_action_home
        KeyAction.Type.PLAY_PAUSE -> R.string.key_action_play_pause
        KeyAction.Type.STOP -> R.string.key_action_stop
        KeyAction.Type.NEXT -> R.string.key_action_next
        KeyAction.Type.PREVIOUS -> R.string.key_action_previous
        KeyAction.Type.APP -> R.string.key_action_app
    }

    private fun pickKeyAction(
        title: Int,
        types: List<KeyAction.Type>,
        set: (FunctionKeyConfig, KeyAction) -> FunctionKeyConfig,
    ) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(types.map { getString(actionLabel(it)) }.toTypedArray()) { _, which ->
                val type = types[which]
                if (type == KeyAction.Type.APP) pickApp { pkg -> saveFunctionKey { set(it, KeyAction(type, pkg)) } }
                else saveFunctionKey { set(it, KeyAction(type)) }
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

    private fun saveSwitchRules(rules: SwitchRules) {
        Prefs.setSwitchRules(this, rules)
        ShizukuBridge.pushSwitchRules(this)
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

    override fun onResume() {
        super.onResume()
        ui.post(refresh)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(refresh)
    }

    override fun onConnected() = runOnUiThread { render() }
    override fun onDisconnected() = runOnUiThread { render() }
    override fun onPermissionResult(granted: Boolean) = runOnUiThread { render() }

    private enum class Stage { NotInstalled, NotRunning, NotGranted, NotBound, Ready }

    private fun stage(): Stage {
        if (!isShizukuInstalled()) return Stage.NotInstalled
        if (!ShizukuBridge.isShizukuAlive()) return Stage.NotRunning
        if (!ShizukuBridge.hasPermission()) return Stage.NotGranted
        val svc = ShizukuBridge.service ?: return Stage.NotBound
        val running = runCatching { svc.isRunning }.getOrDefault(false)
        return if (running) Stage.Ready else Stage.NotBound
    }

    private fun isShizukuInstalled(): Boolean = try {
        packageManager.getPackageInfo(SHIZUKU_PKG, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun render() {
        val s = stage()
        val svc = ShizukuBridge.service
        val last = runCatching { svc?.lastEvent() ?: "—" }.getOrDefault("—")
        val homeHolder = runCatching { svc?.currentHomeHolder() ?: "" }.getOrDefault("")
        val flipxIsHome = homeHolder == packageName
        val hingeOpen = Prefs.isHingeOpen(this)

        binding.txtShizukuInstalled.text = "Shizuku installed: ${yesNo(isShizukuInstalled())}"
        binding.txtShizuku.text          = "Shizuku running:   ${yesNo(ShizukuBridge.isShizukuAlive())}"
        binding.txtPerm.text             = "Permission:        ${yesNo(ShizukuBridge.hasPermission())}"
        binding.txtBound.text            = "UserService bound: ${yesNo(svc != null)}"
        binding.txtWatch.text            = "Watcher active:    ${yesNo(s == Stage.Ready)}"
        binding.txtHingeState.text       = "Hinge state:       ${if (hingeOpen) "open" else "closed"}"
        binding.txtLast.text             = "Last event: $last"

        binding.txtLauncherOpen.text = Launchers.labelFor(this, Prefs.openLauncher(this))
        binding.txtLauncherClose.text = Launchers.labelFor(this, Prefs.closeLauncher(this))

        binding.txtHomeHolder.text = when {
            homeHolder.isEmpty() -> "Current home: (unknown — bind Shizuku to check)"
            flipxIsHome -> "Current home: flipx ✓"
            else -> "Current home: $homeHolder"
        }
        binding.btnMakeHome.isEnabled = svc != null && !flipxIsHome

        when (s) {
            Stage.NotInstalled -> {
                binding.txtPrereq.setText(R.string.prereq_body)
                binding.btnPrimary.setText(R.string.btn_install_shizuku)
                binding.btnPrimary.setOnClickListener { openPlayStore(SHIZUKU_PKG) }
                binding.btnSecondary.visibility = View.GONE
                binding.btnStop.visibility = View.GONE
            }
            Stage.NotRunning -> {
                binding.txtPrereq.setText(R.string.prereq_body_start)
                binding.btnPrimary.setText(R.string.btn_open_shizuku)
                binding.btnPrimary.setOnClickListener { openShizuku() }
                binding.btnSecondary.visibility = View.GONE
                binding.btnStop.visibility = View.GONE
            }
            Stage.NotGranted -> {
                binding.txtPrereq.setText(R.string.prereq_body_grant)
                binding.btnPrimary.setText(R.string.btn_grant)
                binding.btnPrimary.setOnClickListener { ShizukuBridge.tryBindOrRequest() }
                binding.btnSecondary.visibility = View.VISIBLE
                binding.btnSecondary.setText(R.string.btn_open_shizuku)
                binding.btnSecondary.setOnClickListener { openShizuku() }
                binding.btnStop.visibility = View.GONE
            }
            Stage.NotBound -> {
                binding.txtPrereq.setText(R.string.prereq_body_bind)
                binding.btnPrimary.setText(R.string.btn_bind)
                binding.btnPrimary.setOnClickListener { ShizukuBridge.tryBindOrRequest() }
                binding.btnSecondary.visibility = View.GONE
                binding.btnStop.visibility = View.GONE
            }
            Stage.Ready -> {
                binding.txtPrereq.setText(R.string.prereq_body_ready)
                binding.btnPrimary.visibility = View.GONE
                binding.btnSecondary.visibility = View.GONE
                binding.btnStop.visibility = View.VISIBLE
            }
        }
        if (s != Stage.Ready) binding.btnPrimary.visibility = View.VISIBLE
    }

    private fun pickLauncher(forOpen: Boolean) {
        val installed = Launchers.listHomeApps(this).filter { it.pkg != packageName }
        val labels = mutableListOf(getString(R.string.launcher_none))
        labels.addAll(installed.map { it.label })
        AlertDialog.Builder(this)
            .setTitle(R.string.launcher_picker_title)
            .setItems(labels.toTypedArray()) { _, which ->
                val pkg = if (which == 0) "" else installed[which - 1].pkg
                if (forOpen) Prefs.setOpenLauncher(this, pkg)
                else Prefs.setCloseLauncher(this, pkg)
                ShizukuBridge.pushLaunchers(this)
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** One list of all apps; ticked apps are the ones a flip won't leave. Ticked first. */
    private fun pickStayApps() {
        binding.btnStayApps.isEnabled = false
        val launchers = setOf(Prefs.openLauncher(this), Prefs.closeLauncher(this))
        Thread {
            val rules = Prefs.switchRules(this)
            val apps = Launchers.listLaunchableApps(this)
                .filter { it.pkg !in launchers }
                .sortedByDescending { rules.staysIn(it.pkg) } // stable: stays alphabetical
            runOnUiThread {
                binding.btnStayApps.isEnabled = binding.swSwitchFromApps.isChecked
                if (!isFinishing && !isDestroyed) showStayAppsDialog(apps, rules)
            }
        }.start()
    }

    private fun showStayAppsDialog(apps: List<LauncherInfo>, rules: SwitchRules) {
        val checked = BooleanArray(apps.size) { rules.staysIn(apps[it].pkg) }
        AlertDialog.Builder(this)
            .setTitle(R.string.stay_apps_title)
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

    private fun makeFlipxHome() {
        val svc = ShizukuBridge.service ?: run {
            Toast.makeText(this, "Bind Shizuku first", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            val ok = runCatching { svc.setHomeHolder(packageName) }.getOrDefault(false)
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (ok) "flipx is now the default home" else "Failed to set home — check logcat",
                    Toast.LENGTH_SHORT
                ).show()
                render()
            }
        }.start()
    }

    private fun yesNo(v: Boolean) = if (v) "yes" else "no"

    private fun openPlayStore(pkg: String) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
        try {
            startActivity(market)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app")))
        }
    }

    private fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(this, "Shizuku not installed", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

        private val SHORT_PRESS_ACTIONS = listOf(
            KeyAction.Type.APP, KeyAction.Type.PLAY_PAUSE, KeyAction.Type.STOP,
            KeyAction.Type.NEXT, KeyAction.Type.PREVIOUS, KeyAction.Type.HOME, KeyAction.Type.NONE,
        )
        private val LONG_PRESS_ACTIONS = listOf(KeyAction.Type.APP, KeyAction.Type.HOME)
    }
}
