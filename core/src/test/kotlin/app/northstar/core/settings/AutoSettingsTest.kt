package app.northstar.core.settings

import app.northstar.core.settings.AutoSettings.InStep
import app.northstar.core.settings.AutoSettings.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AutoSettingsTest {
    @Test
    fun `only a fresh installation takes over its old settings unasked`() {
        val h = 3_600_000L
        assertEquals(true, AutoSettings.justInstalled(100 * h, 100 * h, 101 * h))
        assertEquals(false, AutoSettings.justInstalled(100 * h, 100 * h, 130 * h), "set up for a month, then the folder")
        assertEquals(false, AutoSettings.justInstalled(100 * h, 101 * h, 102 * h), "updated")
        assertEquals(false, AutoSettings.justInstalled(100 * h, 100 * h, 2 * h), "clock not set yet")
    }

    private val last = InStep("mine", "file", 1_000)

    @Test
    fun `nothing changed, nothing to do`() = assertEquals(Step.NOTHING, AutoSettings.atStart(last, "mine", "file", 1_000))

    @Test
    fun `a newer file is read, an older one or only a new time is not`() {
        assertEquals(Step.LOAD, AutoSettings.atStart(last, "mine", "other", 2_000))
        assertEquals(Step.NOTHING, AutoSettings.atStart(last, "mine", "other", 900))
        assertEquals(Step.NOTHING, AutoSettings.atStart(last, "mine", "file", 2_000))
    }

    @Test
    fun `own changes not saved yet are never lost`() {
        assertEquals(Step.SAVE, AutoSettings.atStart(last, "changed", "file", 1_000))
        assertEquals(Step.SAVE, AutoSettings.atStart(last, "changed", "other", 2_000))
    }

    @Test
    fun `without a file it is written, one from before this installation is never written over unasked`() {
        assertEquals(Step.SAVE, AutoSettings.atStart(last, "mine", null, 0))
        assertEquals(Step.SAVE, AutoSettings.atStart(null, "mine", null, 0))
        assertEquals(Step.SAVE, AutoSettings.atStart(null, "mine", null, 0, damaged = true))
        assertEquals(Step.ASK, AutoSettings.atStart(null, "mine", "file", 1_000))
    }

    @Test
    fun `a damaged file is written anew, but a newer whole one comes first`() {
        assertEquals(Step.SAVE, AutoSettings.atStart(last, "mine", null, 0, damaged = true))
        assertEquals(Step.SAVE, AutoSettings.atStart(last, "mine", "old copy", 900, damaged = true))
        assertEquals(Step.LOAD, AutoSettings.atStart(last, "mine", "newer copy", 2_000, damaged = true))
    }

    @Test
    fun `no part of a settings file counts as a whole one`() {
        val whole = "{\n  \"format\": \"northstar-settings\",\n  \"ui\": {\n    \"name\": {\n      \"t\": \"s\",\n      \"v\": \"H\u00fctte \\/ \\\"}\\\"\"\n    }\n  }\n}".toByteArray()
        assertTrue(AutoSettings.isWhole(whole)); assertTrue(AutoSettings.isWhole(whole + "\n".toByteArray()))
        for (n in whole.indices) {
            assertFalse(AutoSettings.isWhole(whole.copyOf(n)), "cut off after $n")
            assertFalse(AutoSettings.isWhole(whole.copyOf().also { it.fill(0, n, minOf(n + 4, it.size)) }), "a hole at $n")
            if (n > 0) assertFalse(AutoSettings.isWhole(whole + whole.copyOfRange(n, whole.size)), "the rest of an older file from $n")
        }
        assertFalse(AutoSettings.isWhole("{\"format\": \"other\"}".toByteArray())); assertFalse(AutoSettings.isWhole("[".repeat(100_000).toByteArray()))
    }

    @Test
    fun `the fingerprint knows values and kinds, not their order`() {
        val a = mapOf("ui" to mapOf("x" to 1, "s" to linkedSetOf("a", "b")), "fuel" to mapOf("t" to 1f), "empty" to emptyMap())
        val b = mapOf("fuel" to mapOf("t" to 1f), "ui" to mapOf("s" to linkedSetOf("b", "a"), "x" to 1))
        assertEquals(AutoSettings.fingerprint(a), AutoSettings.fingerprint(b))
        assertNotEquals(AutoSettings.fingerprint(a), AutoSettings.fingerprint(a + ("fuel" to mapOf("t" to 2f))))
        assertNotEquals(AutoSettings.fingerprint(mapOf("u" to mapOf("x" to 1))), AutoSettings.fingerprint(mapOf("u" to mapOf("x" to 1L))))
    }
}
