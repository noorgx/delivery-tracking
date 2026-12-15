package delivery

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import javax.sql.DataSource

/** New-job pushes go through an outbox. With FCM credentials (an access token from the service account) they are sent to
 *  FCM HTTP v1; without, they are marked sent in dry-run mode so local runs and CI exercise the same path. */
class Push(private val ds: DataSource, private val projectId: String?, private val accessToken: () -> String?) {
    private val http = HttpClient.newHttpClient()

    fun drain(): Int = ds.tx { c ->
        val rows = c.query("""select o.id, o.title, o.body, o.data::text, d.fcm_token from push_outbox o join drivers d on d.id = o.driver_id
            where o.status = 'pending' order by o.id limit 50 for update of o skip locked""") { arrayOf(it.getLong(1), it.getString(2), it.getString(3), it.getString(4), it.getString(5)) }
        for (r in rows) {
            val token = r[4] as String?
            val ok = if (projectId == null || token == null) true else runCatching {
                val msg = """{"message":{"token":"$token","notification":{"title":${json(r[1] as String)},"body":${json(r[2] as String)}},"data":${r[3]}}}"""
                val res = http.send(HttpRequest.newBuilder(URI("https://fcm.googleapis.com/v1/projects/$projectId/messages:send"))
                    .header("Authorization", "Bearer ${accessToken()}").header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(msg)).build(), HttpResponse.BodyHandlers.ofString())
                res.statusCode() in 200..299
            }.getOrDefault(false)
            c.update("update push_outbox set status = case when ? then 'sent' when attempts >= 7 then 'dead' else 'pending' end, attempts = attempts + 1 where id = ?", ok, r[0])
        }
        rows.size
    }

    private fun json(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
