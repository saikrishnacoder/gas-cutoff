# Building GasGuard IoT

Use a full JDK 17, Android SDK Platform 36, Android SDK Build Tools 35.0.0, Android SDK Platform Tools, and Android Studio Narwhal 2025.1.1 or a newer version compatible with AGP 8.11.1. Set ANDROID_HOME to the SDK directory, or let Android Studio create android/local.properties with sdk.dir. Use this android directory as the Gradle project root. Linux and macOS need curl and sha256sum or shasum. Windows needs PowerShell.

## First build

From android, bootstrap the official Gradle wrapper before importing the project in Android Studio. The launcher downloads the official Gradle 8.13 wrapper JAR on first use and compares its SHA-256 with the published digest. The wrapper verifies the distribution ZIP using its pinned checksum. The first build needs access to GitHub, Gradle distribution servers, Google Maven, Maven Central and the Gradle Plugin Portal. The installed demo runs offline.

```sh
./gradlew --version
./gradlew :app:tasks --all
./gradlew :app:testDemoDebugUnitTest :app:lintDemoDebug :app:assembleDemoDebug
adb install -r app/build/outputs/apk/demo/debug/app-demo-debug.apk
adb shell am start -n com.gasguard.iot.demo/com.gasguard.iot.MainActivity
```

On Windows use gradlew.bat in place of ./gradlew. Android Studio users can select the demoDebug build variant and Run on an API 26 or newer emulator or physical device. For instrumented tests, start an emulator and run ./gradlew :app:connectedDemoDebugAndroidTest. To collect an actual dashboard screenshot on Linux or macOS, navigate to the dashboard and run adb exec-out screencap -p > dashboard.png. For a distributable demonstration, copy app/build/outputs/apk/demo/debug/app-demo-debug.apk to GasGuard-IoT-Demo.apk after successful compilation and verify installation on the target device.

## Live variant

The live flavor has its own application ID, private storage and network permission. Select liveDebug in Android Studio for an authorized site integration. Configure backend identity and device mappings as documented in the backend guide. Validate on a commissioned test system before distribution. Packaging a live flavor alone does not verify hardware operation.

## Release signing

In Android Studio choose Build → Generate Signed App Bundle or APK → APK. Choose an existing release keystore or generate one outside the repository. Select the intended release flavor. Keep credentials in the signing prompt or deployment secret store, and back up the keystore privately. Verify the output using the Android SDK build-tools command apksigner verify --verbose --print-certs PATH_TO_APK. Compare the reported certificate fingerprint with the expected release identity. Use a debug build only for development and exhibition devices.

## Build evidence

In the authoring environment, Java 21 was present. The Android SDK, adb, Gradle and Kotlin compiler were unavailable. Wrapper task discovery stopped at the initial download after an eight-second connection timeout (curl exit 28). The XML, TOML and shell launcher syntax were checked locally. Compilation, lint, installation and on-device rendering require the external Android toolchain.

[AGP 8.11 compatibility](https://developer.android.com/build/releases/agp-8-11-0-release-notes) · [Gradle checksums](https://gradle.org/release-checksums/) · [Kotlin compatibility](https://kotlinlang.org/docs/gradle-configure-project.html)
