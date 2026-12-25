package com.flipx.hinge

/** The steps from no Shizuku at all to Shizuku working for flipx, in order. */
enum class ShizukuStep { INSTALL, USB_DEBUGGING, SETTINGS, START, ALLOW }

/** How far the setup has come. Plain Kotlin, so unit tests cover it. */
data class ShizukuSetupState(
    val installed: Boolean,
    /** The settings file only works in Shizuku-Next, not in other versions of Shizuku. */
    val isNext: Boolean,
    val usbDebugging: Boolean,
    /** Whether Shizuku starts on boot, which shows that it loaded the settings file. */
    val startsOnBoot: Boolean,
    /** Shizuku was there before flipx's setup, or the user skipped the settings file. */
    val settingsSkipped: Boolean,
    val running: Boolean,
    val allowed: Boolean,
) {
    fun isDone(step: ShizukuStep): Boolean = when (step) {
        ShizukuStep.INSTALL -> installed
        ShizukuStep.USB_DEBUGGING -> usbDebugging || running
        // Not done just because Shizuku runs: its own welcome steps may have started it already.
        ShizukuStep.SETTINGS -> startsOnBoot || settingsSkipped || (installed && !isNext)
        ShizukuStep.START -> running
        ShizukuStep.ALLOW -> running && allowed
    }

    val next: ShizukuStep? get() = ShizukuStep.values().firstOrNull { !isDone(it) }
}

/** The file for Shizuku-Next's "Restore settings". Restoring replaces all of its settings, and
 *  whatever isn't listed here goes back to its default. */
object ShizukuSettingsFile {
    const val NAME = "flipx-shizuku-settings.json"

    /**
     * Wireless debugging goes off once Shizuku has started. Later restarts use the local port
     * that TCP mode keeps open, which needs USB debugging to stay on.
     */
    private val SETTINGS = linkedMapOf(
        "start_on_boot" to true,
        "watchdog" to true,
        "tcp_mode" to true,
        "auto_disable_usb_debugging" to false,
        "auto_disable_wireless_debugging" to true,
        "auto_disable_wireless_debugging_after_start" to true,
        "wait_for_wifi" to false,
        "force_wireless_debugging" to false,
    )

    /** See SettingsBackup in Shizuku-Next's source for the format. */
    val content: String = SETTINGS.entries.joinToString(
        separator = ",\n",
        prefix = "{\n  \"format\": \"shizuku-next-settings\",\n  \"version\": 1,\n  \"settings\": {\n",
        postfix = "\n  }\n}\n",
    ) { (key, value) -> "    \"$key\": {\"type\": \"boolean\", \"value\": $value}" }
}
