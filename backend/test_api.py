import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from fastapi.testclient import TestClient

import api
from cloud import Cloud
from store import migrate, transaction


class BackendTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.env=patch.dict(os.environ,{"DATABASE_URL":"sqlite:///"+str(Path(self.tmp.name)/"test.sqlite"),"TUYA_VALVE_DEVICE_ID":"v","TUYA_GAS_SENSOR_DEVICE_ID":"g"})
        self.env.start()
        self.addCleanup(self.env.stop)
        migrate()
        with transaction() as q:
            for uid,dev,role in [("a","v","operator"),("a","g","operator"),("b","v","viewer")]:
                q("INSERT INTO membership VALUES(?,?,?)",(uid,dev,role))
        self.uid='a'
        api.app.dependency_overrides[api.identity]=lambda:self.uid
        self.addCleanup(api.app.dependency_overrides.clear)
        self.client=TestClient(api.app)
        self.addCleanup(self.client.close)
        self.key={"Idempotency-Key":"b8195922-c559-4dc5-b717-f44811de860c"}

    def post(self):
        return self.client.post("/api/v1/valves/v/close",headers=self.key)

    def test_auth_required(self):
        api.app.dependency_overrides.clear()
        self.assertIn(self.client.get("/api/v1/devices").status_code,(401,403))

    def test_idempotent_ack(self):
        with patch("api.Cloud") as cloud:
            a=self.post().json()
            self.assertEqual(a["state"],"ACKNOWLEDGED")
            self.assertEqual(self.post().json(),a)
            cloud.return_value.close.assert_called_once_with("v")
        self.assertNotIn("physical_position",a)

    def test_ownership_role_and_reopen(self):
        self.uid="b"
        self.assertEqual(self.post().status_code,403)
        self.assertEqual(self.client.get("/api/v1/devices/g/status").status_code,404)
        self.assertEqual(self.client.post("/api/v1/valves/v/open").status_code,404)

    def test_unknown_cloud_outcome(self):
        with patch("api.Cloud",side_effect=TimeoutError):
            self.assertEqual(self.post().json()["state"],"UNVERIFIED")

    def test_alarm_duplicate_and_ack(self):
        with patch("api.Cloud") as cloud:
            cloud.return_value.status.return_value={"id":"g","gas_alarm":True,"online":True,"physical_position":None}
            for _ in range(2):
                self.client.get("/api/v1/devices/g/status").raise_for_status()
        rows=self.client.get("/api/v1/notifications").json()
        self.assertEqual(len(rows),1)
        self.client.post("/api/v1/notifications/"+rows[0]["id"]+"/acknowledge").raise_for_status()
        self.assertTrue(self.client.get("/api/v1/diagnostics").json()["lockouts"])
        self.uid='b'
        self.assertEqual(self.client.get("/api/v1/notifications").json(),[])

    def test_stale_schedule_skips_and_never_replays(self):
        body={"device":"v","run_at":"2035-01-01T00:00:00Z"}
        r=self.client.post("/api/v1/schedules",json=body)
        r.raise_for_status()
        with transaction() as q:
            q("UPDATE schedules SET due=?",(api.now()-120,))
        with patch("api.close") as close:
            api.dispatch_due()
            close.assert_not_called()
        self.assertIn("SCHEDULE_MISSED",self.client.get("/api/v1/analytics").json())

    def test_invalid_zone_and_valve_target(self):
        self.assertEqual(self.client.post("/api/v1/schedules",json={"device":"v","hour":20,"zone":"bad"}).status_code,422)
        self.assertEqual(self.client.post("/api/v1/schedules",json={"device":"g","hour":20}).status_code,422)

    def test_cloud_rejects_unverified_mapping(self):
        adapter=object.__new__(Cloud)
        with patch("cloud.mapping",return_value={"v":{}}),self.assertRaises(ValueError):
            adapter.close("v")

class MappingValidation(unittest.TestCase):
    def test_explicit_open_and_toggle_never_reach_cloud(self):
        adapter=object.__new__(Cloud)
        for code,value in (("switch","open"),("toggle",True),("valve_reopen",True)):
            with self.subTest(code=code), patch("cloud.mapping",return_value={"v":{"close_code":code,"close_value":value,"bench_verified_close":True}}), self.assertRaises(ValueError):
                adapter.close("v")

    def test_boolean_polarity_requires_type_match(self):
        from unittest.mock import Mock
        adapter=object.__new__(Cloud)
        adapter.api=Mock()
        adapter.api.get.return_value={"success":True,"result":{"functions":[{"code":"switch","type":"Boolean"}]}}
        with patch("cloud.mapping",return_value={"v":{"close_code":"switch","close_value":0,"bench_verified_close":True}}), self.assertRaises(ValueError):
            adapter.close("v")
        adapter.api.post.assert_not_called()

    def test_only_commissioned_enum_sent(self):
        from unittest.mock import Mock
        adapter=object.__new__(Cloud)
        adapter.api=Mock()
        adapter.api.get.side_effect=[{"success":True,"result":{"functions":[{"code":"control","type":"Enum","values":'{"range":["close","open"]}'}]}},{"success":True,"result":{"online":True}}]
        adapter.api.post.return_value={"success":True,"result":True}
        with patch("cloud.mapping",return_value={"v":{"close_code":"control","close_value":"close","bench_verified_close":True}}):
            adapter.close("v")
        adapter.api.post.assert_called_once_with("/v1.0/iot-03/devices/v/commands",{"commands":[{"code":"control","value":"close"}]})
