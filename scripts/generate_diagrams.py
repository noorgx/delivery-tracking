"""Writes docs/diagrams/architecture.drawio (9 pages). Run: python scripts/generate_diagrams.py
Export: draw.io -x -f png -p <page, from 1> -o docs/diagrams/<n>.png docs/diagrams/architecture.drawio
"""

import pathlib
from xml.sax.saxutils import escape

OUT = pathlib.Path(__file__).resolve().parent.parent / "docs" / "diagrams" / "architecture.drawio"

# One color meaning on every page
OURS = "#1971C2"  # built in this repo
EXT = "#E8590C"  # outside systems and people's tools
DATA = "#2B8A3E"  # data stores, queues, caches
INFRA = "#495057"  # hosting, CI, network
RED = "#C92A2A"  # failure path
GREY = "#868E96"
FILL = {OURS: "#E7F5FF", EXT: "#FFF4E6", DATA: "#EBFBEE", INFRA: "#F1F3F5", RED: "#FFF5F5"}

# AWS architecture icon colors (official categories)
AWS_COMPUTE = "#ED7100"
AWS_DB = "#C925D1"
AWS_STORAGE = "#7AA116"
AWS_NET = "#8C4FFF"
AWS_SEC = "#DD344C"
AWS_MGMT = "#E7157B"
AWS_APP = "#E7157B"


