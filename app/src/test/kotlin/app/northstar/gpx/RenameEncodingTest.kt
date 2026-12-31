package app.northstar.gpx

import app.northstar.testing.FakeContext
import app.northstar.testing.gpxXml
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Older programs write GPX files in Latin-1: renaming one must not damage its texts (the sync folder gets the result too). */
class RenameEncodingTest {
    @TempDir lateinit var tmp: File

    @Test
    fun `a Latin-1 file keeps its umlauts when it is renamed`() {
        val xml = """<?xml version="1.0" encoding="ISO-8859-1"?>""" + gpxXml("x").substringAfter("?>")
            .replace("</gpx>", """<wpt lat="46.0" lon="14.0"><name>Hütte</name></wpt></gpx>""")
        val file = File(tmp, "old.gpx").apply { writeBytes(xml.toByteArray(Charsets.ISO_8859_1)) }
        val repo = GpxRepository(FakeContext(tmp))
        val entry = repo.importFile(file)
        assertEquals("Hütte", entry.gpx.waypoints.single().name)

        repo.rename(entry, "Österreich")
        val after = repo.loadAll().single().gpx
        assertEquals("Hütte", after.waypoints.single().name)
        assertEquals("Österreich", after.name)
    }
}
