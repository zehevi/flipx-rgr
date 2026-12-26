package com.flipx.hinge

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Toast
import com.flipx.hinge.databinding.SetupProblemBinding

/** What still keeps flipx from working, in the order to fix it, each with a one-tap fix. */
enum class SetupStep(val text: Int, val button: Int) {
    INSTALL_SHIZUKU(R.string.problem_install, R.string.btn_set_up_shizuku),
    FINISH_SHIZUKU_SETUP(R.string.problem_setup, R.string.btn_set_up_shizuku),
    START_SHIZUKU(R.string.problem_start, R.string.btn_open_shizuku),
    GRANT_PERMISSION(R.string.problem_grant, R.string.btn_grant),
    START_WATCHER(R.string.problem_watcher, R.string.btn_bind),
    MAKE_HOME(R.string.problem_home, R.string.btn_make_home),
    ALLOW_BATTERY(R.string.problem_battery, R.string.btn_allow_battery),
    LOAD_SHIZUKU_SETTINGS(R.string.problem_shizuku_settings, R.string.btn_set_up_shizuku);

    fun fix(activity: Activity) = when (this) {
        INSTALL_SHIZUKU, FINISH_SHIZUKU_SETUP, LOAD_SHIZUKU_SETTINGS ->
            activity.startActivity(Intent(activity, ShizukuSetupActivity::class.java))
        START_SHIZUKU -> openShizuku(activity)
        GRANT_PERMISSION, START_WATCHER -> ShizukuBridge.tryBindOrRequest()
        MAKE_HOME -> makeHome(activity)
        ALLOW_BATTERY -> askForBattery(activity)
    }

    companion object {
        const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

        /** The first problem, or null if everything works. */
        fun next(ctx: Context): SetupStep? = when {
            !isShizukuInstalled(ctx) -> INSTALL_SHIZUKU
            !ShizukuBridge.isShizukuAlive() ->
                if (Prefs.shizukuSetupActive(ctx)) FINISH_SHIZUKU_SETUP else START_SHIZUKU
            !ShizukuBridge.hasPermission() -> GRANT_PERMISSION
            !isWatching() -> START_WATCHER
            Launchers.currentHome(ctx) != ctx.packageName -> MAKE_HOME
            !isBatteryUnrestricted(ctx) -> ALLOW_BATTERY
            !Prefs.shizukuSettingsSkipped(ctx) && needsSettings(ctx) -> LOAD_SHIZUKU_SETTINGS
            else -> null
        }

        fun show(step: SetupStep?, box: SetupProblemBinding, activity: Activity) {
            box.root.visibility = if (step == null) View.GONE else View.VISIBLE
            if (step == null) return
            box.text.setText(step.text)
            box.button.setText(step.button)
            box.button.setOnClickListener { step.fix(activity) }
        }

        fun isWatching(): Boolean =
            runCatching { ShizukuBridge.service?.isRunning }.getOrNull() ?: false

        /** Without this, the device's power saver force-stops flipx while the screen is off. If that
         *  happens during a flip, the new hinge position is lost and the wrong launcher opens. */
        fun isBatteryUnrestricted(ctx: Context): Boolean =
            ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

        fun isShizukuInstalled(ctx: Context): Boolean = try {
            ctx.packageManager.getPackageInfo(SHIZUKU_PKG, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

        /** Whether Shizuku-Next is installed but doesn't start on boot. */
        fun needsSettings(ctx: Context): Boolean =
            ShizukuDownload.isNextInstalled(ctx) && !startsOnBoot(ctx)

        /** Shizuku-Next enables this receiver together with "Start on boot". */
        fun startsOnBoot(ctx: Context): Boolean = try {
            val receiver = ComponentName(SHIZUKU_PKG, "moe.shizuku.manager.receiver.BootCompleteReceiver")
            ctx.packageManager.getComponentEnabledSetting(receiver) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } catch (_: IllegalArgumentException) { // not installed, or a version without it
            false
        }

        fun openShizuku(activity: Activity) {
            activity.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)?.let { activity.startActivity(it) }
        }

        @SuppressLint("BatteryLife") // Google Play restricts this prompt, but flipx isn't on it.
        private fun askForBattery(activity: Activity) = activity.startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", activity.packageName, null)
            )
        )

        private fun makeHome(activity: Activity) {
            val svc = ShizukuBridge.service ?: return
            Thread {
                val ok = runCatching { svc.setHomeHolder(activity.packageName) }.getOrDefault(false)
                activity.runOnUiThread {
                    Toast.makeText(
                        activity,
                        if (ok) "Flipx-rgr is now the default home" else "Failed to set home — check logcat",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.start()
        }
    }
}