class Page:
    def __init__(self, key, name, w=1500, h=900):
        self.key, self.name, self.w, self.h = key, name, w, h
        self.cells, self.n = [], 1

    def id(self):
        self.n += 1
        return f"{self.key}{self.n}"

    def add(self, style, value="", x=0, y=0, w=120, h=60, parent="1", edge=False, src=None, tgt=None, points=None):
        cid = self.id()
        a = f'id="{cid}" value="{escape(value, {chr(34): "&quot;"})}" style="{style}" parent="{parent}"'
        if edge:
            a += ' edge="1"' + (f' source="{src}"' if src else "") + (f' target="{tgt}"' if tgt else "")
            pts = ""
            if points:
                pts = '<Array as="points">' + "".join(f'<mxPoint x="{px}" y="{py}"/>' for px, py in points) + "</Array>"
            geo = f'<mxGeometry relative="1" as="geometry">{pts}</mxGeometry>'
        else:
            a += ' vertex="1"'
            geo = f'<mxGeometry x="{x}" y="{y}" width="{w}" height="{h}" as="geometry"/>'
        self.cells.append(f"<mxCell {a}>{geo}</mxCell>")
        return cid

    def title(self, text, sub=""):
        self.add("text;html=1;fontSize=20;fontStyle=1;align=left;verticalAlign=middle;", text, 40, 16, 1000, 32)
        if sub:
            self.add("text;html=1;fontSize=12;fontColor=#495057;align=left;verticalAlign=middle;", sub, 40, 46, 1300, 22)

    def box(self, label, x, y, w, h, color, bold=False, size=12):
        return self.add(
            f"rounded=1;arcSize=8;html=1;whiteSpace=wrap;fillColor={FILL.get(color, '#FFFFFF')};strokeColor={color};"
            f"strokeWidth=1.5;fontSize={size};{'fontStyle=1;' if bold else ''}",
            label, x, y, w, h,
        )

    def db(self, label, x, y, w=120, h=74, color=DATA):
        return self.add(
            f"shape=cylinder3;boundedLbl=1;backgroundOutline=1;size=10;html=1;whiteSpace=wrap;fillColor={FILL[color]};"
            f"strokeColor={color};strokeWidth=1.5;fontSize=11;",
            label, x, y, w, h,
        )

    def queue(self, label, x, y, w=150, h=48):
        return self.add(
            f"shape=mxgraph.basic.layered_rect;dx=8;html=1;whiteSpace=wrap;fillColor={FILL[DATA]};strokeColor={DATA};"
            "strokeWidth=1.5;fontSize=11;",
            label, x, y, w, h,
        )

    def redis(self, label, x, y, size=54):
        # Official Redis logo shape from the draw.io "mscae" / "cisco" set is not stable; use the AWS ElastiCache icon.
        return self.aws("elasticache_for_redis", label, x, y, AWS_DB, size)

    def group(self, label, x, y, w, h, color, dashed=True):
        return self.add(
            f"rounded=1;arcSize=3;html=1;fillColor=none;{'dashed=1;' if dashed else ''}strokeColor={color};strokeWidth=2;"
            f"verticalAlign=top;align=left;spacingLeft=10;spacingTop=4;fontStyle=1;fontColor={color};fontSize=12;",
            label, x, y, w, h,
        )

    def aws_group(self, kind, label, x, y, w, h, stroke, dashed=False):
        icons = {"cloud": "group_aws_cloud_alt", "region": "group_region", "vpc": "group_vpc2",
                 "public": "group_security_group", "private": "group_security_group", "az": None}
        icon = icons.get(kind)
        style = (
            f"points=[];outlineConnect=0;html=1;whiteSpace=wrap;fontSize=12;fontStyle=1;container=1;collapsible=0;"
            f"recursiveResize=0;shape=mxgraph.aws4.group;grIcon=mxgraph.aws4.{icon};strokeColor={stroke};fillColor=none;"
            f"verticalAlign=top;align=left;spacingLeft=30;fontColor={stroke};{'dashed=1;' if dashed else 'dashed=0;'}"
            if icon else
            f"rounded=0;html=1;fillColor=none;dashed=1;strokeColor={stroke};verticalAlign=top;align=center;fontColor={stroke};fontSize=12;fontStyle=1;"
        )
        return self.add(style, label, x, y, w, h)

    def aws(self, res, label, x, y, color, size=54):
        return self.add(
            f"sketch=0;outlineConnect=0;fontColor=#232F3E;gradientColor=none;fillColor={color};strokeColor=#ffffff;dashed=0;"
            f"verticalLabelPosition=bottom;verticalAlign=top;align=center;html=1;fontSize=11;fontStyle=0;aspect=fixed;"
            f"shape=mxgraph.aws4.resourceIcon;resIcon=mxgraph.aws4.{res};labelBackgroundColor=#FFFFFF;",
            label, x, y, size, size,
        )

    def person(self, label, x, y):
        return self.add(
            "shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;html=1;outlineConnect=0;fontSize=12;"
            "strokeColor=#343A40;fillColor=#FFFFFF;",
            label, x, y, 30, 56,
        )

    def arrow(self, s, t, label="", color=GREY, dashed=False, points=None, both=False):
        return self.add(
            f"edgeStyle=orthogonalEdgeStyle;rounded=1;html=1;endArrow=block;endFill=1;strokeColor={color};strokeWidth=1.5;"
            f"fontSize=10;labelBackgroundColor=#FFFFFF;{'dashed=1;' if dashed else ''}{'startArrow=block;startFill=1;' if both else ''}",
            label, edge=True, src=s, tgt=t, points=points,
        )

    def line(self, s, t, label=""):
        return self.add(f"endArrow=none;html=1;strokeColor={GREY};fontSize=10;labelBackgroundColor=#FFFFFF;", label, edge=True, src=s, tgt=t)

    def text(self, label, x, y, w=300, h=24, size=11, bold=False, color="#212529", align="left"):
        return self.add(
            f"text;html=1;whiteSpace=wrap;align={align};verticalAlign=middle;fontSize={size};fontColor={color};"
            f"{'fontStyle=1;' if bold else ''}",
            label, x, y, w, h,
        )

    def legend(self, x, y):
        self.text("Legend", x, y, 120, 20, 12, True)
        for i, (c, t) in enumerate([(OURS, "Built in this repo"), (EXT, "Outside system / user tool"),
                                    (DATA, "Data store / queue / cache"), (INFRA, "Hosting / CI / network"),
                                    (RED, "Failure path")]):
            self.add(f"rounded=1;html=1;fillColor={FILL[c]};strokeColor={c};strokeWidth=1.5;", "", x, y + 26 + i * 22, 16, 14)
            self.text(t, x + 24, y + 21 + i * 22, 190, 22, 11)

    def table(self, title, fields, x, y, color=DATA, w=240):
        h = 26 + 16 * len(fields)
        cid = self.add(
            f"swimlane;fontStyle=1;startSize=26;fillColor={FILL.get(color, '#fff')};strokeColor={color};html=1;fontSize=12;",
            title, x, y, w, h,
        )
        self.add("text;html=1;align=left;verticalAlign=top;spacingLeft=6;fontSize=10;whiteSpace=wrap;",
                 "<br>".join(fields), 0, 26, w, h - 26, parent=cid)
        return cid

    def az(self, path, label, x, y, size=50):
        return self.add(
            f"image;aspect=fixed;html=1;points=[];align=center;fontSize=11;image=img/lib/azure2/{path}.svg;"
            "verticalLabelPosition=bottom;verticalAlign=top;labelBackgroundColor=#FFFFFF;",
            label, x, y, size, size,
        )

    def phone(self, label, x, y, color=OURS):
        return self.add(
            f"shape=mxgraph.android.phone2;strokeWidth=2;html=1;fillColor={FILL[color]};strokeColor={color};"
            "verticalLabelPosition=bottom;verticalAlign=top;fontSize=11;whiteSpace=wrap;",
            label, x, y, 50, 90,
        )

    def state(self, label, x, y, color=OURS, w=150, h=50):
        return self.add(
            f"rounded=1;arcSize=30;html=1;whiteSpace=wrap;fillColor={FILL[color]};strokeColor={color};fontSize=11;",
            label, x, y, w, h,
        )

    def dot(self, x, y):
        return self.add("ellipse;html=1;fillColor=#212529;strokeColor=none;", "", x, y, 20, 20)

    def xml(self):
        edges = [c for c in self.cells if 'edge="1"' in c]
        others = [c for c in self.cells if 'edge="1"' not in c]
        body = '<mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(edges + others)
        return (
            f'<diagram id="{self.key}" name="{escape(self.name)}"><mxGraphModel dx="{self.w}" dy="{self.h}" grid="1" gridSize="10" '
            f'guides="1" tooltips="1" connect="1" arrows="1" fold="1" page="1" pageScale="1" pageWidth="{self.w}" '
            f'pageHeight="{self.h}" math="0" shadow="0"><root>{body}</root></mxGraphModel></diagram>'
        )


