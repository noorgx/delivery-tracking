package delivery

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.http.content.staticResources
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import io.ktor.utils.io.readRemaining
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.sql.Timestamp
import java.time.Instant
import java.util.Date
import java.util.UUID
import javax.sql.DataSource

class Deps(val ds: DataSource, val photos: PhotoStore, val live: Live, val jwtSecret: String, val dispatchToken: String)

private val NEXT = mapOf("assigned" to setOf("picked_up", "failed"), "picked_up" to setOf("delivered", "failed"))

fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
private fun ts(s: String) = Timestamp.from(Instant.parse(s))

fun Application.module(d: Deps) {
    val metrics = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)
    install(MicrometerMetrics) { registry = metrics }
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    install(WebSockets)
    install(StatusPages) {
        exception<IllegalArgumentException> { call, e -> call.respond(HttpStatusCode.BadRequest, mapOf("error" to (e.message ?: "bad request"))) }
    }
    val algo = Algorithm.HMAC256(d.jwtSecret)
    install(Authentication) {
        jwt("driver") {
            verifier(JWT.require(algo).withIssuer("delivery").build())
            validate { c -> c.payload.getClaim("driver").asString()?.let { JWTPrincipal(c.payload) } }
        }
    }

    routing {
        get("/healthz") { d.ds.connection.use { it.isValid(2) }; call.respond(mapOf("ok" to true)) }
        get("/metrics") { call.respondText(metrics.scrape(), ContentType.parse("text/plain; version=0.0.4")) }
        staticResources("/dispatch", "static", index = "dispatch.html")

        post("/auth/login") {
            val b = call.receive<Login>()
            val row = d.ds.connection.use { c -> c.query("select name, salt, pin_hash from drivers where id = ?", b.driverId) { Triple(it.getString(1), it.getString(2), it.getString(3)) } }.firstOrNull()
            if (row == null || sha256(row.second + b.pin) != row.third) return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "wrong driver id or PIN"))
            val token = JWT.create().withIssuer("delivery").withClaim("driver", b.driverId).withExpiresAt(Date.from(Instant.now().plusSeconds(12 * 3600))).sign(algo)
            call.respond(Token(token, b.driverId, row.first))
        }

        authenticate("driver") {
            /** Incremental sync: jobs changed after the cursor (updated_at, id), oldest first. The phone stores the new cursor. */
            get("/driver/jobs") {
                val driver = call.principal<JWTPrincipal>()!!.payload.getClaim("driver").asString()
                val since = call.request.queryParameters["since"]?.let { ts(it) } ?: Timestamp(0)
                val jobs = d.ds.connection.use { c ->
                    c.query("""select id, customer, address, lat, lon, window_start, window_end, status, version, updated_at from jobs
                        where driver_id = ? and updated_at > ? order by updated_at, id limit 500""", driver, since) {
                        Job(it.getString(1), it.getString(2), it.getString(3), it.getDouble(4), it.getDouble(5), it.getTimestamp(6)?.toInstant()?.toString(),
                            it.getTimestamp(7)?.toInstant()?.toString(), it.getString(8), it.getLong(9), it.getTimestamp(10).toInstant().toString())
                    }
                }
                call.respond(JobPage(jobs, jobs.lastOrNull()?.updatedAt ?: (call.request.queryParameters["since"] ?: Instant.EPOCH.toString())))
            }

            /** Batch of offline events. Each is applied once (event id), in event-time order, and only along allowed transitions. */
            post("/driver/events") {
                val driver = call.principal<JWTPrincipal>()!!.payload.getClaim("driver").asString()
                val events = call.receive<List<JobEvent>>().sortedBy { it.at }
                require(events.size <= 200) { "at most 200 events per batch" }
                val results = events.map { e -> d.ds.tx { c -> apply(c, d, driver, e) } }
                call.respond(results)
            }

            post("/driver/locations") {
                val driver = call.principal<JWTPrincipal>()!!.payload.getClaim("driver").asString()
                val pings = call.receive<List<Ping>>()
                require(pings.size <= 1000) { "at most 1000 pings per batch" }
                var stored = 0
                val name = d.ds.tx { c ->
                    c.prepareStatement("insert into locations (driver_id, at, lat, lon, accuracy_m, speed_mps) values (?, ?, ?, ?, ?, ?) on conflict do nothing").use { st ->
                        for (p in pings) {
                            st.setString(1, driver); st.setTimestamp(2, ts(p.at)); st.setDouble(3, p.lat); st.setDouble(4, p.lon)
                            st.setObject(5, p.accuracyM); st.setObject(6, p.speedMps); st.addBatch()
                        }
                        stored = st.executeBatch().count { it > 0 }
                    }
                    pings.maxByOrNull { it.at }?.let { last ->
                        c.update("update drivers set last_lat = ?, last_lon = ?, last_seen = ? where id = ? and (last_seen is null or last_seen < ?)",
                            last.lat, last.lon, ts(last.at), driver, ts(last.at))
                    }
                    c.query("select name from drivers where id = ?", driver) { it.getString(1) }.first()
                }
                pings.maxByOrNull { it.at }?.let { d.live.position(DriverPosition(driver, name, it.lat, it.lon, it.at, it.speedMps)) }
                call.respond(PingResult(pings.size, stored))
            }

            post("/driver/photos/{jobId}/{photoId}") {
                val driver = call.principal<JWTPrincipal>()!!.payload.getClaim("driver").asString()
                val jobId = call.parameters["jobId"]!!
                val photoId = call.parameters["photoId"]!!.also { require(runCatching { UUID.fromString(it) }.isSuccess) { "photoId must be a UUID" } }
                val owns = d.ds.connection.use { c -> c.query("select 1 from jobs where id = ? and driver_id = ?", jobId, driver) { 1 } }.isNotEmpty()
                if (!owns) return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "no such job for this driver"))
                var bytes: ByteArray? = null
                call.receiveMultipart().forEachPart { p -> if (p is PartData.FileItem) bytes = p.provider().readRemaining().readByteArray(); p.dispose() }
                val b = bytes ?: throw IllegalArgumentException("multipart file part required")
                require(b.size in 1..8_000_000) { "photo must be 1 byte to 8 MB" }
                require(b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) { "JPEG expected" }
                val key = "$driver/$jobId/$photoId.jpg"
                d.photos.put(key, b, "image/jpeg")
                call.respond(HttpStatusCode.Created, mapOf("photoKey" to key))
            }

            post("/driver/fcm-token") {
                val driver = call.principal<JWTPrincipal>()!!.payload.getClaim("driver").asString()
                val token = call.receive<FcmToken>().token                      // read the body before the (blocking) transaction
                d.ds.tx { it.update("update drivers set fcm_token = ? where id = ?", token, driver) }
                call.respond(HttpStatusCode.NoContent)
            }
        }

        // Dispatcher endpoints: a static bearer token (the dispatcher board sits behind the company SSO in production).
        post("/dispatch/jobs") {
            if (call.request.headers["Authorization"] != "Bearer ${d.dispatchToken}") return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "dispatcher token"))
            val j = call.receive<NewJob>()
            d.ds.tx { c ->
                c.update("insert into jobs (id, driver_id, customer, address, lat, lon, window_start, window_end) values (?, ?, ?, ?, ?, ?, now(), now() + interval '3 hours')",
                    j.id, j.driverId, j.customer, j.address, j.lat, j.lon)
                c.update("insert into push_outbox (driver_id, title, body, data) values (?, 'New delivery', ?, ?::jsonb)", j.driverId, "${j.customer}, ${j.address}",
                    """{"jobId":"${j.id}","route":"job/${j.id}"}""")
            }
            d.live.job(JobChange(j.id, j.driverId, "assigned", Instant.now().toString()))
            call.respond(HttpStatusCode.Created, mapOf("id" to j.id))
        }
        get("/dispatch/state") {
            if (call.request.queryParameters["token"] != d.dispatchToken) return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "dispatcher token"))
            val positions = d.ds.connection.use { c -> c.query("select id, name, last_lat, last_lon, last_seen from drivers where last_seen is not null") {
                DriverPosition(it.getString(1), it.getString(2), it.getDouble(3), it.getDouble(4), it.getTimestamp(5).toInstant().toString(), null) } }
            val jobs = d.ds.connection.use { c -> c.query("select id, driver_id, status, coalesce(status_at, updated_at), lat, lon, customer from jobs order by id") {
                BoardJob(it.getString(1), it.getString(2), it.getString(3), it.getTimestamp(4).toInstant().toString(), it.getDouble(5), it.getDouble(6), it.getString(7)) } }
            call.respond(BoardState(positions, jobs))
        }
        webSocket("/dispatch/live") {
            if (call.request.queryParameters["token"] != d.dispatchToken) return@webSocket close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "token"))
            d.live.add(this)
            try { for (f in incoming) { /* boards only listen */ } } finally { d.live.remove(this) }
        }
    }
}

