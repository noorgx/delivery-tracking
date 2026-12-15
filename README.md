# Driver & Delivery Tracking (Kotlin)

Showcase project. Android driver app + Ktor server + live dispatch board. Built offline first: a delivery made in a basement with no signal is never lost, sent twice or applied out of order.

![Dispatch board](docs/dispatch-board.png)

## What it does
- Driver signs in (ID + PIN, JWT), sees today's jobs on a map, marks picked up / delivered / failed.
- Delivered needs a proof-of-delivery photo (camera, uploaded to S3/MinIO).
- Location every 10 s or 25 m while on shift (foreground service), sent in batches.
- Dispatcher assigns jobs (driver gets an FCM push) and watches drivers move live (WebSocket, Leaflet + OSM).

## Offline rules (tested)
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

## Stack
| Part | Tech |
|---|---|
| App | Kotlin 2.5, Compose (BOM 2026.12), Room 2.8 + KSP, WorkManager 2.12, Fused Location, CameraX intent, maps-compose 10, FCM |
| Server | Ktor 3.6 (Netty), JWT, kotlinx.serialization, HikariCP + Flyway + JDBC, Postgres 17, MinIO SDK, Micrometer |
| Board | Tabler + Leaflet 1.9 + OpenStreetMap |
| Tests | Ktor test host + Testcontainers Postgres (5), JUnit sync engine + MockWebServer (6), compose stack + k6 in CI |

## Run
```bash
docker compose up -d --build
open http://localhost:8080/dispatch/          # board (local dispatch token)
cd android && ./gradlew :app:assembleDebug -PapiUrl=http://10.0.2.2:8080
```
Demo drivers: `drv-amir` / 1234, `drv-bea` / 5678 (seed data only).

## Numbers
| Measure | Result |
|---|---|
| Location ingest, 1 container, laptop (k6, 60 s) | 200 batches/s = 4,000 fixes/s, p95 6.9 ms, 0 errors |
| Rows stored in that run | 239,773 (12,001 batches x 20) |
| Drivers that load covers (1 fix / 10 s each) | ~40,000 |
| Server cold start | 0.34 s (Ktor) after Flyway |
| Tests | server 5 API tests (Testcontainers), app 6 unit tests |

## Cost (production estimate, not deployed)
| Item | Monthly |
|---|---|
| 2 x small container (1 vCPU, 2 GB) | ~$60 |
| Managed Postgres (2 vCPU) | ~$70 |
| S3: 50k photos x 400 KB = 20 GB | ~$1 |
| FCM, OSM tiles (low volume) | $0 |
| **Total for ~200 drivers** | **~$130** |

## Docs
- ADRs: [docs/adr](docs/adr)
- Diagrams (draw.io, 9 pages): [docs/diagrams](docs/diagrams)

## Owner todos
- Google Maps API key (`-PmapsApiKey=`), Firebase project (`google-services.json`, FCM service account), Play Console account.
