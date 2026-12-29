package app.northstar.device

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/**
 * A valid map file (Mapsforge format, version 3) of a small area with nothing in it: enough for tests that need Northstar
 * to have a map. One sub-file for all zoom levels, every tile of it empty.
 */
internal object EmptyMap {
    private const val BASE_ZOOM = 14
    private const val MAGIC = "mapsforge binary OSM"

    fun write(file: File, minLat: Double, minLon: Double, maxLat: Double, maxLon: Double) {
        val tiles = (tileX(maxLon) - tileX(minLon) + 1) * (tileY(minLat) - tileY(maxLat) + 1)
        // Start of the sub-file and size of the file don't change the header's length
        val headerSize = header(0, 0, minLat, minLon, maxLat, maxLon).size
        val start = MAGIC.length + 4 + headerSize
        val index = ByteArrayOutputStream().apply {
            // 5 bytes per tile: where its data starts. All at the end of the index, so each one is 0 bytes long
            val end = 5L * tiles
            repeat(tiles) { for (shift in 32 downTo 0 step 8) write((end shr shift).toInt()) }
        }.toByteArray()
        file.parentFile?.mkdirs()
        DataOutputStream(file.outputStream()).use {
            it.writeBytes(MAGIC); it.writeInt(headerSize)
            it.write(header(start.toLong(), index.size.toLong(), minLat, minLon, maxLat, maxLon)); it.write(index)
        }
    }

    private fun header(start: Long, size: Long, minLat: Double, minLon: Double, maxLat: Double, maxLon: Double): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply {
            writeInt(3)                     // version
            writeLong(start + size)         // size of the file
            writeLong(1_700_000_000_000)    // date
            for (v in listOf(minLat, minLon, maxLat, maxLon)) writeInt(Math.round(v * 1e6).toInt())
            writeShort(256)                 // tile size
            writeByte(8); writeBytes("Mercator")
            writeByte(0)                    // no optional fields
            writeShort(0); writeShort(0)    // tags of POIs and ways
            writeByte(1)                    // sub-files
            writeByte(BASE_ZOOM); writeByte(0); writeByte(21)
            writeLong(start); writeLong(size)
        }
        return bytes.toByteArray()
    }

    private fun tileX(lon: Double) = floor((lon + 180) / 360 * (1 shl BASE_ZOOM)).toInt()
    private fun tileY(lat: Double) = floor((1 - asinh(tan(Math.toRadians(lat))) / PI) / 2 * (1 shl BASE_ZOOM)).toInt()
}
