package delivery

import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import org.testcontainers.containers.PostgreSQLContainer
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApiTest {
    private lateinit var pg: PostgreSQLContainer<*>
    private lateinit var deps: Deps
    private val photos = MemoryPhotoStore()

    @BeforeTest fun up() {
        pg = PostgreSQLContainer("postgres:17-alpine").withDatabaseName("delivery").also { it.start() }
        deps = Deps(dataSource(pg.jdbcUrl, pg.username, pg.password), photos, Live(), "test-secret", "dispatch-test")
    }
    @AfterTest fun down() = pg.stop()

    private fun ApplicationTestBuilder.json() = createClient { install(ContentNegotiation) { json() }; install(WebSockets) }
    private suspend fun ApplicationTestBuilder.login(id: String = "drv-amir", pin: String = "1234"): String =
        json().post("/auth/login") { contentType(ContentType.Application.Json); setBody(Login(id, pin)) }.body<Token>().token
    private fun ev(job: String, type: String, at: Instant, photo: String? = null, id: String = UUID.randomUUID().toString()) = JobEvent(id, job, type, at.toString(), 53.48, -2.23, null, photo)
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)

    @Test fun `login checks the PIN and sync is incremental per driver`() = testApplication {
        application { module(deps) }
        val c = json()
        assertEquals(HttpStatusCode.Unauthorized, c.post("/auth/login") { contentType(ContentType.Application.Json); setBody(Login("drv-amir", "0000")) }.status)
        val t = login()
        val first = c.get("/driver/jobs") { bearerAuth(t) }.body<JobPage>()
        assertEquals(listOf("job-1001", "job-1002", "job-1003"), first.jobs.map { it.id }.sorted())
        assertEquals(0, c.get("/driver/jobs?since=${first.cursor}") { bearerAuth(t) }.body<JobPage>().jobs.size)
        c.post("/driver/events") { bearerAuth(t); contentType(ContentType.Application.Json); setBody(listOf(ev("job-1001", "picked_up", Instant.now()))) }
        val delta = c.get("/driver/jobs?since=${first.cursor}") { bearerAuth(t) }.body<JobPage>()
        assertEquals(listOf("job-1001"), delta.jobs.map { it.id })
        assertEquals("picked_up", delta.jobs[0].status)
        assertEquals(HttpStatusCode.Unauthorized, c.get("/driver/jobs").status)
    }

    @Test fun `offline batch - duplicates, out of order, illegal transitions and missing proof`() = testApplication {
        application { module(deps) }
        val c = json(); val t = login()
        val t0 = Instant.now().minusSeconds(600)
        val pick = ev("job-1002", "picked_up", t0)
        val res = c.post("/driver/events") { bearerAuth(t); contentType(ContentType.Application.Json)
            setBody(listOf(ev("job-1002", "delivered", t0.plusSeconds(60)), pick, pick, ev("job-2001", "picked_up", t0), ev("job-1003", "delivered", t0))) }
            .body<List<EventResult>>()
        // Sorted by event time: the pick-up applies first, its copy in the same batch is a duplicate, then delivered is checked.
        assertEquals(listOf("applied", "duplicate"), res.filter { it.eventId == pick.eventId }.map { it.result })
        val results = res.map { it.result }
        assertTrue(results.any { it == "rejected:proof-of-delivery photo missing" })   // delivered without a photo
        assertTrue(results.any { it == "rejected:no such job for this driver" })       // Bea's job
        assertTrue(results.any { it == "rejected:assigned -> delivered not allowed" })
        val again = c.post("/driver/events") { bearerAuth(t); contentType(ContentType.Application.Json); setBody(listOf(pick)) }.body<List<EventResult>>()
        assertEquals("duplicate", again[0].result)
        // An event older than the current status (phone clock / late sync) is recorded but not applied.
        val old = c.post("/driver/events") { bearerAuth(t); contentType(ContentType.Application.Json); setBody(listOf(ev("job-1002", "failed", t0.minusSeconds(300)))) }.body<List<EventResult>>()
        assertEquals("stale", old[0].result)
    }

    @Test fun `delivery needs an uploaded JPEG, and upload retries are idempotent`() = testApplication {
        application { module(deps) }
        val c = json(); val t = login()
        val photo = UUID.randomUUID().toString()
        suspend fun upload(bytes: ByteArray) = c.submitFormWithBinaryData("/driver/photos/job-1003/$photo", formData {
            append("file", bytes, Headers.build { append(HttpHeaders.ContentType, "image/jpeg"); append(HttpHeaders.ContentDisposition, "filename=\"pod.jpg\"") })
        }) { bearerAuth(t) }
        assertEquals(HttpStatusCode.BadRequest, upload(byteArrayOf(1, 2, 3)).status)
        val r1 = upload(jpeg); val r2 = upload(jpeg)
        assertEquals(HttpStatusCode.Created, r1.status); assertEquals(HttpStatusCode.Created, r2.status)
        val key = "drv-amir/job-1003/$photo.jpg"
        assertEquals(1, photos.objects.keys.count { it == key })
        val now = Instant.now()
        val out = c.post("/driver/events") { bearerAuth(t); contentType(ContentType.Application.Json)
            setBody(listOf(ev("job-1003", "picked_up", now.minusSeconds(30)), ev("job-1003", "delivered", now, key))) }.body<List<EventResult>>()
        assertEquals(listOf("applied", "applied"), out.map { it.result })
        assertEquals(HttpStatusCode.NotFound, c.submitFormWithBinaryData("/driver/photos/job-2001/$photo", formData {
            append("file", jpeg, Headers.build { append(HttpHeaders.ContentType, "image/jpeg"); append(HttpHeaders.ContentDisposition, "filename=\"x.jpg\"") }) }) { bearerAuth(t) }.status)
    }

    @Test fun `location batches are idempotent and move the driver on the live board`() = testApplication {
        application { module(deps) }
        val c = json(); val t = login()
        val base = Instant.now().minusSeconds(120)
        val batch = (0 until 20).map { Ping(base.plusSeconds(it * 5L).toString(), 53.48 + it * 0.0005, -2.24, 8f, 6.5f) }
        c.webSocket("/dispatch/live?token=dispatch-test") {
            val r1 = c.post("/driver/locations") { bearerAuth(t); contentType(ContentType.Application.Json); setBody(batch) }.body<PingResult>()
            assertEquals(PingResult(20, 20), r1)
            val msg = withTimeout(5000) { (incoming.receive() as Frame.Text).readText() }
            assertTrue(msg.contains("\"type\":\"position\"") && msg.contains("drv-amir") && msg.contains("53.4895"))
        }
        val r2 = c.post("/driver/locations") { bearerAuth(t); contentType(ContentType.Application.Json); setBody(batch) }.body<PingResult>()
        assertEquals(PingResult(20, 0), r2)                                              // resent after a lost response
    }

    @Test fun `dispatcher assigns a job - driver sees it on next sync and a push is queued`() = testApplication {
        application { module(deps) }
        val c = json()
        assertEquals(HttpStatusCode.Unauthorized, c.post("/dispatch/jobs") { contentType(ContentType.Application.Json); setBody(NewJob("x", "drv-bea", "c", "a", 1.0, 1.0)) }.status)
        val created = c.post("/dispatch/jobs") { bearerAuth("dispatch-test"); contentType(ContentType.Application.Json)
            setBody(NewJob("job-2002", "drv-bea", "MediaCity Kiosk", "Media City, Salford M50 2EQ", 53.4721, -2.2970)) }
        assertEquals(HttpStatusCode.Created, created.status)
        val jobs = c.get("/driver/jobs") { bearerAuth(login("drv-bea", "5678")) }.body<JobPage>().jobs.map { it.id }
        assertTrue("job-2002" in jobs)
        val queued = deps.ds.connection.use { it.query("select count(*) from push_outbox where driver_id = 'drv-bea' and status = 'pending'") { r -> r.getInt(1) } }.first()
        assertEquals(1, queued)
        assertEquals(1, Push(deps.ds, null) { null }.drain())                           // dry run: no FCM project configured
    }
}
