package com.example.delivery.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable data class Login(val driverId: String, val pin: String)
@Serializable data class Token(val token: String, val driverId: String, val name: String)
@Serializable data class JobDto(val id: String, val customer: String, val address: String, val lat: Double, val lon: Double, val windowStart: String? = null,
                                val windowEnd: String? = null, val status: String, val version: Long, val updatedAt: String)
@Serializable data class JobPage(val jobs: List<JobDto>, val cursor: String)
@Serializable data class EventDto(val eventId: String, val jobId: String, val type: String, val at: String, val lat: Double? = null, val lon: Double? = null,
                                  val note: String? = null, val photoKey: String? = null)
@Serializable data class EventResult(val eventId: String, val result: String)
@Serializable data class PingDto(val at: String, val lat: Double, val lon: Double, val accuracyM: Float? = null, val speedMps: Float? = null)
@Serializable data class PingResult(val received: Int, val stored: Int)
@Serializable data class PhotoResult(val photoKey: String)

/** Server API. HTTP errors other than 401 throw IOException so WorkManager retries with backoff; 401 means sign in again. */
interface DeliveryApi {
    suspend fun jobs(since: String?): JobPage
    suspend fun events(batch: List<EventDto>): List<EventResult>
    suspend fun locations(batch: List<PingDto>): PingResult
    suspend fun photo(jobId: String, photoId: String, jpeg: ByteArray): PhotoResult
}

class Unauthorized : IOException("token rejected: sign in again")

class HttpApi(private val base: String, private val token: () -> String?) : DeliveryApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val jsonType = "application/json".toMediaType()

    private fun call(req: Request.Builder): String {
        token()?.let { req.header("Authorization", "Bearer $it") }
        http.newCall(req.build()).execute().use { r ->
            if (r.code == 401) throw Unauthorized()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body.string()
        }
    }

    suspend fun login(l: Login): Token = json.decodeFromString(call(Request.Builder().url("$base/auth/login").post(json.encodeToString(l).toRequestBody(jsonType))))
    override suspend fun jobs(since: String?) = json.decodeFromString<JobPage>(call(Request.Builder().url("$base/driver/jobs" + (since?.let { "?since=$it" } ?: ""))))
    override suspend fun events(batch: List<EventDto>) =
        json.decodeFromString<List<EventResult>>(call(Request.Builder().url("$base/driver/events").post(json.encodeToString(batch).toRequestBody(jsonType))))
    override suspend fun locations(batch: List<PingDto>) =
        json.decodeFromString<PingResult>(call(Request.Builder().url("$base/driver/locations").post(json.encodeToString(batch).toRequestBody(jsonType))))
    override suspend fun photo(jobId: String, photoId: String, jpeg: ByteArray): PhotoResult {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", "pod.jpg", jpeg.toRequestBody("image/jpeg".toMediaType())).build()
        return json.decodeFromString(call(Request.Builder().url("$base/driver/photos/$jobId/$photoId").post(body)))
    }
}
