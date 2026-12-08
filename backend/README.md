# Supervisory backend

Use Python 3.11 or newer. Create a virtual environment and install requirements.txt. Export the variables in .env.example in the service environment. The service does not read dotenv files automatically. Set DATABASE_URL to a PostgreSQL connection URI. For a local integration fixture, sqlite:///state.sqlite selects a file-backed database.

From this directory run:

```sh
python -m pip install -r requirements.txt
python -c "from store import migrate; migrate()"
python provision.py FIREBASE_UID LINKED_DEVICE_ID operator
python -m uvicorn api:app --host 127.0.0.1 --port 8000 --workers 1
```

Expose the service using a TLS reverse proxy. Keep a single worker so dispatch locks, polling caches and restart recovery remain consistent. Provision each authorized device separately. Re-run provision.py with revoke to remove a membership. The server verifies role and current ownership again when a scheduled command is due.

Schema migrations are ordered, idempotent SQL files in migrations/. Unix timestamps in database columns use seconds. A server-side worker consumes due schedules. It skips a closure when its deadline is over 30 seconds old and records that decision. After an interrupted dispatch it leaves the device outcome unverified. The existing independent Smart Life automation remains the emergency automation provider.

Run local adapter and authorization tests using python -m unittest discover -v. Cloud calls and identities are isolated with test doubles. See API_DOCUMENTATION.md, SECURITY_REPORT.md and TUYA_SETUP.md for schemas, operational limits and commissioning.
