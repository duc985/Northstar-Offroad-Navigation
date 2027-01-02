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

    private fun route(to: GeoPoint, profile: RouteProfile) =
        Modules.byId("brouter")!!.routeProvider!!.route(a, to, profile, null, RouteAvoid.NONE)

    @Before fun files() {
        dir.mkdirs()
        instrumentation.context.assets.open("W30_N10.rd5").use { input -> File(dir, "W30_N10.rd5").outputStream().use { input.copyTo(it) } }
    }

    @After fun clean() { dir.deleteRecursively() }

    @Test
    fun routesAreComputedInTheirOwnProcess() {
        val road = route(c, RouteProfile.ROAD); val offroad = route(c, RouteProfile.OFFROAD)
        assertEquals(3500.0, road.toTrack("r").cumulativeMeters.last(), 150.0)
        assertEquals(2500.0, offroad.toTrack("o").cumulativeMeters.last(), 150.0)
        val processes = context.getSystemService(ActivityManager::class.java).runningAppProcesses.map { it.processName }
        assertTrue("$processes", "${context.packageName}:routing" in processes)
    }

    /** BRouter makes the path model for curvy roads from its name. */
    @Test
    fun curvyRoadsAreTaken() {
        fun at(x: Double) = GeoPoint(10.0, -30 + x / 109_505.7)
        fun meters(avoid: RouteAvoid) = Modules.byId("brouter")!!.routeProvider!!.route(at(20_010.0), at(23_990.0), RouteProfile.ROAD, null, avoid).toTrack("r").cumulativeMeters.last()
        assertEquals(4000.0, meters(RouteAvoid.NONE), 150.0)
        assertEquals(5360.0, meters(RouteAvoid(curvy = true)), 200.0)
    }

    @Test
    fun aMissingFileIsNamed() {
        val e = assertThrows(RoutingException::class.java) { route(GeoPoint(10.1, -34.0), RouteProfile.ROAD) }
        assertTrue(e.message, "W35_N10" in e.message!!)
        // Open sea: the server has no such file, nothing to offer for download
        assertTrue("${e.missingFiles}", e.missingFiles.isEmpty())
    }
}
