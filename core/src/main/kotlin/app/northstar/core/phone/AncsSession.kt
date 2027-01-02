package app.northstar.core.phone

/** A notification of the phone, ready to show. */
data class PhoneNote(val uid: Int, val category: PhoneCategory, val app: String, val appName: String, val title: String, val text: String) {
    val call get() = category == PhoneCategory.INCOMING_CALL
}

/**
 * One connection to an iPhone, from subscribing until it ends: turns its events into notes, asking one question at a time.
 * Not thread-safe: everything on the thread of the connection. Logs never contain names or texts.
 */
class AncsSession(
    private val send: (ByteArray) -> Unit,
    private val show: (PhoneNote) -> Unit,
    private val gone: (Int) -> Unit,
    private val log: (String) -> Unit,
) {
    /** Calls first, then the name of an app ([unnamed]), then messages, the oldest first. */
    private val waiting = ArrayDeque<AncsQuestion>()
    private var asked: AncsQuestion? = null
    private var askedAt = 0L
    private var written = false
    private var answered = false
    /** The call whose question got no answer once. */
    private var askedAgain: Int? = null
    private val events = HashMap<Int, AncsEvent>()
    private val names = HashMap<String, String>()
    /** Waits for the name of its app. */
    private var unnamed: PhoneNote? = null
    private val shown = object : LinkedHashMap<Int, PhoneNote>() {
        override fun removeEldestEntry(eldest: Map.Entry<Int, PhoneNote>) = size > 100
    }

    /** Any event at all, old ones too: proves that the iPhone lets this device listen. */
    var heard = false
        private set
    val idle get() = asked == null && waiting.isEmpty()

    fun onEvent(bytes: ByteArray, now: Long) {
        val e = Ancs.event(bytes) ?: return log("event not understood, ${bytes.size} bytes")
        heard = true
        log("event ${e.kind} ${e.category}${if (e.old) ", was there before" else ""}${if (e.silent) ", silent" else ""}${if (e.important) ", important" else ""}")
        if (e.kind == AncsEvent.Kind.REMOVED) {
            waiting.removeAll { it is AncsQuestion.About && it.uid == e.uid }
            events.remove(e.uid)
            shown.remove(e.uid)
            if (unnamed?.uid == e.uid) unnamed = null
            gone(e.uid)
            return
        }
        // A call that rings while the connection comes back is not old news
        if (e.old && e.category != PhoneCategory.INCOMING_CALL) return
        if (waiting.any { it is AncsQuestion.About && it.uid == e.uid }) return
        val call = e.category == PhoneCategory.INCOMING_CALL
        if (waiting.size >= MAX_WAITING && !makeRoom(call)) return
        events[e.uid] = e
        val q = AncsQuestion.About(e.uid)
        if (call) addAfterCalls(q) else waiting.addLast(q)
        next(now)
    }

    fun onData(piece: ByteArray, now: Long) {
        val q = asked ?: return log("answer nobody asked for, ${piece.size} bytes")
        if (answered) return
        when (q.add(piece)) {
            AncsQuestion.Answer.MORE -> return
            AncsQuestion.Answer.STRAY -> return log("answer to another question, ${piece.size} bytes")
            AncsQuestion.Answer.BROKEN -> { log("answer not understood"); drop(q) }
            AncsQuestion.Answer.DONE -> { log("answer after ${now - askedAt} ms"); take(q) }
        }
        answered = true
        next(now)
    }

    /** The iPhone took the question ([status] 0) or refused it. */
    fun onWritten(status: Int, now: Long) {
        val q = asked ?: return
        written = true
        if (status != 0 && !answered) { log("question refused: ${Ancs.error(status)}"); drop(q); answered = true }
        next(now)
    }

    /** About once a second: gives up on questions that stay without an answer. */
    fun tick(now: Long) {
        val q = asked ?: return
        if (now - askedAt < TIMEOUT_MS) return
        log("no answer within ${TIMEOUT_MS / 1000} s")
        if (!answered && !askAgain(q)) drop(q)
        answered = true
        written = true
        next(now)
    }

    /** A call goes on ringing: one more try. */
    private fun askAgain(q: AncsQuestion): Boolean {
        if (q !is AncsQuestion.About || !isCall(q) || q.uid == askedAgain) return false
        askedAgain = q.uid
        // Changed in the meantime: waits already
        if (waiting.none { it is AncsQuestion.About && it.uid == q.uid }) addAfterCalls(AncsQuestion.About(q.uid))
        return true
    }

    private fun isCall(q: AncsQuestion) = q is AncsQuestion.About && events[q.uid]?.category == PhoneCategory.INCOMING_CALL

    private fun addAfterCalls(q: AncsQuestion) {
        val i = waiting.indexOfFirst { !isCall(it) }
        if (i < 0) waiting.addLast(q) else waiting.add(i, q)
    }

    /** The oldest message goes, never a call for a message and never the name [unnamed] waits for. false = no room. */
    private fun makeRoom(forCall: Boolean): Boolean {
        var i = waiting.indexOfFirst { it is AncsQuestion.About && !isCall(it) }
        if (i < 0 && forCall) i = waiting.indexOfFirst { isCall(it) }
        if (i < 0) return false
        val old = waiting.removeAt(i) as AncsQuestion.About
        log("too many waiting, one left out")
        // The same one may be under way, its answer still needs the event
        if (answered || (asked as? AncsQuestion.About)?.uid != old.uid) events.remove(old.uid)
        return true
    }

    private fun next(now: Long) {
        if (asked != null && !(written && answered)) return
        asked = null
        val q = waiting.removeFirstOrNull() ?: return
        asked = q
        askedAt = now
        written = false
        answered = false
        send(q.bytes)
    }

    private fun take(q: AncsQuestion) {
        when (q) {
            is AncsQuestion.About -> {
                val e = events[q.uid] ?: return // went while the answer was on its way
                done(q.uid)
                val a = q.answer
                val app = a[AncsQuestion.APP].orEmpty()
                val text = listOf(a[AncsQuestion.SUBTITLE], a[AncsQuestion.MESSAGE]).filter { !it.isNullOrEmpty() }.joinToString(" · ")
                val note = PhoneNote(q.uid, e.category, app, names[app].orEmpty(), a[AncsQuestion.TITLE].orEmpty(), text)
                log("note from $app, title ${note.title.length} and text ${note.text.length} characters")
                if (app.isEmpty() || app in names) give(note)
                // A call must not wait for a name
                else if (note.call) { give(note) }
                else { unnamed = note; addAfterCalls(AncsQuestion.AppName(app)) }
            }
            is AncsQuestion.AppName -> name(q.app, q.answer[0].orEmpty())
        }
    }

    private fun drop(q: AncsQuestion) {
        when (q) {
            is AncsQuestion.About -> done(q.uid)
            is AncsQuestion.AppName -> name(q.app, "")
        }
    }

    /** Changed while the answer was on its way (the caller's name has come): the event is still needed for the second question. */
    private fun done(uid: Int) { if (waiting.none { it is AncsQuestion.About && it.uid == uid }) events.remove(uid) }

    private fun name(app: String, name: String) {
        if (names.size < 200) names[app] = name
        unnamed?.let { unnamed = null; give(it.copy(appName = name)) }
    }

    private fun give(n: PhoneNote) {
        // iOS reports "modified" also when nothing that is shown has changed
        if (shown.put(n.uid, n) != n) show(n)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val MAX_WAITING = 20
    }
}
