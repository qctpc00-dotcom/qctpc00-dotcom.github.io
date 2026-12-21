package com.thaicalendar.ink

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PointsCodecTest {

    @Test
    fun goldenVectorsEncodeAndDecodeByteForByte() {
        val text = requireNotNull(
            javaClass.getResourceAsStream("/golden/points-codec-golden.json")
        ) { "Missing golden/points-codec-golden.json" }.bufferedReader().use { it.readText() }
        val root = Json.parseToJsonElement(text).jsonObject

        for (caseEl in root["cases"]!!.jsonArray) {
            val c = caseEl.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val points = c["points"]!!.jsonArray.map { pEl ->
                val p = pEl.jsonObject
                StrokePoint(
                    x = p["x"]!!.jsonPrimitive.int,
                    y = p["y"]!!.jsonPrimitive.int,
                    p = p["p"]!!.jsonPrimitive.int,
                    t = p["t"]!!.jsonPrimitive.int,
                )
            }
            val expectedBytes = hexToBytes(c["hex"]!!.jsonPrimitive.content)

            val encoded = PointsCodec.encode(points)
            assertArrayEquals("$name: encoded bytes", expectedBytes, encoded)
            assertEquals("$name: decoded points", points, PointsCodec.decode(encoded))
        }
    }

    @Test
    fun roundTripsExtremeCoordinatesAndLargeStroke() {
        val points = listOf(
            StrokePoint(x = Int.MIN_VALUE / 2, y = Int.MAX_VALUE / 2, p = 0, t = 0),
            StrokePoint(x = Int.MAX_VALUE / 2, y = Int.MIN_VALUE / 2, p = 1000, t = 1_000_000),
            StrokePoint(x = 0, y = 0, p = 500, t = 1_000_000),
        )
        val blob = PointsCodec.encode(points)
        assertEquals(PointsCodec.BLOB_VERSION_1, blob[0])
        assertEquals(points, PointsCodec.decode(blob))
    }

    @Test
    fun rejectsEmptyPointsAndMalformedBlobs() {
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.encode(emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.decode(byteArrayOf())
        }
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.decode(byteArrayOf(1)) // version byte only, 0 points
        }
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.decode(byteArrayOf(2, 0, 0, 0, 0)) // unknown version 2
        }
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.decode(byteArrayOf(1, 0, 0)) // truncated tuple
        }
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.decode(byteArrayOf(1, 0x80.toByte())) // truncated varint
        }
    }

    @Test
    fun rejectsDecreasingTimestampOnEncode() {
        val bad = listOf(
            StrokePoint(x = 0, y = 0, p = 500, t = 10),
            StrokePoint(x = 5, y = 5, p = 500, t = 9),
        )
        assertThrows(IllegalArgumentException::class.java) {
            PointsCodec.encode(bad)
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0)
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
