package app.northstar.core.dem

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.floor
import kotlin.math.roundToInt

/** Random access to the bytes of a file. [read] fills the whole range or throws. */
interface ByteSource {
    val size: Long
    fun read(pos: Long, buf: ByteArray, off: Int, len: Int)
}

class ByteArraySource(private val bytes: ByteArray) : ByteSource {
    override val size get() = bytes.size.toLong()
    override fun read(pos: Long, buf: ByteArray, off: Int, len: Int) {
        if (pos < 0 || len < 0 || pos + len > bytes.size) throw GeoTiffException("read beyond the end")
        System.arraycopy(bytes, pos.toInt(), buf, off, len)
    }
}

class FileSource(file: File) : ByteSource, Closeable {
    private val raf = RandomAccessFile(file, "r")
    override val size: Long = raf.length()
    override fun read(pos: Long, buf: ByteArray, off: Int, len: Int) {
        if (pos < 0 || len < 0 || pos + len > size) throw GeoTiffException("read beyond the end")
        raf.seek(pos); raf.readFully(buf, off, len)
    }
    override fun close() = raf.close()
}

/** The file is no elevation GeoTIFF this reader understands, or it is broken. */
class GeoTiffException(message: String) : IOException(message)

/**
 * A single-band elevation GeoTIFF in geographic coordinates (lat/lon degrees), as USGS 3DEP publishes it: float32
 * (or int16) samples, tiled or in strips, uncompressed, LZW or Deflate, with the horizontal or floating-point
 * predictor. [toHgt] resamples it onto the post grid of an SRTM-style .hgt file that Mapsforge reads.
 *
 * Downloaded files are **untrusted**: every size, count and offset is checked before it is used, decoded blocks
 * are bounded, and anything unexpected ends in a [GeoTiffException] (covered by `GeoTiffFuzzTest`).
 */
