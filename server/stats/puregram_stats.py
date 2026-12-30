#!/usr/bin/env python3
"""How many devices use PureGram. What is kept and how it is set up: README.md beside this file."""
import asyncio
import base64
import collections
import hashlib
import json
import os
import re
import secrets
import signal
import sqlite3
import ssl
import sys
import time

DAY = 86400
ZONE = 3 * 3600
ONLINE = 200
CODE_LIFE = 15 * 60
MOST_DEVICES = 500000
MOST_BADGES = 200000
BADGE_LIFE = 90 * DAY
BADGE_SESSIONS = 30
BADGE_PAUSE = 20
ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
FIELDS = {
    "platform": r"ios|android",
    "build": r"[0-9]{1,8}",
    "os": r"[0-9.]{1,12}",
    "device": r"[A-Za-z0-9,._ -]{1,40}",
    "lang": r"[a-z]{2,3}",
}
SCHEMA = """
CREATE TABLE IF NOT EXISTS devices(id BLOB PRIMARY KEY, first INTEGER, last INTEGER, platform TEXT, build TEXT, os TEXT, device TEXT, lang TEXT) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS devices_last ON devices(last);
CREATE TABLE IF NOT EXISTS days(day INTEGER PRIMARY KEY, active INTEGER DEFAULT 0, new INTEGER DEFAULT 0, peak INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS hours(hour INTEGER PRIMARY KEY, peak INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS admins(token BLOB PRIMARY KEY, name TEXT, created INTEGER, last INTEGER);
CREATE TABLE IF NOT EXISTS codes(code BLOB PRIMARY KEY, name TEXT, expires INTEGER);
CREATE TABLE IF NOT EXISTS badges(session BLOB PRIMARY KEY, user BLOB, last INTEGER) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS badges_user ON badges(user, last);
"""


def digest(text):
    return hashlib.sha256(text.encode()).digest()


def day_of(now):
    return int(now + ZONE) // DAY


def date_of(day):
    return time.strftime("%Y-%m-%d", time.gmtime(day * DAY))


class Refused(Exception):
    def __init__(self, status):
        self.status = status


class Limiter:
    """`burst` requests at once, then `rate` a second, for each address. Addresses live only in memory."""

    def __init__(self, burst, rate):
        self.burst, self.rate, self.entries = burst, rate, {}

    def allow(self, key, now):
        if len(self.entries) > 20000:
            self.entries = {k: v for k, v in self.entries.items() if v[0] + (now - v[1]) * self.rate < self.burst}
        left, at = self.entries.get(key, (self.burst, now))
        left = min(self.burst, left + (now - at) * self.rate)
        if left < 1:
            self.entries[key] = (left, now)
            return False
        self.entries[key] = (left - 1, now)
        return True


