# GasGuard IoT
Monitor. Protect. Control.

GasGuard is a native Android supervisory prototype for the detector and quarter-turn actuator in the supplied engineering report. The demo variant simulates the installation locally. The separately configured live variant communicates with a Firebase-authenticated FastAPI service and an authorized Tuya project.

## Run the demo

Extract the project. Install JDK 17 and Android SDK Platform 36. From the android directory, run the commands below with access to the Gradle, Maven and Android dependency repositories. On Windows use gradlew.bat.

    ./gradlew --version
    ./gradlew :app:testDemoDebugUnitTest :app:lintDemoDebug :app:assembleDemoDebug
    adb install -r app/build/outputs/apk/demo/debug/app-demo-debug.apk

Open **GasGuard IoT Demo**, complete or skip onboarding, then select **Enter demo**. An Android 8.0 or newer device is required. After the first wrapper bootstrap, the android directory can also be opened in Android Studio. Select demoDebug and press Run. See [Android build and signing instructions](android/BUILD.md).

## Project contents

| Directory | Contents |
| --- | --- |
| android | Kotlin and Jetpack Compose application, local simulation engine, reporting, Firebase identity and messaging integration, HTTPS client, resources and tests |
| backend | FastAPI service, SQL migrations, PostgreSQL adapter, SQLite test configuration, device provisioning, Tuya adapter, scheduling, FCM dispatch and OpenAPI definition |
| documentation | Architecture, hardware signal inventory, exhibition walkthrough and operating limits |
| docs | Demo event dictionary and timing semantics |
| .github/workflows | Optional manual Android build, emulator check and APK artifact workflow |

The offline screens cover the dashboard, animated pipeline twin, valve, gas detector, device labels and rooms, fault injection, emergency acknowledgement, countdowns, schedules, history, notifications, analytics, CSV export and display preferences. The live client requires a configured HTTPS service and verified account. See [backend setup](backend/README.md), [Tuya commissioning](backend/TUYA_SETUP.md), [API documentation](backend/API_DOCUMENTATION.md) and [security report](backend/SECURITY_REPORT.md). Populate the public client settings in android/app/src/live/res/values for the same Firebase project. Keep Tuya and Firebase Admin secrets on the server.

## Troubleshooting and evidence

- A Gradle wrapper download timeout prevents compilation. The shell and Windows launchers fetch the pinned official wrapper JAR and verify its checksum on first use.
- If no devices appear after live sign-in, verify the server's membership assignments and Tuya-linked installation. A missing alarm or position datapoint is displayed as unavailable.
- A paused demonstration can miss a countdown. Use the recorded event time and outcome when presenting.
- No device or emulator was available in the authoring environment. No APK or running-screen screenshots are included. The TEST_REPORT records the checks that ran and the Android checks still pending.

[Demo walkthrough](documentation/DEMO_GUIDE.md) · [Hardware](documentation/HARDWARE.md) · [Architecture](documentation/ARCHITECTURE.md) · [Safety limitations](documentation/SAFETY_LIMITATIONS.md) · [Development status](DEVELOPMENT_PROGRESS.md)