private fun apply(c: java.sql.Connection, d: Deps, driver: String, e: JobEvent): EventResult {
    val id = runCatching { UUID.fromString(e.eventId) }.getOrNull() ?: return EventResult(e.eventId, "rejected:eventId must be a UUID")
    if (c.query("select 1 from job_events where event_id = ?", id) { 1 }.isNotEmpty()) return EventResult(e.eventId, "duplicate")
    val job = c.query("select status, status_at from jobs where id = ? and driver_id = ? for update", e.jobId, driver) { it.getString(1) to it.getTimestamp(2) }.firstOrNull()
        ?: return EventResult(e.eventId, "rejected:no such job for this driver")
    val at = ts(e.at)
    val verdict = when {
        job.second != null && at.before(job.second) -> "stale"                                       // older than the current status
        e.type !in (NEXT[job.first] ?: emptySet()) -> "rejected:${job.first} -> ${e.type} not allowed"
        e.type == "delivered" && (e.photoKey == null || !d.photos.exists(e.photoKey)) -> "rejected:proof-of-delivery photo missing"
        else -> "applied"
    }
    c.update("insert into job_events (event_id, job_id, driver_id, type, at, lat, lon, note, photo_key, applied) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        id, e.jobId, driver, e.type, at, e.lat, e.lon, e.note, e.photoKey, verdict == "applied")
    if (verdict == "applied") {
        c.update("""update jobs set status = ?, status_at = ?, pod_photo_key = coalesce(?, pod_photo_key), pod_note = coalesce(?, pod_note),
            version = version + 1, updated_at = now() where id = ?""", e.type, at, e.photoKey, e.note, e.jobId)
        d.live.job(JobChange(e.jobId, driver, e.type, e.at))
    }
    return EventResult(e.eventId, verdict)
}
