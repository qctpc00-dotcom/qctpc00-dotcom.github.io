package com.thaicalendar.ink

import java.io.ByteArrayOutputStream

/**
 * Binary codec for `strokes.points` BLOB (version 1).
 *
 * Format:
 * - Byte 0: format version = `0x01`
 * - Followed by 1 or more points, each encoded as 4 unsigned LEB128 varints of zigzag-encoded signed deltas
 *   `(dx, dy, dp, dt)` relative to the previous point (initial reference `(0, 0, 0, 0)`).
 */
object PointsCodec {
    const val BLOB_VERSION_1: Byte = 1

    fun encode(points: List<StrokePoint>): ByteArray {
        require(points.isNotEmpty()) { "Cannot encode empty points list" }
        val out = ByteArrayOutputStream(1 + points.size * 6)
        out.write(BLOB_VERSION_1.toInt())

        var prevX = 0L
        var prevY = 0L
        var prevP = 0L
        var prevT = 0L

        for (i in points.indices) {
            val pt = points[i]
            if (i > 0) {
                require(pt.t.toLong() >= prevT) {
                    "Point timestamps must be non-decreasing at index $i: ${pt.t} < $prevT"
                }
            }
            writeVarInt(out, encodeZigZag(pt.x.toLong() - prevX))
            writeVarInt(out, encodeZigZag(pt.y.toLong() - prevY))
            writeVarInt(out, encodeZigZag(pt.p.toLong() - prevP))
            writeVarInt(out, encodeZigZag(pt.t.toLong() - prevT))

            prevX = pt.x.toLong()
            prevY = pt.y.toLong()
            prevP = pt.p.toLong()
            prevT = pt.t.toLong()
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): List<StrokePoint> {
        require(bytes.isNotEmpty()) { "Points blob is empty" }
        val version = bytes[0]
        require(version == BLOB_VERSION_1) {
            "Unsupported points blob version: ${version.toInt() and 0xFF}"
        }
        require(bytes.size > 1) { "Points blob contains no points" }

        val reader = VarIntReader(bytes, startOffset = 1)
        val result = ArrayList<StrokePoint>(maxOf(1, (bytes.size - 1) / 4))

        var prevX = 0L
        var prevY = 0L
        var prevP = 0L
        var prevT = 0L

        while (reader.hasRemaining()) {
            val dx = decodeZigZag(reader.readVarInt())
            val dy = decodeZigZag(reader.readVarInt())
            val dp = decodeZigZag(reader.readVarInt())
            val dt = decodeZigZag(reader.readVarInt())

            val x = prevX + dx
            val y = prevY + dy
            val p = prevP + dp
            val t = prevT + dt

            require(x in Int.MIN_VALUE..Int.MAX_VALUE) { "Decoded x out of Int range: $x" }
            require(y in Int.MIN_VALUE..Int.MAX_VALUE) { "Decoded y out of Int range: $y" }
            require(p in InkFormat.MIN_PRESSURE..InkFormat.MAX_PRESSURE) { "Decoded pressure out of range: $p" }
            require(t in 0..Int.MAX_VALUE) { "Decoded timestamp out of range: $t" }
            if (result.isNotEmpty()) {
                require(t >= prevT) { "Decoded timestamp decreased: $t < $prevT" }
            }

            result.add(StrokePoint(x = x.toInt(), y = y.toInt(), p = p.toInt(), t = t.toInt()))
            prevX = x
            prevY = y
            prevP = p
            prevT = t
        }

        require(result.isNotEmpty()) { "Points blob decoded to 0 points" }
        return result
    }

    internal fun encodeZigZag(value: Long): ULong =
        ((value shl 1) xor (value shr 63)).toULong()

    internal fun decodeZigZag(encoded: ULong): Long =
        (encoded shr 1).toLong() xor -(encoded and 1UL).toLong()

    private fun writeVarInt(out: ByteArrayOutputStream, value: ULong) {
        var v = value
        while (v >= 0x80UL) {
            out.write(((v and 0x7FUL) or 0x80UL).toInt())
            v = v shr 7
        }
        out.write(v.toInt())
    }

    private class VarIntReader(
        private val bytes: ByteArray,
        startOffset: Int,
    ) {
        private var offset: Int = startOffset

        fun hasRemaining(): Boolean = offset < bytes.size

        fun readVarInt(): ULong {
            var result = 0UL
            var shift = 0
            while (true) {
                require(offset < bytes.size) { "Truncated varint in points blob" }
                val b = bytes[offset++].toInt() and 0xFF
                require(shift < 64) { "Varint overflow in points blob" }
                if (shift == 63 && (b and 0xFE) != 0) {
                    throw IllegalArgumentException("Varint exceeds 64 bits in points blob")
                }
                result = result or ((b and 0x7F).toULong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
        }
    }
}
