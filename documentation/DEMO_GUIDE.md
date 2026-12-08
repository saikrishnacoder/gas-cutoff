# Exhibition walkthrough

Use the **demoDebug** variant. The guest session keeps its records on the phone. No sign-in, cloud project, hardware or combustible gas is needed.

| Demonstration | Action | Observation to discuss |
| --- | --- | --- |
| Start | Skip or complete the introduction, then choose **Enter demo**. | The dashboard identifies a virtual installation. Inspect the detector and the digital twin. |
| Operator closure | From Home request emergency shut-off and confirm. | The simulator records a command and changes the moving valve to closed after its travel interval. |
| Alarm and automatic closure | Restore the demonstration in Diagnostics, then simulate a leak. | Open the emergency view. Acknowledge the alert and inspect the lockout. History retains the alarm and closure as separate events. |
| Unverified movement | Restore the demo, enable the actuator jam in Diagnostics and request closure. | The actuator cannot complete the movement. Inspect the failure and the valve's reported state. |
| Connectivity loss | Restore the demo, disable connectivity before initiating closure, then restore the link. | Inspect the failed request and the new connectivity event. Reconnection does not issue a new closure. |
| Countdown and recurring schedule | In Automation choose a countdown or configure a local closure time and weekdays. Keep the demo open while presenting. | Compare the due time with the event log and the resulting movement. Overdue simulated jobs are reconciled on return. |
| Event report | Visit History, then open Analytics in Settings. Select a reporting window. | Save or share the simulated CSV. Each event has a UTC timestamp. An empty period contains no fabricated measurements. |
| Reset | Use the explicit demonstration reset in Diagnostics. | Simulated equipment returns to its baseline. Prior events remain available to discuss the session. |

The simulator retains up to 1,000 entries. Its countdown and schedule checks depend on the app receiving execution time. An acknowledgement keeps emergency lockout in place. Demonstrate restoration only with the explicit simulation controls.
