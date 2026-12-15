"""Drive a demo shift against a local server: two drivers move, one delivery with a photo. Usage: python scripts/demo_shift.py [base]"""
import json, sys, uuid, urllib.request
from datetime import datetime, timedelta, timezone

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"

def call(path, body=None, token=None, raw=None, ctype="application/json"):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(BASE + path, data=data, method="POST" if data is not None else "GET")
    if data is not None: req.add_header("content-type", ctype)
    if token: req.add_header("authorization", f"Bearer {token}")
    with urllib.request.urlopen(req, timeout=10) as r:
        txt = r.read().decode()
        return json.loads(txt) if txt else None

def login(d, pin): return call("/auth/login", {"driverId": d, "pin": pin})["token"]

now = datetime.now(timezone.utc)
iso = lambda t: t.isoformat().replace("+00:00", "Z")
amir, bea = login("drv-amir", "1234"), login("drv-bea", "5678")

# Amir: Piccadilly -> Northern Quarter; Bea: Salford Quays -> Deansgate.
routes = {amir: [(53.4774 + i * 0.0011, -2.2309 + i * 0.0006) for i in range(25)], bea: [(53.4712 + i * 0.0004, -2.2930 + i * 0.0021) for i in range(25)]}
for tok, pts in routes.items():
    pings = [{"at": iso(now - timedelta(seconds=(len(pts) - i) * 10)), "lat": la, "lon": lo, "accuracyM": 6, "speedMps": 7.5} for i, (la, lo) in enumerate(pts)]
    print("locations", call("/driver/locations", pings, tok))

photo_id = str(uuid.uuid4())
boundary = "demo" + uuid.uuid4().hex
jpeg = b"\xff\xd8\xff\xe0" + b"proof-of-delivery" * 20
body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"pod.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").encode() + jpeg + f"\r\n--{boundary}--\r\n".encode()
key = call(f"/driver/photos/job-1001/{photo_id}", raw=body, token=amir, ctype=f"multipart/form-data; boundary={boundary}")["photoKey"]
evs = [{"eventId": str(uuid.uuid4()), "jobId": "job-1001", "type": "picked_up", "at": iso(now - timedelta(minutes=12))},
       {"eventId": str(uuid.uuid4()), "jobId": "job-1001", "type": "delivered", "at": iso(now - timedelta(minutes=2)), "photoKey": key},
       {"eventId": str(uuid.uuid4()), "jobId": "job-1002", "type": "picked_up", "at": iso(now - timedelta(minutes=1))},
       {"eventId": str(uuid.uuid4()), "jobId": "job-2001", "type": "picked_up", "at": iso(now - timedelta(minutes=3))}]
print("events", call("/driver/events", evs[:3], amir), call("/driver/events", evs[3:], bea))
