# 5. Stack: Kotlin end to end, explicit SQL, OpenStreetMap for the board

Date: 2026-12-15. Status: accepted.

## Decision
- Server: Ktor 3.6 (Netty), JWT auth, kotlinx.serialization, HikariCP + Flyway + plain JDBC (Exposed 1.x changed its
  API surface; explicit SQL is easier to review here), Micrometer Prometheus metrics.
- App: Kotlin 2.5, AGP 9.5 (built-in Kotlin), Compose BOM 2026.12, Room 2.8 (KSP), WorkManager 2.12, Fused Location,
  maps-compose 10 (needs the owner's Maps key), Firebase Messaging (needs the owner's Firebase project).
- Dispatcher board: Tabler + Leaflet + OpenStreetMap tiles over the WebSocket; no Google key needed for the web.
- Android builds and unit tests run in CI (7 GB runners); the local machine runs the server and its tests.
