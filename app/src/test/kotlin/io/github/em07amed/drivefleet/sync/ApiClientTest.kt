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

    @Test fun mapsStatusCodes() {
        assertEquals(Outcome.Sent("{\"accepted\":true,\"duplicate\":true}", duplicate = true), ApiClient.outcome(202, "{\"accepted\":true,\"duplicate\":true}"))
        assertEquals(Outcome.Unauthorized, ApiClient.outcome(401, ""))
        assertEquals(Outcome.Disabled, ApiClient.outcome(403, "{\"error\":\"driver_disabled\"}"))
        assertEquals(Outcome.Rejected(403, "forbidden"), ApiClient.outcome(403, "{\"error\":\"forbidden\"}"))
        assertEquals(Outcome.Rejected(422, "outside_shift"), ApiClient.outcome(422, "{\"error\":\"outside_shift\"}"))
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
