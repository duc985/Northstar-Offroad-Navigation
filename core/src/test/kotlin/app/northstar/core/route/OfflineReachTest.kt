package app.northstar.core.route

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class OfflineReachTest {
    @Test
    fun `the profile decides how far is too far`() {
        assertFalse(OfflineReach.probablyTooFar(400_000.0, RouteProfile.ROAD))
        assertTrue(OfflineReach.probablyTooFar(400_000.0, RouteProfile.OFFROAD))
        assertTrue(OfflineReach.probablyTooFar(700_000.0, RouteProfile.ROAD))
        for (p in RouteProfile.entries) assertFalse(OfflineReach.probablyTooFar(50_000.0, p))
    }
}
