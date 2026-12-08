"""Durably claim closure-only firings before external I/O. A crash leaves PENDING for audit."""
import uuid

from store import transaction


def record(q, sid, device, stamp, state):
    q("INSERT INTO events(id,device,stamp,kind,severity,detail) VALUES(?,?,?,?,?,?)",
      (str(uuid.uuid4()), device, stamp, "SCHEDULE_"+state, "WARNING",
       f"Schedule {sid}: {state}"))


def poll(dispatch, spec_model, now):
    with transaction() as q:
        candidates = q("SELECT * FROM schedules WHERE state='ACTIVE' AND due<=? ORDER BY due LIMIT 100", (now,)).fetchall()
    for row in candidates:
        sid, due, device = row["id"], row["due"], row["device"]
        spec = spec_model.model_validate_json(row["spec"])
        following = spec.next_due(now)
        with transaction() as q:
            claimed = q("UPDATE schedules SET due=?,state=? WHERE id=? AND due=? AND state='ACTIVE'",
                        (following or due, "ACTIVE" if following else "PENDING", sid, due)).rowcount
            if not claimed:
                continue
            state = "MISSED" if now - due > 30 else "PENDING"
            q("INSERT INTO schedule_runs(schedule,due,state) VALUES(?,?,?)", (sid,due,state))
            if state == "MISSED":
                if following is None:
                    q("UPDATE schedules SET state=? WHERE id=?", (state,sid))
                record(q,sid,device,now,state)
                continue
        command_id = None
        try:
            # dispatch must verify current device assignment, role, online state, and configured close mapping.
            result = dispatch(row["uid"], device, str(uuid.uuid5(uuid.UUID(sid),str(due))))
            command_id = result.get("id")
            state = "FAILED" if result.get("state","").upper() == "FAILED" else "UNVERIFIED"
        except Exception:
            state = "UNVERIFIED"
        with transaction() as q:
            q("UPDATE schedule_runs SET state=?,command_id=? WHERE schedule=? AND due=?", (state,command_id,sid,due))
            if following is None:
                q("UPDATE schedules SET state=? WHERE id=? AND state='PENDING'", (state,sid))
            record(q,sid,device,now,state)
