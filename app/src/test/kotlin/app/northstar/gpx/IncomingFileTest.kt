package app.northstar.gpx

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IncomingFileTest {
    private val file = "content://media/external/downloads/42"

    @Test
    fun `a new file is imported`() {
        assertTrue(IncomingFile.isWanted(file, null, running = false) { false })
        assertTrue(IncomingFile.isWanted(file, "content://media/external/downloads/41", running = false) { false })
    }

    @Test
    fun `the same file opened again by the rider is imported again`() {
        assertTrue(IncomingFile.isWanted(file, file, running = true) { false })
        assertTrue(IncomingFile.isWanted(file, file, running = false) { true })
    }

    @Test
    fun `a screen that Android starts again does not import its first file again`() =
        assertFalse(IncomingFile.isWanted(file, file, running = false) { false })

    @Test
    fun `Northstar is offered for a GPX file by every name Android gives it`() {
        val gpx = setOf("application/gpx+xml", "application/gpx", "application/octet-stream", "text/xml", "application/xml")
        assertEquals(gpx, types("VIEW"))
        assertEquals(gpx + "application/zip", types("SEND"))
    }

    @Test
    fun `a web page can only open real GPX files`() =
        assertEquals(setOf("application/gpx+xml", "application/gpx"), types("VIEW", category = "BROWSABLE"))

    private fun types(action: String, category: String = "DEFAULT"): Set<String> {
        val filters = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("intent-filter")
        return (0 until filters.length).map { filters.item(it) as Element }
            .filter { "android.intent.action.$action" in it.names("action", "name") && "android.intent.category.$category" in it.names("category", "name") }
            .flatMap { it.names("data", "mimeType") }.toSet()
    }

    private fun Element.names(tag: String, attribute: String) =
        getElementsByTagName(tag).let { l -> (0 until l.length).map { (l.item(it) as Element).getAttribute("android:$attribute") } }.filter { it.isNotEmpty() }
}
