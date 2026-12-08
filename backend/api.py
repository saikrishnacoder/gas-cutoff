import asyncio
import json
import os
import time
from contextlib import asynccontextmanager
from datetime import datetime, timedelta, timezone
from threading import Lock
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo

from fastapi import Depends, FastAPI, Header, HTTPException, Query, WebSocket, WebSocketDisconnect
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, ConfigDict, Field, model_validator
from starlette.concurrency import run_in_threadpool

from cloud import Cloud, catalog
from store import migrate, transaction


def now():
    return int(time.time())


def event(q, device, kind, detail, severity="INFO"):
    q("INSERT INTO events VALUES(?,?,?,?,?,?)",(str(uuid4()),device,now(),kind,severity,detail))


_auth_lock = Lock()


def firebase_app():
    try:
        import firebase_admin
        from firebase_admin import auth, credentials
        with _auth_lock:
            try:
                app = firebase_admin.get_app()
            except ValueError:
                app = firebase_admin.initialize_app(
                    credentials.Certificate(os.environ["FIREBASE_CREDENTIALS_PATH"]),
                    {"projectId":os.environ["FIREBASE_PROJECT_ID"]})
    except Exception:
        raise HTTPException(503,"Identity provider unavailable")
    return app


def verify(token):
    app = firebase_app()
    from firebase_admin import auth
    try:
        claims = auth.verify_id_token(token, app=app, check_revoked=True)
        if claims.get("email_verified") is not True:
            raise ValueError("A verified email is required")
        return claims["uid"]
    except Exception:
        raise HTTPException(401,"Invalid or expired identity")


def identity(credentials: HTTPAuthorizationCredentials = Depends(HTTPBearer())):
    return verify(credentials.credentials)


def owned(q, uid, device, write=False):
    row = q("SELECT role FROM membership WHERE uid=? AND device=?",(uid,device)).fetchone()
    if row is None or device not in catalog():
        raise HTTPException(404,"Device unavailable")
    if write and row["role"] not in {"operator","admin"}:
        raise HTTPException(403,"Operator role required")
    return catalog()[device]


class Schedule(BaseModel):
    model_config = ConfigDict(extra="forbid")
    device: str
    run_at: datetime | None = None
    hour: int | None = Field(default=None,ge=0,le=23)
    minute: int = Field(default=0,ge=0,le=59)
    weekdays: set[int] = Field(default_factory=lambda:set(range(7)))
    zone: str = "Asia/Kolkata"

    @model_validator(mode="after")
    def valid(self):
        try:
            ZoneInfo(self.zone)
        except Exception as e:
            raise ValueError("Unknown time zone") from e
        if (self.run_at is None) == (self.hour is None):
            raise ValueError("Supply either run_at or hour")
        if self.run_at is not None and self.run_at.utcoffset() is None:
            raise ValueError("run_at must have UTC offset")
        if not self.weekdays or not self.weekdays <= set(range(7)):
            raise ValueError("Use ISO weekdays Monday=0 through Sunday=6")
        return self

    def next_due(self, after):
        if self.run_at:
            due = int(self.run_at.timestamp())
            return due if due > after else None
        zone = ZoneInfo(self.zone)
        day = datetime.fromtimestamp(after, zone).date()
        for offset in range(9):
            date = day + timedelta(days=offset)
            if date.weekday() in self.weekdays:
                local = datetime(date.year,date.month,date.day,self.hour,self.minute,tzinfo=zone)
                stamp = int(local.timestamp())
                if stamp > after and datetime.fromtimestamp(stamp,zone)==local:
                    return stamp
        return None


_command_lock = Lock()


def close(device, uid, key):
    with _command_lock, transaction() as q:
        info = owned(q,uid,device,True)
        if info["kind"]!="valve":
            raise HTTPException(422,"Valve required")
        existing = q("SELECT id,device,state,issued FROM commands WHERE uid=? AND device=? AND request_key=?",(uid,device,key)).fetchone()
        if existing:
            return dict(existing)
        if q("SELECT COUNT(*) AS n FROM commands WHERE uid=? AND issued>=?",(uid,now()-60)).fetchone()["n"] >= 5:
            raise HTTPException(429,"Close request limit exceeded")
        cid,issued = str(uuid4()),now()
        q("INSERT INTO commands VALUES(?,?,?,?,?,?)",(cid,uid,device,key,issued,"DISPATCHING"))
        event(q,device,"CLOSE_REQUESTED",cid)
    try:
        Cloud().close(device)
        state = "ACKNOWLEDGED"
    except ValueError:
        state = "FAILED"
    except Exception:
        state = "UNVERIFIED"
    with transaction() as q:
        q("UPDATE commands SET state=? WHERE id=?",(state,cid))
        event(q,device,"CLOSE_"+state,cid,"INFO" if state=="ACKNOWLEDGED" else "WARNING")
    return dict(id=cid,device=device,state=state,issued=issued)


