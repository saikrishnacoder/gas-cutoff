# Interpreting demonstration history

Every event records Unix epoch milliseconds and the simulated action. Entries are newest-first. The app retains the most recent 1,000 entries locally, including across resets. Analytics derived from these events cover this retained window.

| Event type | Meaning |
| --- | --- |
| CRITICAL | A simulated gas alarm began and latched the emergency. Repeated injection during the same alarm creates no new incident. |
| ACK | Operator acknowledged the alarm. Lockout stays active. |
| COMMAND | The simulated valve accepted a closure and started moving. The message identifies manual, leak, countdown or schedule origin. |
| CLOSED | The simulator completed a valve movement. This event has no physical counterpart. |
| FAILED | A request could not proceed, a movement was interrupted, a detector could not signal the simulated cloud, or the simulated actuator jammed. This count includes failures before a valve command began. |
| TIMEOUT | The simulated movement deadline expired without position confirmation. |
| MISSED | A timer or schedule was at least one minute late when reconciled. No closure was sent for that occurrence. |
| LOCAL | The operator simulated reopening on site during ordinary operation. Emergency lockout blocks this action. |
| TIMER / SCHEDULE | The operator configured or cancelled a countdown or recurring closure. |
| INFO / WARNING | Connection changes, fault injection, idempotent requests and blocked actions. |
| RESET | The operator explicitly started a fresh simulation. |

A normal simulated valve movement lasts six seconds. The app reconciles pending movement on the next tick or operator action. A countdown or recurring schedule executes on the first reconciliation within 60 seconds of its deadline. Multiple missed recurrences of the same schedule produce one missed-execution entry followed by the next future occurrence. Schedules use ISO weekdays 1–7 (Monday–Sunday) and a stored IANA time zone. The simulated cloud, detector and valve links can fail independently.

The simulator holds no credentials, communicates with no equipment and receives no independent LED circuit telemetry. Device availability combines the simulated power, cloud and individual link states.

Each named schedule retains its last execution result. A newly started movement moves from IN_PROGRESS to CLOSED, FAILED, TIMEOUT or UNVERIFIED. Simultaneous requests for a valve already moving or already closed record that observation separately. Pausing and re-enabling a schedule computes a new future occurrence in its saved time zone.

The first launch writes a RESET baseline immediately, with message “Demo initialized in normal state”. Availability percentages are measured from this known baseline or subsequent connectivity observations.
