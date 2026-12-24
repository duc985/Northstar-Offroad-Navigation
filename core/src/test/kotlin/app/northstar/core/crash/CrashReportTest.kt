package app.northstar.core.crash

import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.time.ZoneOffset
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashReportTest {
    private val info = CrashInfo("0.7.4 (39, release)", "Samsung SM-X306B", "Android 15 (API 35)", 1_798_120_800_000, 65 * 60_000L, 120, 512, "main", listOf("recording", "remote"))
    private fun text(t: Throwable) = CrashReport.text(info, t, ZoneOffset.UTC)

    private val dir: File = Files.createTempDirectory("crash").toFile()
    @AfterTest fun cleanUp() { dir.deleteRecursively() }

    @Test
    fun `the head tells version, device, time and functions`() {
        val s = text(NullPointerException())
        assertEquals(
            """
            Northstar crash report
            Version: 0.7.4 (39, release)
            Device: Samsung SM-X306B, Android 15 (API 35)
            Time: 2026-12-24 14:00, running for 65 min
            Memory: 120 of 512 MB
            Functions on: recording, remote
            Thread: main

            java.lang.NullPointerException
            """.trimIndent(), s.lines().take(9).joinToString("\n"),
        )
        assertContains(s, "    at app.northstar.core.crash.CrashReportTest.")
    }

    @Test
    fun `positions, names and paths in messages stay out, also in causes and suppressed errors`() {
        val root = IllegalArgumentException("lat out of range: 48.13743")
        val cause = FileNotFoundException("/data/user/0/app/files/Home to Anna.gpx: open failed")
        cause.initCause(root)
        // Android and Java wrap errors this way: the outer message repeats the inner one
        val outer = RuntimeException("Unable to start activity: $cause", cause)
        outer.addSuppressed(NoSuchElementException("Key Home to Anna.gpx is missing in the map."))
        val s = text(outer)
        for (secret in listOf("48.13", "Anna", "/data")) assertFalse(secret in s, secret)
        assertContains(s, "java.lang.RuntimeException (message left out)")
        assertContains(s, "Caused by: java.io.FileNotFoundException (message left out)")
        assertContains(s, "Caused by: java.lang.IllegalArgumentException (message left out)")
        assertContains(s, "Suppressed: java.util.NoSuchElementException (message left out)")
    }

    @Test
    fun `an own subclass of a runtime error is not trusted`() {
        class Own : IndexOutOfBoundsException("Home to Anna")
        assertFalse("Anna" in text(Own()))
    }

    @Test
    fun `messages of the runtime are kept`() {
        val e = runCatching { listOf(1, 2).toIntArray()[5] }.exceptionOrNull()!!
        assertContains(text(e), "ArrayIndexOutOfBoundsException: Index 5 out of bounds for length 2")
    }

    @Test
    fun `the long mapping id of release builds is left out`() {
        val e = NullPointerException()
        e.stackTrace = arrayOf(StackTraceElement("app.northstar.map.MapStorage", "entries", "r8-map-id-7589171e2cf7bc0d", 50))
        assertContains(text(e), "    at app.northstar.map.MapStorage.entries(SourceFile:50)")
    }

    @Test
    fun `endless recursion and circular causes give a short report`() {
        fun deep(n: Int): Int = deep(n + 1) + 1
        val overflow = runCatching { deep(0) }.exceptionOrNull()!!
        val s = text(overflow)
        assertTrue(s.lines().size < 80, "${s.lines().size} lines")
        assertContains(s, " more …")

        val a = RuntimeException(); val b = RuntimeException(a); a.initCause(b)
        assertEquals(1, text(a).lines().count { it.startsWith("Caused by") })
    }

    @Test
    fun `reports are kept until deleted, newest first, at most three`() {
        val store = CrashStore(File(dir, "crash"))
        assertNull(store.text()); assertFalse(store.unseen())
        for (i in 1..4) store.save("report $i", 1_000L + i)
        val all = assertNotNull(store.text())
        assertEquals(listOf("report 4", "report 3", "report 2"), all.lines().filter { it.startsWith("report") })
        store.clear()
        assertNull(store.text()); assertFalse(store.unseen())
    }

    @Test
    fun `a report is announced once, the next one again`() {
        val store = CrashStore(dir)
        store.save("a", 1_000)
        assertTrue(store.unseen()); store.markSeen(); assertFalse(store.unseen())
        store.save("b", 2_000)
        assertTrue(store.unseen())
    }

    @Test
    fun `a clock set back does not lose the new report`() {
        val store = CrashStore(dir)
        for (i in 1..3) store.save("old $i", 9_000L + i)
        store.save("new", 5)
        assertTrue(store.text()!!.startsWith("new"))
    }
}
