package com.flipx.hinge

/**
 * Decides whether a hinge flip should leave the app in front and go to the launcher.
 *
 * Plain Kotlin on purpose: the daemon evaluates it, the settings UI reads it, and unit
 * tests cover it without a device.
 *
 * Only the user's changes are stored ([stay], [leave]). Everything else falls back to
 * [KnownEmulators], so a newly installed emulator is protected without opening flipx.
 */
data class SwitchRules(
    /** False: only switch when a launcher (or flipx) is in front. */
    val switchFromApps: Boolean = false,
    /** Apps the user marked "stay here". */
    val stay: Set<String> = emptySet(),
    /** Known emulators the user unmarked. */
    val leave: Set<String> = emptySet(),
) {
    fun staysIn(pkg: String): Boolean =
        pkg in stay || (pkg !in leave && KnownEmulators.matches(pkg))

    fun shouldSwitch(foreground: String, launchers: Set<String>): Boolean = when {
        foreground in launchers -> true
        !switchFromApps -> false
        foreground in SYSTEM_DIALOGS -> false
        else -> !staysIn(foreground)
    }

    /** Returns rules matching the ticks in the picker, storing only non-default choices.
     *  Choices for apps that weren't [shown] (e.g. uninstalled) are kept. */
    fun withMarks(shown: Set<String>, marked: Set<String>): SwitchRules = copy(
        stay = (stay - shown) + shown.filter { it in marked && !KnownEmulators.matches(it) },
        leave = (leave - shown) + shown.filter { it !in marked && KnownEmulators.matches(it) },
    )

    private companion object {
        // Prompts that sit on top of an app and never appear in the picker, so the user
        // couldn't opt out of being pulled away from them.
        val SYSTEM_DIALOGS = setOf(
            "com.android.systemui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
        )
    }
}

/** Emulators rarely declare themselves as games, so they're recognised by package name. */
object KnownEmulators {
    private val PREFIXES = listOf(
        "com.retroarch",
        "com.swordfish.lemuroid",
        "com.explusalpha.",                 // the *.emu family
        "it.dbtecno.pizzaboy",
        "com.PceEmu",
        "com.dsemu.drastic",
        "me.magnum.melonds",
        "org.citra",
        "io.github.lime3ds",
        "org.azahar_emu",
        "org.mupen64plusae",
        "org.dolphinemu",
        "info.cemu",
        "org.yuzu",
        "org.sudachi",
        "dev.eden",
        "com.github.stenzek.duckstation",
        "com.epsxe",
        "xyz.aethersx2",
        "org.ppsspp",
        "org.vita3k",
        "com.flycast",
        "io.recompiled.redream",
        "org.devmiyax.yabasanshiro",
        "org.devmiyax.yabasanshioro2",
        "com.fishstix.dosbox",
        "org.scummvm",
        "org.openbor",
        "org.easyrpg",
        "com.limelight",                    // Moonlight game streaming
    )

    fun matches(pkg: String): Boolean = PREFIXES.any { pkg.startsWith(it) }
}
