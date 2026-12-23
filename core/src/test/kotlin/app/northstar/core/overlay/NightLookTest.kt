package app.northstar.core.overlay

import java.awt.image.BufferedImage
import java.awt.image.IndexColorModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NightLookTest {
    private val lime = 0xFFAEEA00.toInt()
    private fun light(c: Int) = (c shr 16 and 255) * 0.3 + (c shr 8 and 255) * 0.59 + (c and 255) * 0.11

    @Test
    fun `a light line stays light and green at night`() {
        assertTrue(light(NightLook.shown(lime)) < 80, "the filter alone darkens it")
        val c = NightLook.shown(NightLook.counter(lime))
        assertTrue(light(c) > 130)
        assertTrue((c shr 8 and 255) > (c shr 16 and 255) + 30 && (c shr 8 and 255) > (c and 255) + 30)
        assertEquals(0x80, NightLook.counter(0x80AEEA00.toInt()) ushr 24)
    }

    @Test
    fun `matrix shows white as black and black as light`() {
        assertEquals(0xFF000000.toInt(), NightLook.shown(-1))
        val m = NightLook.matrix()
        assertEquals(20, m.size); assertEquals(1f, m[18]); assertEquals(255f * 0.85f, m[4])
    }

    @Test
    fun `palette of a tile is replaced`() {
        val model = IndexColorModel(8, 2, byteArrayOf(0xAE.toByte(), 20), byteArrayOf(0xEA.toByte(), 40), byteArrayOf(0, 0), 1)
        val img = BufferedImage(4, 4, BufferedImage.TYPE_BYTE_INDEXED, model)
        val png = ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
        val out = ImageIO.read(ByteArrayInputStream(NightLook.counterPalette(png)))
        assertEquals(NightLook.counter(lime), out.getRGB(1, 1))
    }

    @Test
    fun `broken or other pictures stay as they are`() {
        for (b in listOf(ByteArray(0), ByteArray(40) { -1 }, ByteArray(40))) assertContentEquals(b, NightLook.counterPalette(b))
        val rgb = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        assertSame(rgb, NightLook.counterPalette(rgb))
    }
}