pages = []


def msg(p, xs, a, b, label, y, color="#212529"):
    p.add(f"endArrow=block;endFill=1;html=1;strokeColor={color};fontSize=10;labelBackgroundColor=#FFFFFF;fontColor={color};", label, edge=True)
    p.cells[-1] = p.cells[-1].replace('<mxGeometry relative="1" as="geometry"></mxGeometry>',
        f'<mxGeometry relative="1" as="geometry"><mxPoint x="{xs[a]}" y="{y}" as="sourcePoint"/><mxPoint x="{xs[b]}" y="{y}" as="targetPoint"/></mxGeometry>')


def lifelines(p, cols, top=90, gap=270, x0=60, height=780):
    xs = []
    for i, (n, c) in enumerate(cols):
        x = x0 + i * gap
        xs.append(x + 90)
        p.box(f"<b>{n}</b>", x, top, 180, 40, c)
        p.add(f"line;strokeWidth=1;direction=south;html=1;dashed=1;strokeColor={GREY};", "", x + 89, top + 40, 2, height)
    return xs


# ---------- 1. Context ----------
p = Page("ctx", "1 System context", 1400, 700)
p.title("System context (C4 level 1)", "Drivers deliver offline-safe; dispatch sees them live")
drv = p.person("Driver (Android)", 60, 180)
dsp = p.person("Dispatcher", 60, 430)
sysb = p.box("<b>Delivery tracking</b><br>Kotlin app + Ktor server<br>+ live dispatch board", 330, 290, 300, 100, OURS)
fcm = p.box("<b>Firebase Cloud Messaging</b><br>new-job pushes", 760, 140, 280, 60, EXT)
maps = p.box("<b>Google Maps SDK</b> (app)<br>OpenStreetMap (board)", 760, 290, 280, 60, EXT)
s3 = p.box("<b>Object storage</b> (S3 / MinIO)<br>proof-of-delivery photos", 760, 440, 280, 60, EXT)
p.arrow(drv, sysb, "jobs, events, photos, locations")
p.arrow(dsp, sysb, "assign jobs, live map")
p.arrow(sysb, fcm, "push")
p.arrow(sysb, maps, "tiles", dashed=True)
p.arrow(sysb, s3, "photos")
p.legend(1110, 420)
pages.append(p)

