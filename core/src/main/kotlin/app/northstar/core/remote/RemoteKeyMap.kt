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

    /**
     * What the settings page does: [keyCode] now does [button]. If the key belonged to another function that is left
     * without a taught key, the two swap: the other function gets the key [button] had – so it doesn't go dead
     * while its tile still shows a default key the remote may never send.
     */
    fun teach(keyCode: Int, button: RemoteButton): Taught {
        val other = button(keyCode)?.takeIf { it != button }
        val oldKey = learnedKey(button) ?: defaultKeys(button).firstOrNull()
        val map = learn(keyCode, button)
        if (other == null || map.learnedKey(other) != null) return Taught(map, other, null)
        val give = oldKey?.takeIf { it != keyCode && canLearn(it) } ?: return Taught(map, other, null)
        return Taught(map.learn(give, other), other, give)
    }

    /** Result of [teach]: [takenFrom] had the key before; [given] = the key it got instead (null = none left). */
    class Taught(val map: RemoteKeyMap, val takenFrom: RemoteButton?, val given: Int?)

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
