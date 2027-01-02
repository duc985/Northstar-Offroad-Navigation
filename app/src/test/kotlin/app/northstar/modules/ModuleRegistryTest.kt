package app.northstar.modules

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.northstar.core.gpx.Track
import app.northstar.core.nav.GpsFix
import app.northstar.module.FrameStats
import app.northstar.module.NorthstarModule
import app.northstar.module.ModuleHost
import app.northstar.module.MapNote
import app.northstar.module.RemotePress
import app.northstar.module.ReplayStep
import app.northstar.module.StatusChip
import app.northstar.testing.FakePrefs
import app.northstar.testing.straightTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeModule(override val id: String, val failing: Boolean = false, override val alwaysOn: Boolean = false) : NorthstarModule() {
    override val title = id
    override val description = id
    override val icon: ImageVector get() = error("not drawn in tests")
    val calls = mutableListOf<String>()
    val chip = MutableStateFlow<StatusChip?>(null)
    val gps = MutableStateFlow(false)
    val text = MutableStateFlow<String?>(null)
    override val statusChip: StateFlow<StatusChip?> = chip
    override val keepsGpsRunning: StateFlow<Boolean> = gps
    override val notificationText: StateFlow<String?> = text
    override val wantsFrameStats get() = id == "b"

    val note = MutableStateFlow<MapNote?>(null)
    var uses = false
    override val mapNote: StateFlow<MapNote?> = note
    override fun onRemotePress(press: RemotePress): Boolean { call("$press"); return uses }

    private fun call(what: String) { calls += what; if (failing) error("$id broke in $what") }
    var work: String? = null
    override fun running(): String? { call("running"); return work }
    override fun onEnable(host: ModuleHost) = call("enable")
    override fun onDisable() = call("disable")
    override fun onFix(fix: GpsFix) = call("fix")
    override fun onTrack(track: Track?, reversed: Boolean) = call("track ${track?.name} $reversed")
    override fun onFrames(stats: FrameStats) = call("frames")
    @Composable override fun Page(host: ModuleHost) {}
}

private class FakeHost : ModuleHost {
    var redraws = 0
    override val context: Context get() = error("unused")
    override val debugBuild = false
    override fun startGps() = Unit
    override fun lastFix() = null
    override fun redrawMap() { redraws++ }
    override fun addTrack(file: File) = ""
    override fun replay(steps: List<ReplayStep>, speed: Double) = Unit
    override fun stopReplay() = Unit
    override val replaying: StateFlow<Boolean> = MutableStateFlow(false)
    override fun remote(action: app.northstar.core.remote.RemoteAction) = Unit
}

class ModuleRegistryTest {
    private val a = FakeModule("a"); private val b = FakeModule("b"); private val broken = FakeModule("x", failing = true)
    private val prefs = FakePrefs()
    private val host = FakeHost()
    private val fix = GpsFix(46.0, 14.0, 5.0, 0.0, 3.0, 0L)

    @Test
    fun `only switched-on modules hold back a restart, a broken one doesn't`() {
        val r = ModuleRegistry(listOf(broken, a, b)).apply { start(prefs, host) }
        a.work = "a recording"; b.work = "a download"
        assertEquals(emptyList(), r.running())
        r.setEnabled(broken, true); r.setEnabled(a, true)
        assertEquals(listOf("a recording"), r.running())
        r.setEnabled(b, true)
        assertEquals(listOf("a recording", "a download"), r.running())
        a.work = null
        assertEquals(listOf("a download"), r.running())
    }

    @Test
    fun `all off by default, switching is stored and only switched-on modules are called`() {
        val r = ModuleRegistry(listOf(a, b)).apply { start(prefs, host) }
        assertTrue(r.enabled.value.isEmpty())
        r.onFix(fix)
        assertTrue(a.calls.isEmpty())
        r.setEnabled(b, true)
        r.setEnabled(a, true)
        assertEquals(listOf(a, b), r.enabled.value, "in list order")
        assertEquals(true, prefs.values["a"]); assertEquals(2, host.redraws)
        r.setEnabled(a, true) // no change
        assertEquals(listOf("enable", "track null false"), a.calls)
        r.onFix(fix); r.onFrames(FrameStats(1, 1, 0, 0, 1, 1, 1))
        assertEquals(listOf("enable", "track null false", "fix"), a.calls, "only b wants frame statistics")
        assertEquals("frames", b.calls.last())
        r.setEnabled(a, false)
        assertEquals(false, prefs.values["a"]); assertEquals("disable", a.calls.last())
        r.onFix(fix)
        assertEquals("disable", a.calls.last())
        assertEquals(r.byId("b"), b); assertNull(r.byId("nope")); assertNull(r.byId(null))

        // Next app start: what was on is switched on again
        val again = ModuleRegistry(listOf(a, b)).apply { start(prefs, host) }
        assertEquals(listOf(b), again.enabled.value)
        assertEquals("enable", b.calls.last())
    }