def dispatch_due():
    from scheduling import poll
    poll(lambda uid, device, key: close(device, uid, key), Schedule, now())


def poll_assigned():
    with transaction() as q:
        rows = q("SELECT device,MIN(uid) AS uid FROM membership GROUP BY device").fetchall()
    for row in rows:
        if row["device"] in catalog():
            try:
                status(row["device"], row["uid"])
            except HTTPException:
                continue


async def worker():
    import logging
    from push import deliver

    async def repeat(fn, interval):
        while True:
            try:
                await run_in_threadpool(fn)
            except Exception:
                logging.getLogger("gasguard").error("Background operation unavailable (%s)", fn.__name__)
            await asyncio.sleep(interval)

    await asyncio.gather(repeat(dispatch_due, 3), repeat(poll_assigned, 30),
                         repeat(lambda: deliver(now()), 5))


@asynccontextmanager
async def lifespan(app):
    migrate()
    with transaction() as q:
        q("UPDATE commands SET state='UNVERIFIED' WHERE state='DISPATCHING'")
    task = asyncio.create_task(worker())
    try:
        yield
    finally:
        task.cancel()
        try:
            await task
        except asyncio.CancelledError:
            pass


app = FastAPI(title="GasGuard supervisory API",version="1.0.0",lifespan=lifespan)
P = "/api/v1"


@app.get(P+"/health")
def health(uid=Depends(identity)):
    return {"service":"available","mode":"live"}


@app.get(P+"/devices")
def devices(uid=Depends(identity)):
    listing = catalog()
    with transaction() as q:
        return [listing[r["device"]] for r in q("SELECT device FROM membership WHERE uid=? ORDER BY device",(uid,)) if r["device"] in listing]


@app.get(P+"/devices/{device}")
def device_detail(device:str,uid=Depends(identity)):
    with transaction() as q:
        return owned(q,uid,device)


_poll_lock = Lock()


@app.get(P+"/devices/{device}/status")
def status(device:str,uid=Depends(identity)):
    with transaction() as q:
        owned(q,uid,device)
    with _poll_lock:
        with transaction() as q:
            prev = q("SELECT stamp,value FROM telemetry WHERE device=?",(device,)).fetchone()
            if prev and now()-prev["stamp"]<10:
                return json.loads(prev["value"])
        try:
            data = Cloud().status(device)
        except Exception:
            raise HTTPException(503,"Cloud status unavailable")
        with transaction() as q:
            previous = json.loads(prev["value"]) if prev else {}
            q("INSERT INTO telemetry VALUES(?,?,?) ON CONFLICT(device) DO UPDATE SET stamp=excluded.stamp,value=excluded.value",
              (device,now(),json.dumps(data)))
            if data["gas_alarm"] is True and previous.get("gas_alarm") is not True:
                q("INSERT INTO lockouts VALUES(?,?) ON CONFLICT(device) DO NOTHING",(device,now()))
                event(q,device,"GAS_ALARM","Cloud reports an alarm; isolation requires verification","CRITICAL")
            elif previous.get("online") != data["online"]:
                event(q,device,"CONNECTIVITY","Cloud connectivity report: "+str(data["online"]))
        return data


@app.post(P+"/valves/{device}/close")
def request_close(device:str,idempotency_key:UUID=Header(),uid=Depends(identity)):
    return close(device,uid,str(idempotency_key))


@app.get(P+"/commands/{cid}")
def command(cid:str,uid=Depends(identity)):
    with transaction() as q:
        row = q("SELECT id,device,state,issued FROM commands WHERE id=?",(cid,)).fetchone()
        if not row:
            raise HTTPException(404,"Command unavailable")
        owned(q,uid,row["device"])
        return dict(row)


@app.get(P+"/automation")
def automation(uid=Depends(identity)):
    return {"provider":"Smart Life","rule_state":"unverified","independent_of_mobile":True}


@app.get(P+"/schedules")
def schedules(uid=Depends(identity)):
    with transaction() as q:
        return [dict(r) for r in q("SELECT * FROM schedules WHERE uid=? ORDER BY due",(uid,))]


