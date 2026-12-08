import os
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime
from pathlib import Path
from unittest.mock import patch

from pydantic import ValidationError
from push import deliver
from api import Schedule
from scheduling import poll
import uuid
from store import transaction


class SchedulingTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        env = patch.dict(os.environ, DATABASE_URL="sqlite:///" + self.tmp.name + "/test.db")
        env.start()
        self.addCleanup(env.stop)
        with transaction() as q:
            for script in sorted(Path(__file__).with_name("migrations").glob("*.sql")):
                for statement in script.read_text().split(";"):
                    if statement.strip():
                        q(statement)
        self.once = Schedule(device="valve",run_at=datetime.fromisoformat("1970-01-01T00:02:40+00:00"))

    def create(self):
        with transaction() as q:
            q("INSERT INTO schedules VALUES(?,?,?,?,?,?)",(str(uuid.uuid4()),"valve","alice",self.once.model_dump_json(),160,"ACTIVE"))

    def test_dst_gap_and_overlap(self):
        def timestamp(s):
            return int(datetime.fromisoformat(s).timestamp())
        sunday = Schedule(device="valve",hour=2,minute=30,weekdays={6},zone="America/New_York")
        self.assertEqual(sunday.next_due(timestamp("2025-03-09T00:00:00-05:00")),timestamp("2025-03-16T02:30:00-04:00"))
        early = sunday.model_copy(update={"hour":1})
        first = timestamp("2025-11-02T01:30:00-04:00")
        self.assertEqual(early.next_due(first-60),first)
        self.assertEqual(early.next_due(first),timestamp("2025-11-09T01:30:00-05:00"))

    def test_input_validation(self):
        for values in [dict(hour=24),dict(weekdays={7},hour=8,minute=2),
                       dict(hour=8,action="open"),dict(hour=8,weekdays=set())]:
            with self.assertRaises(ValidationError):
                Schedule(device="valve",**values)

    def test_concurrent_claim_and_restart(self):
        self.create()
        calls = []
        def dispatch(*args):
            calls.append(args)
            return {"id":"record","state":"ACCEPTED"}
        with ThreadPoolExecutor(max_workers=4) as workers:
            list(workers.map(lambda _:poll(dispatch,Schedule,160),range(4)))
        poll(dispatch,Schedule,161)
        self.assertEqual(len(calls),1)
        with transaction() as q:
            self.assertEqual(dict(q("SELECT state, command_id FROM schedule_runs").fetchone()),dict(state="UNVERIFIED",command_id="record"))

    def test_missed_does_not_replay(self):
        self.create()
        poll(lambda *args:self.fail("late dispatch"),Schedule,191)
        with transaction() as q:
            self.assertEqual(q("SELECT state FROM schedules").fetchone()["state"],"MISSED")

    def test_push_membership_and_dedup(self):
        with transaction() as q:
            q("INSERT INTO membership VALUES('alice','valve','viewer')")
            q("INSERT INTO registrations VALUES('tokenA','alice')")
            q("INSERT INTO registrations VALUES('tokenB','bob')")
            q("INSERT INTO events VALUES('alert','valve',120,'test','CRITICAL','test')")
        sends=[]
        for _ in range(2):
            deliver(121,lambda *args:sends.append(args))
        self.assertEqual(len(sends),1)
        self.assertEqual(sends[0][:4],("tokenA","alert","CRITICAL","test"))
