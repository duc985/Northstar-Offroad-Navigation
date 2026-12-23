package app.northstar.core.overlay

import java.nio.ByteBuffer
import java.util.zip.CRC32

/**
 * The map's night look: a color filter over the finished map that inverts the brightness and roughly keeps the hue.
 * It turns a light line into a dark one, so overlays that must stay light on the dark map are drawn in the color the
 * filter turns light again ([counter]).
 */
object NightLook {
    /** Slightly dimmed, against glare. */
    private const val DIM = 0.85f

    // Red, green and blue out of red, green and blue; 255 is added to each
    private val M = floatArrayOf(0.574f, -1.430f, -0.144f, -0.426f, -0.430f, -0.144f, -0.426f, -1.430f, 0.856f)

    /** The filter in the layout of Android's ColorMatrix (4 × 5). */
    fun matrix(): FloatArray = FloatArray(20).also { m ->
        for (row in 0..2) {
            for (col in 0..2) m[row * 5 + col] = M[row * 3 + col] * DIM
            m[row * 5 + 4] = 255f * DIM
        }
        m[18] = 1f
    }

    /** What the filter shows for [argb]. */
    fun shown(argb: Int): Int = apply(argb, DIM)

    /** The color to draw so that the filter shows about [argb] (paler: it has no strong light colors). */
    fun counter(argb: Int): Int = apply(argb, 1f)

    private fun apply(argb: Int, k: Float): Int {
        val r = argb shr 16 and 255; val g = argb shr 8 and 255; val b = argb and 255
        var out = argb ushr 24
        for (row in 0..2) {
            val v = (255f + M[row * 3] * r + M[row * 3 + 1] * g + M[row * 3 + 2] * b) * k
            out = out shl 8 or (v + 0.5f).toInt().coerceIn(0, 255)
        }
        return out
    }

    /** [png] with the [counter] colors in its palette; pictures without a palette come back unchanged. */
    fun counterPalette(png: ByteArray): ByteArray {
        val buf = ByteBuffer.wrap(png)
        var at = 8 // after the signature: chunks of length, type, data, checksum
        while (at + 12 <= png.size) {
            val length = buf.getInt(at)
            if (length < 0 || length > png.size - at - 12) return png
            val type = buf.getInt(at + 4)
            if (type == IDAT) return png
            if (type == PLTE) {
                val out = png.copyOf()
                for (i in 0 until length / 3) {
                    val p = at + 8 + i * 3
                    val c = counter((png[p].toInt() and 255 shl 16) or (png[p + 1].toInt() and 255 shl 8) or (png[p + 2].toInt() and 255))
                    out[p] = (c shr 16).toByte(); out[p + 1] = (c shr 8).toByte(); out[p + 2] = c.toByte()
                }
                val crc = CRC32().apply { update(out, at + 4, length + 4) }.value.toInt()
                ByteBuffer.wrap(out).putInt(at + 8 + length, crc)
                return out
            }
            at += length + 12
        }
        return png
    }

    private const val PLTE = 0x504C5445
    private const val IDAT = 0x49444154
}
