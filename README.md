# Driver & Delivery Tracking (Kotlin)

Showcase project. Android driver app + Ktor server + live dispatch board. Built offline first: a delivery made in a basement with no signal is never lost, sent twice or applied out of order.

- **Driver:** signs in (ID + PIN, JWT), sees today's jobs on a map, marks picked up / delivered / failed.
- **Proof of delivery:** Delivered needs a photo (camera, uploaded to S3/MinIO).
- **Location:** every 10 s or 25 m while on shift (foreground service), sent in batches.
- **Dispatcher:** assigns jobs (driver gets an FCM push) and watches drivers move live (WebSocket, Leaflet + OSM).

![Dispatch board, live](docs/screenshots/01-dispatch-board-live.png)

## Results

| Measure | Result |
|---|---|
| Location ingest, 1 container, laptop (k6, 60 s) | **200 batches/s = 4,000 fixes/s**, p95 6.9 ms, 0 errors |
| Rows stored in that run | 239,773 (12,001 batches x 20) |
| Drivers that load covers (1 fix / 10 s each) | ~40,000 |
| Server cold start | 0.34 s (Ktor) after Flyway |
| Tests | server 5 API tests (Testcontainers), app 6 unit tests |

## What testing found

Offline rules, all tested:

| Case | Result |
|---|---|
| Batch resent after a lost response | events "duplicate", locations "stored 0" |
| Events arrive out of order | applied in event-time order |
| Event older than current status | recorded, "stale", not applied |
| assigned -> delivered | rejected with reason, shown in the app, not retried |
| Delivered with no photo | rejected |
| Photo upload retried | same key, one object |
| Push lost | job still arrives on the next incremental sync |
| Token expired | sync stops, driver asked to sign in |

## How it works

Screenshots: the dispatch board during `scripts/demo_shift.py`; driver app screens rendered by `ScreensTest` (Robolectric + Roborazzi, sample data). The jobs screen shows 1 event waiting to send and 42 locations queued; "Delivered" stays disabled until a proof-of-delivery photo exists. The map slot is a placeholder in tests (Google Maps needs Play services and a key).

| Part | Tech |
|---|---|
| App | Kotlin 2.5, Compose (BOM 2026.12), Room 2.8 + KSP, WorkManager 2.12, Fused Location, CameraX intent, maps-compose 10, FCM |
| Server | Ktor 3.6 (Netty), JWT, kotlinx.serialization, HikariCP + Flyway + JDBC, Postgres 17, MinIO SDK, Micrometer |
| Board | Tabler + Leaflet 1.9 + OpenStreetMap |
| Tests | Ktor test host + Testcontainers Postgres (5), JUnit sync engine + MockWebServer (6), compose stack + k6 in CI |

## Screenshots

<!-- gallery:screenshots:start -->
6 screenshots from local runs (showcase, not client data).

<table>
<tr><td width="50%" valign="top"><a href="docs/screenshots/01-dispatch-board-live.png"><img src="docs/screenshots/01-dispatch-board-live.png" alt="Dispatch board, live: two drivers moving over WebSocket, jobs delivered, picked up and assigned"></a><br><sub>Dispatch board, live: two drivers moving over WebSocket, jobs delivered, picked up and assigned</sub></td><td width="50%" valign="top"><a href="docs/screenshots/android-01-sign-in.png"><img src="docs/screenshots/android-01-sign-in.png" alt="Driver app: sign-in (ID + PIN)"></a><br><sub>Driver app: sign-in (ID + PIN)</sub></td></tr>
<tr><td width="50%" valign="top"><a href="docs/screenshots/android-02-jobs-offline.png"><img src="docs/screenshots/android-02-jobs-offline.png" alt="Driver app: jobs offline, 1 event waiting to send and 42 locations queued"></a><br><sub>Driver app: jobs offline, 1 event waiting to send and 42 locations queued</sub></td><td width="50%" valign="top"><a href="docs/screenshots/android-03-job-photo-required.png"><img src="docs/screenshots/android-03-job-photo-required.png" alt="Driver app: job, Delivered stays disabled until a proof-of-delivery photo exists"></a><br><sub>Driver app: job, Delivered stays disabled until a proof-of-delivery photo exists</sub></td></tr>
<tr><td width="50%" valign="top"><a href="docs/screenshots/android-04-job-ready.png"><img src="docs/screenshots/android-04-job-ready.png" alt="Driver app: job ready to deliver"></a><br><sub>Driver app: job ready to deliver</sub></td><td width="50%" valign="top"><a href="docs/screenshots/android-05-job-assigned.png"><img src="docs/screenshots/android-05-job-assigned.png" alt="Driver app: job assigned"></a><br><sub>Driver app: job assigned</sub></td></tr>
</table>
<!-- gallery:screenshots:end -->

