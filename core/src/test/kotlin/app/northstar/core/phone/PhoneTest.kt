package app.northstar.core.phone

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhoneTest {
    private val whatsapp = "net.whatsapp.WhatsApp"
    private val phone = DemoPhone()
    private val sent = ArrayList<ByteArray>()
    private val shown = ArrayList<PhoneNote>()
    private val gone = ArrayList<Int>()
    private val log = ArrayList<String>()
    private var now = 0L
    private val session = AncsSession({ sent += it }, { shown += it }, { gone += it }, { log += it })

    /** Lets the iPhone answer everything that was asked. */
    private fun answer(mtu: Int = 20, dataFirst: Boolean = false) {
        while (sent.isNotEmpty()) {
            val q = sent.removeFirst()
            val a = phone.answers(q, mtu)
            if (a == null) { session.onWritten(0xA2, now); continue }
            if (!dataFirst) session.onWritten(0, now)
            for (p in a) session.onData(p, now)
            if (dataFirst) session.onWritten(0, now)
        }
    }

    private fun message(uid: Int, title: String = "Anna", text: String = "Where are you?", flags: Int = 0, kind: Int = 0) =
        session.onEvent(phone.added(uid, PhoneCategory.SOCIAL, whatsapp, title, text, flags = flags, kind = kind), now)

    // ---- bytes ----

    @Test fun `event as in Apple's specification`() {
        val e = assertNotNull(Ancs.event(byteArrayOf(0, 0x16, 1, 3, 0x78, 0x56, 0x34, 0x12)))
        assertEquals(AncsEvent.Kind.ADDED, e.kind)
        assertEquals(PhoneCategory.INCOMING_CALL, e.category)
        assertEquals(0x12345678, e.uid)
        assertTrue(e.old && e.important && !e.silent)
    }

    @Test fun `short or unknown events`() {
        assertNull(Ancs.event(ByteArray(7)))
        assertNull(Ancs.event(byteArrayOf(9, 0, 0, 0, 0, 0, 0, 0)))
        assertEquals(PhoneCategory.OTHER, Ancs.event(byteArrayOf(0, 0, 99, 0, 0, 0, 0, 0))?.category)
    }

    @Test fun `questions fit into the smallest packet`() {
        assertContentEquals(
            byteArrayOf(0, 0x78, 0x56, 0x34, 0x12, 0, 1, 64, 0, 2, 64, 0, 3, 200.toByte(), 0), AncsQuestion.About(0x12345678).bytes,
        )
        assertContentEquals(byteArrayOf(1, 'a'.code.toByte(), 'b'.code.toByte(), 0, 0), AncsQuestion.AppName("ab").bytes)
    }

    @Test fun `marks around a caller's name go, emoji stay, a letter cut in half goes`() {
        assertEquals("+49 170 1", AncsQuestion.clean("\u202A+49\u00A0170\n\n1\u202C"))
        assertEquals("👨‍👩‍👧 ok", AncsQuestion.clean("👨‍👩‍👧 ok"))
        val cut = "ä".toByteArray().copyOf(1)
        assertEquals("M", AncsQuestion.clean(String("M".toByteArray() + cut)))
    }

    // ---- session ----

    @Test fun `message with the name of its app, in pieces of any size`() {
        for ((i, mtu) in listOf(1, 20, 500).withIndex()) {
            message(i + 1, title = "Anna $i"); answer(mtu, dataFirst = i == 1)
            assertEquals(PhoneNote(i + 1, PhoneCategory.SOCIAL, whatsapp, "WhatsApp", "Anna $i", "Where are you?"), shown.last())
        }
        assertEquals(3, shown.size)
        assertTrue(session.idle)
    }

    @Test fun `long text is cut, umlauts survive`() {
        message(1, title = "Jürgen", text = "ü".repeat(300)); answer()
        assertEquals("Jürgen", shown.single().title)
        assertEquals("ü".repeat(100), shown.single().text)
    }

    @Test fun `what was there before stays silent, but counts as heard`() {
        assertFalse(session.heard)
        message(1, flags = 4)
        assertTrue(sent.isEmpty() && session.heard)
    }

    @Test fun `a call that already rings is shown`() {
        session.onEvent(phone.added(1, PhoneCategory.INCOMING_CALL, "com.apple.mobilephone", "Mum", "Incoming call", flags = 4), now)
        answer()
        assertTrue(shown.single().call)
    }

    @Test fun `a call comes before waiting messages`() {
        message(1); message(2); message(3)
        session.onEvent(phone.added(9, PhoneCategory.INCOMING_CALL, "com.apple.mobilephone", "Mum", ""), now)
        answer()
        assertEquals(listOf(1, 9, 2, 3).toSet(), shown.map { it.uid }.toSet())
        assertTrue(shown.indexOfFirst { it.uid == 9 } <= 1)
    }

    @Test fun `gone before the answer`() {
        message(1)
        session.onEvent(phone.removed(1, PhoneCategory.SOCIAL), now)
        answer()
        assertTrue(shown.isEmpty())
        assertEquals(listOf(1), gone)
        message(2); answer()
        assertEquals(2, shown.single().uid)
    }

    @Test fun `modified without a visible change is not shown again`() {
        message(1); answer(); message(1, kind = 1); answer()
        assertEquals(1, shown.size)
        message(1, text = "Hello?", kind = 1); answer()
        assertEquals("Hello?", shown.last().text)
    }

    @Test fun `changed while the question is under way`() {
        val call = { name: String, kind: Int -> phone.added(1, PhoneCategory.INCOMING_CALL, "com.apple.mobilephone", name, "", kind = kind) }
        session.onEvent(call("+49 1", 0), now)
        val first = phone.answers(sent.removeFirst())!!
        session.onEvent(call("Mum", 1), now)
        session.onWritten(0, now); first.forEach { session.onData(it, now) }
        answer()
        assertEquals(listOf("+49 1", "Mum"), shown.map { it.title })
    }

    @Test fun `no answer does not block the next message`() {
        message(1); message(2)
        sent.clear()
        now = 4_999; session.tick(now); assertTrue(sent.isEmpty())
        now = 5_000; session.tick(now); answer()
        assertEquals(listOf(2), shown.map { it.uid })
    }

    @Test fun `no name for the app, still shown`() {
        session.onEvent(phone.added(1, PhoneCategory.OTHER, "x.y", "T", "M"), now); answer()
        assertEquals("", shown.single().appName)
    }

    @Test fun `log holds no names and no texts`() {
        message(1, "Secretname", "Secrettext"); answer()
        assertTrue(log.isNotEmpty())
        assertFalse(log.any { "ecret" in it })
    }

    @Test fun `a flood stays small`() {
        for (i in 1..500) message(i)
        answer()
        assertTrue(shown.size <= 21)
        assertEquals(500, shown.last().uid)
    }

    private fun call(uid: Int, name: String = "Mum") =
        session.onEvent(phone.added(uid, PhoneCategory.INCOMING_CALL, "com.apple.mobilephone", name, ""), now)

    @Test fun `a flood of messages never pushes out a call, and it comes next`() {
        for (waiting in listOf(1, 19, 20, 21, 500)) {
            val first = waiting * 1_000
            message(first) // under way
            for (i in 1 until waiting) message(first + i)
            call(-waiting)
            for (i in waiting..waiting + 500) message(first + i)
            shown.clear(); answer()
            assertTrue(shown.indexOfFirst { it.uid == -waiting } in 0..1, "$waiting waiting: ${shown.map { it.uid }}")
            assertEquals(first + waiting + 500, shown.last().uid)
            assertTrue(shown.size <= 21 && session.idle)
        }
    }

    @Test fun `a call does not wait for the name of an app`() {
        message(1); call(9)
        answer()
        assertEquals(listOf(9, 1), shown.map { it.uid })
        assertEquals("WhatsApp", shown.last().appName)
    }

    @Test fun `a flood does not lose the message that waits for the name of its app`() {
        message(1)
        phone.answers(sent.removeFirst())!!.forEach { session.onData(it, now) } // the answer overtakes the confirmation
        for (i in 2..100) message(i)
        session.onWritten(0, now); answer()
        assertEquals(1, shown.first().uid)
    }

    @Test fun `a flood does not lose the message under way that changes again`() {
        message(1); message(1, kind = 1)
        for (i in 2..100) message(i)
        answer()
        assertEquals(1, shown.first().uid)
    }

    @Test fun `many calls stay within the limit, the newest survives`() {
        for (i in 1..500) call(i)
        message(1_000)
        answer()
        assertTrue(shown.size <= 21 && shown.all { it.call })
        assertEquals(500, shown.last().uid)
    }

    @Test fun `a late answer to an older question does not cost the call`() {
        message(1)
        val late = phone.answers(sent.removeFirst())!!
        now = 1_000; call(9)
        now = 5_000; session.tick(now) // given up, now the call is asked for
        late.forEach { session.onData(it, now) }
        answer()
        assertEquals(listOf(9), shown.map { it.uid })
    }

    @Test fun `a call without an answer is asked for once more, not for ever`() {
        call(9); sent.clear()
        now = 5_000; session.tick(now); answer()
        assertEquals(listOf(9), shown.map { it.uid })
        call(10); sent.clear()
        now = 10_000; session.tick(now); assertEquals(1, sent.size); sent.clear()
        now = 15_000; session.tick(now)
        assertTrue(sent.isEmpty() && session.idle)
    }

    @Test fun `a call that stopped ringing is not asked for again`() {
        call(9); sent.clear()
        session.onEvent(phone.removed(9, PhoneCategory.INCOMING_CALL), now)
        now = 5_000; session.tick(now)
        assertTrue(sent.isEmpty() && session.idle)
    }

    @Test fun `random bytes never break it`() {
        val r = Random(1)
        repeat(50_000) {
            val b = r.nextBytes(r.nextInt(0, 40)).also { a -> if (a.isNotEmpty() && r.nextBoolean()) a[0] = r.nextInt(3).toByte() }
            when (r.nextInt(4)) {
                0 -> session.onEvent(b, now)
                1 -> session.onData(b, now)
                2 -> sent.removeLastOrNull()?.let { q ->
                    // Right beginning, random rest
                    session.onData(q.copyOf(minOf(q.size, 5)) + b, now); session.onWritten(0, now)
                }
                else -> { now += r.nextLong(3_000); session.tick(now) }
            }
            sent.clear()
        }
        now += 10_000; session.tick(now); now += 10_000; repeat(30) { session.tick(now); now += 10_000 }
        sent.clear(); shown.clear()
        message(77); answer()
        assertEquals(77, shown.single().uid)
    }

    // ---- banner ----

    private fun note(uid: Int, call: Boolean = false) = PhoneNote(uid, if (call) PhoneCategory.INCOMING_CALL else PhoneCategory.SOCIAL, "a", "A", "T$uid", "")

    @Test fun `message for five seconds`() {
        val b = PhoneBanner()
        b.add(note(1), 0)
        assertEquals(1, b.at(0)?.note?.uid)
        assertNotNull(b.at(4_999))
        assertNull(b.at(5_000))
        assertNull(b.at(6_000))
    }

    @Test fun `the newest message takes over and counts the others`() {
        val b = PhoneBanner()
        b.add(note(1), 0); b.at(0); b.add(note(2), 2_000)
        assertEquals(PhoneBanner.Shown(note(2), 1), b.at(2_000))
        assertNotNull(b.at(6_999))
        assertNull(b.at(7_000))
        b.add(note(3), 8_000)
        assertEquals(0, b.at(8_000)?.more)
    }

    @Test fun `call as long as it rings, then the message`() {
        val b = PhoneBanner()
        b.add(note(1, call = true), 0); b.add(note(2), 1_000)
        assertEquals(1, b.at(30_000)?.note?.uid)
        b.remove(1)
        assertEquals(2, b.at(31_000)?.note?.uid)
        assertNull(b.at(36_000))
    }

    @Test fun `a call never stays for ever, and goes with the connection`() {
        val b = PhoneBanner()
        b.add(note(1, call = true), 0)
        assertNull(b.at(120_000))
        b.add(note(2, call = true), 130_000); b.clear()
        assertNull(b.at(130_001))
    }

    @Test fun `read on the phone goes at once`() {
        val b = PhoneBanner()
        b.add(note(1), 0); b.at(0); b.remove(1)
        assertNull(b.at(1))
    }

    @Test fun `tapped away stays away, also when the caller's name comes later`() {
        val b = PhoneBanner()
        val call = PhoneNote(7, PhoneCategory.INCOMING_CALL, "phone", "", "+49", "")
        b.add(PhoneNote(1, PhoneCategory.SOCIAL, whatsapp, "", "Anna", "Hi"), 0)
        b.add(call, 100)
        b.hide()
        assertEquals(1, b.at(200)?.note?.uid) // the message behind it
        b.add(call.copy(title = "Mum"), 300)
        assertEquals(1, b.at(300)?.note?.uid)
        b.hide()
        assertNull(b.at(400))
        b.remove(7)
        b.add(call, 500) // the same number, a new call
        assertEquals(7, b.at(500)?.note?.uid)
    }

    // ---- which apps ----

    private fun note(app: String, category: PhoneCategory, name: String = "") = PhoneNote(1, category, app, name, "A", "b")

    @Test fun `messengers are on, other apps only when switched on`() {
        val chat = note(whatsapp, PhoneCategory.SOCIAL, "WhatsApp"); val news = note("news", PhoneCategory.NEWS, "News")
        val apps = PhoneApps().seen(chat).seen(news)
        assertTrue(apps.shows(chat)); assertFalse(apps.shows(news))
        assertTrue(PhoneApps().shows(note("com.apple.MobileSMS", PhoneCategory.OTHER))) // whatever iOS calls it
        val changed = apps.set("news", true).set(whatsapp, false)
        assertFalse(changed.shows(chat)); assertTrue(changed.shows(news))
        assertFalse(changed.seen(chat).shows(chat)) // stays off
        assertEquals(changed.all, PhoneApps.read(changed.write()).all)
    }

    @Test fun `known apps and calls change nothing, a name that comes later does`() {
        val apps = PhoneApps().seen(note("a", PhoneCategory.SOCIAL))
        assertTrue(apps === apps.seen(note("a", PhoneCategory.SOCIAL)))
        assertTrue(apps === apps.seen(note("phone", PhoneCategory.INCOMING_CALL)))
        assertEquals("Chat", apps.seen(note("a", PhoneCategory.SOCIAL, "Chat")).all.single().name)
    }

    @Test fun `damaged or hostile list of apps`() {
        assertEquals(emptyList(), PhoneApps.read(null).all)
        assertEquals(listOf("ok"), PhoneApps.read("x\n+\t\tname\n?\ta\tb\n+\tok\tOK\n-\tok\tagain").all.map { it.id })
        val many = PhoneApps.read((1..5_000).joinToString("\n") { "+\tapp$it\t${"n".repeat(500)}" })
        assertEquals(60, many.all.size); assertTrue(many.all.all { it.name.length <= 100 })
        val r = Random(1)
        repeat(2_000) { PhoneApps.read(String(CharArray(r.nextInt(80)) { "+-\t\nab\u202E".random(r) })).let { a -> assertEquals(a.all, PhoneApps.read(a.write()).all) } }
    }
}
