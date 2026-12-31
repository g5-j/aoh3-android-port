# Technical Report

## Findings

- `game.jar` is a fat Java archive with 8,090 entries, including 7,705 class files and 5,361 game classes under `aoc/`.
- Its manifest names `aoc.kingdoms.lukasz.jakowski.desktop.DesktopLauncher`. Bytecode inspection shows that launcher creates `Lwjgl3Application`; the bundled backend is libGDX 1.10.0 with LWJGL 3.
- The original `AA_Game` extends libGDX `ApplicationAdapter`. Game classes have no static references to LWJGL, Java AWT, or JavaFX; the direct LWJGL backend reference is in the desktop launcher that the Android build filters out.
- Game classes contain Android application-type checks and use libGDX `InputProcessor` callbacks, scroll handling, and `Gdx.files`. The game JAR also contains FreeType classes and the renderer references them, so the Android project includes libGDX's matching FreeType Java and ARM64 native artifacts.
- The supplied JAR contains x86/desktop libraries and ARM64 libGDX native files, but no libGDX Android backend. The Android backend therefore comes from the matching Maven artifact.
- The game installation includes separate `game/`, `gfx/`, `audio/`, and `map/` data trees. The Android build stages these under the same asset-root paths and excludes desktop launchers, JAR tools, Windows JRE files, and desktop native binaries.
- The original `SteamManager.initSteam` checks `CFG.isDesktop()` before loading Steam libraries. Its Java wrapper classes remain in the filtered game JAR, while desktop native libraries are excluded.

## Project

The Gradle project is in this directory. It uses Gradle 8.9 via a SHA-256-pinned wrapper, Android Gradle Plugin 8.7.3, compile SDK 35, and an `arm64-v8a` ABI filter. `filterDesktopGameJar` retains the original game bytecode while removing libGDX's bundled core/desktop backend and desktop launcher; Gradle supplies libGDX 1.10.0's Android backend, core native, FreeType extension, and FreeType native. `stageGameAssets` builds from the original installation without changing it.

## Verification record

- Parsed `AndroidManifest.xml` successfully.
- Read the game archive and confirmed its manifest, class counts, backend layout, FreeType use, and Android-specific references.
- Confirmed the configured primary device through ADB: `23106RN0DA`, Android 15/API 35, ABI `arm64-v8a`.
- Confirmed Maven Central returns the requested libGDX 1.10.0 Android, core ARM64 native, FreeType, and FreeType ARM64 native artifacts.
- Downloaded the exact AAPT2 artifact selected by Android Gradle Plugin 8.7.3 and inspected its ELF header: it is x86-64 (machine 62), while this build host is AArch64. A native AArch64 AAPT2 override is required for this host unless the build runs on an x86-64 Linux machine.
- Confirmed the Gradle wrapper command cannot start because this container has no Java runtime (`JAVA_HOME is not set and no 'java' command could be found`). No Android SDK is installed either. The container is Alpine ARM64 running as root, so permissions are sufficient; provisioning is blocked by repository transfer speed. A 1 MiB APK range request transferred only about 140 KiB in 20 seconds, and `apk add` did not complete.
- Captured the failed wrapper invocation in `build-logs/assembleDebug.log`.
- No APK exists in the build output. Installation, launch, rendering, audio, controls, saves, and mods have not been tested on the connected phone.

## Known limitations

- The PC installation provides compiled classes, not game source. The Android launcher reuses the original game logic and input handling; gameplay changes that require editing those classes cannot be made safely from this input alone.
- Mod discovery is configured around the original game file manager and external `mods/` path. Android storage access and actual mod loading still need on-device verification.
- Minimum environment needed to continue: provide a reachable JDK 17 runtime, Android command-line tools, SDK Platform 35, and Build Tools 35.0.0 (or restore repository throughput so those packages can be downloaded). This AArch64 host also needs a native AArch64 AAPT2 executable and `-Pandroid.aapt2FromMavenOverride=/absolute/path/to/aarch64/aapt2` when building with the pinned AGP 8.7.3. The simplest alternative is building on an x86-64 Linux host. Then run `./gradlew :app:assembleDebug`, inspect the APK, and install it with `adb install -r app/build/outputs/apk/debug/app-debug.apk` on the connected Redmi 13C.
