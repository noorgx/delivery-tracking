package delivery

import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/** Dispatcher WebSockets: positions and job changes fan out to every open board. A slow board never blocks ingestion. */
class Live {
    private val sessions = ConcurrentHashMap.newKeySet<WebSocketSession>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun add(s: WebSocketSession) = sessions.add(s)
    fun remove(s: WebSocketSession) = sessions.remove(s)
    val count get() = sessions.size

    fun position(p: DriverPosition) = send("""{"type":"position","data":${Json.encodeToString(p)}}""")
    fun job(c: JobChange) = send("""{"type":"job","data":${Json.encodeToString(c)}}""")

    private fun send(text: String) {
        for (s in sessions) scope.launch { runCatching { s.send(Frame.Text(text)) }.onFailure { sessions.remove(s) } }
    }
}
