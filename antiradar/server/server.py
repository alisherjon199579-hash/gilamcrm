"""Antiradar baza serveri (faqat standart kutubxona, o'rnatish shart emas).

Ishga tushirish:  python3 server.py  (port 8080)

GET  /api/cameras?since=<unix>   -> kameralar ro'yxati (holati "removed" bo'lmaganlar)
POST /api/report   {lat, lon, type, bearing?, speed_limit?}   -> yangi xabar
POST /api/confirm  {id, ok: true|false}                       -> tasdiqlash / inkor
"""
import json
import sqlite3
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

DB = "cameras.db"
CONFIRM_AT = 3  # nechta tasdiqdan keyin "confirmed"
REMOVE_AT = 3   # nechta inkordan keyin "removed"
DUP_METERS = 50  # shu masofadagi xabar mavjud kamera deb hisoblanadi

TYPES = {"stationary", "average", "mobile", "light", "user"}


def db():
    con = sqlite3.connect(DB)
    con.row_factory = sqlite3.Row
    con.execute(
        """CREATE TABLE IF NOT EXISTS cameras (
            id TEXT PRIMARY KEY, lat REAL, lon REAL, type TEXT,
            bearing REAL, speed_limit INTEGER,
            status TEXT DEFAULT 'new', yes INTEGER DEFAULT 1, no INTEGER DEFAULT 0,
            updated INTEGER)"""
    )
    return con


def near(lat1, lon1, lat2, lon2):
    # tekis yaqinlashuv, 50 m uchun yetarli aniqlikda
    dy = (lat1 - lat2) * 111320.0
    dx = (lon1 - lon2) * 111320.0 * 0.76
    return (dx * dx + dy * dy) ** 0.5


def public(row):
    return {
        "id": row["id"], "lat": row["lat"], "lon": row["lon"], "type": row["type"],
        "bearing": row["bearing"], "speed_limit": row["speed_limit"],
        "status": row["status"],
    }


def report(con, body):
    lat, lon = float(body["lat"]), float(body["lon"])
    if not (-90 <= lat <= 90 and -180 <= lon <= 180):
        raise ValueError("koordinata noto'g'ri")
    typ = body.get("type", "user")
    if typ not in TYPES:
        raise ValueError("tur noto'g'ri")
    now = int(time.time())
    for r in con.execute("SELECT * FROM cameras WHERE status != 'removed'"):
        if near(lat, lon, r["lat"], r["lon"]) < DUP_METERS:
            yes = r["yes"] + 1
            status = "confirmed" if yes >= CONFIRM_AT else r["status"]
            con.execute("UPDATE cameras SET yes=?, status=?, updated=? WHERE id=?",
                        (yes, status, now, r["id"]))
            con.commit()
            return {"id": r["id"], "merged": True}
    cid = uuid.uuid4().hex[:12]
    con.execute(
        "INSERT INTO cameras (id, lat, lon, type, bearing, speed_limit, updated) VALUES (?,?,?,?,?,?,?)",
        (cid, lat, lon, typ, body.get("bearing"), body.get("speed_limit"), now),
    )
    con.commit()
    return {"id": cid, "merged": False}


def confirm(con, body):
    r = con.execute("SELECT * FROM cameras WHERE id=?", (body["id"],)).fetchone()
    if not r:
        raise ValueError("topilmadi")
    now = int(time.time())
    if body.get("ok", True):
        yes = r["yes"] + 1
        status = "confirmed" if yes >= CONFIRM_AT else r["status"]
        con.execute("UPDATE cameras SET yes=?, status=?, updated=? WHERE id=?",
                    (yes, status, now, r["id"]))
    else:
        no = r["no"] + 1
        status = "removed" if no >= REMOVE_AT else r["status"]
        con.execute("UPDATE cameras SET no=?, status=?, updated=? WHERE id=?",
                    (no, status, now, r["id"]))
    con.commit()
    return {"ok": True}


class Handler(BaseHTTPRequestHandler):
    def _send(self, code, obj):
        data = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        u = urlparse(self.path)
        if u.path != "/api/cameras":
            return self._send(404, {"error": "not found"})
        since = int(parse_qs(u.query).get("since", ["0"])[0])
        con = db()
        rows = con.execute(
            "SELECT * FROM cameras WHERE status != 'removed' AND updated >= ?", (since,)
        ).fetchall()
        self._send(200, [public(r) for r in rows])

    def do_POST(self):
        try:
            n = int(self.headers.get("Content-Length", 0))
            if n > 4096:
                return self._send(413, {"error": "too large"})
            body = json.loads(self.rfile.read(n) or b"{}")
            con = db()
            if self.path == "/api/report":
                return self._send(200, report(con, body))
            if self.path == "/api/confirm":
                return self._send(200, confirm(con, body))
            self._send(404, {"error": "not found"})
        except (KeyError, ValueError, TypeError) as e:
            self._send(400, {"error": str(e)})

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    db().close()
    print("Server: http://0.0.0.0:8080")
    ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
