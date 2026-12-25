package com.flipx.hinge

enum class ShoulderButton {
    L1, L2, R1, R2;

    companion object {
        /** Packs [buttons] into an int, to send between the daemon and the app. */
        fun mask(buttons: Set<ShoulderButton>): Int = buttons.fold(0) { m, b -> m or (1 shl b.ordinal) }

        fun fromMask(mask: Int): Set<ShoulderButton> =
            values().filter { mask and (1 shl it.ordinal) != 0 }.toSet()
    }
}

/** What the shoulder buttons do while the hinge is closed. NONE leaves a button as it is. */
data class ShoulderConfig(
    val enabled: Boolean = false,
    val l1: KeyAction = KeyAction(KeyAction.Type.PREVIOUS),
    val l2: KeyAction = KeyAction.NONE,
    val r1: KeyAction = KeyAction(KeyAction.Type.NEXT),
    val r2: KeyAction = KeyAction.NONE,
) {
    fun action(button: ShoulderButton): KeyAction = when (button) {
        ShoulderButton.L1 -> l1
        ShoulderButton.L2 -> l2
        ShoulderButton.R1 -> r1
        ShoulderButton.R2 -> r2
    }

    fun with(button: ShoulderButton, action: KeyAction): ShoulderConfig = when (button) {
        ShoulderButton.L1 -> copy(l1 = action)
        ShoulderButton.L2 -> copy(l2 = action)
        ShoulderButton.R1 -> copy(r1 = action)
        ShoulderButton.R2 -> copy(r2 = action)
    }

    val remapped: Set<ShoulderButton>
        get() = if (!enabled) emptySet()
        else ShoulderButton.values().filter { action(it).type != KeyAction.Type.NONE }.toSet()

    /** The buttons that run their action right now, with [app] in front (null if unknown). */
    fun active(hingeOpen: Boolean, app: String?, rules: SwitchRules): Set<ShoulderButton> =
        if (hingeOpen || app == null || rules.staysIn(app)) emptySet() else remapped
}

/** Decides which key events to hide. A release always follows its press, even if [blocked]
 *  changed in between, so no app sees half of one. */
class BlockedPresses {
    var blocked: Set<ShoulderButton> = emptySet()
    private val held = mutableSetOf<ShoulderButton>()

    fun onKey(button: ShoulderButton, down: Boolean): Boolean = when {
        !down -> held.remove(button)
        button in blocked -> { held.add(button); true }
        else -> { held.remove(button); false }
    }
}

/** Edits Android's list of enabled accessibility services, keeping other apps' entries. */
object AccessibilityList {
    const val KEY = "enabled_accessibility_services"
    const val BLOCKER = "com.flipx.hinge/com.flipx.hinge.ButtonBlocker"
    private const val BLOCKER_SHORT = "com.flipx.hinge/.ButtonBlocker"

    /** The new list with the button blocker added or removed, or null if it's already right.
     *  [current] is what "settings get" printed, which is "null" for an unset value. */
    fun change(current: String, enable: Boolean): String? {
        val entries = current.trim().split(':').filter { it.isNotEmpty() && it != "null" }
        val others = entries.filter { it != BLOCKER && it != BLOCKER_SHORT }
        if ((others.size < entries.size) == enable) return null
        return (if (enable) others + BLOCKER else others).joinToString(":")
    }
}

/**
 * Finds shoulder button presses in "getevent" lines from the gamepad.
 *
 * The gamepad declares L2 and R2 both as keys and as analog axes, and which one it sends
 * depends on an OEM setting. Either counts, and both together are still one press.
 */
class ShoulderPresses {
    private val keyDown = BooleanArray(ShoulderButton.values().size)
    private val axisDown = BooleanArray(ShoulderButton.values().size)

    /** The button this line newly presses, or null. */
    fun onLine(line: String): ShoulderButton? {
        // The sticks share this device and send a lot, so drop their lines cheaply.
        if (line.length < 11 || line[4] != ' ' || line[9] != ' ') return null
        val isKey = line.startsWith("0001")
        if (!isKey && !line.startsWith("0003")) return null
        val button = (if (isKey) KEYS else AXES)[line.substring(5, 9)] ?: return null
        val value = line.substring(10).trim().toLongOrNull(16)?.toInt() ?: return null

        val i = button.ordinal
        val wasDown = keyDown[i] || axisDown[i]
        if (isKey) keyDown[i] = value != 0
        else axisDown[i] = value >= if (axisDown[i]) AXIS_RELEASE else AXIS_PRESS
        return button.takeIf { !wasDown && (keyDown[i] || axisDown[i]) }
    }

    private companion object {
        val KEYS = mapOf(
            "0136" to ShoulderButton.L1, "0137" to ShoulderButton.R1,
            "0138" to ShoulderButton.L2, "0139" to ShoulderButton.R2,
        )
        val AXES = mapOf("0002" to ShoulderButton.L2, "0005" to ShoulderButton.R2)

        // Of 16384. Apart, so a trigger resting near one value doesn't fire repeatedly.
        const val AXIS_PRESS = 8192
        const val AXIS_RELEASE = 4096
    }
}
