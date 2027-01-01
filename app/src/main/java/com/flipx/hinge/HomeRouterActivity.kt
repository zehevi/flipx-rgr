package com.flipx.hinge

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.util.Log

class HomeRouterActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        route(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        route(intent)
    }

    private fun route(intent: Intent?) {
        // The daemon sends the position along. A normal home press doesn't have it.
        if (intent?.hasExtra(HingeUserService.EXTRA_OPEN) == true) {
            Prefs.setHingeOpen(this, intent.getBooleanExtra(HingeUserService.EXTRA_OPEN, true))
        }
        val hingeOpen = Prefs.isHingeOpen(this)
        val pause = Prefs.pause(this)
        val open = pause.homePosition(hingeOpen)
        val target = if (open) Prefs.openLauncher(this) else Prefs.closeLauncher(this)
        Log.i(TAG, "route: hingeOpen=$hingeOpen paused=${pause.active} target='$target'")

        val launched = if (target.isNotEmpty() && target != packageName) {
            launchTarget(target)
        } else false

        if (!launched) {
            // No valid target — drop the user into our settings UI so they can pick one.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        overridePendingTransition(0, 0)
        finishAndRemoveTask()
    }

    private fun launchTarget(pkg: String): Boolean {
        // Prefer the LAUNCHER intent — getLaunchIntentForPackage returns the activity's
        // standard launcher entry (e.g. ES-DE's MainActivity, not MainActivityHomeApp).
        // The HOME variant gives proper home-stack placement BUT reloads on every
        // re-launch due to its launchMode, which makes flipping unbearable. The LAUNCHER
        // entry stays warm in its task across flips.
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        val component = launchIntent?.component
        if (component != null) {
            // An ordinary app has screens of its own to return to, so it's opened like its icon would.
            val isLauncher = Launchers.isHomeApp(this, pkg)
            val svc = ShizukuBridge.service
            if (svc != null) {
                val componentStr = component.flattenToString()
                val launched = runCatching {
                    if (isLauncher) svc.launchComponent(componentStr) else svc.openApp(componentStr)
                }.getOrDefault(false)
                if (launched) {
                    Log.i(TAG, "launched via Shizuku: $componentStr")
                    return true
                }
                Log.w(TAG, "Shizuku launch failed for $componentStr; falling back to startActivity")
            }
            if (!isLauncher) {
                // Launcher icons don't set the package. If Android sees a different intent than the
                // one that started the app, it adds a second copy of its first screen.
                launchIntent.setPackage(null).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            return runCatching {
                startActivity(launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                ))
            }.isSuccess
        }

        // Fallback: HOME-category intent for launchers without a LAUNCHER entry.
        val homeIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        if (homeIntent.resolveActivity(packageManager) != null) {
            return runCatching { startActivity(homeIntent) }.isSuccess
        }
        return false
    }

    companion object {
        private const val TAG = "FlipxHinge"
    }
}
