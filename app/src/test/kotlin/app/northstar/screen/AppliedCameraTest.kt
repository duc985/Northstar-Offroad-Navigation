package app.northstar.screen

import app.northstar.core.nav.DisplayPose
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppliedCameraTest {
    private val standing = AppliedCamera(DisplayPose(42.4, 2.5, 90.0), follow = true, trackUp = true, zoom = null, mapZoom = 15, mapHeight = 800)

    @Test fun `standing still draws nothing`() {
        assertTrue(standing.needsRedraw(null))
        assertFalse(standing.copy(pose = DisplayPose(42.4 + 1e-9, 2.5, 90.1)).needsRedraw(standing))
    }

    @Test fun `zoomed or resized without a move the position goes back to its place`() {
        assertTrue(standing.copy(mapZoom = 16).needsRedraw(standing), "double tap")
        assertTrue(standing.copy(mapHeight = 480).needsRedraw(standing), "dashboard switched on")
        assertTrue(standing.copy(follow = false).needsRedraw(standing))
        assertTrue(standing.copy(pose = DisplayPose(42.4001, 2.5, 90.0)).needsRedraw(standing))
    }
}
