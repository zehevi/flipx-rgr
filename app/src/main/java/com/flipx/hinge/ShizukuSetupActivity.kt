package com.flipx.hinge

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.flipx.hinge.databinding.ActivityShizukuSetupBinding
import com.flipx.hinge.databinding.SetupStepBinding
import java.io.IOException

/** Walks through installing and starting Shizuku. Only the next step shows its button. */
class ShizukuSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShizukuSetupBinding
    private var installOffered = false
    private var fileSaved = false
    private val ui = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            ui.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShizukuSetupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        installOffered = savedInstanceState?.getBoolean(KEY_INSTALL_OFFERED) ?: false
        ShizukuDownload.resume(this)

        fileSaved = savedInstanceState?.getBoolean(KEY_FILE_SAVED) ?: false

        if (savedInstanceState == null) {
            val installed = SetupStep.isShizukuInstalled(this)
            val running = ShizukuBridge.isShizukuAlive()
            // The old service can outlive the app for a moment after an uninstall.
            if (!installed || !running) Prefs.setShizukuSetupActive(this, true)
            // The settings file replaces everything, so an existing Shizuku only gets the offer
            // if the user opens this screen while it runs but doesn't start on boot.
            if (!installed || (running && SetupStep.needsSettings(this))) {
                Prefs.setShizukuSettingsSkipped(this, false)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_INSTALL_OFFERED, installOffered)
        outState.putBoolean(KEY_FILE_SAVED, fileSaved)
    }

    override fun onResume() {
        super.onResume()
        ui.post(refresh)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(refresh)
    }

    private fun readState(): ShizukuSetupState {
        val running = ShizukuBridge.isShizukuAlive()
        return ShizukuSetupState(
            installed = SetupStep.isShizukuInstalled(this),
            isNext = ShizukuDownload.isNextInstalled(this),
            usbDebugging = globalFlag(Settings.Global.ADB_ENABLED),
            startsOnBoot = SetupStep.startsOnBoot(this),
            settingsSkipped = Prefs.shizukuSettingsSkipped(this),
            running = running,
            allowed = running && ShizukuBridge.hasPermission(),
        )
    }

    private fun render() {
        val state = readState()
        if (state.installed) ShizukuDownload.cleanUp(this)
        val rows = listOf(
            binding.stepInstall to R.string.shizuku_step_install,
            binding.stepUsb to R.string.shizuku_step_usb,
            binding.stepSettings to R.string.shizuku_step_settings,
            binding.stepStart to R.string.shizuku_step_start,
            binding.stepAllow to R.string.shizuku_step_allow,
        )
        for ((step, row) in ShizukuStep.values().zip(rows)) {
            val (view, title) = row
            val done = state.isDone(step)
            val current = step == state.next
            view.title.text = getString(
                if (done) R.string.shizuku_step_done else R.string.shizuku_step_todo, getString(title)
            )
            view.root.alpha = if (done || current) 1f else 0.5f
            view.note.isVisible = current
            view.button.isVisible = current
            view.secondButton.isVisible = false
            if (current) showCurrent(step, view)
        }
        binding.finished.isVisible = state.next == null
    }

    private fun showCurrent(step: ShizukuStep, view: SetupStepBinding) = when (step) {
        ShizukuStep.INSTALL -> showInstall(view)
        ShizukuStep.USB_DEBUGGING -> {
            val developer = globalFlag(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
            view.set(
                if (developer) R.string.shizuku_usb_note else R.string.shizuku_developer_note,
                R.string.shizuku_open_settings,
            ) {
                open(
                    if (developer) Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                    else Settings.ACTION_DEVICE_INFO_SETTINGS
                )
            }
        }
        ShizukuStep.SETTINGS -> {
            view.set(R.string.shizuku_settings_note, R.string.shizuku_settings_save) {
                fileSaved = saveSettingsFile()
                if (fileSaved) SetupStep.openShizuku(this)
                // Shizuku covers the instructions, so repeat the part that's needed there.
                val message = if (fileSaved) R.string.shizuku_settings_hint else R.string.shizuku_settings_failed
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
            if (fileSaved) {
                view.note.text = getString(R.string.shizuku_settings_missing, getString(R.string.shizuku_settings_note))
            }
            view.secondButton.isVisible = true
            view.secondButton.setText(R.string.shizuku_settings_skip)
            view.secondButton.setOnClickListener { confirmSkip() }
        }
        ShizukuStep.START -> view.set(R.string.shizuku_start_note, R.string.btn_open_shizuku) {
            SetupStep.openShizuku(this)
        }
        ShizukuStep.ALLOW -> view.set(R.string.shizuku_allow_note, R.string.btn_grant) {
            ShizukuBridge.tryBindOrRequest()
        }
    }

    private fun confirmSkip() {
        AlertDialog.Builder(this)
            .setMessage(R.string.shizuku_skip_message)
            .setPositiveButton(R.string.shizuku_settings_skip) { _, _ ->
                Prefs.setShizukuSettingsSkipped(this, true)
                render()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showInstall(view: SetupStepBinding) {
        view.button.isEnabled = true
        when (val download = ShizukuDownload.state) {
            is ShizukuDownload.State.Idle ->
                view.set(R.string.shizuku_install_note, R.string.shizuku_download) { startDownload() }
            is ShizukuDownload.State.Failed ->
                view.set(download.message, R.string.shizuku_download_retry) { startDownload() }
            is ShizukuDownload.State.Running -> {
                view.set(R.string.shizuku_install_note, R.string.shizuku_download) {}
                view.button.isEnabled = false
                view.button.text = getString(R.string.shizuku_downloading, download.percent)
            }
            is ShizukuDownload.State.Ready -> {
                view.set(R.string.shizuku_install_note, R.string.shizuku_install) { ShizukuDownload.install(this) }
                if (!installOffered) {
                    installOffered = true
                    ShizukuDownload.install(this)
                }
            }
        }
    }

    private fun startDownload() {
        installOffered = false
        ShizukuDownload.start(this)
        render()
    }

    private fun SetupStepBinding.set(noteText: Int, buttonText: Int, onClick: () -> Unit) {
        note.setText(noteText)
        button.setText(buttonText)
        button.setOnClickListener { onClick() }
    }

    /** Puts the file in Downloads, replacing the one from an earlier try. */
    private fun saveSettingsFile(): Boolean {
        // Wireless debugging needs Android 11, so older versions can't use these settings anyway.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val name = MediaStore.MediaColumns.DISPLAY_NAME
            contentResolver.delete(downloads, "$name = ?", arrayOf(ShizukuSettingsFile.NAME))
            val uri = contentResolver.insert(downloads, ContentValues().apply {
                put(name, ShizukuSettingsFile.NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }) ?: return false
            contentResolver.openOutputStream(uri)?.use {
                it.write(ShizukuSettingsFile.content.toByteArray())
            } != null
        } catch (e: IOException) {
            Log.w(TAG, "saving the Shizuku settings failed: $e")
            false
        } catch (e: RuntimeException) { // the media provider's way to report most problems
            Log.w(TAG, "saving the Shizuku settings failed: $e")
            false
        }
    }

    private fun globalFlag(name: String) = Settings.Global.getInt(contentResolver, name, 0) != 0

    private fun open(action: String) = try {
        startActivity(Intent(action))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }

    private companion object {
        const val TAG = "FlipxHinge"
        const val KEY_INSTALL_OFFERED = "install_offered"
        const val KEY_FILE_SAVED = "file_saved"
    }
}
