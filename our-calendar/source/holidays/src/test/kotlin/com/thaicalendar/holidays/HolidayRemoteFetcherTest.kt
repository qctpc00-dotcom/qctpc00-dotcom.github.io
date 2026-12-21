package com.thaicalendar.holidays

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidayRemoteFetcherTest {

    @Test
    fun publicFetcherEnforcesHttpsOnly() {
        val fetcher = HttpUrlConnectionHolidayFetcher()

        assertTrue(fetcher.fetch("http://example.com/calendar-data.json", null) is RemoteFetchResponse.InvalidUrl)
        assertTrue(fetcher.fetch("http://127.0.0.1:8080/calendar-data.json", null) is RemoteFetchResponse.InvalidUrl)
        assertTrue(fetcher.fetch("file:///etc/passwd", null) is RemoteFetchResponse.InvalidUrl)
        assertTrue(fetcher.fetch("not a url", null) is RemoteFetchResponse.InvalidUrl)
        assertTrue(fetcher.fetch("https://example.com:70000/calendar-data.json", null) is RemoteFetchResponse.InvalidUrl)
    }

    @Test
    fun handlesAllowedRelativeRedirectLoopMissingLocationControlCharEtagAndInvalidUtf8() {
        var receivedEtagAtTarget: String? = "UNSET"
        var receivedEtagAtControlCheck: String? = "UNSET"

        withHttpServer { server, baseUrl ->
            server.createContext("/redirect-start") { exchange ->
                exchange.responseHeaders.add("Location", "/redirect-target")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.createContext("/redirect-target") { exchange ->
                receivedEtagAtTarget = exchange.requestHeaders.getFirst("If-None-Match")
                val bytes = """{"ok":true}""".toByteArray(StandardCharsets.UTF_8)
                exchange.responseHeaders.add("ETag", "\"target-etag\"")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.createContext("/redirect-loop") { exchange ->
                exchange.responseHeaders.add("Location", "/redirect-loop")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.createContext("/redirect-no-location") { exchange ->
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.createContext("/echo-etag") { exchange ->
                receivedEtagAtControlCheck = exchange.requestHeaders.getFirst("If-None-Match")
                val bytes = """{"ok":true}""".toByteArray(StandardCharsets.UTF_8)
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.createContext("/bad-utf8") { exchange ->
                val raw = byteArrayOf(0x7B, 0xFF.toByte(), 0xFE.toByte(), 0x7D)
                exchange.sendResponseHeaders(200, raw.size.toLong())
                exchange.responseBody.use { it.write(raw) }
            }

            val fetcher = testFetcher()

            // Valid relative redirect forwards If-None-Match
            val redirectOk = fetcher.fetch("$baseUrl/redirect-start", "\"client-etag\"")
            assertTrue(redirectOk is RemoteFetchResponse.Success)
            assertEquals("\"client-etag\"", receivedEtagAtTarget)
            assertEquals("\"target-etag\"", (redirectOk as RemoteFetchResponse.Success).etag)

            // Redirect loop exceeding MAX_REDIRECTS returns HttpError
            val loopResp = fetcher.fetch("$baseUrl/redirect-loop", null)
            assertTrue(loopResp is RemoteFetchResponse.HttpError)
            assertEquals(302, (loopResp as RemoteFetchResponse.HttpError).statusCode)

            // Redirect without Location header returns HttpError
            val noLocResp = fetcher.fetch("$baseUrl/redirect-no-location", null)
            assertTrue(noLocResp is RemoteFetchResponse.HttpError)
            assertEquals(302, (noLocResp as RemoteFetchResponse.HttpError).statusCode)

            // ETag containing CR/LF is NOT sent in If-None-Match
            val controlResp = fetcher.fetch("$baseUrl/echo-etag", "\"bad\r\nX-Injected: 1\"")
            assertTrue(controlResp is RemoteFetchResponse.Success)
            assertNull(receivedEtagAtControlCheck)

            // Invalid UTF-8 bytes yield replacement marker rejected by HolidayJsonCodec
            val badUtf8Resp = fetcher.fetch("$baseUrl/bad-utf8", null)
            assertTrue(badUtf8Resp is RemoteFetchResponse.Success)
            badUtf8Resp as RemoteFetchResponse.Success
            assertNull(badUtf8Resp.etag)
            assertThrows(HolidayJsonException::class.java) {
                HolidayJsonCodec.decodeCatalog(badUtf8Resp.body)
            }
        }
    }

    @Test
    fun handles200WithEtagAnd304NotModified() {
        val payload = """{"schemaVersion":1,"note":"วันหยุด"}"""
        val etag = "\"v1-2026\""

        withHttpServer { server, baseUrl ->
            server.createContext("/data.json") { exchange ->
                val ifNoneMatch = exchange.requestHeaders.getFirst("If-None-Match")
                if (ifNoneMatch == etag) {
                    exchange.responseHeaders.add("ETag", etag)
                    exchange.sendResponseHeaders(304, -1)
                    exchange.close()
                } else {
                    val bytes = payload.toByteArray(StandardCharsets.UTF_8)
                    exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                    exchange.responseHeaders.add("ETag", etag)
                    exchange.sendResponseHeaders(200, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
            }

            val fetcher = testFetcher()
            val first = fetcher.fetch("$baseUrl/data.json", null)
            assertTrue(first is RemoteFetchResponse.Success)
            first as RemoteFetchResponse.Success
            assertEquals(payload, first.body)
            assertEquals(etag, first.etag)

            val second = fetcher.fetch("$baseUrl/data.json", first.etag)
            assertTrue(second is RemoteFetchResponse.NotModified)
            assertEquals(etag, (second as RemoteFetchResponse.NotModified).etag)
        }
    }

    @Test
    fun rejectsPayloadsExceedingMaxBytesBothDeclaredAndChunked() {
        val limit = 1024
        val oversized = "a".repeat(limit + 1).toByteArray(StandardCharsets.UTF_8)

        withHttpServer { server, baseUrl ->
            server.createContext("/declared-large") { exchange ->
                exchange.sendResponseHeaders(200, oversized.size.toLong())
                exchange.responseBody.use { it.write(oversized) }
            }
            server.createContext("/chunked-large") { exchange ->
                // 0 tells HttpServer to use chunked transfer encoding (no Content-Length)
                exchange.sendResponseHeaders(200, 0)
                exchange.responseBody.use { it.write(oversized) }
            }

            val fetcher = testFetcher(maxBytes = limit)
            val declaredResp = fetcher.fetch("$baseUrl/declared-large", null)
            assertTrue(declaredResp is RemoteFetchResponse.PayloadTooLarge)

            val chunkedResp = fetcher.fetch("$baseUrl/chunked-large", null)
            assertTrue(chunkedResp is RemoteFetchResponse.PayloadTooLarge)
        }
    }

    @Test
    fun handlesHttpErrorsReadTimeoutOfflineAndBlockedRedirect() {
        withHttpServer { server, baseUrl ->
            server.createContext("/missing") { exchange ->
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
            }
            server.createContext("/server-error") { exchange ->
                exchange.sendResponseHeaders(500, -1)
                exchange.close()
            }
            server.createContext("/slow") { exchange ->
                try {
                    Thread.sleep(500)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                val bytes = "{}".toByteArray(StandardCharsets.UTF_8)
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.createContext("/bad-redirect") { exchange ->
                exchange.responseHeaders.add("Location", "http://example.com/downgrade.json")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }

            val fetcher = testFetcher(readTimeoutMs = 150)

            val notFound = fetcher.fetch("$baseUrl/missing", null)
            assertTrue(notFound is RemoteFetchResponse.HttpError)
            assertEquals(404, (notFound as RemoteFetchResponse.HttpError).statusCode)

            val err500 = fetcher.fetch("$baseUrl/server-error", null)
            assertTrue(err500 is RemoteFetchResponse.HttpError)
            assertEquals(500, (err500 as RemoteFetchResponse.HttpError).statusCode)

            val timedOut = fetcher.fetch("$baseUrl/slow", null)
            assertTrue("Expected Offline on timeout, got $timedOut", timedOut is RemoteFetchResponse.Offline)

            val blockedRedirect = fetcher.fetch("$baseUrl/bad-redirect", null)
            assertTrue(
                "Expected InvalidUrl on non-HTTPS external redirect, got $blockedRedirect",
                blockedRedirect is RemoteFetchResponse.InvalidUrl,
            )
        }

        // Closed local port simulates connection refused / offline
        val closedPort = ServerSocket(0).use { it.localPort }
        val offlineResp = testFetcher(connectTimeoutMs = 500, readTimeoutMs = 500)
            .fetch("http://127.0.0.1:$closedPort/data.json", null)
        assertTrue(offlineResp is RemoteFetchResponse.Offline)
    }

    private fun testFetcher(
        connectTimeoutMs: Int = 2_000,
        readTimeoutMs: Int = 2_000,
        maxBytes: Int = HttpUrlConnectionHolidayFetcher.DEFAULT_MAX_BYTES,
    ): HttpUrlConnectionHolidayFetcher = HttpUrlConnectionHolidayFetcher(
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        maxBytes = maxBytes,
        allowLoopbackHttpForTests = true,
    )

    private fun withHttpServer(block: (HttpServer, String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            block(server, baseUrl)
        } finally {
            server.stop(0)
            executor.shutdownNow()
        }
    }
}
