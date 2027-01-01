package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackStartTest {
    @Test fun `away from the track it is the navigation to the start, until the rider chooses`() {
        assertEquals(StartWay.TO_START, TrackStart.way(null, 2_200.0, 450.0))
        for (w in StartWay.entries) assertEquals(w, TrackStart.way(w, 2_200.0, 450.0))
    }

    @Test fun `on the track it is followed from here, the start is still a choice`() {
        assertEquals(StartWay.FOLLOW, TrackStart.way(null, 80_000.0, 20.0))
        assertEquals(StartWay.TO_START, TrackStart.way(StartWay.TO_START, 80_000.0, 20.0))
        assertFalse(TrackStart.isOffered(StartWay.TO_NEAREST, 80_000.0, 20.0))
    }

    @Test fun `at the start there is nothing to navigate to`() {
        for (w in StartWay.entries) assertEquals(StartWay.FOLLOW, TrackStart.way(w, 149.0, 10.0))
        assertTrue(TrackStart.isOffered(StartWay.TO_START, 150.0, 10.0))
    }

    @Test fun `without GPS the track can only be followed`() {
        for (w in StartWay.entries) assertEquals(StartWay.FOLLOW, TrackStart.way(w, null, null))
        assertEquals(StartWay.FOLLOW, TrackStart.way(null, null, null))
    }
}
