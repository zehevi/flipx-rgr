package com.flipx.hinge

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.flipx.hinge.databinding.ActivityStatusBinding

/** Setup details that are only interesting when something doesn't work. */
class StatusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatusBinding
    private val ui = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatusBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnSetUpShizuku.setOnClickListener {
            startActivity(Intent(this, ShizukuSetupActivity::class.java))
        }
        binding.btnOpenShizuku.setOnClickListener { SetupStep.openShizuku(this) }
        binding.btnStop.setOnClickListener {
            ShizukuBridge.unbind()
            render()
        }
    }

    override fun onResume() {
        super.onResume()
        ui.post(refresh)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(refresh)
    }

    private fun render() {
        SetupStep.show(SetupStep.next(this), binding.problem, this)

        val installed = SetupStep.isShizukuInstalled(this)
        val watching = SetupStep.isWatching()
        val home = Launchers.currentHome(this)
        val last = runCatching { ShizukuBridge.service?.lastEvent() }.getOrNull() ?: "—"
        binding.txtInstalled.text = getString(R.string.status_installed, yesNo(installed))
        binding.txtRunning.text = getString(R.string.status_running, yesNo(ShizukuBridge.isShizukuAlive()))
        binding.txtPermission.text = getString(R.string.status_permission, yesNo(ShizukuBridge.hasPermission()))
        binding.txtWatcher.text = getString(R.string.status_watcher, yesNo(watching))
        binding.txtHome.text = getString(R.string.status_home, Launchers.labelFor(this, home))
        binding.txtBattery.text = getString(R.string.status_battery, yesNo(SetupStep.isBatteryUnrestricted(this)))
        binding.txtHinge.text = getString(
            R.string.status_hinge,
            getString(if (Prefs.isHingeOpen(this)) R.string.hinge_open else R.string.hinge_closed)
        )
        binding.txtLast.text = getString(R.string.status_last, last)
        binding.btnSetUpShizuku.isVisible =
            !ShizukuBridge.isShizukuAlive() || SetupStep.needsSettings(this)
        binding.btnOpenShizuku.isEnabled = installed
        binding.btnStop.isEnabled = watching
    }

    private fun yesNo(v: Boolean) = getString(if (v) R.string.yes else R.string.no)
}
