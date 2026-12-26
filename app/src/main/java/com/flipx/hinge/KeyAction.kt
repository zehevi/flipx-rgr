package com.flipx.hinge

/** What a function key press does. Stored in Prefs and sent to the daemon as [encode]d text. */
data class KeyAction(val type: Type, val pkg: String = "") {

    enum class Type(val id: String) {
        NONE("none"),
        HOME("home"),
        PLAY_PAUSE("play-pause"),
        STOP("stop"),
        NEXT("next"),
        PREVIOUS("previous"),
        FORWARD_10("forward-10"),
        BACK_10("back-10"),
        BRIGHTER("brighter"),
        DIMMER("dimmer"),
        APP("app"),
    }

    fun encode(): String = if (type == Type.APP) "${type.id}:$pkg" else type.id

    companion object {
        val NONE = KeyAction(Type.NONE)
        val HOME = KeyAction(Type.HOME)

        fun parse(text: String?, default: KeyAction): KeyAction {
            val id = text.orEmpty().substringBefore(':')
            val pkg = text.orEmpty().substringAfter(':', "")
            val type = Type.values().find { it.id == id } ?: return default
            if (type == Type.APP) return if (pkg.isEmpty()) default else KeyAction(type, pkg)
            return KeyAction(type)
        }
    }
}

data class FunctionKeyConfig(
    val enabled: Boolean = false,
    val shortOpen: KeyAction = KeyAction.NONE,
    val shortClosed: KeyAction = KeyAction.NONE,
    /** Never NONE or a media action: the OEM opens its own launcher on a long press, so
     *  something has to take its place on screen. */
    val long: KeyAction = KeyAction.HOME,
) {
    fun short(hingeOpen: Boolean): KeyAction = if (hingeOpen) shortOpen else shortClosed
}
