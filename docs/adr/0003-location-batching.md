# 3. Foreground location, stored first, sent in batches

Date: 2026-12-15. Status: accepted.

## Decision
- A foreground service (type location) asks for a fix every 10 s or 25 m (high accuracy) while the driver is on shift.
- Fixes go to Room; the sync worker sends them in batches of up to 500 (it is triggered every ~20 fixes). One request
  per fix would keep the radio awake and drain the battery.
- Server: `locations (driver_id, at)` primary key, so a resent batch inserts nothing; the newest fix updates the
  driver's position and goes to dispatcher boards over a WebSocket.
