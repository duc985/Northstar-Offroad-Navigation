package app.northstar.core.gpx

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GpxFileNameTest {
    private fun base(s: String) = GpxFileName.base(s, "import")

    @Test
    fun `letters of every alphabet stay`() {
        for (s in listOf("Prüf Straße", "Col d'Ares".replace("'", ""), "Črni Kal", "Ørsta", "Ελλάδα 2", "Кавказ", "峠道", "TET 1.2_a-b")) assertEquals(s, base(s))
        assertEquals("Prüf", base("Pru\u0308f"), "u with dots as two characters is the same name")
    }

    @Test
    fun `what a storage or the stored lists can't take is replaced`() {
        assertEquals("a_b_c_d_e_f_g_h_i_j", base("a/b\\c:d*e?f\"g<h>i|j"))
        assertEquals("a_1_b_c", base("a#1\tb\nc"))
        assertEquals("_ x", base("\u202E x"), "no signs that turn the reading direction")
    }

    @Test
    fun `never empty, hidden or too long`() {
        assertEquals("import", base("  ")); assertEquals("import", base("..."))
        assertEquals("hidden", base(" .hidden "))
        assertEquals("ü".repeat(100), base("ü".repeat(300)))
        assertEquals(50, base("\uD840\uDC00".repeat(90)).let { it.codePointCount(0, it.length) }, "no half characters")
    }

    @Test
    fun `any text gives a usable name, and the name stays as it is`() {
        val random = Random(7)
        repeat(20_000) {
            val name = base(String(CharArray(random.nextInt(0, 260)) { random.nextInt(if (random.nextBoolean()) 0x180 else 0x10000).toChar() }))
            assertTrue(GpxFolders.usableName(name) && !name.startsWith(".") && name.none { it in "#\\:*?\"<>|\n\r" }, name)
            assertTrue(name.toByteArray().size <= 200, name)
            assertEquals(name, base(name))
        }
    }
}