# ---------- 2. Containers ----------
p = Page("cnt", "2 Containers", 1600, 820)
p.title("Containers (C4 level 2)")
p.group("Android app (Kotlin, Compose)", 40, 90, 520, 680, OURS)
ui = p.box("<b>Compose UI</b><br>jobs + map, job detail, camera", 70, 130, 460, 60, OURS)
room = p.db("<b>Room</b><br>jobs, outbox, pings, cursor", 150, 240, 300, 100)
wm = p.box("<b>SyncWorker</b> (WorkManager)<br>SyncEngine: photos, events, pings, jobs", 70, 390, 460, 60, OURS)
loc = p.box("<b>LocationService</b> (foreground)<br>10 s / 25 m fixes -> Room", 70, 490, 460, 60, OURS)
push = p.box("<b>PushService</b> (FCM)<br>wake -> sync", 70, 590, 460, 60, OURS)
srv = p.box("<b>Ktor server</b> (Netty, JWT)<br>/driver/*, /dispatch/*, WebSocket", 700, 300, 380, 80, OURS)
pg = p.db("Postgres 17<br>drivers, jobs, job_events,<br>locations, push_outbox", 760, 480, 260, 110)
s3 = p.box("MinIO / S3", 1180, 300, 200, 50, INFRA)
fcm = p.box("FCM HTTP v1", 1180, 400, 200, 50, EXT)
board = p.box("<b>Dispatch board</b><br>Tabler + Leaflet + OSM", 700, 130, 380, 60, OURS)
p.arrow(ui, room, "")
p.arrow(room, wm, "")
p.arrow(loc, room, "", points=[(560, 520), (560, 290), (450, 290)])
p.arrow(push, wm, "", points=[(40, 620), (40, 420)])
p.arrow(wm, srv, "HTTPS", points=[(620, 420), (620, 340)])
p.arrow(srv, pg, "")
p.arrow(srv, s3, "")
p.arrow(srv, fcm, "", points=[(1130, 360), (1130, 425)])
p.arrow(srv, board, "WebSocket", dashed=True)
p.legend(1180, 560)
pages.append(p)

# ---------- 3. Deployment ----------
p = Page("dep", "3 Deployment", 1500, 700)
p.title("Deployment")
p.group("Production (needs the owner's accounts)", 40, 90, 860, 560, INFRA)
for i, (t, c) in enumerate([("server container (JRE 21) x 2 behind a load balancer", OURS), ("managed Postgres", DATA), ("S3 bucket for photos", DATA),
                             ("Firebase project (FCM) + Google Maps key", EXT), ("Play Store internal track", EXT)]):
    p.box(t, 70, 130 + i * 95, 800, 70, c)
p.group("GitHub Actions", 960, 90, 500, 560, INFRA)
for i, t in enumerate(["server: Ktor test host + Testcontainers (5 API tests)", "android: unit tests + debug APK", "stack: compose, photo to MinIO, delivery, k6 location ingest"]):
    p.box(t, 980, 130 + i * 120, 460, 80, INFRA)
pages.append(p)

