package app.northstar.download

import app.northstar.core.download.CatalogMap
import app.northstar.module.CompanionFile
import app.northstar.module.MapCompanion
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompanionFilesTest {
    private val stored = mapOf("old" to CompanionFile(1, 1_000), "new" to CompanionFile(1, 9_000))

    @Test
    fun `loads what is missing, and with an update what is older than the map`() {
        val needed = listOf("old", "new", "none")
        assertEquals(listOf("none"), CompanionFiles.due(needed, stored))
        assertEquals(listOf("old", "none"), CompanionFiles.due(needed, stored, newerThanMs = 5_000))
        assertEquals(emptyList(), CompanionFiles.due(emptyList(), stored))
    }

    @Test
    fun `the size is known before the download`() {
        val c = object : MapCompanion {
            override val title = "Files"
            override fun filesFor(mapName: String, bounds: DoubleArray) = if (mapName == "Austria" && bounds[1] == 9.5) listOf("old", "none") else emptyList()
            override fun stored() = this@CompanionFilesTest.stored
            override fun estimateBytes(name: String) = 100L
            override fun download(name: String, check: () -> Unit, progress: (Long, Long) -> Unit) = Unit
            override fun discardPartial(name: String) = Unit
            override fun delete(name: String) = Unit
        }
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("Austria.map"))
                z.write(ByteBuffer.allocate(400).apply {
                    put("mapsforge binary OSM".toByteArray()); putInt(200); putInt(5); putLong(400); putLong(1)
                    for (v in listOf(46.3, 9.5, 49.0, 17.2)) putInt((v * 1e6).toInt())
                }.array())
                z.closeEntry()
            }
        }.toByteArray()
        val m = CatalogMap("europe", "Austria", "https://example.org/Austria.zip", 1, 5_000)
        assertEquals(CompanionFiles.Due(listOf("none"), 100), CompanionFiles.beforeDownload(c, m, update = false) { _, _ -> zip })
        assertEquals(CompanionFiles.Due(listOf("old", "none"), 200), CompanionFiles.beforeDownload(c, m, update = true) { _, _ -> zip })
        assertNull(CompanionFiles.beforeDownload(c, m, update = false) { _, _ -> ByteArray(10) })
    }
}
