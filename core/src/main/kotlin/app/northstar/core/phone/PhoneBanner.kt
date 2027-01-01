package app.northstar.core.phone

/**
 * What stands on the screen: a call as long as it rings, else the newest message for a few seconds.
 * A message that comes during a call waits for the end of the ringing.
 */
class PhoneBanner(private val showMs: Long = 5_000) {
    /** [more] = messages this one has pushed away before their time was over. */
    data class Shown(val note: PhoneNote, val more: Int)

    private var call: PhoneNote? = null
    private var callSince = 0L
    private var message: PhoneNote? = null
    private var until: Long? = null
    private var more = 0

    fun add(n: PhoneNote, now: Long) {
        at(now)
        if (n.call) {
            if (call?.uid != n.uid) callSince = now
            call = n
            until = null // a message that was cut off gets its full time afterwards
            return
        }
        if (message != null && message?.uid != n.uid) more++
        message = n
        until = null
    }

    /** Read, answered or deleted on the phone. */
    fun remove(uid: Int) {
        if (call?.uid == uid) call = null
        if (message?.uid == uid) endMessage()
    }

    /** The connection is gone: nobody would report the end of the ringing. */
    fun clear() { call = null; endMessage() }

    fun at(now: Long): Shown? {
        if (call != null && now - callSince >= MAX_RING_MS) call = null
        call?.let { return Shown(it, 0) }
        val m = message ?: return null
        val end = until ?: (now + showMs).also { until = it }
        if (now < end) return Shown(m, more)
        endMessage()
        return null
    }

    private fun endMessage() { message = null; until = null; more = 0 }

    private companion object { const val MAX_RING_MS = 120_000L }
}
