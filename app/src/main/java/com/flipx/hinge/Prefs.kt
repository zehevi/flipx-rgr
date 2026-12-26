package com.flipx.hinge

import android.content.Context

object Prefs {
    private const val NAME = "flipx_prefs"
    private const val KEY_OPEN = "open_launcher_pkg"
    private const val KEY_CLOSE = "close_launcher_pkg"
    private const val KEY_HINGE_OPEN = "hinge_is_open"
    private const val KEY_PAUSED_OPEN = "paused_open" // only there while paused
    private const val KEY_ORIENTATION_LOCK = "orientation_lock"
    private const val KEY_SWITCH_FROM_APPS = "switch_from_apps"
    private const val KEY_STAY_PKGS = "stay_pkgs"
    private const val KEY_LEAVE_PKGS = "leave_pkgs"
    private const val KEY_FN_ENABLED = "fn_enabled"
    private const val KEY_FN_SHORT_OPEN = "fn_short_open"
    private const val KEY_FN_SHORT_CLOSED = "fn_short_closed"
    private const val KEY_FN_LONG = "fn_long"
    private const val KEY_HOTKEY_PREFIX = "hotkey_" // + l1, l2, r1, r2, volume_up, volume_down
    private const val KEY_SHOULDER_ENABLED = "shoulder_enabled"
    private const val KEY_SHOULDER_PREFIX = "shoulder_" // + l1, l2, r1, r2
    private const val KEY_TIMEOUT_ENABLED = "timeout_enabled"
    private const val KEY_TIMEOUT_OPEN = "timeout_open"
    private const val KEY_TIMEOUT_CLOSED = "timeout_closed"
    private const val KEY_TIMEOUT_ORIGINAL = "timeout_original"
    private const val KEY_BRIGHTNESS_ENABLED = "brightness_enabled"
    private const val KEY_BRIGHTNESS_MEMORY = "brightness_memory"
    private const val KEY_SLEEP_FIXES = "sleep_fixes"
    private const val KEY_SHIZUKU_SETUP = "shizuku_setup_active"
    private const val KEY_SHIZUKU_SETTINGS = "shizuku_settings_skipped"

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun openLauncher(ctx: Context): String =
        prefs(ctx).getString(KEY_OPEN, "") ?: ""

    fun closeLauncher(ctx: Context): String =
        prefs(ctx).getString(KEY_CLOSE, "") ?: ""

    fun setOpenLauncher(ctx: Context, pkg: String) {
        prefs(ctx).edit().putString(KEY_OPEN, pkg).apply()
    }

    fun setCloseLauncher(ctx: Context, pkg: String) {
        prefs(ctx).edit().putString(KEY_CLOSE, pkg).apply()
    }

    fun isHingeOpen(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_HINGE_OPEN, true)

