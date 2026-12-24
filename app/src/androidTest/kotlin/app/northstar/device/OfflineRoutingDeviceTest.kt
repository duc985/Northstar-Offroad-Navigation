package app.northstar.device

import android.app.ActivityManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.northstar.core.GeoPoint
import app.northstar.core.route.RouteAvoid
import app.northstar.core.route.RouteProfile
import app.northstar.core.route.RoutingException
import app.northstar.modules.Modules
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The built-in router in its own process, on the made-up road network of the unit tests (tools/routing/make_fixture.py). */
@RunWith(AndroidJUnit4::class)
class OfflineRoutingDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dir = File(context.getExternalFilesDir(null), "brouter")
    private val a = GeoPoint(10.0, -29.9998)
    private val c = GeoPoint(10.01340, -29.98174)

    private fun module(on: Boolean) = instrumentation.runOnMainSync { Modules.setEnabled(Modules.byId("brouter")!!, on) }
    private fun route(to: GeoPoint, profile: RouteProfile) =
        Modules.byId("brouter")!!.routeProvider!!.route(a, to, profile, null, RouteAvoid.NONE)

    @Before fun files() {
        dir.mkdirs()
        instrumentation.context.assets.open("W30_N10.rd5").use { input -> File(dir, "W30_N10.rd5").outputStream().use { input.copyTo(it) } }
        module(true)
    }

    @After fun clean() { module(false); dir.deleteRecursively() }

    @Test
    fun routesAreComputedInTheirOwnProcess() {
        val road = route(c, RouteProfile.ROAD); val offroad = route(c, RouteProfile.OFFROAD)
        assertEquals(3500.0, road.toTrack("r").cumulativeMeters.last(), 150.0)
        assertEquals(2500.0, offroad.toTrack("o").cumulativeMeters.last(), 150.0)
        val processes = context.getSystemService(ActivityManager::class.java).runningAppProcesses.map { it.processName }
        assertTrue("$processes", "${context.packageName}:routing" in processes)
    }

    @Test
    fun aMissingFileIsNamed() {
        val e = assertThrows(RoutingException::class.java) { route(GeoPoint(10.1, -34.0), RouteProfile.ROAD) }
        assertTrue(e.message, "W35_N10" in e.message!!)
    }
}