class GeoTiffDem private constructor(
    private val src: ByteSource,
    private val little: Boolean,
    val width: Int,
    val height: Int,
    private val bytesPerSample: Int,
    private val isFloat: Boolean,
    private val compression: Int,
    private val predictor: Int,
    private val blockW: Int,
    private val blockH: Int,
    private val offsets: LongArray,
    private val counts: LongArray,
    /** Longitude/latitude of the center of pixel (0,0) and the pixel size in degrees. */
    private val centerLon: Double,
    private val centerLat: Double,
    private val pixelW: Double,
    private val pixelH: Double,
    private val noData: Double?,
) {
    private val blocksAcross = (width + blockW - 1) / blockW

    /**
     * Writes the 1° tile with south-west corner [south]/[west] as big-endian 16-bit heights in meters, [posts] × [posts]
     * (3601 = 1 arc second), rows from north to south – the .hgt layout. Points without data become -32768 (SRTM's
     * void). Returns the share of points with data (0..1). [check] runs now and then (cancel).
     */
    fun toHgt(south: Int, west: Int, out: OutputStream, posts: Int = 3601, check: () -> Unit = {}): Double {
        require(posts in 2..10801) { "posts $posts" }
        val step = 1.0 / (posts - 1)
        // Columns are the same in every row: source column and weight once
        val col0 = IntArray(posts); val colT = DoubleArray(posts)
        for (c in 0 until posts) {
            val fx = (west + c * step - centerLon) / pixelW
            val x = floor(fx)
            col0[c] = x.coerceIn(-2.0, width + 1.0).toInt(); colT[c] = fx - x
        }
        val line = ByteArray(posts * 2)
        var valid = 0L
        for (r in 0 until posts) {
            if (r % 64 == 0) check()
            val fy = (centerLat - (south + 1 - r * step)) / pixelH
            val y = floor(fy)
            val y0 = y.coerceIn(-2.0, height + 1.0).toInt(); val ty = fy - y
            val top = row(y0); val bottom = row(y0 + 1)
            for (c in 0 until posts) {
                val x0 = col0[c]; val tx = colT[c]
                // Bilinear over the four pixels around the post; pixels without data drop out, the rest is reweighted
                var sum = 0.0; var weight = 0.0
                for (k in 0 until 4) {
                    val rowData = if (k < 2) top else bottom
                    val x = x0 + (k and 1)
                    val w = (if (k and 1 == 0) 1 - tx else tx) * (if (k < 2) 1 - ty else ty)
                    if (rowData == null || x < 0 || x >= width || w <= 0.0) continue
                    val v = rowData[x]
                    if (!v.isNaN()) { sum += v * w; weight += w }
                }
                val h = if (weight > 1e-9) { valid++; (sum / weight).roundToInt().coerceIn(-32767, 32767) } else VOID
                line[2 * c] = (h shr 8).toByte(); line[2 * c + 1] = h.toByte()
            }
            out.write(line)
        }
        return valid.toDouble() / (posts.toLong() * posts)
    }

    // ------------------------------------------------------------------ rows and blocks

    /** Two block rows ("bands") are enough: the output walks the rows from north to south. */
    private val bands = LinkedHashMap<Int, FloatArray>()

    /** Samples of image row [y] (NaN = no data), null outside the image. */
    private fun row(y: Int): FloatArray? {
        if (y < 0 || y >= height) return null
        val band = y / blockH
        val data = bands[band] ?: loadBand(band).also {
            if (bands.size >= 2) bands.remove(bands.keys.first())
            bands[band] = it
        }
        val r = y - band * blockH
        return if (r == 0 && blockH == 1) data else data.copyOfRange(r * width, (r + 1) * width)
    }

    private fun loadBand(band: Int): FloatArray {
        val out = FloatArray(width * blockH)
        for (bx in 0 until blocksAcross) {
            val block = decodeBlock(band * blocksAcross + bx)
            val x0 = bx * blockW
            val w = minOf(blockW, width - x0)
            for (r in 0 until blockH) System.arraycopy(block, r * blockW, out, r * width + x0, w)
        }
        return out
    }

    private fun decodeBlock(index: Int): FloatArray {
        if (index >= offsets.size || index >= counts.size) throw GeoTiffException("block $index missing")
        val rawBytes = blockW * blockH * bytesPerSample
        val off = offsets[index]; val count = counts[index]
        if (off < 0 || count < 0 || off + count > src.size) throw GeoTiffException("block $index outside the file")
        if (count > rawBytes * 2L + 65_536) throw GeoTiffException("block $index too large")
        val packed = ByteArray(count.toInt())
        src.read(off, packed, 0, packed.size)
        val raw = when (compression) {
            1 -> if (packed.size >= rawBytes) packed else throw GeoTiffException("block $index too short")
            5 -> lzw(packed, rawBytes)
            8, 32946 -> inflate(packed, rawBytes)
            else -> throw GeoTiffException("compression $compression")
        }
        return samples(raw)
    }

    private fun samples(raw: ByteArray): FloatArray {
        val out = FloatArray(blockW * blockH)
        val rowBytes = blockW * bytesPerSample
        for (r in 0 until blockH) {
            val o = r * rowBytes
            if (predictor == 3) {
                // Floating-point predictor: bytes differenced along the row, then split into planes, most significant first
                for (i in o + 1 until o + rowBytes) raw[i] = (raw[i] + raw[i - 1]).toByte()
                for (i in 0 until blockW) {
                    var bits = 0
                    for (b in 0 until bytesPerSample) bits = (bits shl 8) or (raw[o + b * blockW + i].toInt() and 0xFF)
                    out[r * blockW + i] = if (bytesPerSample == 4) Float.fromBits(bits) else bits.toShort().toFloat()
                }
            } else {
                var prev = 0
                for (i in 0 until blockW) {
                    val p = o + i * bytesPerSample
                    var v = if (bytesPerSample == 4) {
                        if (little) (raw[p].toInt() and 0xFF) or ((raw[p + 1].toInt() and 0xFF) shl 8) or ((raw[p + 2].toInt() and 0xFF) shl 16) or (raw[p + 3].toInt() shl 24)
                        else (raw[p].toInt() shl 24) or ((raw[p + 1].toInt() and 0xFF) shl 16) or ((raw[p + 2].toInt() and 0xFF) shl 8) or (raw[p + 3].toInt() and 0xFF)
                    } else {
                        if (little) (raw[p].toInt() and 0xFF) or (raw[p + 1].toInt() shl 8) else (raw[p].toInt() shl 8) or (raw[p + 1].toInt() and 0xFF)
                    }
                    if (predictor == 2) { v += prev; if (bytesPerSample == 2) v = v.toShort().toInt(); prev = v }
                    out[r * blockW + i] = if (isFloat) Float.fromBits(v) else v.toFloat()
                }
            }
            for (i in r * blockW until (r + 1) * blockW) {
                val v = out[i]
                if (v.isNaN() || v.isInfinite() || v < MIN_HEIGHT || v > MAX_HEIGHT || (noData != null && v.toDouble() == noData)) out[i] = Float.NaN
            }
        }
        return out
    }

    companion object {
        const val VOID = -32768
        /** Deepest and highest plausible heights (m); everything outside is no data. */
        private const val MIN_HEIGHT = -500f
        private const val MAX_HEIGHT = 9000f
        private const val MAX_SIDE = 16_384
        /** Largest band kept in memory (samples): width × block height. */
        private const val MAX_BAND = 8 * 1024 * 1024

        fun open(src: ByteSource): GeoTiffDem {
            if (src.size < 16) throw GeoTiffException("too short")
            val head = ByteArray(8); src.read(0, head, 0, 8)
            val little = when {
                head[0] == 'I'.code.toByte() && head[1] == 'I'.code.toByte() -> true
                head[0] == 'M'.code.toByte() && head[1] == 'M'.code.toByte() -> false
                else -> throw GeoTiffException("no TIFF")
            }
            val ifd = Ifd(src, little)
            if (ifd.u16(head, 2) != 42) throw GeoTiffException("no classic TIFF")
            ifd.read(ifd.u32(head, 4))

            val width = ifd.int(256); val height = ifd.int(257)
            if (width !in 2..MAX_SIDE || height !in 2..MAX_SIDE) throw GeoTiffException("size $width × $height")
            if ((ifd.ints(277)?.get(0) ?: 1L) != 1L) throw GeoTiffException("more than one band")
            val bits = ifd.int(258)
            val format = ifd.ints(339)?.get(0)?.toInt() ?: 1
            val isFloat = when {
                bits == 32 && format == 3 -> true
                bits == 16 && format == 2 -> false
                else -> throw GeoTiffException("samples $bits bit, format $format")
            }
            val compression = ifd.ints(259)?.get(0)?.toInt() ?: 1
            if (compression !in setOf(1, 5, 8, 32946)) throw GeoTiffException("compression $compression")
            val predictor = ifd.ints(317)?.get(0)?.toInt() ?: 1
            if (predictor !in 1..3 || (predictor == 3 && !isFloat) || (predictor == 2 && isFloat)) throw GeoTiffException("predictor $predictor")

            val tiled = ifd.has(322)
            val blockW = if (tiled) ifd.int(322) else width
            val blockH = if (tiled) ifd.int(323) else (ifd.ints(278)?.get(0) ?: height.toLong()).coerceIn(1, height.toLong()).toInt()
            if (blockW !in 1..MAX_SIDE || blockH !in 1..MAX_SIDE) throw GeoTiffException("block $blockW × $blockH")
            val blocksAcross = (width + blockW - 1) / blockW
            val blocksDown = (height + blockH - 1) / blockH
            if (blockW < width / 4096 || blocksAcross.toLong() * blockW > width + blockW) throw GeoTiffException("block width")
            if (width.toLong() * blockH > MAX_BAND || blocksAcross.toLong() * blockW * blockH > MAX_BAND * 2L) throw GeoTiffException("blocks too large")
            val offsets = ifd.ints(if (tiled) 324 else 273) ?: throw GeoTiffException("no block offsets")
            val counts = ifd.ints(if (tiled) 325 else 279) ?: throw GeoTiffException("no block sizes")
            val blocks = blocksAcross.toLong() * blocksDown
            if (offsets.size < blocks || counts.size < blocks) throw GeoTiffException("blocks missing")

            val scale = ifd.doubles(33550) ?: throw GeoTiffException("no pixel scale")
            val tie = ifd.doubles(33922) ?: throw GeoTiffException("no tie point")
            if (scale.size < 2 || tie.size < 6) throw GeoTiffException("georeference")
            val pw = scale[0]; val ph = scale[1]
            if (!(pw > 1e-6 && pw < 1.0 && ph > 1e-6 && ph < 1.0)) throw GeoTiffException("pixel size $pw × $ph")
            val keys = GeoKeys(ifd.ints(34735))
            if (keys.modelType != 2) throw GeoTiffException("not in lat/lon degrees")
            val half = if (keys.pixelIsPoint) 0.0 else 0.5
            val lon = tie[3] + (half - tie[0]) * pw
            val lat = tie[4] - (half - tie[1]) * ph
            if (!(lon in -181.0..181.0 && lat in -91.0..91.0)) throw GeoTiffException("position $lat, $lon")
            val noData = ifd.ascii(42113)?.trim()?.trimEnd('\u0000')?.toDoubleOrNull()

            return GeoTiffDem(
                src, little, width, height, bits / 8, isFloat, compression, predictor, blockW, blockH,
                offsets, counts, lon, lat, pw, ph, noData,
            )
        }

        /** TIFF LZW (MSB first, early change) into exactly [size] bytes. */
        internal fun lzw(input: ByteArray, size: Int): ByteArray = Lzw(input, size).decode()

        internal fun inflate(input: ByteArray, size: Int): ByteArray {
            val out = ByteArray(size)
            val inf = Inflater()
            try {
                inf.setInput(input)
                var n = 0
                while (n < size) {
                    val k = inf.inflate(out, n, size - n)
                    n += k
                    if (k == 0 && (inf.finished() || inf.needsInput() || inf.needsDictionary())) break
                }
                if (n < size) throw GeoTiffException("Deflate: block too short")
            } catch (e: DataFormatException) {
                throw GeoTiffException("Deflate: ${e.message}")
            } finally {
                inf.end()
            }
            return out
        }
    }

    /** LZW decoder state (fields, not captured locals: this runs millions of times per tile). */
    private class Lzw(private val input: ByteArray, private val size: Int) {
        private val out = ByteArray(size)
        private val prefix = IntArray(4096)
        private val suffix = ByteArray(4096)
        private val first = ByteArray(4096)
        private val length = IntArray(4096)
        private var width = 9
        private var op = 0
        private var buf = 0L
        private var nbits = 0
        private var ip = 0

        private fun code(): Int {
            while (nbits < width) {
                if (ip >= input.size) return EOI
                buf = (buf shl 8) or (input[ip++].toLong() and 0xFF); nbits += 8
            }
            nbits -= width
            return ((buf ushr nbits) and ((1L shl width) - 1)).toInt()
        }

        /** Writes the string of [c] (bytes past [size] are dropped). */
        private fun write(c: Int) {
            var pos = op + length[c] - 1; var k = c
            while (k >= 0) { if (pos < size) out[pos] = suffix[k]; pos--; k = prefix[k] }
            op += length[c]
        }

        fun decode(): ByteArray {
            for (i in 0 until 256) { prefix[i] = -1; suffix[i] = i.toByte(); first[i] = i.toByte(); length[i] = 1 }
            var next = 258; var old = -1
            while (op < size) {
                var c = code()
                if (c == EOI) break
                if (c == CLEAR) {
                    next = 258; width = 9
                    c = code()
                    if (c == EOI) break
                    if (c > 255) throw GeoTiffException("LZW: bad code after clear")
                    write(c); old = c
                    continue
                }
                if (old < 0) throw GeoTiffException("LZW: no clear code at the start")
                val f: Byte
                if (c < next) {
                    write(c); f = first[c]
                } else if (c == next && next < 4096) {
                    f = first[old]
                    write(old); if (op < size) out[op] = f; op++
                } else throw GeoTiffException("LZW: bad code")
                if (next < 4096) {
                    prefix[next] = old; suffix[next] = f; first[next] = first[old]; length[next] = length[old] + 1; next++
                }
                old = c
                // Early change: one code before the table is full, as TIFF writers do
                width = when { next + 1 >= 2048 -> 12; next + 1 >= 1024 -> 11; next + 1 >= 512 -> 10; else -> 9 }
            }
            if (op < size) throw GeoTiffException("LZW: block too short")
            return out
        }

        private companion object {
            const val CLEAR = 256
            const val EOI = 257
        }
    }

    /** The first image directory: tag → type, count, value field. */
    private class Ifd(private val src: ByteSource, private val little: Boolean) {
        private class Entry(val type: Int, val count: Long, val field: ByteArray)
        private val entries = HashMap<Int, Entry>()

        fun u16(b: ByteArray, o: Int) = if (little) (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        else ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
        fun u32(b: ByteArray, o: Int): Long = if (little) (u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16))
        else ((u16(b, o).toLong() shl 16) or u16(b, o + 2).toLong())
        private fun u64(b: ByteArray, o: Int): Long = if (little) (u32(b, o) or (u32(b, o + 4) shl 32)) else ((u32(b, o) shl 32) or u32(b, o + 4))

        fun read(pos: Long) {
            if (pos < 8 || pos + 2 > src.size) throw GeoTiffException("directory outside the file")
            val nb = ByteArray(2); src.read(pos, nb, 0, 2)
            val n = u16(nb, 0)
            if (n !in 1..500) throw GeoTiffException("$n directory entries")
            val b = ByteArray(n * 12); src.read(pos + 2, b, 0, b.size)
            for (i in 0 until n) {
                val o = i * 12
                entries[u16(b, o)] = Entry(u16(b, o + 2), u32(b, o + 4), b.copyOfRange(o + 8, o + 12))
            }
        }

        fun has(tag: Int) = tag in entries

        private fun bytes(e: Entry, unit: Int, maxCount: Long): ByteArray? {
            if (e.count < 1 || e.count > maxCount) return null
            val len = (e.count * unit).toInt()
            if (len <= 4) return e.field
            val off = u32(e.field, 0)
            if (off + len > src.size) throw GeoTiffException("tag data outside the file")
            return ByteArray(len).also { src.read(off, it, 0, len) }
        }

        /** Unsigned integer values (BYTE, SHORT, LONG, LONG8), null if missing or of another type. */
        fun ints(tag: Int): LongArray? {
            val e = entries[tag] ?: return null
            val unit = when (e.type) { 1 -> 1; 3 -> 2; 4 -> 4; 16 -> 8; else -> return null }
            val b = bytes(e, unit, 2_000_000) ?: return null
            return LongArray(e.count.toInt()) { i ->
                when (unit) { 1 -> (b[i].toLong() and 0xFF); 2 -> u16(b, i * 2).toLong(); 4 -> u32(b, i * 4); else -> u64(b, i * 8) }
            }
        }

        fun int(tag: Int): Int {
            val v = ints(tag)?.get(0) ?: throw GeoTiffException("tag $tag missing")
            if (v > Int.MAX_VALUE) throw GeoTiffException("tag $tag too large")
            return v.toInt()
        }

        fun doubles(tag: Int): DoubleArray? {
            val e = entries[tag] ?: return null
            if (e.type != 12) return null
            val b = bytes(e, 8, 64) ?: return null
            return DoubleArray(e.count.toInt()) { Double.fromBits(u64(b, it * 8)) }
        }

        fun ascii(tag: Int): String? {
            val e = entries[tag] ?: return null
            if (e.type != 2) return null
            val b = bytes(e, 1, 256) ?: return null
            return String(b, Charsets.US_ASCII)
        }
    }

    /** The two GeoKeys that matter: model type (2 = geographic) and raster type (2 = pixel is point). */
    private class GeoKeys(dir: LongArray?) {
        var modelType = 0; var pixelIsPoint = false
        init {
            if (dir != null && dir.size >= 4) {
                val n = dir[3].toInt().coerceAtMost((dir.size - 4) / 4)
                for (i in 0 until n) {
                    val o = 4 + i * 4
                    if (dir[o + 1] != 0L) continue // value stored elsewhere: not one of ours
                    when (dir[o].toInt()) {
                        1024 -> modelType = dir[o + 3].toInt()
                        1025 -> pixelIsPoint = dir[o + 3] == 2L
                    }
                }
            }
        }
    }
}
