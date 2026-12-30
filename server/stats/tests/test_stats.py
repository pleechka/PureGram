import base64
import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from puregram_stats import BADGE_SESSIONS, DAY, Refused, Stats


class StatsTests(unittest.TestCase):
    def setUp(self):
        self.now = 1798000000.0
        self.folder = tempfile.TemporaryDirectory()
        self.stats = self.open()

    def tearDown(self):
        self.stats.commit()
        self.stats.db.close()
        self.folder.cleanup()

    def open(self):
        return Stats(os.path.join(self.folder.name, "stats.db"), clock=lambda: self.now)

    def ping(self, n, address="1.1.1.1", **other):
        self.stats.ping(address, dict({"id": "%032x" % n, "platform": "ios", "build": 3757, "os": "26.4", "device": "iPhone18,2", "lang": "ru"}, **other))

    def refused(self, status, call, *arguments, **named):
        with self.assertRaises(Refused) as caught:
            call(*arguments, **named)
        self.assertEqual(caught.exception.status, status)

    def test_online_ends_by_itself_and_on_leaving(self):
        self.ping(1)
        self.ping(2)
        self.assertEqual(self.stats.report()["online"], 2)
        self.ping(2, state="left")
        self.assertEqual(self.stats.report()["online"], 1)
        self.now += 201
        report = self.stats.report()
        self.assertEqual((report["online"], report["peak"]["count"], report["today"]), (0, 2, 2))

    def test_days_count_each_device_once(self):
        for _ in range(3):
            self.ping(1)
        self.now += DAY
        self.ping(1)
        self.ping(2)
        report = self.stats.report()
        self.assertEqual([(d["active"], d["new"]) for d in report["days"]], [(1, 1), (2, 1)])
        self.assertEqual((report["total"], report["week"], report["new_today"], report["new_week"]), (2, 2, 1, 2))
        self.now += 8 * DAY
        self.ping(2)
        report = self.stats.report()
        self.assertEqual((report["week"], report["month"], report["today"], len(report["days"])), (1, 2, 1, 10))

    def test_online_survives_a_restart(self):
        self.ping(1)
        self.stats.commit()
        self.stats.db.close()
        self.now += 60
        self.stats = self.open()
        self.assertEqual(self.stats.report()["online"], 1)

    def test_groups(self):
        self.ping(1)
        self.ping(2, build=3758)
        self.ping(1, build=3758)
        self.ping(3, platform="android", build=1, os="16", device="Pixel 9")
        self.assertEqual(self.stats.report()["builds"], [{"platform": "ios", "name": "3758", "count": 2}, {"platform": "android", "name": "1", "count": 1}])

    def test_bad_requests(self):
        for change in ({"id": "x"}, {"platform": "web"}, {"build": "1;"}, {"os": ""}, {"device": "<b>"}, {"lang": "RUS"}):
            self.refused(400, self.ping, 1, **change)
        self.refused(400, self.stats.ping, "1.1.1.1", [])
        self.assertEqual(self.stats.report()["total"], 0)

    def test_limits(self):
        for n in range(120):
            self.ping(n)
        self.refused(429, self.ping, 200)
        self.ping(200, address="2.2.2.2")
        self.now += 1
        self.ping(1)

    def test_pairing(self):
        code = self.stats.make_code("Михаил")
        self.refused(403, self.stats.pair, "1.1.1.1", {"code": "AAAAA-AAAAA"})
        token = self.stats.pair("1.1.1.1", {"code": code.lower().replace("-", " ")})["token"]
        self.assertEqual(self.stats.admin(token)["online"], 0)
        self.refused(403, self.stats.pair, "1.1.1.1", {"code": code})
        self.refused(401, self.stats.admin, token + "x")
        self.refused(401, self.stats.admin, "")
        old = self.stats.make_code("x")
        self.now += 901
        self.refused(403, self.stats.pair, "1.1.1.1", {"code": old})

    def test_guessing_codes_is_slow(self):
        for n in range(5):
            self.refused(403, self.stats.pair, "%d.1.1.1" % n, {"code": "AAAAAAAAAA"})
        self.refused(429, self.stats.pair, "9.1.1.1", {"code": "AAAAAAAAAA"})

    def badge(self, user, session, state="here", address="1.1.1.1"):
        self.stats.badge(address, {"user": "%016x" % user, "session": "%032x" % session, "state": state})

    def badges(self, tag="", address="3.3.3.3"):
        self.now += 20
        data = base64.b64decode(json.loads(self.stats.badges(address, tag))["users"])
        return [int.from_bytes(data[i:i + 8], "big") for i in range(0, len(data), 8)]

    def test_badge_lives_while_there_is_a_session(self):
        self.assertEqual(self.badges(), [])
        self.badge(7, 1)
        self.badge(7, 2)
        self.badge(5, 3)
        self.assertEqual(self.badges(), [5, 7])
        self.badge(7, 1, "left")
        self.assertEqual(self.badges(), [5, 7])
        self.badge(7, 2, "left")
        self.assertEqual(self.badges(), [5])
        self.badge(7, 2, "left")

    def test_badge_of_a_forgotten_session_ends(self):
        self.badge(7, 1)
        self.badge(8, 2)
        self.now += 60 * DAY
        self.badge(8, 2)
        self.now += 31 * DAY
        self.stats.clean()
        self.assertEqual(self.badges(), [8])

    def test_badges_are_sent_only_when_changed(self):
        self.badge(7, 1)
        self.badges()
        tag = self.stats.badge_tag
        self.badge(7, 1)
        self.badge(7, 2)
        self.refused(304, self.badges, tag)
        self.badge(8, 3)
        self.assertEqual(self.badges(tag), [7, 8])

    def test_badge_requests_are_checked(self):
        for change in ({"user": "7"}, {"session": "1"}, {"state": "x"}, {"user": "G" * 16}):
            self.refused(400, self.stats.badge, "1.1.1.1", dict({"user": "0" * 16, "session": "0" * 32, "state": "here"}, **change))
        self.refused(400, self.stats.badge, "1.1.1.1", [])
        self.badge(7, 1)
        self.refused(409, self.badge, 8, 1)
        self.refused(409, self.badge, 8, 1, "left")

    def test_badge_limits(self):
        for n in range(BADGE_SESSIONS + 5):
            self.now += 5
            self.badge(7, n)
        self.assertEqual(self.stats.db.execute("SELECT count(*) FROM badges").fetchone()[0], BADGE_SESSIONS)
        for n in range(65):
            self.now += 5
            self.badge(100 + n, 1000 + n)
        self.refused(429, self.badge, 1, 5000)
        self.badge(1, 5000, address="2.2.2.2")

    def test_clean(self):
        self.ping(1)
        self.now += 401 * DAY
        self.ping(2)
        self.stats.clean()
        self.assertEqual(self.stats.db.execute("SELECT count(*) FROM devices").fetchone()[0], 1)
        self.assertEqual(self.stats.report()["total"], 2)


if __name__ == "__main__":
    unittest.main()
