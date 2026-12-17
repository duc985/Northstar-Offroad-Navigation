package app.northstar.obd

import app.northstar.core.obd.Dtc
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class DtcTextsTest {
    @Test
    fun `the shipped code texts are readable`() {
        val texts = Dtc.texts(File("src/main/assets/obd_dtc_en.json").readText())
        assertTrue(texts.size >= 100, "${texts.size} codes")
        for ((code, text) in texts) assertTrue(Regex("[PCBU][0-3][0-9A-F]{3}").matches(code) && text.isNotBlank(), code)
    }
}
