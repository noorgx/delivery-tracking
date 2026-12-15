package com.example.delivery.sync

import com.example.delivery.data.DeliveryApi
import com.example.delivery.data.EventDto
import com.example.delivery.data.PingDto
import com.example.delivery.data.Unauthorized
import java.io.IOException

data class SyncReport(val photos: Int = 0, val applied: Int = 0, val rejected: Int = 0, val pings: Int = 0, val jobs: Int = 0)

/**
 * One pass, in this order: photos -> events -> pings -> job changes.
 * - Photo ids are made on the phone, so an upload retried after a lost response overwrites the same object.
 * - The server deduplicates events by id: anything already applied comes back "duplicate", which counts as done.
 * - A network error aborts the pass (WorkManager retries with backoff); everything not acknowledged stays queued.
 */
class SyncEngine(private val api: DeliveryApi, private val store: Store) {
    suspend fun run(): SyncReport {
        var r = SyncReport()
        val pending = store.pending(200)
        for (e in pending.filter { it.photoPath != null && it.photoKey == null }) {
            val key = api.photo(e.jobId, e.photoId!!, store.readPhoto(e.photoPath!!)).photoKey
            store.setPhotoKey(e.eventId, key)
            r = r.copy(photos = r.photos + 1)
        }
        val events = store.pending(200)
        if (events.isNotEmpty()) {
            val results = api.events(events.map { EventDto(it.eventId, it.jobId, it.type, it.at, it.lat, it.lon, it.note, it.photoKey) })
                .associate { it.eventId to it.result }
            for (e in events) {
                when (val res = results[e.eventId] ?: throw IOException("no result for ${e.eventId}")) {
                    "applied", "duplicate" -> { store.mark(e.eventId, "done", null); r = r.copy(applied = r.applied + 1) }
                    "stale" -> { store.mark(e.eventId, "done", "superseded by a newer status"); store.clearLocal(e.jobId) }
                    else -> { store.mark(e.eventId, "failed", res.removePrefix("rejected:")); store.clearLocal(e.jobId); r = r.copy(rejected = r.rejected + 1) }
                }
            }
        }
        while (true) {
            val batch = store.pings(500)
            if (batch.isEmpty()) break
            api.locations(batch.map { PingDto(it.at, it.lat, it.lon, it.accuracyM, it.speedMps) })
            store.dropPings(batch.last().at)
            r = r.copy(pings = r.pings + batch.size)
            if (batch.size < 500) break
        }
        var cursor = store.cursor()
        while (true) {
            val page = api.jobs(cursor)
            store.saveJobs(page.jobs, page.cursor)
            r = r.copy(jobs = r.jobs + page.jobs.size)
            if (page.jobs.size < 500) break
            cursor = page.cursor
        }
        return r
    }

    companion object {
        fun isAuthError(e: Throwable) = e is Unauthorized
    }
}
