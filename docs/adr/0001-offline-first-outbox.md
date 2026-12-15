# 1. Offline first: Room outbox, WorkManager sync, server-side dedupe

Date: 2026-12-15. Status: accepted.

## Decision
- Every driver action (picked up, delivered, failed) is a Room outbox row with a UUID made on the phone; the UI shows
  the local state at once ("delivered (sending)").
- `SyncEngine` (plain Kotlin behind `Store` and `DeliveryApi` interfaces) runs photos -> events -> pings -> job changes.
  A network error aborts the pass and keeps everything queued; WorkManager retries with exponential backoff and
  waits for connectivity. A 401 stops the work until the driver signs in again.
- The server stores each event id once: a batch resent after a lost response returns "duplicate", which the phone
  treats as done.
- Job changes come by incremental sync (updated_at cursor), so a missed push loses nothing.

## Consequences
- Basements, rural roads and dead batteries do not lose deliveries. Unit tests cover order, lost responses,
  rejections and the cursor without an emulator.
