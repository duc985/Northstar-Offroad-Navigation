package app.northstar.core.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CurvinessTest {
    /** Straightness at the end of a road with a corner of [deg] every [everyM]. */
    private fun road(deg: Double, everyM: Double, km: Double = 3.0): Double {
        var bends = 0.0
        repeat((km * 1000 / everyM).toInt()) { i -> bends = Curviness.after(bends, if (i % 2 == 0) deg else -deg, everyM, everyM) }
        return Curviness.straightness(bends)
    }

    @Test fun `a straight road is straight`() = assertEquals(1.0, road(0.0, 50.0))

    @Test fun `hairpins and a winding road are curvy`() {
        assertEquals(0.0, road(30.0, 25.0))
        assertTrue(road(20.0, 50.0) < 0.1)
    }

    @Test fun `in between it is in between`() = assertTrue(road(50.0, 200.0) in 0.2..0.8, "${road(50.0, 200.0)}")

    @Test fun `a wide motorway bend and an uneven line on the map don't count`() {
        assertEquals(1.0, road(4.0, 50.0)) // radius 700 m
        assertEquals(1.0, road(2.0, 20.0))
    }

    @Test fun `one sharp corner counts little, and is forgotten after a while`() {
        val corner = Curviness.after(0.0, 170.0, 20.0, 20.0)
        assertTrue(corner <= 60.0)
        assertTrue(Curviness.straightness(Curviness.after(corner, 0.0, 20.0, 2000.0)) > 0.99)
    }

    @Test fun `how finely a road is drawn makes little difference`() = assertEquals(road(10.0, 40.0), road(20.0, 80.0), 0.1)

    @Test fun `points on top of each other do no harm`() {
        val s = Curviness.straightness(Curviness.after(0.0, 90.0, 0.0, 0.0))
        assertTrue(s in 0.0..1.0)
    }
}
