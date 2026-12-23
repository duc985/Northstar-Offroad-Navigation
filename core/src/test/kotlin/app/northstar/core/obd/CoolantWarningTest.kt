package app.northstar.core.obd

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoolantWarningTest {
    @Test
    fun `warns from the chosen temperature until it has cooled down by three degrees`() {
        var hot = false
        fun at(c: Int?, warnAt: Int = 110): Boolean { hot = CoolantWarning.isHot(c, warnAt, hot); return hot }
        assertFalse(at(109)); assertTrue(at(110)); assertTrue(at(108)); assertFalse(at(107)); assertFalse(at(109))
        assertTrue(at(112)); assertFalse(at(null), "adapter gone: no old warning")
        assertTrue(at(112)); assertFalse(at(130, CoolantWarning.OFF))
    }

    @Test
    fun `the default is one of the choices`() = assertTrue(CoolantWarning.DEFAULT_C in CoolantWarning.CHOICES_C)
}
