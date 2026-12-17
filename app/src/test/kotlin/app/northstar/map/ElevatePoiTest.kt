package app.northstar.map

import org.w3c.dom.Element
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bundled theme: in every Elevate style the symbols of the POI categories must not be switched off by an overlay. */
class ElevatePoiTest {
    private val doc = ZipFile(File("src/main/assets/Elevate.zip")).use { zip ->
        val xml = zip.entries().asSequence().first { it.name.endsWith("Elevate.xml") }
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(zip.getInputStream(xml))
    }

    @Test
    fun `every category has its symbol in the theme`() {
        assertEquals(app.northstar.core.search.MapPoiCategory.entries.toSet(), ThemeSymbols.FILES.keys)
        val names = ZipFile(File("src/main/assets/Elevate.zip")).use { zip -> zip.entries().asSequence().map { it.name }.toSet() }
        for (f in ThemeSymbols.FILES.values) assertTrue("ele-res/$f.svg" in names, f)
    }

    @Test
    fun `fuel stations win over the symbols beside them`() {
        val xml = ZipFile(File("src/main/assets/Elevate.zip")).use { zip ->
            zip.getInputStream(zip.entries().asSequence().first { it.name.endsWith("Elevate.xml") }).readBytes().decodeToString()
        }
        val raised = ThemeLoader.raiseFuel(xml)
        assertTrue("<symbol id=\"s_fuel\" priority=\"95\"" in raised)
        assertEquals(1, xml.lines().zip(raised.lines()).count { (a, b) -> a != b }, "nothing else changes")
    }

    private fun elements(name: String) = doc.getElementsByTagName(name).let { l -> (0 until l.length).map { l.item(it) as Element } }

    /** Categories the fuel symbol's rules need. */
    private fun fuelCategories(): Set<String> {
        val symbol = elements("symbol").single { it.getAttribute("src").endsWith("/s_fuel.svg") }
        return generateSequence(symbol.parentNode as? Element) { it.parentNode as? Element }.map { it.getAttribute("cat") }.filter { it.isNotEmpty() }.toSet()
    }

    @Test
    fun `fuel stations belong to the shops overlay, which is always switched on`() {
        assertEquals(setOf("shops"), fuelCategories())
        for (theme in MapTheme.entries) {
            val style = theme.elevateStyle ?: continue
            val layer = elements("layer").single { it.getAttribute("id") == style }
            val overlays = layer.getElementsByTagName("overlay").let { l -> (0 until l.length).map { (l.item(it) as Element).getAttribute("id") } }
            for (name in ThemeLoader.POI_OVERLAYS) assertTrue(overlays.any { it.startsWith(name) }, "$theme has no overlay $name")
        }
    }
}
