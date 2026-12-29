package app.northstar.core.nav

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapReturnTest {
    @Test fun `moved by hand the map returns after the set time, standing too`() {
        assertTrue(MapReturn.counts(viewing = false, speedMps = 0.0))
        assertFalse(MapReturn.isDue(viewing = false, settingMs = 10_000, untouchedMs = 9_999))
        assertTrue(MapReturn.isDue(viewing = false, settingMs = 10_000, untouchedMs = 10_000))
    }

    @Test fun `a shown track stays while standing and longer while riding`() {
        assertFalse(MapReturn.counts(viewing = true, speedMps = 0.8))
        assertTrue(MapReturn.counts(viewing = true, speedMps = 9.0))
        assertFalse(MapReturn.isDue(viewing = true, settingMs = 10_000, untouchedMs = 29_000))
        assertTrue(MapReturn.isDue(viewing = true, settingMs = 10_000, untouchedMs = 30_000))
        assertFalse(MapReturn.isDue(viewing = true, settingMs = 60_000, untouchedMs = 59_000))
    }

    @Test fun `switched off it never returns`() {
        for (viewing in listOf(true, false)) assertFalse(MapReturn.isDue(viewing, 0, 3_600_000))
    }
}
