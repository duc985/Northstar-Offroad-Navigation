package app.northstar.search

import android.content.Context
import app.northstar.core.search.NamedPlace
import app.northstar.testing.FakeContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DestinationTest {
    @TempDir lateinit var dir: File
    private val context by lazy { FakeContext(dir) }

    @AfterTest fun clear() = Destination.set(null)

    /** What the start of the app does. */
    private fun restart() { Destination.init(context) }

    @Test
    fun `after a restart it is still the same place`() {
        restart()
        // "Stop navigation" shows only where the card's destination equals the one navigated to (RoutePanel)
        val place = NamedPlace("Hotel", "Hotel", 10.1234567, -29.7654321)
        Destination.set(place)
        restart()
        assertEquals(place, Destination.place.value)
    }

    @Test
    fun `one saved by an older version is still read`() {
        context.getSharedPreferences("destination", Context.MODE_PRIVATE).edit()
            .putString("name", "Hotel").putString("kind", "Hotel").putFloat("lat", 10.5f).putFloat("lon", -29.5f).apply()
        restart()
        assertEquals(NamedPlace("Hotel", "Hotel", 10.5, -29.5), Destination.place.value)
    }
}
