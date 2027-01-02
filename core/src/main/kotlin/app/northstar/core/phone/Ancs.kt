package app.northstar.core.phone

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Apple Notification Center Service: an iPhone tells a paired Bluetooth LE device about its notifications. The iPhone is the GATT
 * server, whoever connected to whom. Everything that arrives is untrusted: other people write the texts.
 * Source: Apple, "Apple Notification Center Service (ANCS) Specification", see tools/phonetest/README.md.
 */
object Ancs {
    const val SERVICE = "7905f431-b5ce-4e99-a40f-4b1e122d00d0"
    /** Short events: something came, changed or went. */
    const val SOURCE = "9fbf120d-6301-42d9-8c58-25e699a21dbd"
    /** Questions to the iPhone. */
    const val CONTROL = "69d1d8f3-45e1-49a8-9821-9bbdfdaad9d9"
    /** The answers, cut into pieces. */
    const val DATA = "22eac6e9-24d6-4bb5-be44-b36ace7c7bfb"

    /** Longest texts asked for, in bytes: enough for a glance. */
    const val MAX_NAME = 64
    const val MAX_TEXT = 200

    /** null = not a valid event. */
    fun event(b: ByteArray): AncsEvent? {
        if (b.size < 8) return null
        val kind = AncsEvent.Kind.entries.getOrNull(b[0].toInt() and 0xFF) ?: return null
        val flags = b[1].toInt()
        return AncsEvent(
            kind, PhoneCategory.entries.getOrElse(b[2].toInt() and 0xFF) { PhoneCategory.OTHER },
            uid = ByteBuffer.wrap(b, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int,
            silent = flags and 1 != 0, important = flags and 2 != 0, old = flags and 4 != 0,
        )
    }

    /** What an error number of the control point means (Apple's own, 0xA0 and up). */
    fun error(status: Int): String = when (status) {
        0xA0 -> "unknown command"
        0xA1 -> "invalid command"
        0xA2 -> "the notification is gone"
        0xA3 -> "action failed"
        else -> "status $status"
    }
}

/** Apple's categories, in the order of their numbers. */
enum class PhoneCategory { OTHER, INCOMING_CALL, MISSED_CALL, VOICEMAIL, SOCIAL, SCHEDULE, EMAIL, NEWS, HEALTH, FINANCE, LOCATION, ENTERTAINMENT }

class AncsEvent(
    val kind: Kind, val category: PhoneCategory,
    /** Only valid until the connection ends. */
    val uid: Int,
    val silent: Boolean, val important: Boolean,
    /** Was there before this device began to listen. */
    val old: Boolean,
) {
    enum class Kind { ADDED, MODIFIED, REMOVED }
}

/** A question to the iPhone and the answer to it, put together from its pieces. */
sealed class AncsQuestion(private val head: ByteArray, private val ids: List<Int>, tail: ByteArray) {
    val bytes: ByteArray = head + tail
    private var got = ByteArray(0)
    /** Attribute number to text; complete once [add] said DONE. */
    var answer: Map<Int, String> = emptyMap()
        private set

    /** STRAY = belongs to another question, e.g. one that was given up. */
    enum class Answer { MORE, DONE, BROKEN, STRAY }

    fun add(piece: ByteArray): Answer {
        if (got.size + piece.size > MAX_ANSWER) return Answer.BROKEN
        val first = got.isEmpty()
        got += piece
        val n = minOf(got.size, head.size)
        if (!got.copyOf(n).contentEquals(head.copyOf(n))) {
            if (!first) return Answer.BROKEN
            got = ByteArray(0) // the right answer can still come
            return Answer.STRAY
        }
        var at = head.size
        val found = HashMap<Int, String>()
        for (id in ids) {
            if (got.size < at + 3) return Answer.MORE
            if (got[at].toInt() and 0xFF != id) return Answer.BROKEN
            val length = (got[at + 1].toInt() and 0xFF) or ((got[at + 2].toInt() and 0xFF) shl 8)
            if (at + 3 + length > MAX_ANSWER) return Answer.BROKEN
            if (got.size < at + 3 + length) return Answer.MORE
            found[id] = clean(String(got, at + 3, length, Charsets.UTF_8))
            at += 3 + length
        }
        answer = found
        return Answer.DONE
    }

    /** Who sent it and what it says. */
    class About(val uid: Int) : AncsQuestion(byteArrayOf(0) + le(uid), listOf(APP, TITLE, SUBTITLE, MESSAGE), about())

    /** The name of an app, as it stands on the iPhone. */
    class AppName(val app: String) : AncsQuestion(byteArrayOf(1) + app.toByteArray() + 0, listOf(0), byteArrayOf(0))

    companion object {
        const val APP = 0
        const val TITLE = 1
        const val SUBTITLE = 2
        const val MESSAGE = 3
        private const val MAX_ANSWER = 2_048

        private fun le(v: Int) = ByteArray(4) { (v shr (8 * it)).toByte() }
        private fun max(id: Int, n: Int) = byteArrayOf(id.toByte(), n.toByte(), (n shr 8).toByte())
        private fun about() = byteArrayOf(APP.toByte()) + max(TITLE, Ancs.MAX_NAME) + max(SUBTITLE, Ancs.MAX_NAME) + max(MESSAGE, Ancs.MAX_TEXT)

        /** One line without marks that turn or hide text. iOS puts such marks around the names of callers. */
        internal fun clean(s: String): String = buildString {
            for (c in s) when {
                c == '\u200D' -> append(c) // joins emoji
                c.isWhitespace() || Character.getType(c) == Character.CONTROL.toInt() ||
                    Character.getType(c) == Character.LINE_SEPARATOR.toInt() -> if (!endsWith(' ')) append(' ')
                Character.getType(c) == Character.FORMAT.toInt() -> Unit
                else -> append(c)
            }
        }.trim().trimEnd('\uFFFD') // a letter cut in half at the length limit
    }
}
