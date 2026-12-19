package app.northstar.core.mesh

import java.io.ByteArrayOutputStream

/** A protobuf message that cannot be read (cut off, wrong wire type, too deep). */
class ProtoException(message: String) : Exception(message)

/**
 * Minimal protobuf reader – just enough for the Meshtastic messages Northstar reads. The bytes come over the air from
 * anyone on the channel: every length is checked against the buffer, nothing is allocated beyond the input size,
 * unknown fields are skipped.
 */
class ProtoReader(private val buf: ByteArray, private var pos: Int = 0, private val end: Int = buf.size) {
    val atEnd: Boolean get() = pos >= end

    /** Next field: (field number, wire type); call one of the read/skip functions after it. */
    fun tag(): Pair<Int, Int> {
        val t = varint()
        val field = (t ushr 3).toInt()
        if (field <= 0) throw ProtoException("bad field number")
        return field to (t and 7).toInt()
    }

    fun varint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (pos >= end) throw ProtoException("varint cut off")
            val b = buf[pos++].toInt()
            result = result or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
        throw ProtoException("varint too long")
    }

    fun fixed32(): Int {
        if (end - pos < 4) throw ProtoException("fixed32 cut off")
        var v = 0
        for (i in 0 until 4) v = v or ((buf[pos + i].toInt() and 0xff) shl (8 * i))
        pos += 4
        return v
    }

    fun fixed64(): Long {
        if (end - pos < 8) throw ProtoException("fixed64 cut off")
        var v = 0L
        for (i in 0 until 8) v = v or ((buf[pos + i].toLong() and 0xff) shl (8 * i))
        pos += 8
        return v
    }

    /** Length-delimited field as a reader on the same buffer (no copy). */
    fun message(): ProtoReader {
        val n = length()
        val r = ProtoReader(buf, pos, pos + n)
        pos += n
        return r
    }

    fun bytes(): ByteArray {
        val n = length()
        val b = buf.copyOfRange(pos, pos + n)
        pos += n
        return b
    }

    fun string(): String = String(bytes(), Charsets.UTF_8)

    fun skip(wireType: Int) {
        when (wireType) {
            WIRE_VARINT -> varint()
            WIRE_FIXED64 -> { if (end - pos < 8) throw ProtoException("cut off"); pos += 8 }
            WIRE_LEN -> { val n = length(); pos += n }
            WIRE_FIXED32 -> { if (end - pos < 4) throw ProtoException("cut off"); pos += 4 }
            else -> throw ProtoException("unsupported wire type $wireType")
        }
    }

    private fun length(): Int {
        val n = varint()
        if (n < 0 || n > end - pos) throw ProtoException("length $n beyond the message")
        return n.toInt()
    }

    companion object {
        const val WIRE_VARINT = 0
        const val WIRE_FIXED64 = 1
        const val WIRE_LEN = 2
        const val WIRE_FIXED32 = 5
    }
}

/** Minimal protobuf writer for the few messages Northstar sends. */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun varint(field: Int, value: Long): ProtoWriter { tag(field, ProtoReader.WIRE_VARINT); rawVarint(value); return this }

    fun fixed32(field: Int, value: Int): ProtoWriter {
        tag(field, ProtoReader.WIRE_FIXED32)
        for (i in 0 until 4) out.write((value ushr (8 * i)) and 0xff)
        return this
    }

    fun bytes(field: Int, value: ByteArray): ProtoWriter {
        tag(field, ProtoReader.WIRE_LEN); rawVarint(value.size.toLong()); out.write(value); return this
    }

    fun string(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun message(field: Int, value: ProtoWriter) = bytes(field, value.toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun tag(field: Int, wire: Int) = rawVarint(((field shl 3) or wire).toLong())

    private fun rawVarint(v: Long) {
        var x = v
        while (true) {
            if (x and 0x7fL.inv() == 0L) { out.write(x.toInt()); return }
            out.write(((x and 0x7f) or 0x80).toInt())
            x = x ushr 7
        }
    }
}
