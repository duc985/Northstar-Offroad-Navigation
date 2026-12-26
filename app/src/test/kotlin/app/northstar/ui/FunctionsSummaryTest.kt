package app.northstar.ui

import app.northstar.settings.Settings
import app.northstar.testing.FakeContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class FunctionsSummaryTest {
    @TempDir lateinit var tmp: File

    @Test fun `riding aids and modules are counted apart`() {
        val s = Settings(FakeContext(tmp))
        // As installed: this said "All off"
        assertEquals("Riding aids: 5 of 5 on · Modules: all off", functionsSummary(ridingAids(s), 0, 3))
        s.daylight = false
        assertEquals("Riding aids: 4 of 5 on · Modules: 1 of 3 on", functionsSummary(ridingAids(s), 1, 3))
        assertEquals("Riding aids: all off · Modules: all off", functionsSummary(List(5) { false }, 0, 3))
    }
}
