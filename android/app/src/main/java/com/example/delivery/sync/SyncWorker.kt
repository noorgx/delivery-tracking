package com.example.delivery.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.delivery.BuildConfig
import com.example.delivery.data.AppDb
import com.example.delivery.data.HttpApi
import com.example.delivery.data.JobDto
import com.example.delivery.data.JobEntity
import com.example.delivery.data.MetaEntity
import java.io.File
import java.util.concurrent.TimeUnit

class RoomStore(private val ctx: Context) : Store {
    private val dao = AppDb.get(ctx).dao()
    override suspend fun pending(n: Int) = dao.pending(n)
    override suspend fun setPhotoKey(eventId: String, key: String) = dao.setPhotoKey(eventId, key)
    override suspend fun mark(eventId: String, state: String, error: String?) = dao.mark(eventId, state, error)
    override suspend fun clearLocal(jobId: String) = dao.setLocal(jobId, null)
    override suspend fun readPhoto(path: String) = File(path).readBytes()
    override suspend fun pings(n: Int) = dao.pings(n)
    override suspend fun dropPings(upTo: String) = dao.dropPings(upTo)
    override suspend fun cursor() = dao.meta("cursor")
    override suspend fun saveJobs(jobs: List<JobDto>, cursor: String) {
        dao.upsertJobs(jobs.map { j -> JobEntity(j.id, j.customer, j.address, j.lat, j.lon, j.windowEnd, j.status, j.version,
            dao.job(j.id)?.localStatus?.takeIf { it != j.status }) })
        dao.setMeta(MetaEntity("cursor", cursor))
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val token = AppDb.get(applicationContext).dao().meta("token") ?: return Result.success()   // signed out: nothing to sync
        return runCatching { SyncEngine(HttpApi(BuildConfig.API_URL) { token }, RoomStore(applicationContext)).run() }
            .fold({ Result.success() }, { e -> if (SyncEngine.isAuthError(e)) Result.failure() else Result.retry() })
    }

    companion object {
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Right after the driver does something, and when connectivity returns (the constraint holds the work until then). */
        fun now(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS).build())

        fun periodic(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build())
    }
}
