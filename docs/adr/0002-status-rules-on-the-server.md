# 2. Delivery status rules live on the server

Date: 2026-12-15. Status: accepted.

## Decision
- Allowed transitions: assigned -> picked_up | failed, picked_up -> delivered | failed. Anything else is rejected
  with the reason, which the app shows ("not accepted: ...") instead of retrying forever.
- Events are applied in event-time order within a batch; an event older than the job's current status time is
  recorded as "stale" and not applied (late sync or a phone clock behind).
- Delivered requires a proof-of-delivery photo that already exists in storage.
- Every event is kept in `job_events` with `applied` true or false, for disputes.