## Architecture

<!-- gallery:architecture:start -->
Nine draw.io diagrams; source in `docs/diagrams/architecture.drawio`. Click for full size.

<table>
<tr><td width="33%" valign="top"><a href="docs/diagrams/1-context.png"><img src="docs/diagrams/1-context.png" alt="1. System context"></a><br><sub>1. System context</sub></td><td width="33%" valign="top"><a href="docs/diagrams/2-containers.png"><img src="docs/diagrams/2-containers.png" alt="2. Containers"></a><br><sub>2. Containers</sub></td><td width="33%" valign="top"><a href="docs/diagrams/3-deployment.png"><img src="docs/diagrams/3-deployment.png" alt="3. Deployment"></a><br><sub>3. Deployment</sub></td></tr>
<tr><td width="33%" valign="top"><a href="docs/diagrams/4-data-flow.png"><img src="docs/diagrams/4-data-flow.png" alt="4. Data flow"></a><br><sub>4. Data flow</sub></td><td width="33%" valign="top"><a href="docs/diagrams/5-sequence.png"><img src="docs/diagrams/5-sequence.png" alt="5. Sequence"></a><br><sub>5. Sequence</sub></td><td width="33%" valign="top"><a href="docs/diagrams/6-use-cases.png"><img src="docs/diagrams/6-use-cases.png" alt="6. Use cases"></a><br><sub>6. Use cases</sub></td></tr>
<tr><td width="33%" valign="top"><a href="docs/diagrams/7-modules.png"><img src="docs/diagrams/7-modules.png" alt="7. Modules"></a><br><sub>7. Modules</sub></td><td width="33%" valign="top"><a href="docs/diagrams/8-data-model.png"><img src="docs/diagrams/8-data-model.png" alt="8. ERD"></a><br><sub>8. ERD</sub></td><td width="33%" valign="top"><a href="docs/diagrams/9-state-machines.png"><img src="docs/diagrams/9-state-machines.png" alt="9. State machine"></a><br><sub>9. State machine</sub></td></tr>
</table>
<!-- gallery:architecture:end -->

## Run it

```bash
docker compose up -d --build
open http://localhost:8080/dispatch/          # board (local dispatch token)
cd android && ./gradlew :app:assembleDebug -PapiUrl=http://10.0.2.2:8080
```

Demo drivers: `drv-amir` / 1234, `drv-bea` / 5678 (seed data only).

## Cloud version

Production estimate, not deployed:

| Item | Monthly |
|---|---|
| 2 x small container (1 vCPU, 2 GB) | ~$60 |
| Managed Postgres (2 vCPU) | ~$70 |
| S3: 50k photos x 400 KB = 20 GB | ~$1 |
| FCM, OSM tiles (low volume) | $0 |
| **Total for ~200 drivers** | **~$130** |

## Decisions

<!-- gallery:decisions:start -->
- [1. Offline first: Room outbox, WorkManager sync, server-side dedupe](docs/adr/0001-offline-first-outbox.md)
- [2. Delivery status rules live on the server](docs/adr/0002-status-rules-on-the-server.md)
- [3. Foreground location, stored first, sent in batches](docs/adr/0003-location-batching.md)
- [4. Proof-of-delivery photos in object storage; push only wakes the app](docs/adr/0004-photos-and-push.md)
- [5. Stack: Kotlin end to end, explicit SQL, OpenStreetMap for the board](docs/adr/0005-stack.md)
<!-- gallery:decisions:end -->

## Limits

- Not deployed; cost above is an estimate.
- Owner todos: Google Maps API key (`-PmapsApiKey=`), Firebase project (`google-services.json`, FCM service account), Play Console account.