    @Test
    fun `a module that is always on needs no switch and has none`() {
        val fixed = FakeModule("fixed", alwaysOn = true)
        val r = ModuleRegistry(listOf(a, fixed)).apply { start(prefs, host) }
        assertEquals(listOf(fixed), r.enabled.value); assertEquals(listOf("enable"), fixed.calls)
        r.setEnabled(fixed, false)
        assertEquals(listOf(fixed), r.enabled.value); assertNull(prefs.values["fixed"])
    }

    @Test
    fun `a module switched on later gets the followed track`() {
        val r = ModuleRegistry(listOf(a, b)).apply { start(prefs, host) }
        r.setEnabled(a, true)
        r.onTrack(straightTrack(name = "TET"), true)
        assertEquals("track TET true", a.calls.last())
        r.setEnabled(b, true)
        assertEquals(listOf("enable", "track TET true"), b.calls)
    }

    @Test
    fun `a failing module is contained, the others are still called`() {
        prefs.values["x"] = true; prefs.values["a"] = true
        val r = ModuleRegistry(listOf(broken, a)).apply { start(prefs, host) }
        assertEquals(listOf(broken, a), r.enabled.value)
        r.onFix(fix); r.onTrack(null, false)
        assertEquals(listOf("enable", "fix", "track null false"), a.calls)
        r.setEnabled(broken, false)
        assertEquals(listOf(a), r.enabled.value, "switched off even though its onDisable failed")
    }

    @Test
    fun `status markers, notification text and background GPS combine the switched-on modules`() = runBlocking {
        val r = ModuleRegistry(listOf(a, b)).apply { start(prefs, host) }
        assertEquals(emptyList(), r.statusChips.first())
        assertNull(r.notificationText.first())
        assertFalse(r.keepsGpsRunning.first())
        assertFalse(r.wantFrameStats.first())
        a.chip.value = StatusChip("A", Color.Red); b.chip.value = StatusChip("B", Color.Blue)
        b.text.value = "from b"; b.gps.value = true
        r.setEnabled(a, true)
        assertEquals(listOf("A"), r.statusChips.first().map { it.text })
        assertNull(r.notificationText.first()); assertFalse(r.keepsGpsRunning.first())
        r.setEnabled(b, true)
        assertEquals(listOf("A", "B"), r.statusChips.first().map { it.text })
        assertEquals("from b", r.notificationText.first())
        assertTrue(r.keepsGpsRunning.first()); assertTrue(r.wantFrameStats.first())
        a.text.value = "from a"
        assertEquals("from a", r.notificationText.first(), "the first module with a text wins")
    }

    @Test
    fun `a press of the remote goes to the first module that uses it, a broken one is passed over`() = runBlocking {
        val r = ModuleRegistry(listOf(broken, a, b)).apply { start(prefs, host) }
        assertFalse(r.onRemotePress(RemotePress.B_HELD), "all off")
        for (m in listOf(broken, a, b)) r.setEnabled(m, true)
        broken.uses = true
        assertFalse(r.onRemotePress(RemotePress.B_HELD), "nobody uses it: the waypoint stays")
        a.uses = true
        assertTrue(r.onRemotePress(RemotePress.A_TWICE))
        assertEquals("A_TWICE", a.calls.last()); assertEquals("B_HELD", b.calls.last())
        assertTrue(r.mapNotes.first().isEmpty())
        b.note.value = MapNote("2 cameras recording", Color.Red)
        assertEquals("2 cameras recording", r.mapNotes.first().single().text)
        r.setEnabled(b, false)
        assertTrue(r.mapNotes.first().isEmpty())
    }
}