class Stats:
    def __init__(self, path, clock=time.time):
        self.path, self.clock, self.started = path, clock, clock()
        self.db = sqlite3.connect(path, timeout=10, isolation_level=None)
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.execute("PRAGMA synchronous=NORMAL")
        self.db.executescript(SCHEMA)
        self.online = collections.OrderedDict()
        for key, last in self.db.execute("SELECT id, last FROM devices WHERE last > ? ORDER BY last", (self.started - ONLINE,)):
            self.online[key] = last
        self.pings = Limiter(120, 2)
        self.new = Limiter(200, 200 / DAY)
        self.pairings = Limiter(5, 1 / 120)
        self.badge_calls = Limiter(60, 0.5)
        self.badge_joins = Limiter(100, 100 / DAY)
        self.badge_list, self.badge_tag, self.badge_time, self.badge_old = b"", "", 0, True

    def begin(self):
        if not self.db.in_transaction:
            self.db.execute("BEGIN")

    def commit(self):
        if self.db.in_transaction:
            self.db.execute("COMMIT")

    def count_online(self):
        limit = self.clock() - ONLINE
        while self.online and next(iter(self.online.values())) < limit:
            self.online.popitem(last=False)
        return len(self.online)

    def ping(self, address, body):
        now = self.clock()
        if not self.pings.allow(address, now):
            raise Refused(429)
        if not isinstance(body, dict) or not re.fullmatch(r"[0-9a-f]{32}", str(body.get("id", ""))):
            raise Refused(400)
        values = {}
        for name, pattern in FIELDS.items():
            value = str(body.get(name, ""))
            if not re.fullmatch(pattern, value):
                raise Refused(400)
            values[name] = value
        key, today = digest(body["id"])[:16], day_of(now)
        known = self.db.execute("SELECT last FROM devices WHERE id = ?", (key,)).fetchone()
        if known is None and (not self.new.allow(address, now) or self.db.execute("SELECT count(*) FROM devices").fetchone()[0] >= MOST_DEVICES):
            raise Refused(429)
        self.begin()
        self.db.execute("INSERT OR IGNORE INTO days(day) VALUES(?)", (today,))
        if known is None:
            self.db.execute("INSERT INTO devices VALUES(?,?,?,?,?,?,?,?)", (key, int(now), int(now), *values.values()))
            self.db.execute("UPDATE days SET active = active + 1, new = new + 1 WHERE day = ?", (today,))
        else:
            self.db.execute("UPDATE devices SET last=?, platform=?, build=?, os=?, device=?, lang=? WHERE id=?", (int(now), *values.values(), key))
            if day_of(known[0]) < today:
                self.db.execute("UPDATE days SET active = active + 1 WHERE day = ?", (today,))
        self.online.pop(key, None)
        if body.get("state") != "left":
            self.online[key] = now
            count, hour = self.count_online(), int(now) // 3600
            self.db.execute("UPDATE days SET peak = max(peak, ?) WHERE day = ?", (count, today))
            self.db.execute("INSERT INTO hours VALUES(?, ?) ON CONFLICT(hour) DO UPDATE SET peak = max(peak, excluded.peak)", (hour, count))

    def badge(self, address, body):
        """One session of PureGram: it is there, or it has ended. A user has the badge while there is at least one."""
        now = self.clock()
        if not self.badge_calls.allow(address, now):
            raise Refused(429)
        if not isinstance(body, dict) or not re.fullmatch(r"[0-9a-f]{16}", str(body.get("user", ""))) or not re.fullmatch(r"[0-9a-f]{32}", str(body.get("session", ""))) or body.get("state") not in ("here", "left"):
            raise Refused(400)
        user, key = bytes.fromhex(body["user"]), digest(body["session"])[:16]
        known = self.db.execute("SELECT user FROM badges WHERE session = ?", (key,)).fetchone()
        if known is not None and known[0] != user:
            raise Refused(409)
        if body["state"] == "left":
            if known is not None:
                self.begin()
                self.db.execute("DELETE FROM badges WHERE session = ?", (key,))
                self.badge_old = True
            return
        if known is None:
            if self.db.execute("SELECT count(*) FROM badges").fetchone()[0] >= MOST_BADGES or not self.badge_joins.allow(address, now):
                raise Refused(429)
            self.badge_old = True
        self.begin()
        self.db.execute("INSERT INTO badges VALUES(?,?,?) ON CONFLICT(session) DO UPDATE SET last = excluded.last", (key, user, int(now)))
        if known is None:
            self.db.execute("DELETE FROM badges WHERE user = ? AND session NOT IN (SELECT session FROM badges WHERE user = ? ORDER BY last DESC LIMIT ?)", (user, user, BADGE_SESSIONS))

    def badges(self, address, tag):
        now = self.clock()
        if not self.badge_calls.allow(address, now):
            raise Refused(429)
        if self.badge_old and now - self.badge_time >= BADGE_PAUSE:
            users = b"".join(row[0] for row in self.db.execute("SELECT DISTINCT user FROM badges ORDER BY user"))
            self.badge_list = json.dumps({"version": 1, "users": base64.b64encode(users).decode()}, separators=(",", ":")).encode()
            self.badge_tag = '"%s"' % hashlib.sha256(users).hexdigest()[:20]
            self.badge_time, self.badge_old = now, False
        if tag == self.badge_tag:
            raise Refused(304)
        return self.badge_list

    def make_code(self, name):
        text = "".join(secrets.choice(ALPHABET) for _ in range(10))
        now = int(self.clock())
        self.db.execute("DELETE FROM codes WHERE expires < ?", (now,))
        self.db.execute("INSERT INTO codes VALUES(?,?,?)", (digest(text), name, now + CODE_LIFE))
        return text[:5] + "-" + text[5:]

    def pair(self, address, body):
        now = self.clock()
        if not self.pairings.allow(address, now) or not self.pairings.allow("", now):
            raise Refused(429)
        text = re.sub(r"[^A-Z0-9]", "", str(body.get("code", "") if isinstance(body, dict) else "").upper())
        self.begin()
        row = self.db.execute("SELECT name, expires FROM codes WHERE code = ?", (digest(text),)).fetchone()
        self.db.execute("DELETE FROM codes WHERE code = ?", (digest(text),))
        if row is None or row[1] < now:
            self.commit()
            raise Refused(403)
        token = secrets.token_urlsafe(32)
        self.db.execute("INSERT INTO admins VALUES(?,?,?,?)", (digest(token), row[0], int(now), int(now)))
        self.commit()
        return {"token": token}

    def admin(self, token):
        key = digest(token)
        if self.db.execute("SELECT 1 FROM admins WHERE token = ?", (key,)).fetchone() is None:
            raise Refused(401)
        self.begin()
        self.db.execute("UPDATE admins SET last = ? WHERE token = ?", (int(self.clock()), key))
        return self.report()

    def report(self):
        now = self.clock()
        today, hour = day_of(now), int(now) // 3600
        one = lambda sql, *a: self.db.execute(sql, a).fetchone()[0] or 0
        days = {d: (a, n, p) for d, a, n, p in self.db.execute("SELECT day, active, new, peak FROM days WHERE day > ?", (today - 30,))}
        hours = dict(self.db.execute("SELECT hour, peak FROM hours WHERE hour > ?", (hour - 24,)))
        first = one("SELECT min(day) FROM days") or today
        best = self.db.execute("SELECT peak, day FROM days ORDER BY peak DESC, day LIMIT 1").fetchone() or (0, today)

        def groups(column):
            rows = self.db.execute("SELECT platform, %s, count(*) FROM devices WHERE last > ? GROUP BY 1, 2 ORDER BY 3 DESC, 2 DESC LIMIT 12" % column, (now - 30 * DAY,))
            return [{"platform": p, "name": n, "count": c} for p, n, c in rows]

        return {
            "time": int(now),
            "online": self.count_online(),
            "peak": {"count": best[0], "date": date_of(best[1])},
            "today": days.get(today, (0, 0, 0))[0],
            "week": one("SELECT count(*) FROM devices WHERE last > ?", now - 7 * DAY),
            "month": one("SELECT count(*) FROM devices WHERE last > ?", now - 30 * DAY),
            "total": one("SELECT sum(new) FROM days"),
            "new_today": days.get(today, (0, 0, 0))[1],
            "new_week": one("SELECT sum(new) FROM days WHERE day > ?", today - 7),
            "days": [dict(zip(("date", "active", "new", "peak"), (date_of(d), *days.get(d, (0, 0, 0))))) for d in range(max(first, today - 29), today + 1)],
            "hours": [{"time": h * 3600, "peak": hours.get(h, 0)} for h in range(hour - 23, hour + 1)],
            "builds": groups("build"),
            "systems": groups("os"),
            "devices": groups("device"),
            "languages": groups("lang"),
            "badges": one("SELECT count(DISTINCT user) FROM badges"),
            "server": {"uptime": int(now - self.started), "bytes": os.path.getsize(self.path)},
        }

    def clean(self):
        now = self.clock()
        self.begin()
        self.db.execute("DELETE FROM devices WHERE last < ?", (now - 400 * DAY,))
        self.db.execute("DELETE FROM hours WHERE hour < ?", (int(now) // 3600 - 24 * 8,))
        if self.db.execute("DELETE FROM badges WHERE last < ?", (now - BADGE_LIFE,)).rowcount:
            self.badge_old = True
        self.commit()


async def answer(stats, reader, writer):
    async def request():
        head = (await reader.readuntil(b"\r\n\r\n")).decode("latin-1").split("\r\n")
        method, path = (head[0].split(" ") + ["", ""])[:2]
        headers = {k.strip().lower(): v.strip() for k, _, v in (line.partition(":") for line in head[1:])}
        length = headers.get("content-length", "0")
        if not length.isdigit() or int(length) > 1024:
            raise Refused(413)
        body = await reader.readexactly(int(length))
        return method, path, headers, body

    status, result, tag = 200, {}, ""
    try:
        method, path, headers, body = await asyncio.wait_for(request(), 10)
        address = (writer.get_extra_info("peername") or ("",))[0]
        if method == "POST":
            try:
                body = json.loads(body)
            except ValueError:
                raise Refused(400)
        if (method, path) == ("POST", "/v1/ping"):
            stats.ping(address, body)
        elif (method, path) == ("POST", "/v1/badge"):
            stats.badge(address, body)
        elif (method, path) == ("GET", "/v1/badges"):
            result = stats.badges(address, headers.get("if-none-match", ""))
            tag = "ETag: %s\r\n" % stats.badge_tag
        elif (method, path) == ("POST", "/v1/admin/pair"):
            result = stats.pair(address, body)
        elif (method, path) == ("GET", "/v1/admin/stats"):
            if not stats.pings.allow(address, stats.clock()):
                raise Refused(429)
            result = stats.admin(headers.get("authorization", "").removeprefix("Bearer "))
        else:
            raise Refused(404)
    except Refused as error:
        status = error.status
    except (asyncio.TimeoutError, asyncio.IncompleteReadError, asyncio.LimitOverrunError, ConnectionError, ssl.SSLError):
        writer.close()
        return
    except Exception as error:
        print("error: %s: %s" % (type(error).__name__, error), flush=True)
        status = 500
    data = b"" if status == 304 else result if isinstance(result, bytes) else json.dumps(result, separators=(",", ":")).encode()
    try:
        writer.write(b"HTTP/1.1 %d -\r\nContent-Type: application/json\r\nCache-Control: no-store\r\n%sContent-Length: %d\r\nConnection: close\r\n\r\n" % (status, tag.encode(), len(data)) + data)
        await asyncio.wait_for(writer.drain(), 10 if len(data) < 65536 else 60)
        writer.close()
    except (asyncio.TimeoutError, ConnectionError, ssl.SSLError):
        writer.transport.abort()


async def serve(folder, port, host="0.0.0.0"):
    stats = Stats(os.path.join(folder, "stats.db"))
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(os.path.join(folder, "cert.pem"), os.path.join(folder, "key.pem"))
    open_now = 0

    async def handle(reader, writer):
        nonlocal open_now
        if open_now >= 200:
            writer.transport.abort()
            return
        open_now += 1
        try:
            await answer(stats, reader, writer)
        finally:
            open_now -= 1

    server = await asyncio.start_server(handle, host, port, ssl=context, ssl_handshake_timeout=8, limit=4096, backlog=128)
    stop = asyncio.Event()
    if os.name != "nt":
        for name in (signal.SIGTERM, signal.SIGINT):
            asyncio.get_running_loop().add_signal_handler(name, stop.set)
    print("listening on %d" % port, flush=True)
    turn = 0
    while not stop.is_set():
        try:
            await asyncio.wait_for(stop.wait(), 5)
        except asyncio.TimeoutError:
            pass
        stats.commit()
        turn += 1
        if turn % 17280 == 1:
            stats.clean()
    server.close()
    stats.commit()
    stats.db.close()


def main(arguments):
    folder = os.environ.get("PUREGRAM_STATS_DIR", "/var/lib/puregram-stats")
    command = arguments[0] if arguments else ""
    if command == "serve":
        asyncio.run(serve(folder, int(arguments[1])))
        return 0
    stats = Stats(os.path.join(folder, "stats.db"))
    if command == "code":
        print("Код: %s\nДействует 15 минут, один раз." % stats.make_code(arguments[1] if len(arguments) > 1 else "admin"))
    elif command == "admins":
        for name, created, last in stats.db.execute("SELECT name, created, last FROM admins ORDER BY created"):
            print(name, *(time.strftime("%Y-%m-%d %H:%M", time.gmtime(t + ZONE)) for t in (created, last)))
    elif command == "revoke" and len(arguments) > 1:
        print("Удалено:", stats.db.execute("DELETE FROM admins WHERE name = ?", (arguments[1],)).rowcount)
    elif command == "show":
        print(json.dumps(stats.report(), ensure_ascii=False, indent=1))
    else:
        print("puregram-stats code [name] | admins | revoke <name> | show")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