# ---------- 4. Data flow ----------
p = Page("df", "4 Data flow", 1650, 600)
p.title("Data flow: a delivery made in a basement")
a = p.box("tap Delivered<br>(photo taken)", 40, 150, 170, 70, OURS)
b = p.db("Room outbox<br>event + photo path", 260, 140, 180, 90)
c = p.box("no signal:<br>WorkManager waits", 260, 300, 180, 60, INFRA)
d = p.box("upload photo<br>(phone-chosen key)", 490, 150, 190, 70, OURS)
e = p.box("POST /driver/events<br>(event id, photo key)", 730, 150, 210, 70, OURS)
f = p.db("job_events (once)<br>jobs.status", 990, 140, 200, 90)
g = p.box("WebSocket -> board<br>marker turns green", 1240, 150, 220, 70, OURS)
r = p.box("rejected (rule) -> shown,<br>not retried; stale -> cleared", 730, 300, 250, 60, RED)
for x, y in [(a, b), (b, d), (d, e), (e, f), (f, g)]:
    p.arrow(x, y, "")
p.arrow(b, c, "", dashed=True)
p.arrow(e, r, "", color=RED)
p.legend(60, 420)
pages.append(p)

# ---------- 5. Sequence ----------
p = Page("seq", "5 Sequence", 1700, 920)
p.title("Sequence: offline delivery, then sync", "Normal path in black, failure paths in red")
xs = lifelines(p, [("Driver", EXT), ("App + Room", OURS), ("WorkManager", OURS), ("Ktor server", OURS), ("MinIO", DATA), ("Dispatch board", OURS)], height=780)
msg(p, xs, 0, 1, "photo + Delivered (offline)", 160)
msg(p, xs, 1, 2, "enqueue sync (network constraint)", 200)
msg(p, xs, 2, 3, "connectivity back: POST photo (uuid key)", 250)
msg(p, xs, 3, 4, "put driver/job/uuid.jpg", 290)
msg(p, xs, 2, 3, "POST /driver/events [picked_up, delivered]", 335)
msg(p, xs, 3, 5, "job change over WebSocket", 375)
msg(p, xs, 3, 2, "[applied, applied]", 415)
msg(p, xs, 2, 3, "POST /driver/locations (batch) ; GET /driver/jobs?since", 455)
p.add(f"rounded=1;arcSize=4;html=1;whiteSpace=wrap;fillColor=none;strokeColor={RED};strokeWidth=1.5;fontSize=12;align=left;verticalAlign=top;spacingLeft=12;spacingTop=6;",
      "<b>alt: failure paths</b>", 40, 500, 1640, 400)
msg(p, xs, 3, 2, "response lost -> retry -> 'duplicate' -> done", 550, RED)
msg(p, xs, 3, 2, "no photo -> 'rejected: proof-of-delivery photo missing'", 595, RED)
msg(p, xs, 3, 2, "event older than status -> 'stale' (recorded, not applied)", 640, RED)
msg(p, xs, 3, 2, "401 -> stop, ask to sign in", 685, RED)
msg(p, xs, 3, 2, "5xx / timeout -> retry with backoff", 730, RED)
msg(p, xs, 3, 2, "resent location batch -> stored 0", 775, RED)
pages.append(p)

# ---------- 6. Use cases ----------
p = Page("uc", "6 Use cases", 1400, 640)
p.title("Use cases")
d = p.person("Driver", 80, 220)
s = p.person("Dispatcher", 1250, 260)
p.group("Delivery tracking", 260, 90, 900, 500, OURS)
items = [("See today's jobs on a map", 290, 130), ("Mark picked up / delivered / failed", 290, 210), ("Take a proof-of-delivery photo", 290, 290),
         ("Work offline", 290, 370), ("Share location while on shift", 290, 450), ("Assign a job (driver gets a push)", 740, 200), ("Watch drivers live", 740, 300),
         ("See delivery status change", 740, 400)]
els = [p.add(f"ellipse;html=1;whiteSpace=wrap;fillColor={FILL[OURS]};strokeColor={OURS};fontSize=11;", t, x, y, 380, 56) for t, x, y in items]
for k in range(5):
    p.line(d, els[k])
