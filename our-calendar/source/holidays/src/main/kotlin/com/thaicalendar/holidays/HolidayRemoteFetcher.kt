package com.thaicalendar.holidays

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URI
import java.net.URISyntaxException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** ผลลัพธ์ระดับการเชื่อมต่อ HTTP สำหรับดึงไฟล์ JSON วันหยุด */
sealed interface RemoteFetchResponse {
    data class Success(
        val body: String,
        val etag: String?,
    ) : RemoteFetchResponse

    data class NotModified(
        val etag: String?,
    ) : RemoteFetchResponse

    data class Offline(
        val reason: String,
    ) : RemoteFetchResponse

    data class HttpError(
        val statusCode: Int,
        val message: String,
    ) : RemoteFetchResponse

    data class PayloadTooLarge(
        val maxBytes: Int,
    ) : RemoteFetchResponse

    data class InvalidUrl(
        val reason: String,
    ) : RemoteFetchResponse
}

/** อินเทอร์เฟซสำหรับดึงข้อมูลจากปลายทางระยะไกล (ฉีดตัวจำลองได้ใน unit test) */
fun interface HolidayRemoteFetcher {
    fun fetch(url: String, etag: String?): RemoteFetchResponse
}

/**
 * ตัวดึงไฟล์ JSON ผ่าน [HttpURLConnection] มาตรฐานของ JVM (ไม่พึ่ง Google Play Services):
 * - บังคับ HTTPS เท่านั้น (รวมถึงทุก hop ของ redirect) และตรวจพอร์ตให้อยู่ในช่วง 1..65535
 * - รองรับ `ETag` / `If-None-Match` (HTTP 304) พร้อมกรองอักขระควบคุม CR/LF
 * - กำหนด connect/read timeout ≤ 10 วินาที
 * - จำกัดขนาดข้อมูลตอบกลับ ≤ 512 KB ทั้งจาก `Content-Length` และระหว่างอ่านสตรีม
 */
