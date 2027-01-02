package app.northstar.settings

import app.northstar.core.settings.AutoSettings.Step
import app.northstar.gpx.GpxRepository
import app.northstar.gpx.MemoryTree
import app.northstar.gpx.SyncFolder
import app.northstar.testing.FakeContext
import app.northstar.testing.FakePrefs
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The settings file in the sync folder after the app was ended while writing it, or the tablet lost its power: whole again with the next start. */
class SettingsFileBreakOffTest {
    @TempDir lateinit var tmp: File
    private val me = "aaaaaaaaaaaaaaaa"

    /** The app on a device with the sync folder chosen. */
    private inner class Device(root: File, val cloud: MemoryTree = MemoryTree(), prefs: Map<String, FakePrefs> = emptyMap()) {
        private val context = FakeContext(root).also { c ->
            c.prefs.putAll(prefs)
            c.getSharedPreferences("sync_folder", 0).edit().putString("tree", "test").putString("base", "root").apply()
        }
        val file = SettingsFile(context, SyncFolder(context, GpxRepository(context)) { cloud }, me)
        val whole get() = cloud.text(file.name)

        /** What [SettingsSync.atStart] does with the settings [n]. */
        fun start(n: Int): Step {
            val (step, own) = file.atStart("$n")
            if (step == Step.SAVE) file.save(text(n), "$n")
            if (step == Step.LOAD) file.inStep("$n", own!!.bytes, own.modifiedMs)
            return step
        }

        /** As if the app were ended now and started again. */
        fun restarted(to: File) = Device(to, cloud.copy(), context.prefs.mapValues { (_, p) -> FakePrefs().also { it.values.putAll(p.values) } })
    }

    private fun text(n: Int, by: String = me) = "{\n  \"format\": \"northstar-settings\",\n  \"installation\": \"$by\",\n  \"ui\": {\n    \"poiSize\": {\n      \"t\": \"i\",\n      \"v\": $n\n    }\n  }\n}"

    /** The app is ended at every step of saving the settings [n]; then it starts again with them. */
    private fun wholeAgain(n: Int, prepare: Device.() -> Unit) {
        val device = Device(File(tmp, "device")).apply(prepare)
        val ended = mutableListOf<Device>()
        device.cloud.onStep = { ended += device.restarted(File(tmp, "ended${ended.size}")) }
        device.file.save(text(n), "$n")
        assertTrue(ended.size >= 4, "${ended.size} steps")
        ended.forEachIndexed { step, d ->
            d.start(n)
            assertEquals(text(n), d.whole, "step $step")
            assertEquals(Step.NOTHING, d.start(n), "step $step: done with one start")
        }
    }

    @Test
    fun `ended while a change is saved`() = wholeAgain(2) { file.save(text(1), "1") }

    @Test
    fun `ended while the file is written for the first time`() = wholeAgain(1) {}

    /** Installed anew, with this device's file [n] from before in the folder. */
    private fun reinstalled(n: Int) = Device(File(tmp, "again")).apply { cloud.put(file.name, text(n)) }

    @Test
    fun `settings from before this installation are not written over until the rider has answered`() {
        val d = reinstalled(1)
        // Ended before or while the question is there: it comes again, however often
        for (again in 1..3) { assertEquals(Step.ASK, d.start(2)); assertEquals(text(1), d.whole); assertEquals(text(1), String(d.file.fromBefore()!!.bytes)) }
        d.file.save(text(2), "2") // "Keep mine"
        assertEquals(Step.NOTHING, d.start(2))
        assertEquals(text(2), d.whole)
    }

    @Test
    fun `the settings from before, once taken, are not asked about again`() {
        val d = reinstalled(1)
        d.file.fromBefore()!!.let { d.file.inStep("1", it.bytes, it.modifiedMs) }
        assertEquals(Step.NOTHING, d.start(1))
    }

    @Test
    fun `ended while the answer to keep mine is carried out`() {
        val device = reinstalled(1)
        val ended = mutableListOf<Device>()
        device.cloud.onStep = { ended += device.restarted(File(tmp, "answer${ended.size}")) }
        device.file.save(text(2), "2")
        val steps = ended.map { d -> d.start(2).also { if (it == Step.ASK) assertEquals(text(1), d.whole) else assertEquals(text(2), d.whole) } }
        assertEquals(listOf(Step.ASK) + List(ended.size - 1) { Step.SAVE }, steps, "asked again only as long as the old file is whole")
    }

    @Test
    fun `a folder out of reach is no folder without settings from before`() {
        val d = reinstalled(1)
        d.cloud.broken = true
        assertTrue(runCatching { d.start(2) }.isFailure)
        d.cloud.broken = false
        assertEquals(Step.ASK, d.start(2))
    }

    @Test
    fun `ended while the same settings are saved once more`() = wholeAgain(1) { file.save(text(1), "1") }

    @Test
    fun `ended while the same settings are saved, with an old copy of the file beside it`() = wholeAgain(1) {
        cloud.put("northstar-settings old.json", text(0)); file.save(text(1), "1")
    }

    @Test
    fun `the damaged file of another device is left to that device`() {
        val twin = "aaaabbbbbbbbbbbb"
        val d = Device(File(tmp, "device")); d.cloud.put(d.file.name, text(5, twin)); d.file.save(text(1), "1")
        val damaged = text(5, twin).dropLast(9)
        d.cloud.put(d.file.name, damaged)
        assertEquals(Step.NOTHING, d.start(1))
        assertEquals(damaged, d.whole)
    }

    @Test
    fun `without power the file can have holes, and still a beginning and an end`() {
        val good = text(1)
        fun hole(from: String, n: Int) = good.toByteArray().also { b -> good.indexOf(from).let { b.fill(0, it, it + n) } }
        val damaged = mapOf(
            "empty" to ByteArray(0), "only zeros" to ByteArray(good.length), "cut off" to good.dropLast(9).toByteArray(),
            "a hole" to hole("\"ui\"", 20), "a hole in a name" to hole("poiSize", 4),
            "the rest of a longer file" to (good + "\n    }\n  }\n}").toByteArray(), "a piece missing" to good.replace("\"t\": \"i\",\n", "\"t").toByteArray(),
        )
        for ((what, bytes) in damaged) {
            val d = Device(File(tmp, what)); d.file.save(good, "1")
            d.cloud.put(d.file.name, bytes)
            assertEquals(Step.SAVE, d.start(1), what)
            assertEquals(good, d.whole, what)
        }
    }
}
