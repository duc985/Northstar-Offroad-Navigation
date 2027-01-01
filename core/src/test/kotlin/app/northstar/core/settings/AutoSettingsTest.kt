package app.northstar.core.settings

import app.northstar.core.settings.AutoSettings.InStep
import app.northstar.core.settings.AutoSettings.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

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
    fun `without a file, and the first time, it is written`() {
        assertEquals(Step.SAVE, AutoSettings.atStart(last, "mine", null, 0))
        assertEquals(Step.SAVE, AutoSettings.atStart(null, "mine", "file", 1_000))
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
