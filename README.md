# Age of History 3 for Android

This project launches the supplied Age of History 3 game classes through libGDX's Android backend. It targets ARM64 Android devices and packages the original game data. It does not use a PC emulator or a WebView.

## Requirements

- JDK 17
- Gradle wrapper downloads Gradle 8.9 (the Android Gradle Plugin is pinned to 8.7.3)
- Android SDK Platform 35 and Android Build Tools 35.0.0
- The original installation at `../AOH3/Age of History 3/`, including `game.jar`

On Linux AArch64, Android Gradle Plugin 8.7.3's Maven AAPT2 artifact is x86-64. Supply an AArch64-compatible AAPT2 and pass `-Pandroid.aapt2FromMavenOverride=/absolute/path/to/aarch64/aapt2`, or build on an x86-64 Linux host. The connected phone's architecture does not determine the build host tools' architecture.

The game installation is read as a build input and is never modified. The build filters libGDX core and desktop backend classes from the fat game JAR, then obtains libGDX 1.10.0, its Android backend, and the Android FreeType native library from Maven Central. FreeType is required by the original renderer. Runtime data is staged from the original installation while excluding the Windows JRE, desktop launchers, and desktop native libraries.

## Build

From this directory, with `ANDROID_HOME` configured:

```sh
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Debug signing is provided by the Android Gradle Plugin. The build requires network access to resolve the Android Gradle Plugin and libGDX artifacts on its first run.

The private GitHub Actions workflow builds on `ubuntu-22.04`. It downloads `aoh3-game-input.tar.gz` and its SHA-256 file from the repository's private `game-input-v1` release; those proprietary files are deliberately not stored in Git. Run the workflow manually from the repository's Actions tab or with `gh workflow run android-apk.yml`.

## Runtime and data

The activity starts the original `aoc.kingdoms.lukasz.jakowski.AA_Game` application. The game's own libGDX `InputProcessor` and touch/scroll handling remain in control, including its existing Android-specific behavior. Game data is packaged as Android assets; saves and user files are handled by the original game file manager. Android storage permissions are requested for the legacy external mods directory used by the PC game.

## Verification status

The source project has not been compiled in the current container: it has no Java runtime, Gradle installation, or Android SDK. The Gradle wrapper is present, but it cannot start without Java. ADB can see a Redmi 13C (`23106RN0DA`, Android 15/API 35, ARM64), but there is no APK to install. Therefore launch, rendering, audio, save/load, and mod behavior remain unverified. The bundled game JAR is bytecode-only, so Android-specific behavior is preserved from its compiled classes rather than changed at source level. See [TECHNICAL_REPORT.md](TECHNICAL_REPORT.md) for the inspection and verification record.