for k in (5, 6, 7):
    p.line(s, els[k])
pages.append(p)

# ---------- 7. Modules ----------
p = Page("mod", "7 Modules", 1400, 640)
p.title("Modules")
for k, (t, f) in enumerate([("server: App.kt", ["routes, rules, apply()"]), ("server: Db.kt / Storage.kt", ["JDBC helpers, MinIO / memory"]),
                            ("server: Live.kt / Push.kt", ["WebSocket fan-out, FCM outbox"]), ("server: dispatch.html", ["Tabler + Leaflet board"])]):
    p.table(t, f, 60, 110 + k * 110, OURS, 360)
for k, (t, f) in enumerate([("app: data/Api.kt, Db.kt", ["OkHttp client, Room entities + DAO"]), ("app: sync/SyncEngine.kt", ["photos, events, pings, jobs"]),
                            ("app: location/, push/", ["foreground service, FCM"]), ("app: ui/MainActivity.kt", ["Compose screens, camera, map"])]):
    p.table(t, f, 500, 110 + k * 110, OURS, 380)
p.table("tests", ["server: 5 API tests (Testcontainers)", "app: 6 unit tests (engine, HTTP)", "CI stack + k6"], 960, 110, INFRA, 360)
pages.append(p)

# ---------- 8. ERD ----------
p = Page("erd", "8 ERD", 1500, 640)
p.title("Server database (the phone mirrors jobs + outbox in Room)")
dr = p.table("drivers", ["<b>id</b>", "name, pin_hash, salt", "last_lat, last_lon, last_seen", "fcm_token"], 60, 110, DATA, 280)
jb = p.table("jobs", ["<b>id</b>", "driver_id, customer, address, lat, lon", "status, status_at", "pod_photo_key, version, updated_at"], 400, 110, OURS, 320)
ev = p.table("job_events", ["<b>event_id</b> uuid", "job_id, driver_id, type, at", "photo_key, applied"], 780, 110, OURS, 280)
lc = p.table("locations", ["<b>driver_id, at</b>", "lat, lon, accuracy, speed"], 400, 360, DATA, 320)
po = p.table("push_outbox", ["<b>id</b>", "driver_id, title, body, data", "status, attempts"], 780, 360, INFRA, 280)
rel = f"edgeStyle=entityRelationEdgeStyle;html=1;endArrow=ERmandOne;startArrow=ERzeroToMany;strokeColor={GREY};"
for a, b in [(jb, dr), (ev, jb), (lc, dr)]:
    p.add(rel, edge=True, src=a, tgt=b)
pages.append(p)

# ---------- 9. States ----------
p = Page("st", "9 State machine", 1500, 560)
p.title("State machines: a job (server) and an outbox event (phone)")
d1 = p.dot(40, 135)
a = p.state("assigned", 100, 120, EXT)
pu = p.state("picked_up", 380, 120, OURS)
dl = p.state("delivered (photo)", 660, 60, DATA, 170)
fl = p.state("failed", 660, 180, RED)
p.arrow(d1, a, "")
p.arrow(a, pu, "")
p.arrow(pu, dl, "", points=[(560, 85)])
p.arrow(pu, fl, "", points=[(560, 205)])
p.arrow(a, fl, "", points=[(175, 250), (745, 250)])
d2 = p.dot(40, 395)
q = p.state("pending (Room)", 100, 380, EXT, 170)
dn = p.state("done", 450, 330, DATA)
fe = p.state("failed (shown)", 450, 440, RED)
p.arrow(d2, q, "")
p.arrow(q, dn, "applied / duplicate / stale")
p.arrow(q, fe, "rejected")
p.arrow(q, q, "network error: stays, backoff", points=[(150, 350), (230, 350)])
p.legend(1250, 300)
pages.append(p)

OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text('<mxfile host="generate_diagrams.py">' + "".join(pg.xml() for pg in pages) + "</mxfile>\n", encoding="utf-8")
print(f"wrote {OUT} ({len(pages)} pages)")
