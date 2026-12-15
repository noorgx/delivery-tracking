package delivery

import kotlinx.serialization.Serializable

@Serializable data class Login(val driverId: String, val pin: String)
@Serializable data class Token(val token: String, val driverId: String, val name: String)
@Serializable data class Job(val id: String, val customer: String, val address: String, val lat: Double, val lon: Double, val windowStart: String?,
                             val windowEnd: String?, val status: String, val version: Long, val updatedAt: String)
@Serializable data class JobPage(val jobs: List<Job>, val cursor: String)
@Serializable data class JobEvent(val eventId: String, val jobId: String, val type: String, val at: String, val lat: Double? = null,
                                  val lon: Double? = null, val note: String? = null, val photoKey: String? = null)
@Serializable data class EventResult(val eventId: String, val result: String)   // applied | duplicate | stale | rejected:<why>
@Serializable data class Ping(val at: String, val lat: Double, val lon: Double, val accuracyM: Float? = null, val speedMps: Float? = null)
@Serializable data class PingResult(val received: Int, val stored: Int)
@Serializable data class NewJob(val id: String, val driverId: String, val customer: String, val address: String, val lat: Double, val lon: Double)
@Serializable data class DriverPosition(val driverId: String, val name: String, val lat: Double, val lon: Double, val at: String, val speedMps: Float?)
@Serializable data class JobChange(val jobId: String, val driverId: String, val status: String, val at: String)
@Serializable data class FcmToken(val token: String)
@Serializable data class BoardJob(val jobId: String, val driverId: String?, val status: String, val at: String, val lat: Double, val lon: Double, val customer: String)
@Serializable data class BoardState(val positions: List<DriverPosition>, val jobs: List<BoardJob>)
