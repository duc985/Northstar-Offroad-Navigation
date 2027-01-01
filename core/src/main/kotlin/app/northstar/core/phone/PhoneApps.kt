package app.northstar.core.phone

/**
 * The apps of the phone that have sent something so far, and which of them the rider wants to see. Messengers are on from the
 * start, everything else (news, mail, games …) only after the rider switched it on. Calls have a switch of their own.
 */
class PhoneApps(val all: List<App> = emptyList()) {
    data class App(val id: String, val name: String, val on: Boolean)

    /** Takes in the app of [n]; the same object if nothing is new. */
    fun seen(n: PhoneNote): PhoneApps {
        // A call comes without the name of its app, and is not what the switches are about
        if (n.call || n.app.isEmpty()) return this
        val known = all.find { it.id == n.app }
        if (known == null) return PhoneApps((all + App(n.app, n.appName, messenger(n))).takeLast(MAX))
        if (n.appName.isEmpty() || n.appName == known.name) return this
        return PhoneApps(all.map { if (it === known) it.copy(name = n.appName) else it })
    }

    fun set(id: String, on: Boolean) = PhoneApps(all.map { if (it.id == id) it.copy(on = on) else it })

    /** An app nobody knows yet (a note without one) is shown like a messenger only if it is one. */
    fun shows(n: PhoneNote): Boolean = all.find { it.id == n.app }?.on ?: messenger(n)

    fun write(): String = all.joinToString("\n") { "${if (it.on) "+" else "-"}\t${it.id}\t${it.name}" }

    companion object {
        private const val MAX = 60

        /** In case iOS puts one of them into another category than "social" (only WhatsApp has been seen so far). */
        private val MESSENGERS = setOf("com.apple.MobileSMS", "net.whatsapp.WhatsApp", "ph.telegra.Telegraph", "org.whispersystems.signal", "ch.threema.iapp")
        private fun messenger(n: PhoneNote) = n.category == PhoneCategory.SOCIAL || n.app in MESSENGERS

        /** From the settings file, which anybody may have written: lines that make no sense are left out. */
        fun read(s: String?): PhoneApps = PhoneApps(
            s.orEmpty().lineSequence().mapNotNull { line ->
                val p = line.split('\t')
                if (p.size != 3 || p[0] !in listOf("+", "-")) return@mapNotNull null
                val id = AncsQuestion.clean(p[1]).take(200)
                if (id.isEmpty()) null else App(id, AncsQuestion.clean(p[2]).take(100), p[0] == "+")
            }.distinctBy { it.id }.take(MAX).toList(),
        )
    }
}
