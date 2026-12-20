package app.northstar.core.dem

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater

/**
 * Writes small elevation GeoTIFFs like USGS 3DEP's (float32, tiled, floating-point predictor), for the tests:
 * [heights] row by row from the north, pixel (0,0) with its north-west corner at [lon0]/[lat0] (pixel is area).
 */
internal object TestTiff {
    fun write(
        width: Int, height: Int, heights: (x: Int, y: Int) -> Float,
        lon0: Double, lat0: Double, pixel: Double,
        block: Int = 16, compression: Int = 5, predictor: Int = 3, little: Boolean = true, noData: String? = "-999999",
    ): ByteArray {
        val order = if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val across = (width + block - 1) / block; val down = (height + block - 1) / block
        val blocks = ArrayList<ByteArray>()
        for (by in 0 until down) for (bx in 0 until across) {
            val raw = ByteBuffer.allocate(block * block * 4).order(order)
            for (r in 0 until block) {
                val row = FloatArray(block) { c ->
                    val x = bx * block + c; val y = by * block + r
                    if (x < width && y < height) heights(x, y) else 0f
                }
                if (predictor == 3) {
                    val planes = ByteArray(block * 4)
                    for (i in 0 until block) { val b = row[i].toRawBits(); for (k in 0 until 4) planes[k * block + i] = (b ushr (24 - 8 * k)).toByte() }
                    for (i in planes.size - 1 downTo 1) planes[i] = (planes[i] - planes[i - 1]).toByte()
                    raw.put(planes)
                } else row.forEach { raw.putFloat(it) }
            }
            blocks += pack(raw.array(), compression)
        }
        // Layout: header, directory, tag data, blocks
        val tags = ArrayList<Triple<Int, Int, Any>>() // tag, type, values (IntArray / DoubleArray / String)
        tags += Triple(256, 3, intArrayOf(width)); tags += Triple(257, 3, intArrayOf(height))
        tags += Triple(258, 3, intArrayOf(32)); tags += Triple(259, 3, intArrayOf(compression))
        tags += Triple(277, 3, intArrayOf(1)); tags += Triple(317, 3, intArrayOf(predictor))
        tags += Triple(322, 3, intArrayOf(block)); tags += Triple(323, 3, intArrayOf(block))
        tags += Triple(324, 4, IntArray(blocks.size)); tags += Triple(325, 4, blocks.map { it.size }.toIntArray())
        tags += Triple(339, 3, intArrayOf(3))
        tags += Triple(33550, 12, doubleArrayOf(pixel, pixel, 0.0))
        tags += Triple(33922, 12, doubleArrayOf(0.0, 0.0, 0.0, lon0, lat0, 0.0))
        tags += Triple(34735, 3, intArrayOf(1, 1, 0, 2, 1024, 0, 1, 2, 1025, 0, 1, 1))
        if (noData != null) tags += Triple(42113, 2, noData + "\u0000")
        tags.sortBy { it.first }

        fun size(t: Triple<Int, Int, Any>) = when (val v = t.third) { is IntArray -> v.size * (if (t.second == 3) 2 else 4); is DoubleArray -> v.size * 8; else -> (v as String).length }
        val dirSize = 2 + tags.size * 12 + 4
        var extra = 8 + dirSize
        val extraOffsets = tags.map { t -> val s = size(t); if (s > 4) extra.also { extra += s + (s and 1) } else -1 }
        var dataPos = extra
        val blockOffsets = blocks.map { b -> dataPos.also { dataPos += b.size } }
        val buf = ByteBuffer.allocate(dataPos).order(order)
        buf.put(if (little) "II".toByteArray() else "MM".toByteArray()); buf.putShort(42); buf.putInt(8)
        buf.putShort(tags.size.toShort())
        fun putValues(t: Triple<Int, Int, Any>, b: ByteBuffer) {
            val v = if (t.first == 324) blockOffsets.toIntArray() else t.third
            when (v) {
                is IntArray -> v.forEach { if (t.second == 3) b.putShort(it.toShort()) else b.putInt(it) }
                is DoubleArray -> v.forEach { b.putDouble(it) }
                is String -> b.put(v.toByteArray())
            }
        }
        tags.forEachIndexed { i, t ->
            val count = when (val v = t.third) { is IntArray -> v.size; is DoubleArray -> v.size; else -> (v as String).length }
            buf.putShort(t.first.toShort()); buf.putShort(t.second.toShort()); buf.putInt(count)
            if (extraOffsets[i] >= 0) buf.putInt(extraOffsets[i])
            else { val f = ByteBuffer.allocate(4).order(order); putValues(t, f); buf.put(f.array()) }
        }
        buf.putInt(0)
        tags.forEachIndexed { i, t -> if (extraOffsets[i] >= 0) { buf.position(extraOffsets[i]); putValues(t, buf) } }
        blocks.forEachIndexed { i, b -> buf.position(blockOffsets[i]); buf.put(b) }
        return buf.array()
    }

    private fun pack(raw: ByteArray, compression: Int): ByteArray = when (compression) {
        1 -> raw
        8 -> { val d = Deflater(); d.setInput(raw); d.finish(); val o = ByteArrayOutputStream(); val b = ByteArray(4096); while (!d.finished()) o.write(b, 0, d.deflate(b)); d.end(); o.toByteArray() }
        5 -> lzw(raw)
        else -> error("compression $compression")
    }

    private fun widthFor(next: Int) = when { next >= 2048 -> 12; next >= 1024 -> 11; next >= 512 -> 10; else -> 9 }

    /** TIFF LZW encoder (MSB first, early change). */
    fun lzw(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(); var acc = 0L; var nbits = 0
        fun emit(code: Int, width: Int) { acc = (acc shl width) or code.toLong(); nbits += width; while (nbits >= 8) { nbits -= 8; out.write((acc ushr nbits).toInt() and 0xFF) } }
        val table = HashMap<Long, Int>()
        var next = 258; var width = 9
        emit(256, width)
        var w = -1
        for (byte in data) {
            val k = byte.toInt() and 0xFF
            if (w < 0) { w = k; continue }
            val key = (w.toLong() shl 8) or k.toLong()
            val found = table[key]
            if (found != null) { w = found; continue }
            emit(w, width)
            table[key] = next++
            if (next >= 4094) { emit(256, width); table.clear(); next = 258; width = 9 }
            else width = widthFor(next)
            w = k
        }
        if (w >= 0) {
            emit(w, width)
            next++
            width = widthFor(next)
        }
        emit(257, width)
        if (nbits > 0) out.write((acc shl (8 - nbits)).toInt() and 0xFF)
        return out.toByteArray()
    }
}
