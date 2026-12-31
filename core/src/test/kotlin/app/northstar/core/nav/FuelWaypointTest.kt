package app.northstar.core.nav

import app.northstar.core.gpx.Waypoint
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FuelWaypointTest {
    private val station = FuelStation(30.0, -40.0, null)
    private fun wp(name: String?, sym: String? = null, lat: Double = 30.0005) = Waypoint(lat, -40.0, name, null, sym)

    @Test fun `fuel by symbol or by name at the station`() {
        assertTrue(wp("Last stop", "Gas Station").isStation(station))
        assertTrue(wp("GALLINA GAS").isStation(station))
    }

    @Test fun `another place beside the station stays`() {
        assertFalse(wp("Hotel Atlantic", "Lodging").isStation(station))
        assertFalse(wp("Gasthof Meer").isStation(station))
        assertFalse(wp(null).isStation(station))
    }

    @Test fun `fuel waypoint further away is another station`() = assertFalse(wp("GAS", "Gas Station", 30.002).isStation(station))

    @Test fun `destination at the station, read by another search a few meters away`() {
        assertTrue(station.isAt(30.0005, -40.0))
        assertFalse(station.isAt(30.002, -40.0), "the next one down the road")
    }
}
