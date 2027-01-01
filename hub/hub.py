#!/usr/bin/env python3
"""Keeps the immersion time of each device, so that every device can show the sum.

A device posts its own time to /sync and gets back what the others sent. Request and answer are
signed (HMAC-SHA256) with the key that build.sh puts in the app. The time spent in Terebi on this
computer is added from Terebi's own log, which is only read.
"""
import datetime as dt
import hashlib
import hmac
import json
import os
import re
import sqlite3
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("HITARU_PORT", "8797"))
DATA = os.path.expanduser(os.environ.get("HITARU_DATA", "~/.local/share/hitaru"))
KEY = open(os.path.expanduser("~/.local/share/hitaru-build/sync-key")).read().strip().encode()
TEREBI_LOG = os.path.expanduser("~/.local/share/Telly/telly-log.sqlite")
TEREBI = "com.telly.player.fork"
LIMIT = 4_000_000
lock = threading.Lock()


def sign(body):
    return hmac.new(KEY, body, hashlib.sha256).hexdigest()


def clean(d):
    """Only the expected fields, with the expected types."""
    day = re.compile(r"\d{4}-\d\d-\d\d$")
    return {
        "name": str(d.get("name", ""))[:60],
        "days": {k: {str(s): float(v) for s, v in x.items() if 0 < float(v) <= 90000}
                 for k, x in d.get("days", {}).items() if day.match(k)},
        "past": [{"source": str(p["source"]), "from": int(p["from"]), "to": int(p["to"]), "seconds": float(p["seconds"])}
                 for p in d.get("past", [])],
        "names": {str(k): str(v)[:60] for k, v in d.get("names", {}).items()},
    }


def merge(old, new):
    """Counted time only grows, so the larger value wins: a reinstalled app gets its history back."""
    days = {k: dict(v) for k, v in old.get("days", {}).items()}
    for k, x in new["days"].items():
        for s, v in x.items():
            days.setdefault(k, {})[s] = max(v, days.get(k, {}).get(s, 0))
    known = {p["source"] for p in old.get("past", [])}
    return {"name": new["name"], "at": int(time.time() * 1000), "days": days,
            "past": old.get("past", []) + [p for p in new["past"] if p["source"] not in known],
            "names": {**old.get("names", {}), **new["names"]}}


def computer():
    days = {}
    try:
        with sqlite3.connect(f"file:{TEREBI_LOG}?mode=ro", uri=True, timeout=5) as c:
            for start, seconds in c.execute("SELECT started_at, seconds FROM episodes_played WHERE seconds > 0"):
                d = days.setdefault(dt.datetime.fromtimestamp(start / 1000).date().isoformat(), {})
                d[TEREBI] = d.get(TEREBI, 0) + seconds
    except sqlite3.Error as e:
        print("Terebi log:", e, flush=True)
        return None
    return {"name": "Computer", "at": int(time.time() * 1000), "days": days, "past": [], "names": {TEREBI: "Terebi"}}


def sync(device, sent):
    path = os.path.join(DATA, "devices.json")
    with lock:
        devices = json.load(open(path)) if os.path.exists(path) else {}
        devices[device] = merge(devices.get(device, {}), clean(sent))
        with open(path + ".new", "w") as f:
            json.dump(devices, f)
        os.replace(path + ".new", path)
    pc = computer()
    others = {k: v for k, v in devices.items() if k != device}
    if pc:
        others["computer"] = pc
    return {"own": devices[device], "others": others}


class Handler(BaseHTTPRequestHandler):
    timeout = 20

    def do_POST(self):
        size = int(self.headers.get("Content-Length") or 0)
        if self.path != "/sync" or not 0 < size <= LIMIT:
            return self.send_error(404)
        body = self.rfile.read(size)
        if not hmac.compare_digest(sign(body), self.headers.get("X-Signature", "")):
            return self.send_error(403)
        try:
            d = json.loads(body)
            out = json.dumps(sync(re.fullmatch(r"[0-9a-f]{8,64}", d["device"])[0], d)).encode()
        except (KeyError, TypeError, ValueError, AttributeError):
            return self.send_error(400)
        self.send_response(200)
        self.send_header("Content-Length", str(len(out)))
        self.send_header("X-Signature", sign(out))
        self.end_headers()
        self.wfile.write(out)

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    os.makedirs(DATA, mode=0o700, exist_ok=True)
    server = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    if "HITARU_PORT" not in os.environ:
        try:  # lets a device on the same network find this computer whatever its address
            subprocess.Popen(["avahi-publish", "-s", "Hitaru", "_hitaru._tcp", str(PORT)], stdout=subprocess.DEVNULL)
        except OSError as e:
            print("avahi-publish:", e, flush=True)
    server.serve_forever()
