"""Narrow adapter to the authorized Tuya project. Device IDs come from server configuration."""
import json
import os
import re
from datetime import datetime, timezone
from pathlib import Path


def catalog():
    devices = {}
    for kind, var, label in (("valve","TUYA_VALVE_DEVICE_ID","Isolation valve"),("detector","TUYA_GAS_SENSOR_DEVICE_ID","Gas detector")):
        device = os.getenv(var)
        if device:
            if not re.fullmatch(r"[A-Za-z0-9_-]{1,100}", device) or device in devices:
                raise ValueError("Invalid device catalog")
            devices[device] = dict(id=device, kind=kind, name=label)
    return devices


def mapping():
    path = os.getenv("GASGUARD_MAPPING_FILE")
    return json.loads(Path(path).read_text()) if path else {}


def same(a,b):
    return type(a) is type(b) and a == b


class Cloud:
    def __init__(self):
        from tuya_connector import TuyaOpenAPI
        endpoint = os.environ["TUYA_BASE_URL"]
        allowed_origins = {
            "https://openapi.tuyacn.com", "https://openapi.tuyaus.com",
            "https://openapi-ueaz.tuyaus.com", "https://openapi.tuyaeu.com",
            "https://openapi-weaz.tuyaeu.com", "https://openapi.tuyain.com",
            "https://openapi-sg.iotbing.com",
        }
        if endpoint not in allowed_origins:
            raise ValueError("Invalid configured API origin")
        self.api = TuyaOpenAPI(endpoint, os.environ["TUYA_ACCESS_ID"], os.environ["TUYA_ACCESS_SECRET"])
        self.result(self.api.connect())

    @staticmethod
    def result(response):
        if not isinstance(response,dict) or response.get("success") is not True:
            raise RuntimeError("Cloud request unsuccessful")
        return response.get("result")

    def status(self, device):
        root = "/v1.0/iot-03/devices/" + device
        info = self.result(self.api.get(root))
        fields = {item["code"]:item["value"] for item in self.result(self.api.get(root+"/status"))}
        conf = mapping().get(device,{})
        code = conf.get("alarm_code")
        gas_alarm = None
        if code in fields:
            if "alarm_value" in conf and same(fields[code],conf["alarm_value"]):
                gas_alarm = True
            elif "normal_value" in conf and same(fields[code],conf["normal_value"]):
                gas_alarm = False
        online = info.get("online")
        return dict(id=device,online=online if type(online) is bool else None,
                    reported_value=fields.get(conf.get("reported_code")), gas_alarm=gas_alarm,
                    physical_position=None,observed_at=datetime.now(timezone.utc).isoformat(),
                    device_timestamp=None, freshness="source timestamp unavailable")

    def close(self, device):
        conf = mapping().get(device,{})
        if conf.get("bench_verified_close") is not True:
            raise ValueError("Close mapping requires bench verification")
        code,value = conf["close_code"],conf["close_value"]
        if not isinstance(code, str) or not code or type(value) not in (str, bool, int):
            raise ValueError("Invalid close mapping")
        if any(word in str(term).lower().replace("-", "_").split("_") for word in ("open","reopen","toggle","reverse") for term in (code,value)):
            raise ValueError("Ambiguous or opening operation rejected")
        root = "/v1.0/iot-03/devices/"+device
        spec = self.result(self.api.get(root+"/specification"))
        function = next((f for f in spec.get("functions",[]) if f.get("code")==code), None)
        if not function:
            raise ValueError("Close function unavailable")
        kind = str(function.get("type","")).lower()
        if kind in ("bool","boolean"):
            if type(value) is not bool:
                raise ValueError("Close mapping type changed")
        elif kind == "enum":
            limits = function.get("values",{})
            limits = json.loads(limits) if isinstance(limits,str) else limits
            if not any(same(value,item) for item in limits.get("range",[])):
                raise ValueError("Close mapping outside supported values")
        else:
            raise ValueError("Only commissioned boolean or enum closure is supported")
        if self.result(self.api.get(root)).get("online") is not True:
            raise ValueError("Device availability unverified")
        if self.result(self.api.post(root+"/commands", {"commands":[{"code":code,"value":value}]})) is not True:
            raise RuntimeError("Cloud acknowledgement unavailable")
