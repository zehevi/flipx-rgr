package com.flipx.hinge

/** The buttons that can be combined with the function key. */
enum class ComboButton(val shoulder: ShoulderButton? = null) {
    L1(ShoulderButton.L1), L2(ShoulderButton.L2), R1(ShoulderButton.R1), R2(ShoulderButton.R2),
    VOLUME_UP, VOLUME_DOWN;

    companion object {
        fun of(button: ShoulderButton): ComboButton = values().first { it.shoulder == button }
    }
}

/** What the other buttons do while the function key is held, if that is what holding it is for
 *  ([FunctionKeyConfig.isHotkey]). NONE leaves a button as it is. */
data class HotkeyConfig(private val actions: Map<ComboButton, KeyAction> = DEFAULTS) {
    fun action(button: ComboButton): KeyAction = actions[button] ?: KeyAction.NONE

    fun with(button: ComboButton, action: KeyAction): HotkeyConfig = copy(actions = actions + (button to action))

    /** The buttons that have an action. */
    val used: Set<ComboButton>
        get() = ComboButton.values().filter { action(it).type != KeyAction.Type.NONE }.toSet()

    /** The actions in the order of [ComboButton], to send to the daemon. */
    fun encode(): List<String> = ComboButton.values().map { action(it).encode() }

    companion object {
        private val DEFAULTS = mapOf(
            ComboButton.VOLUME_UP to KeyAction(KeyAction.Type.BRIGHTER),
            ComboButton.VOLUME_DOWN to KeyAction(KeyAction.Type.DIMMER),
            ComboButton.R1 to KeyAction(KeyAction.Type.BRIGHTER),
            ComboButton.L1 to KeyAction(KeyAction.Type.DIMMER),
        )

        fun parse(actions: List<String>?): HotkeyConfig = HotkeyConfig(
            ComboButton.values().associateWith { KeyAction.parse(actions?.getOrNull(it.ordinal), KeyAction.NONE) }
        )
    }
}