    fun setHingeOpen(ctx: Context, open: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_HINGE_OPEN, open).apply()
    }

    fun pause(ctx: Context): Pause = prefs(ctx).let { p ->
        Pause(if (p.contains(KEY_PAUSED_OPEN)) p.getBoolean(KEY_PAUSED_OPEN, true) else null)
    }

    /** Pausing keeps Home at the position the hinge has now. */
    fun setPaused(ctx: Context, paused: Boolean) {
        if (paused == pause(ctx).active) return
        prefs(ctx).edit().apply {
            if (paused) putBoolean(KEY_PAUSED_OPEN, isHingeOpen(ctx)) else remove(KEY_PAUSED_OPEN)
        }.apply()
    }

    /** Whether flipx should lock the display rotation based on hinge state:
     *  open → portrait, closed → landscape. Default false. */
    fun orientationLock(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_ORIENTATION_LOCK, false)

    fun setOrientationLock(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ORIENTATION_LOCK, enabled).apply()
    }

    fun switchRules(ctx: Context): SwitchRules = prefs(ctx).let { p ->
        SwitchRules(
            switchFromApps = p.getBoolean(KEY_SWITCH_FROM_APPS, false),
            stay = p.getStringSet(KEY_STAY_PKGS, null).orEmpty().toSet(),
            leave = p.getStringSet(KEY_LEAVE_PKGS, null).orEmpty().toSet(),
        )
    }

    fun functionKey(ctx: Context): FunctionKeyConfig = prefs(ctx).let { p ->
        FunctionKeyConfig(
            enabled = p.getBoolean(KEY_FN_ENABLED, false),
            shortOpen = KeyAction.parse(p.getString(KEY_FN_SHORT_OPEN, null), KeyAction.NONE),
            shortClosed = KeyAction.parse(p.getString(KEY_FN_SHORT_CLOSED, null), KeyAction.NONE),
            long = KeyAction.parse(p.getString(KEY_FN_LONG, null), KeyAction.HOME),
        )
    }

    fun setFunctionKey(ctx: Context, config: FunctionKeyConfig) {
        prefs(ctx).edit()
            .putBoolean(KEY_FN_ENABLED, config.enabled)
            .putString(KEY_FN_SHORT_OPEN, config.shortOpen.encode())
            .putString(KEY_FN_SHORT_CLOSED, config.shortClosed.encode())
            .putString(KEY_FN_LONG, config.long.encode())
            .apply()
    }

    fun hotkeys(ctx: Context): HotkeyConfig = prefs(ctx).let { p ->
        ComboButton.values().fold(HotkeyConfig()) { config, b ->
            config.with(b, KeyAction.parse(p.getString(hotkeyKey(b), null), config.action(b)))
        }
    }

    fun setHotkeys(ctx: Context, config: HotkeyConfig) {
        prefs(ctx).edit().apply {
            for (b in ComboButton.values()) putString(hotkeyKey(b), config.action(b).encode())
        }.apply()
    }

    private fun hotkeyKey(button: ComboButton) = KEY_HOTKEY_PREFIX + button.name.lowercase()

    fun shoulderButtons(ctx: Context): ShoulderConfig = prefs(ctx).let { p ->
        val defaults = ShoulderConfig(enabled = p.getBoolean(KEY_SHOULDER_ENABLED, false))
        ShoulderButton.values().fold(defaults) { config, b ->
            config.with(b, KeyAction.parse(p.getString(shoulderKey(b), null), config.action(b)))
        }
    }

    fun setShoulderButtons(ctx: Context, config: ShoulderConfig) {
        prefs(ctx).edit().apply {
            putBoolean(KEY_SHOULDER_ENABLED, config.enabled)
            for (b in ShoulderButton.values()) putString(shoulderKey(b), config.action(b).encode())
        }.apply()
    }

    private fun shoulderKey(button: ShoulderButton) = KEY_SHOULDER_PREFIX + button.name.lowercase()

    fun screenTimeouts(ctx: Context): ScreenTimeouts = prefs(ctx).let { p ->
        ScreenTimeouts(
            enabled = p.getBoolean(KEY_TIMEOUT_ENABLED, false),
            openMs = p.getInt(KEY_TIMEOUT_OPEN, 0),
            closedMs = p.getInt(KEY_TIMEOUT_CLOSED, 0),
            originalMs = p.getInt(KEY_TIMEOUT_ORIGINAL, 0),
        )
    }

    fun setScreenTimeouts(ctx: Context, timeouts: ScreenTimeouts) {
        prefs(ctx).edit()
            .putBoolean(KEY_TIMEOUT_ENABLED, timeouts.enabled)
            .putInt(KEY_TIMEOUT_OPEN, timeouts.openMs)
            .putInt(KEY_TIMEOUT_CLOSED, timeouts.closedMs)
            .putInt(KEY_TIMEOUT_ORIGINAL, timeouts.originalMs)
            .apply()
    }

    fun rememberBrightness(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_BRIGHTNESS_ENABLED, false)

    /** Forgets the levels, so that both positions start at the current one. */
    fun setRememberBrightness(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_BRIGHTNESS_ENABLED, enabled).remove(KEY_BRIGHTNESS_MEMORY).apply()
    }

    fun brightnessMemory(ctx: Context): BrightnessMemory =
        BrightnessMemory.parse(prefs(ctx).getString(KEY_BRIGHTNESS_MEMORY, null))

    fun setBrightnessMemory(ctx: Context, memory: BrightnessMemory) {
        prefs(ctx).edit().putString(KEY_BRIGHTNESS_MEMORY, memory.encode()).apply()
    }

    /** On unless the user turned it off. */
    fun sleepFixes(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SLEEP_FIXES, true)

    fun setSleepFixes(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SLEEP_FIXES, enabled).apply()
    }

    /** Whether the user started setting up Shizuku and hasn't got it working with flipx yet. */
    fun shizukuSetupActive(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SHIZUKU_SETUP, false)

    fun setShizukuSetupActive(ctx: Context, active: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SHIZUKU_SETUP, active).apply()
    }

    /** True unless the user is going through flipx's Shizuku setup and hasn't skipped its settings
     *  file, so existing installs are never asked to replace their settings. */
    fun shizukuSettingsSkipped(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SHIZUKU_SETTINGS, true)

    fun setShizukuSettingsSkipped(ctx: Context, skipped: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_SHIZUKU_SETTINGS, skipped).apply()
    }

    fun setSwitchRules(ctx: Context, rules: SwitchRules) {
        prefs(ctx).edit()
            .putBoolean(KEY_SWITCH_FROM_APPS, rules.switchFromApps)
            .putStringSet(KEY_STAY_PKGS, rules.stay)
            .putStringSet(KEY_LEAVE_PKGS, rules.leave)
            .apply()
    }
}
