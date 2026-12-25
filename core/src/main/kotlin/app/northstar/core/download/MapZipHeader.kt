package app.northstar.core.download

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * The area of a map before it is downloaded: the first kilobytes of its ZIP hold the start of the *.map file, and that
 * starts with the bounding box (Mapsforge file format). The bytes come from the network and are not trusted.
 */
object MapZipHeader {
    /** Bytes to load from the start of the ZIP. */
    const val BYTES = 16 * 1024

    private const val MAGIC = "mapsforge binary OSM"
    /** Magic, header size (4), version (4), file size (8), date (8), then the box: 4 × 4 bytes, millionths of a degree. */
    private const val BOX_AT = 20 + 4 + 4 + 8 + 8
    private const val LOCAL_FILE = 0x04034b50

    /** minLat, minLon, maxLat, maxLon – or null when [start] is not the start of a ZIP with a map as its first file. */
    fun bounds(start: ByteArray): DoubleArray? = runCatching { read(start) }.getOrNull()

    private fun read(zip: ByteArray): DoubleArray? {
        val b = ByteBuffer.wrap(zip).order(ByteOrder.LITTLE_ENDIAN)
        if (b.getInt(0) != LOCAL_FILE) return null
        val method = b.getShort(8).toInt()
        val nameLength = b.getShort(26).toInt() and 0xffff
        val data = 30 + nameLength + (b.getShort(28).toInt() and 0xffff)
        if (!String(zip, 30, nameLength, Charsets.UTF_8).endsWith(".map", ignoreCase = true)) return null
        val head = ByteArray(BOX_AT + 16)
        when (method) {
            0 -> System.arraycopy(zip, data, head, 0, head.size)
            8 -> {
                val inflater = Inflater(true)
                try {
                    inflater.setInput(zip, data, zip.size - data)
                    var n = 0
                    while (n < head.size) { val got = inflater.inflate(head, n, head.size - n); if (got <= 0) return null; n += got }
                } finally {
                    inflater.end()
                }
            }
            else -> return null
        }
        if (String(head, 0, MAGIC.length, Charsets.US_ASCII) != MAGIC) return null
        val box = ByteBuffer.wrap(head, BOX_AT, 16) // big-endian
        val v = DoubleArray(4) { box.getInt() / 1e6 }
        return v.takeIf { it[0] in -90.0..it[2] && it[2] <= 90.0 && it[1] in -180.0..it[3] && it[3] <= 180.0 }
    }
}