def save_schedule(spec,uid,sid=None):
    due = spec.next_due(now())
    if not due:
        raise HTTPException(422,"Future deadline required")
    with transaction() as q:
        if owned(q,uid,spec.device,True)["kind"]!="valve":
            raise HTTPException(422,"Valve required")
        if sid:
            result = q("UPDATE schedules SET spec=?,device=?,due=?,state='ACTIVE' WHERE id=? AND uid=?",
                       (spec.model_dump_json(),spec.device,due,sid,uid))
            if not result.rowcount:
                raise HTTPException(404,"Schedule unavailable")
        else:
            sid=str(uuid4())
            q("INSERT INTO schedules VALUES(?,?,?,?,?,?)",(sid,spec.device,uid,spec.model_dump_json(),due,"ACTIVE"))
        event(q,spec.device,"SCHEDULE_SAVED",sid)
    return {"id":sid,"due":due,"state":"ACTIVE"}


@app.post(P+"/schedules")
def schedule_create(spec:Schedule, uid=Depends(identity)):
    return save_schedule(spec,uid)


@app.put(P+"/schedules/{sid}")
def schedule_update(sid:str,spec:Schedule,uid=Depends(identity)):
    return save_schedule(spec,uid,sid)


@app.delete(P+"/schedules/{sid}")
def schedule_delete(sid:str,uid=Depends(identity)):
    with transaction() as q:
        row=q("SELECT device FROM schedules WHERE id=? AND uid=?",(sid,uid)).fetchone()
        if not row:
            raise HTTPException(404,"Schedule unavailable")
        owned(q,uid,row["device"],True)
        q("UPDATE schedules SET state='CANCELLED' WHERE id=?",(sid,))
        event(q,row["device"],"SCHEDULE_CANCELLED",sid)
    return {"id":sid,"state":"CANCELLED"}


def timeline(uid,limit,offset,notices=False):
    test = "AND e.severity IN ('WARNING','CRITICAL')" if notices else ""
    with transaction() as q:
        return [dict(r) for r in q("SELECT e.*,CASE WHEN a.uid IS NULL THEN 0 ELSE 1 END AS acknowledged FROM events e JOIN membership m ON m.device=e.device LEFT JOIN acknowledgements a ON a.uid=m.uid AND a.event=e.id WHERE m.uid=? "+test+" ORDER BY e.stamp DESC,e.id DESC LIMIT ? OFFSET ?",(uid,limit,offset))]


@app.get(P+"/events")
def events(limit:int=Query(50,ge=1,le=200),offset:int=Query(0,ge=0),uid=Depends(identity)):
    return timeline(uid,limit,offset)


@app.get(P+"/notifications")
def notifications(limit:int=Query(50,ge=1,le=200),offset:int=Query(0,ge=0),uid=Depends(identity)):
    return timeline(uid,limit,offset,True)


class Registration(BaseModel):
    token:str=Field(min_length=16,max_length=4096)


@app.post(P+"/notifications/register")
def register(body:Registration,uid=Depends(identity)):
    with transaction() as q:
        q("INSERT INTO registrations VALUES(?,?) ON CONFLICT(token) DO UPDATE SET uid=excluded.uid",(body.token,uid))
    return {"registered":True}


@app.post(P+"/notifications/{nid}/acknowledge")
def acknowledge(nid:str,uid=Depends(identity)):
    with transaction() as q:
        row=q("SELECT device FROM events WHERE id=? AND severity IN ('WARNING','CRITICAL')",(nid,)).fetchone()
        if not row:
            raise HTTPException(404,"Notification unavailable")
        owned(q,uid,row["device"])
        q("INSERT INTO acknowledgements VALUES(?,?) ON CONFLICT(uid,event) DO NOTHING",(uid,nid))
    return {"acknowledged":True}


@app.get(P+"/diagnostics")
def diagnostics(uid=Depends(identity)):
    with transaction() as q:
        locks=[dict(r) for r in q("SELECT l.* FROM lockouts l JOIN membership m ON m.device=l.device WHERE m.uid=?",(uid,))]
    return {"monitored_devices":len(devices(uid)),"lockouts":locks,"physical_feedback":"unverified","reconciliation":"client polling"}


@app.get(P+"/analytics")
def analytics(uid=Depends(identity)):
    with transaction() as q:
        return {r["kind"]:r["total"] for r in q("SELECT e.kind,COUNT(*) AS total FROM events e JOIN membership m ON m.device=e.device WHERE m.uid=? GROUP BY e.kind",(uid,))}


@app.websocket(P+"/events/ws")
async def socket(ws:WebSocket):
    auth=ws.headers.get("Authorization","")
    if not auth.startswith("Bearer "):
        await ws.close(code=1008)
        return
    await ws.accept()
    previous=None
    try:
        while True:
            uid=await run_in_threadpool(verify,auth[7:])
            batch=await run_in_threadpool(timeline,uid,50,0)
            if batch!=previous:
                await ws.send_json({"type":"recent_events","events":batch})
                previous=batch
            await asyncio.sleep(10)
    except HTTPException:
        await ws.close(code=1008)
    except WebSocketDisconnect:
        pass
