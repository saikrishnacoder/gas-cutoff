# Backend security and limitations

Firebase Admin verifies the ID token for the configured project, checks revocation, and supplies the UID. Server-managed membership limits per-device reads and writes. Viewer accounts have read access. Operator and admin accounts can issue close commands and manage their own schedules for assigned valves. Provisioning runs on the backend host. The API exposes no remote reopening operation.

The command handler persists a user/device/idempotency-key record before accessing Tuya. Duplicate keys return the stored state. The single-process server permits five distinct close requests per UID per minute. A dispatch interrupted by process loss becomes UNVERIFIED on restart. Operators inspect the device and event history before making a separate request. Marking a notice acknowledged retains the emergency lockout.

Use a TLS reverse proxy for HTTPS/WSS. Restrict host and database access, enforce gateway connection and request limits, enable encrypted backups and implement the site's retention policy. The database holds FCM tokens and user identifiers. Run one application worker per deployment. Multi-replica dispatch, comprehensive admin audit, database retention jobs, third-party dependency scanning, professional commissioning and a live security review are pending. Installed dependencies need to be locked and reviewed before release. Protected routes deny access when the configured identity service is unavailable.

[Firebase Admin token verification](https://firebase.google.com/docs/reference/admin/python/firebase_admin.auth)
