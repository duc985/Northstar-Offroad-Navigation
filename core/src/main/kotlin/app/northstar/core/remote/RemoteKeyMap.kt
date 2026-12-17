package app.northstar.core.remote

/**
 * Which key does what: the keys of the DMD Remote 2 ([RemoteKeys]) unless the rider taught another one ([learned],
 * key code → function). A learned key loses its default meaning; the other default keys keep working.
 */
class RemoteKeyMap(val learned: Map<Int, RemoteButton> = emptyMap()) {

    fun button(keyCode: Int): RemoteButton? = learned[keyCode] ?: RemoteKeys.button(keyCode)

    /** The key taught for [button], null = its default keys. */
    fun learnedKey(button: RemoteButton): Int? = learned.entries.firstOrNull { it.value == button }?.key

    /** Default keys of [button] that still mean it. */
    fun defaultKeys(button: RemoteButton): List<Int> = RemoteKeys.ALL.filter { it !in learned && RemoteKeys.button(it) == button }

    /** [keyCode] now does [button]; a key taught for it before is forgotten. */
    fun learn(keyCode: Int, button: RemoteButton): RemoteKeyMap =
        RemoteKeyMap(learned.filterValues { it != button } + (keyCode to button))

    /** Back to the default keys of [button]. */
    fun forget(button: RemoteButton): RemoteKeyMap = RemoteKeyMap(learned.filterValues { it != button })

    /** For the settings: "131=ZOOM_IN;132=NEXT". */
    fun store(): String = learned.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value.name}" }

    companion object {
        /** Keys that stay with Android: home, back, power, recent apps. */
        private val SYSTEM_KEYS = setOf(3, 4, 26, 187)

        fun canLearn(keyCode: Int): Boolean = keyCode > 0 && keyCode !in SYSTEM_KEYS

        /** Reads [store]; a settings file can hold anything – what makes no sense is skipped. */
        fun parse(text: String?): RemoteKeyMap {
            var map = RemoteKeyMap()
            for (part in text.orEmpty().split(';').take(100)) {
                val code = part.substringBefore('=').trim().toIntOrNull()?.takeIf(::canLearn) ?: continue
                val button = RemoteButton.entries.firstOrNull { it.name == part.substringAfter('=', "").trim() } ?: continue
                map = map.learn(code, button)
            }
            return map
        }
    }
}
