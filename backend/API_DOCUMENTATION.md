# GasGuard v1 API

Use HTTPS and an Authorization header with Bearer followed by a Firebase ID token. All resource endpoints below are relative to /api/v1. The running service publishes interactive schemas at /docs and /openapi.json. All integer timestamps are UTC Unix seconds. The event stream uses WSS with the same header.

| Method and route | Inputs and output |
|---|---|
| GET /health | Authenticated backend availability |
| GET /devices | Assigned devices with id, kind and name |
| GET /devices/{device} | One assigned device |
| GET /devices/{device}/status | Cloud observation including nullable online, reported_value, gas_alarm, physical_position, device_timestamp and ISO observed_at |
| POST /valves/{device}/close | Idempotency-Key header with UUID. Returns id, device, issued, state. No client-defined command payload |
| GET /commands/{id} | Same command fields. ACKNOWLEDGED means the cloud accepted the command. FAILED denotes a rejected precondition. UNVERIFIED requires reconciliation |
| GET /automation | Independent Smart Life automation metadata and unverified rule state |
| GET /schedules | User-owned schedule rows including due, state and serialized spec |
| POST /schedules | Body contains device and either offset-aware run_at or hour with optional minute, weekdays and IANA zone. Returns id, due and state |
| PUT /schedules/{id} | Replaces the caller's schedule using the same input |
| DELETE /schedules/{id} | Cancels the caller's schedule and retains an audit record |
| GET /events | Newest-first array including id, device, stamp, kind, severity, detail and acknowledged. limit 1–200 and zero-based offset |
| GET /notifications | Same shape and pagination, restricted to warning and critical severity |
| POST /notifications/register | Body contains token. Registers the caller's FCM destination |
| POST /notifications/{id}/acknowledge | Records the receipt for this user |
| GET /diagnostics | Device count, persistent lockouts and feedback limitations |
| GET /analytics | Recorded event counts keyed by event kind |
| WS /events/ws | Authenticated latest 50-event snapshot on change with type recent_events and an events array. Reconnect and use REST pagination for older entries |

Example recurring schedule payload

```json
{"device":"YOUR_COMMISSIONED_VALVE_ID","hour":18,"minute":0,"weekdays":[0,1,2,3,4],"zone":"Asia/Kolkata"}
```

Validation failures return HTTP 422. Missing credentials or invalid tokens return 401/403. Permission failures return 403, inaccessible devices return 404, command limits return 429 and unavailable services return 503. API errors carry a detail field. For exchanges where the dispatch outcome is uncertain inspect the command state even when HTTP succeeded.
