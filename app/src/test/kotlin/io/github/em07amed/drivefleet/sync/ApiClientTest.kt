package io.github.em07amed.drivefleet.sync

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.GzipSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun api() = ApiClient(server.url("/api/v1").toString())

    private fun err(status: Int, error: String, message: String) =
        "{\"timestamp\":\"2026-12-19T20:00:00Z\",\"status\":$status,\"error\":\"$error\",\"message\":\"$message\",\"fieldErrors\":{}}"

    @Test fun mapsStatusCodes() {
        assertEquals(Outcome.Sent("{\"accepted\":true,\"duplicate\":true}", duplicate = true), ApiClient.outcome(202, "{\"accepted\":true,\"duplicate\":true}"))
        assertEquals(Outcome.Unauthorized, ApiClient.outcome(401, ""))
        assertEquals(Outcome.Disabled, ApiClient.outcome(403, err(403, "Forbidden", "DRIVER_DISABLED")))
        assertEquals(Outcome.Rejected(403, "NOT_YOURS"), ApiClient.outcome(403, err(403, "Forbidden", "NOT_YOURS")))
        assertEquals(Outcome.Rejected(422, "OUTSIDE_SHIFT"), ApiClient.outcome(422, err(422, "Unprocessable Entity", "OUTSIDE_SHIFT")))
        assertEquals(Outcome.Rejected(401, "ACCOUNT_LOCKED"), ApiClient.outcome(401, err(401, "Unauthorized", "ACCOUNT_LOCKED")))
        assertEquals(Outcome.Rejected(429, "TOO_MANY_ATTEMPTS"), ApiClient.outcome(429, err(429, "Too Many Requests", "TOO_MANY_ATTEMPTS")))
        assertTrue(ApiClient.outcome(503, "") is Outcome.RetryLater)
        assertTrue(ApiClient.outcome(429, "") is Outcome.RetryLater)
    }

    @Test fun sendsTheTokenAndPath() {
        server.enqueue(MockResponse().setResponseCode(202).setBody("{\"accepted\":true}"))
        val o = api().call("POST", "/heartbeat", "{}", "tok")
        assertTrue(o is Outcome.Sent)
        val req = server.takeRequest()
        assertEquals("/api/v1/heartbeat", req.path)
        assertEquals("Bearer tok", req.getHeader("Authorization"))
    }

    @Test fun gzipsBigBodies() {
        server.enqueue(MockResponse().setResponseCode(202))
        val big = "{\"x\":\"" + "a".repeat(5_000) + "\"}"
        api().call("POST", "/telemetry/batch", big, "tok")
        val req = server.takeRequest()
        assertEquals("gzip", req.getHeader("Content-Encoding"))
        val plain = Buffer().also { it.writeAll(GzipSource(req.body)) }.readUtf8()
        assertEquals(big, plain)
    }

    @Test fun noServerMeansRetryLater() {
        assertTrue(ApiClient("").call("GET", "/me/config", null, null) is Outcome.RetryLater)
    }
}
