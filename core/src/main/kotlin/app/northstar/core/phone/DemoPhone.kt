package app.northstar.core.phone

/** An iPhone without an iPhone, for tests and the demo button: [answers] is what it sends back to a question, in pieces. */
class DemoPhone(private val names: Map<String, String> = mapOf("net.whatsapp.WhatsApp" to "WhatsApp", "com.apple.mobilephone" to "Phone")) {
    private class Entry(val app: String, val title: String, val subtitle: String, val text: String)
    private val entries = HashMap<Int, Entry>()

    /** The event for a new notification. */
    fun added(uid: Int, category: PhoneCategory, app: String, title: String, text: String, subtitle: String = "", flags: Int = 0, kind: Int = 0): ByteArray {
        entries[uid] = Entry(app, title, subtitle, text)
        return event(kind, flags, category, uid)
    }

    fun removed(uid: Int, category: PhoneCategory): ByteArray { entries.remove(uid); return event(2, 0, category, uid) }

    /** null = refused, as for a notification that is gone. */
    fun answers(question: ByteArray, mtu: Int = 20): List<ByteArray>? {
        val whole = if (question[0].toInt() == 0) {
            val uid = (0..3).fold(0) { v, i -> v or ((question[1 + i].toInt() and 0xFF) shl (8 * i)) }
            val e = entries[uid] ?: return null
            var out = question.copyOf(5) + tuple(0, e.app, Int.MAX_VALUE)
            var at = 6
            for (text in listOf(e.title, e.subtitle, e.text)) {
                out += tuple(question[at].toInt(), text, (question[at + 1].toInt() and 0xFF) or ((question[at + 2].toInt() and 0xFF) shl 8))
                at += 3
            }
            out
        } else {
            val head = question.copyOf(question.size - 1)
            head + tuple(0, names[String(head, 1, head.size - 2)].orEmpty(), Int.MAX_VALUE)
        }
        return whole.toList().chunked(mtu) { it.toByteArray() }
    }

    private fun event(kind: Int, flags: Int, c: PhoneCategory, uid: Int) =
        byteArrayOf(kind.toByte(), flags.toByte(), c.ordinal.toByte(), 1) + ByteArray(4) { (uid shr (8 * it)).toByte() }

    private fun tuple(id: Int, s: String, max: Int): ByteArray {
        val b = s.toByteArray().let { if (it.size > max) it.copyOf(max) else it }
        return byteArrayOf(id.toByte(), b.size.toByte(), (b.size shr 8).toByte()) + b
    }
}
