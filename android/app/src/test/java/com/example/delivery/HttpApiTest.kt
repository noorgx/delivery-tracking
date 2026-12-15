package com.example.delivery

import com.example.delivery.data.EventDto
import com.example.delivery.data.HttpApi
import com.example.delivery.data.Unauthorized
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class HttpApiTest {
    private val server = MockWebServer()
    @Before fun start() = server.start()
    @After fun stop() = server.close()

    @Test fun `sends the bearer token and the event batch as JSON`() = runTest {
        server.enqueue(MockResponse.Builder().body("""[{"eventId":"e1","result":"applied"}]""").build())
        val api = HttpApi(server.url("").toString().trimEnd('/')) { "tok-1" }
        val r = api.events(listOf(EventDto("e1", "job-1", "picked_up", "2026-12-15T09:00:00Z")))
        assertEquals("applied", r.single().result)
        val req = server.takeRequest()
        assertEquals("Bearer tok-1", req.headers["Authorization"])
        assertTrue(req.body!!.utf8().contains("\"eventId\":\"e1\""))
    }

    @Test fun `401 asks for sign-in, 5xx is retryable`() = runTest {
        server.enqueue(MockResponse.Builder().code(401).build())
        server.enqueue(MockResponse.Builder().code(503).build())
        val api = HttpApi(server.url("").toString().trimEnd('/')) { "expired" }
        assertTrue(runCatching { api.jobs(null) }.exceptionOrNull() is Unauthorized)
        val e = runCatching { api.jobs(null) }.exceptionOrNull()
        assertTrue(e is IOException && e !is Unauthorized)
    }
}
