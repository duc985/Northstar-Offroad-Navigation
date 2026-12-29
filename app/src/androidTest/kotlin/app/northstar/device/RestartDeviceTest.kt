package app.northstar.device

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.northstar.MainActivity
import app.northstar.core.search.NamedPlace
import app.northstar.fuel.FuelTrip
import app.northstar.gpx.GpxRepository
import app.northstar.search.Destination
import app.northstar.settings.NightMode
import app.northstar.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What a ride needs is still there after the app was killed. Two halves: tools/device-tests.sh runs [before], kills the
 * app, then runs [after] in a new process.
 */
@RunWith(AndroidJUnit4::class)
class RestartDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun before() {
        val gpx = File(context.cacheDir, "Fixture.gpx")
        gpx.writeText(
            """<?xml version="1.0"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Fixture</name><trkseg>
<trkpt lat="10.0" lon="-30.0"/><trkpt lat="10.01" lon="-30.0"/></trkseg></trk></gpx>""",
        )
        // Set with the screen open and saved the way the app does it: nothing is forced to the disk here
        ActivityScenario.launch(MainActivity::class.java).use {
            it.onActivity {
                val repo = GpxRepository(context)
                val entry = repo.importFile(gpx)
                repo.activeKey = entry.trackKey(0); repo.activeReversed = true
                repo.setHidden(setOf("other.gpx#0"))
                Settings(context).apply { nightMode = NightMode.AUTO; mapScale = 1.4f; crosshairSeconds = 60 }
                Destination.set(NamedPlace("Fixture place", "cafe", 10.005, -30.0))
                FuelTrip.setTank(17.0); FuelTrip.setConsumption(4.0)
            }
        }
    }

    @Test
    fun after() {
        val repo = GpxRepository(context)
        assertEquals("Fixture.gpx#0", repo.activeKey)
        assertTrue(repo.activeReversed)
        assertEquals(setOf("other.gpx#0"), repo.hiddenKeys())
        assertEquals("Fixture", repo.loadAll().single().gpx.tracks.single().name)
        val s = Settings(context)
        assertEquals(NightMode.AUTO, s.nightMode); assertEquals(1.4f, s.mapScale); assertEquals(60, s.crosshairSeconds)
        val place = Destination.place.value
        assertEquals("Fixture place", place?.name); assertEquals(10.005, place!!.lat, 1e-5)
        assertEquals(425.0, FuelTrip.state.value.gauge.maxRangeKm, 0.1)

        // The screen comes up with this state, also when Android rebuilds it
        ActivityScenario.launch(MainActivity::class.java).use {
            it.recreate()
            assertEquals(Lifecycle.State.RESUMED, it.state)
        }
        assertEquals("Fixture.gpx#0", GpxRepository(context).activeKey)
    }
}
