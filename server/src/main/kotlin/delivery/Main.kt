package delivery

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlin.concurrent.thread

fun env(k: String, d: String) = System.getenv(k) ?: d

fun main() {
    val ds = dataSource(env("DATABASE_URL", "jdbc:postgresql://localhost:5432/delivery"), env("DB_USER", "delivery"), env("DB_PASSWORD", "delivery-local-only"))
    val photos: PhotoStore = System.getenv("S3_ENDPOINT")?.let { MinioPhotoStore(it, env("S3_ACCESS_KEY", "delivery"), env("S3_SECRET_KEY", "delivery-local-only"), env("S3_BUCKET", "pod")) }
        ?: MemoryPhotoStore()
    val deps = Deps(ds, photos, Live(), env("JWT_SECRET", "local-only-jwt-secret-change-me"), env("DISPATCH_TOKEN", "dispatch-local-only"))
    val push = Push(ds, System.getenv("FCM_PROJECT_ID")) { System.getenv("FCM_ACCESS_TOKEN") }
    thread(isDaemon = true, name = "push-outbox") { while (true) { runCatching { if (push.drain() == 0) Thread.sleep(1000) }.onFailure { Thread.sleep(5000) } } }
    embeddedServer(Netty, port = env("PORT", "8080").toInt()) { module(deps) }.start(wait = true)
}
