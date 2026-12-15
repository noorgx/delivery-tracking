package com.example.delivery.sync

import com.example.delivery.data.JobDto
import com.example.delivery.data.OutboxEntity
import com.example.delivery.data.PingEntity

/** What the sync engine needs from local storage (Room in the app, a map in unit tests). */
interface Store {
    suspend fun pending(n: Int): List<OutboxEntity>
    suspend fun setPhotoKey(eventId: String, key: String)
    suspend fun mark(eventId: String, state: String, error: String?)
    suspend fun clearLocal(jobId: String)
    suspend fun readPhoto(path: String): ByteArray
    suspend fun pings(n: Int): List<PingEntity>
    suspend fun dropPings(upTo: String)
    suspend fun cursor(): String?
    suspend fun saveJobs(jobs: List<JobDto>, cursor: String)
}
