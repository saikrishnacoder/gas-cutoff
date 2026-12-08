"""Deliver recent recorded alerts using opaque event references and generic lock-screen text."""
from datetime import timedelta
from hashlib import sha256
from store import transaction


def send_firebase(token, event, severity, kind, recipient):
    from api import firebase_app
    from firebase_admin import messaging
    message = messaging.Message(
        token=token,
        data={"event_id": event, "route": "notifications", "severity":severity, "kind":kind, "recipient":recipient},
        android=messaging.AndroidConfig(
            priority="high" if severity.lower() == "critical" else "normal",
            ttl=timedelta(minutes=5)),
    )
    return messaging.send(message, app=firebase_app())


def deliver(now, send=send_firebase):
    # A fresh installation can fetch older events from the authenticated notification centre.
    with transaction() as q:
        events = q("""
            SELECT e.id,e.device,e.severity,e.kind,r.uid,r.token FROM events e
            JOIN membership m ON m.device=e.device JOIN registrations r ON r.uid=m.uid
            LEFT JOIN push_delivery d ON d.event=e.id AND d.token=r.token
            WHERE e.stamp>=? AND e.severity IN ('WARNING','CRITICAL') AND d.event IS NULL ORDER BY e.stamp DESC LIMIT 100
            """, (now - 300,)).fetchall()
    for e in events:
        with transaction() as q:
            exists = q("""SELECT r.token FROM registrations r JOIN membership m ON m.uid=r.uid
                          WHERE r.uid=? AND r.token=? AND m.device=?""", (e["uid"],e["token"],e["device"])).fetchone()
            if not exists:
                continue
            claimed = q("""INSERT INTO push_delivery(event,token,state) VALUES(?,?,'PENDING')
                           ON CONFLICT(event,token) DO NOTHING""",(e["id"],e["token"])).rowcount
        if not claimed:
            continue
        try:
            send(e["token"], e["id"], e["severity"], e["kind"], sha256(e["uid"].encode()).hexdigest())
            state = "SUBMITTED"
        except Exception:
            # An interrupted request may already have been accepted by FCM.
            state = "UNVERIFIED"
        with transaction() as q:
            q("UPDATE push_delivery SET state=? WHERE event=? AND token=?", (state,e["id"],e["token"]))
