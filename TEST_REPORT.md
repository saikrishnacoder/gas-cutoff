# Verification record

| Check | Result |
| --- | --- |
| Backend unit and API tests | 16 passed using Python unittest, SQLite and isolated identity/cloud adapters. The full test names and runner output are in backend-test-output.txt. |
| Android resource and manifest XML | 12 XML files parsed. |
| Gradle version catalog and backend OpenAPI | TOML and JSON parsed. |
| Android task discovery, lint, demo JVM tests and assembly | Blocked during Gradle wrapper bootstrap. The connection timed out before Gradle started. |
| Installation, Compose UI testing, screenshots, hardware and real push delivery | Unverified. |

The backend tests cover device membership, permissions, missing identity, duplicate close requests, unknown command outcomes, alarm acknowledgement, closure mapping, clock changes, missed jobs, concurrent scheduling and push recipient isolation. They do not establish cloud authorization or mechanical operation. Rerun with `python -m unittest discover -v` in backend. Android runs use the instructions in android/BUILD.md.
