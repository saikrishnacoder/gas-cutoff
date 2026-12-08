# Architecture

## Independent paths

The report's field layer comprises the gas detector, actuator, quarter-turn valve, mechanical limit switches and local indicator. The detector and actuator use Wi-Fi to reach the vendor cloud. The existing Smart Life leak-to-close scene runs in that environment. Neither phone build installs or modifies the scene. The external SPDT switch operates the LEDs through a separate 9 V circuit.

## Android

The Gradle environment dimension selects demo or live source sets. Each variant has a distinct Android application ID and private storage. The demo flow drives a local Kotlin engine. A StateFlow snapshot supplies the Compose screens. The engine records transitions and uses its app-private preferences to preserve state and up to 1,000 events between runs. The reporting screen derives counts from retained events and shares a CSV through a narrowly scoped content URI. The dashboard draws the quarter-turn valve from simulator state.

The live client authenticates to Firebase, calls its configured HTTPS backend and obtains account-scoped observations. Unknown readings are visible. The server records cloud acceptance as a command state. A separate timestamped and commissioned physical observation would be needed to confirm a real position. The current integration leaves that field unavailable.

## Backend and storage

FastAPI verifies Firebase ID tokens. Device membership determines which devices an account may read or operate. The service resolves device IDs and writable capabilities on the server. A close request carries an idempotency key and is recorded before dispatch. An interrupted or ambiguous external operation requires reconciliation. A phone retry with the same key must not resend the original command.

SQL migrations define memberships, commands, event history and scheduled work; see the backend directory for the authoritative schema. Scheduled work executes in the service while the phone is disconnected. Late work is tracked to avoid replaying stale closures. Provider downtime, lost power and a backend outage can all prevent timely execution.

## BMS scope

The devices correspond to field instrumentation, the network and cloud scene to the communication and controller layers, and the app and backend to supervisory management. The reference configuration describes one detector and one valve. Managing multiple buildings would require a site/floor/room model, scoped device enrollment and corresponding authorization. BACnet, Modbus and measured consumption remain future integrations.
