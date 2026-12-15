package com.example.delivery.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "jobs") data class JobEntity(@PrimaryKey val id: String, val customer: String, val address: String, val lat: Double, val lon: Double,
    val windowEnd: String?, val status: String, val version: Long, val localStatus: String?)   // localStatus: what the driver did, not yet confirmed

/** What the driver did offline, in order. photoPath: local JPEG; photoKey: set once uploaded. state: pending | done | failed */
@Entity(tableName = "outbox") data class OutboxEntity(@PrimaryKey val eventId: String, val jobId: String, val type: String, val at: String,
    val lat: Double?, val lon: Double?, val note: String?, val photoId: String?, val photoPath: String?, val photoKey: String?,
    val state: String = "pending", val error: String? = null, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "pings") data class PingEntity(@PrimaryKey val at: String, val lat: Double, val lon: Double, val accuracyM: Float?, val speedMps: Float?)

@Entity(tableName = "meta") data class MetaEntity(@PrimaryKey val key: String, val value: String)

@Dao interface Dao_ {
    @Query("select * from jobs order by case status when 'assigned' then 0 when 'picked_up' then 1 else 2 end, windowEnd") fun jobs(): Flow<List<JobEntity>>
    @Query("select * from jobs where id = :id") suspend fun job(id: String): JobEntity?
    @Upsert suspend fun upsertJobs(jobs: List<JobEntity>)
    @Query("update jobs set localStatus = :s where id = :id") suspend fun setLocal(id: String, s: String?)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun enqueue(e: OutboxEntity)
    @Query("select * from outbox where state = 'pending' order by createdAt limit :n") suspend fun pending(n: Int): List<OutboxEntity>
    @Query("select * from outbox where state <> 'done' order by createdAt") fun unsent(): Flow<List<OutboxEntity>>
    @Query("update outbox set photoKey = :key where eventId = :id") suspend fun setPhotoKey(id: String, key: String)
    @Query("update outbox set state = :state, error = :error where eventId = :id") suspend fun mark(id: String, state: String, error: String?)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addPing(p: PingEntity)
    @Query("select * from pings order by at limit :n") suspend fun pings(n: Int): List<PingEntity>
    @Query("delete from pings where at <= :upTo") suspend fun dropPings(upTo: String)
    @Query("select count(*) from pings") fun pingCount(): Flow<Int>

    @Query("select value from meta where key = :k") suspend fun meta(k: String): String?
    @Upsert suspend fun setMeta(m: MetaEntity)
}

@Database(entities = [JobEntity::class, OutboxEntity::class, PingEntity::class, MetaEntity::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): Dao_
    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(ctx: Context) = instance ?: synchronized(this) { instance ?: Room.databaseBuilder(ctx, AppDb::class.java, "delivery.db").build().also { instance = it } }
    }
}
