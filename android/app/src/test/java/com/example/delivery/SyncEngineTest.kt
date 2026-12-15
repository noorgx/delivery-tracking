package com.example.delivery

import com.example.delivery.data.DeliveryApi
import com.example.delivery.data.EventDto
import com.example.delivery.data.EventResult
import com.example.delivery.data.JobDto
import com.example.delivery.data.JobPage
import com.example.delivery.data.OutboxEntity
import com.example.delivery.data.PhotoResult
import com.example.delivery.data.PingDto
import com.example.delivery.data.PingEntity
import com.example.delivery.data.PingResult
import com.example.delivery.sync.Store
import com.example.delivery.sync.SyncEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FakeStore : Store {
    val outbox = linkedMapOf<String, OutboxEntity>()
    val pings = sortedMapOf<String, PingEntity>()
    val jobs = mutableMapOf<String, JobDto>()
    val local = mutableMapOf<String, String?>()
    var cursor: String? = null
    override suspend fun pending(n: Int) = outbox.values.filter { it.state == "pending" }.take(n)
    override suspend fun setPhotoKey(eventId: String, key: String) { outbox[eventId] = outbox[eventId]!!.copy(photoKey = key) }
    override suspend fun mark(eventId: String, state: String, error: String?) { outbox[eventId] = outbox[eventId]!!.copy(state = state, error = error) }
    override suspend fun clearLocal(jobId: String) { local[jobId] = null }
    override suspend fun readPhoto(path: String) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1)
    override suspend fun pings(n: Int) = pings.values.take(n)
    override suspend fun dropPings(upTo: String) { pings.keys.filter { it <= upTo }.forEach { pings.remove(it) } }
    override suspend fun cursor() = cursor
    override suspend fun saveJobs(jobs: List<JobDto>, cursor: String) { jobs.forEach { this.jobs[it.id] = it }; this.cursor = cursor }
}

class FakeApi(private val results: Map<String, String> = emptyMap()) : DeliveryApi {
    val calls = mutableListOf<String>()
    var failEventsOnce = false
    val received = mutableListOf<EventDto>()
    override suspend fun jobs(since: String?): JobPage { calls += "jobs:$since"
        return JobPage(listOf(JobDto("job-1", "Cafe", "1 St", 1.0, 2.0, null, null, "picked_up", 2, "2026-12-15T10:00:00Z")), "2026-12-15T10:00:00Z") }
    override suspend fun events(batch: List<EventDto>): List<EventResult> {
        calls += "events:${batch.size}"
        if (failEventsOnce) { failEventsOnce = false; throw IOException("connection reset") }
        received += batch
        return batch.map { EventResult(it.eventId, results[it.eventId] ?: "applied") }
    }
    override suspend fun locations(batch: List<PingDto>): PingResult { calls += "pings:${batch.size}"; return PingResult(batch.size, batch.size) }
    override suspend fun photo(jobId: String, photoId: String, jpeg: ByteArray): PhotoResult { calls += "photo:$photoId"; return PhotoResult("drv/$jobId/$photoId.jpg") }
}

private fun ev(id: String, type: String, photo: Boolean = false) =
    OutboxEntity(id, "job-1", type, "2026-12-15T09:0$id:00Z", null, null, null, if (photo) "p-$id" else null, if (photo) "/pod/p-$id.jpg" else null, null, createdAt = id.toLong())

class SyncEngineTest {
    @Test fun `photos first, then events with the uploaded key, then pings, then job changes`() = runTest {
        val s = FakeStore().apply { outbox["1"] = ev("1", "picked_up"); outbox["2"] = ev("2", "delivered", photo = true)
            (0 until 3).forEach { pings["2026-12-15T09:00:0${it}Z"] = PingEntity("2026-12-15T09:00:0${it}Z", 53.0, -2.0, 5f, 3f) } }
        val api = FakeApi()
        val r = SyncEngine(api, s).run()
        assertEquals(listOf("photo:p-2", "events:2", "pings:3", "jobs:null"), api.calls)
        assertEquals("drv/job-1/p-2.jpg", api.received.single { it.type == "delivered" }.photoKey)
        assertTrue(s.outbox.values.all { it.state == "done" })
        assertTrue(s.pings.isEmpty())
        assertEquals("2026-12-15T10:00:00Z", s.cursor)
        assertEquals(1, r.photos); assertEquals(2, r.applied); assertEquals(3, r.pings)
    }

    @Test fun `a lost response keeps everything queued and the retry is safe because the server deduplicates`() = runTest {
        val s = FakeStore().apply { outbox["1"] = ev("1", "picked_up") }
        val api = FakeApi(mapOf("1" to "duplicate")).apply { failEventsOnce = true }
        runCatching { SyncEngine(api, s).run() }.also { assertTrue(it.isFailure) }
        assertEquals("pending", s.outbox["1"]!!.state)
        SyncEngine(api, s).run()
        assertEquals("done", s.outbox["1"]!!.state)                    // "duplicate" counts as delivered to the server
    }

    @Test fun `server rejections are shown, not retried forever, and stale events just clear the local state`() = runTest {
        val s = FakeStore().apply { outbox["1"] = ev("1", "delivered"); outbox["2"] = ev("2", "failed"); local["job-1"] = "delivered" }
        SyncEngine(FakeApi(mapOf("1" to "rejected:proof-of-delivery photo missing", "2" to "stale")), s).run()
        assertEquals("failed" to "proof-of-delivery photo missing", s.outbox["1"]!!.state to s.outbox["1"]!!.error)
        assertEquals("done", s.outbox["2"]!!.state)
        assertNull(s.local["job-1"])
        SyncEngine(FakeApi(), s).run()
        assertEquals("failed", s.outbox["1"]!!.state)                  // not resent
    }

    @Test fun `incremental sync resumes from the stored cursor`() = runTest {
        val s = FakeStore().apply { cursor = "2026-12-15T08:00:00Z" }
        val api = FakeApi()
        SyncEngine(api, s).run()
        assertEquals(listOf("jobs:2026-12-15T08:00:00Z"), api.calls)
    }
}
