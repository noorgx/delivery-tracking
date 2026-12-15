# 4. Proof-of-delivery photos in object storage; push only wakes the app

Date: 2026-12-15. Status: accepted.

## Decision
- The phone names each photo (`driver/job/<uuid>.jpg`), uploads it before sending the delivered event, and retries
  safely (same key). The server checks the job belongs to the driver, the size (<= 8 MB) and the JPEG signature.
  Storage: MinIO locally and in CI, S3 in production (same API).
- New-job pushes go through a Postgres outbox to FCM HTTP v1. A push only triggers a sync: the job itself always comes
  from the API. Without FCM credentials the outbox drains in dry-run mode, so CI exercises the same path.
