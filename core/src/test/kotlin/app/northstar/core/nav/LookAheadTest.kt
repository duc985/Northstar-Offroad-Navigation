package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals

class LookAheadTest {
    @Test fun `nothing covered keeps the usual place`() {
        assertEquals(0.25, LookAhead.fraction(trackUp = true, heightPx = 1000, coveredPx = 0, marginPx = 24))
        assertEquals(0.0, LookAhead.fraction(trackUp = false, heightPx = 1000, coveredPx = 0, marginPx = 24))
        assertEquals(0.25, LookAhead.fraction(trackUp = true, heightPx = 0, coveredPx = 200, marginPx = 24))
    }

    @Test fun `a low panel changes nothing`() {
        assertEquals(0.25, LookAhead.fraction(trackUp = true, heightPx = 1000, coveredPx = 200, marginPx = 50))
        assertEquals(0.0, LookAhead.fraction(trackUp = false, heightPx = 1000, coveredPx = 400, marginPx = 50))
    }

    @Test fun `a higher panel pushes the position above it`() {
        assertEquals(0.1, LookAhead.fraction(trackUp = true, heightPx = 1000, coveredPx = 350, marginPx = 50), 1e-9)
        assertEquals(-0.1, LookAhead.fraction(trackUp = false, heightPx = 1000, coveredPx = 550, marginPx = 50), 1e-9)
    }

    @Test fun `never out of the map`() {
        assertEquals(-0.3, LookAhead.fraction(trackUp = true, heightPx = 400, coveredPx = 390, marginPx = 50))
    }
}