class HttpUrlConnectionHolidayFetcher internal constructor(
    private val connectTimeoutMs: Int,
    private val readTimeoutMs: Int,
    private val maxBytes: Int,
    private val allowLoopbackHttpForTests: Boolean,
) : HolidayRemoteFetcher {

    constructor(
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        maxBytes: Int = DEFAULT_MAX_BYTES,
    ) : this(
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        maxBytes = maxBytes,
        allowLoopbackHttpForTests = false,
    )

    init {
        require(connectTimeoutMs in 1..MAX_ALLOWED_TIMEOUT_MS) {
            "connectTimeoutMs must be in 1..$MAX_ALLOWED_TIMEOUT_MS, got $connectTimeoutMs"
        }
        require(readTimeoutMs in 1..MAX_ALLOWED_TIMEOUT_MS) {
            "readTimeoutMs must be in 1..$MAX_ALLOWED_TIMEOUT_MS, got $readTimeoutMs"
        }
        require(maxBytes in 1..DEFAULT_MAX_BYTES) {
            "maxBytes must be in 1..$DEFAULT_MAX_BYTES, got $maxBytes"
        }
    }

    override fun fetch(url: String, etag: String?): RemoteFetchResponse {
        var currentUri = parseAndValidateUri(url)
            ?: return RemoteFetchResponse.InvalidUrl("Only HTTPS URLs with a valid host and port are allowed: $url")
        val safeEtag = etag?.takeIf { it.isNotBlank() && !hasControlChars(it) }

        var redirects = 0
        while (true) {
            val connection = try {
                currentUri.toURL().openConnection() as? HttpURLConnection
                    ?: return RemoteFetchResponse.InvalidUrl("URL is not an HTTP(S) connection: $currentUri")
            } catch (e: MalformedURLException) {
                return RemoteFetchResponse.InvalidUrl(e.message ?: "Malformed URL")
            } catch (e: IllegalArgumentException) {
                return RemoteFetchResponse.InvalidUrl(e.message ?: "Invalid URL")
            } catch (e: SecurityException) {
                return RemoteFetchResponse.Offline(formatError(e))
            } catch (e: IOException) {
                return RemoteFetchResponse.Offline(formatError(e))
            }

            try {
                connection.requestMethod = "GET"
                connection.instanceFollowRedirects = false
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.useCaches = false
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (safeEtag != null) {
                    connection.setRequestProperty("If-None-Match", safeEtag)
                }

                val statusCode = connection.responseCode
                val responseEtag = connection.getHeaderField("ETag")
                    ?.takeIf { it.isNotBlank() && !hasControlChars(it) }

                when (statusCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val declaredLength = connection.contentLengthLong
                        if (declaredLength > maxBytes.toLong()) {
                            return RemoteFetchResponse.PayloadTooLarge(maxBytes)
                        }
                        val bodyBytes = readBoundedBytes(connection)
                            ?: return RemoteFetchResponse.PayloadTooLarge(maxBytes)
                        val body = decodeUtf8OrReplacementMarker(bodyBytes)
                        return RemoteFetchResponse.Success(
                            body = body,
                            etag = if (body == "\uFFFD") null else responseEtag,
                        )
                    }

                    HttpURLConnection.HTTP_NOT_MODIFIED -> {
                        return RemoteFetchResponse.NotModified(etag = responseEtag ?: safeEtag)
                    }

                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    HTTP_TEMPORARY_REDIRECT,
                    HTTP_PERMANENT_REDIRECT,
                    -> {
                        val location = connection.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                            ?: return RemoteFetchResponse.HttpError(statusCode, "Redirect without Location header")
                        if (redirects >= MAX_REDIRECTS) {
                            return RemoteFetchResponse.HttpError(statusCode, "Too many redirects (>$MAX_REDIRECTS)")
                        }
                        val nextUri = try {
                            currentUri.resolve(location)
                        } catch (_: IllegalArgumentException) {
                            return RemoteFetchResponse.InvalidUrl("Malformed redirect Location: $location")
                        }
                        if (!isAllowedUri(nextUri)) {
                            return RemoteFetchResponse.InvalidUrl("Redirect to disallowed URL blocked: $nextUri")
                        }
                        currentUri = nextUri
                        redirects++
                    }

                    else -> {
                        drainErrorStream(connection)
                        val message = connection.responseMessage ?: "HTTP $statusCode"
                        return RemoteFetchResponse.HttpError(statusCode = statusCode, message = message)
                    }
                }
            } catch (e: MalformedURLException) {
                return RemoteFetchResponse.InvalidUrl(e.message ?: "Malformed URL")
            } catch (e: IllegalArgumentException) {
                return RemoteFetchResponse.InvalidUrl(e.message ?: "Invalid URL")
            } catch (e: SecurityException) {
                return RemoteFetchResponse.Offline(formatError(e))
            } catch (e: IOException) {
                return RemoteFetchResponse.Offline(formatError(e))
            } finally {
                connection.disconnect()
            }
        }
    }

    /**
     * ถอดรหัส UTF-8 แบบเข้มงวด (`CodingErrorAction.REPORT`);
     * หากพบไบต์ UTF-8 เสีย คืน `"\uFFFD"` เพื่อให้ [HolidayJsonCodec.decodeCatalog] ปฏิเสธเป็น `InvalidPayload`
     * โดยไม่ต้องเพิ่ม variant ใหม่ใน public API [RemoteFetchResponse]
     */
    private fun decodeUtf8OrReplacementMarker(bytes: ByteArray): String {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            "\uFFFD"
        }
    }

    private fun readBoundedBytes(connection: HttpURLConnection): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(READ_BUFFER_BYTES)
        var total = 0
        connection.inputStream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    return null
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toByteArray()
    }

    private fun drainErrorStream(connection: HttpURLConnection) {
        runCatching {
            connection.errorStream?.use { stream ->
                val buffer = ByteArray(1024)
                var drained = 0
                while (drained < 4096) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    drained += read
                }
            }
        }
    }

    private fun parseAndValidateUri(rawUrl: String): URI? {
        val uri = try {
            URI(rawUrl.trim())
        } catch (_: URISyntaxException) {
            return null
        }
        return if (isAllowedUri(uri)) uri else null
    }

    private fun isAllowedUri(uri: URI): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
        val port = uri.port
        if (port != -1 && port !in 1..65535) return false
        if (scheme == "https") return true
        if (allowLoopbackHttpForTests && scheme == "http" && host in LOOPBACK_HOSTS) return true
        return false
    }

    private fun hasControlChars(value: String): Boolean =
        value.any { it.code < 0x20 || it.code == 0x7F }

    private fun formatError(e: Exception): String =
        "${e.javaClass.simpleName}: ${e.message ?: "network error"}"

    companion object {
        const val DEFAULT_REMOTE_URL: String =
            "https://raw.githubusercontent.com/somboonsrs/thai-calendar-data/main/v1/calendar-data.json"
        const val DEFAULT_CONNECT_TIMEOUT_MS: Int = 10_000
        const val DEFAULT_READ_TIMEOUT_MS: Int = 10_000
        const val MAX_ALLOWED_TIMEOUT_MS: Int = 10_000
        const val DEFAULT_MAX_BYTES: Int = 512 * 1024
        private const val READ_BUFFER_BYTES: Int = 8192
        private const val MAX_REDIRECTS: Int = 3
        private const val HTTP_TEMPORARY_REDIRECT: Int = 307
        private const val HTTP_PERMANENT_REDIRECT: Int = 308
        private const val USER_AGENT: String = "ThaiCalendar-Holidays/1"
        private val LOOPBACK_HOSTS: Set<String> = setOf("127.0.0.1", "localhost", "::1", "[::1]")
    }
}
