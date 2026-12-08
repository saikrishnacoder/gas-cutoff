# Tuya cloud commissioning

1. In Tuya Developer Platform create a cloud project in the data center serving the authorized Smart Life account. Authorize the account link using the console QR workflow. Verify both device IDs under the linked project. Record the API endpoint listed for this data center.
2. Enable the APIs covering single-device information, status, specification, and command dispatch. In API Explorer read the specification for each device. Compare function and status codes, types, and values against the specific device documentation. The adapter uses the official Python connector to sign requests.
3. Set the backend environment using the blank names in .env.example. Store the service account and mapping files outside the source tree with access limited to the backend account. GASGUARD_MAPPING_FILE must point to JSON keyed by the actual device IDs. A detector entry can contain alarm_code, alarm_value, and normal_value. A valve entry can contain reported_code, close_code and close_value. Use the types returned by the specification, including Boolean versus string.
4. Commission the mapped closure on the non-pressurized bench under direct observation. Record the data point, typed value, actuator direction and test date. Only after this verification set bench_verified_close to true on the valve mapping. Production access to this file authorizes changes to actuation semantics and belongs to the site administrator.
5. Use provision.py to assign authorized Firebase users to each device. Inspect GET /devices, then /devices/{id}/status. Check that disconnected devices, missing DPs and cloud faults appear as unavailable. Compare reported movement and position to what the operator observes. The independent SPDT and indicator LEDs have no telemetry path in the project report.
6. With the authorized test assembly, submit a closure with a fresh idempotency key. Inspect the returned command and the event trail. A cloud acknowledgement leaves physical position unverified. Verify that the existing Smart Life leak-to-close rule operates with the phone application closed. Keep the original automation commissioned independently.
7. This release reads status using HTTPS. An authorized Tuya event subscription and calibrated timestamped position input would be separate integration work. Cloud read time identifies the observation receipt. The API returns a null device_timestamp when the device supplies no event time.

Official references

- [Official Tuya connector](https://github.com/tuya/tuya-connector-python)
- [Device control APIs](https://developer.tuya.com/en/docs/cloud/industrial-general-device-control?id=Kaiuyaapcr4lo)
- [Device specification](https://developer.tuya.com/en/docs/cloud/68c2e82f73?id=Kag2ybtxwlb9w)
- [Device information](https://developer.tuya.com/en/docs/cloud/d00d20c097?id=Kag2xtiyewd3r)

Only explicit Boolean or enumerated close operations are supported. Toggle, reverse and opening commands are rejected. The server also checks the enum range and code against the live specification on each dispatch. A Boolean polarity still requires physical commissioning. The server accepts the seven [documented regional API origins](https://developer.tuya.com/en/docs/iot/api-request?id=Ka4a8uuo1j4t4).
