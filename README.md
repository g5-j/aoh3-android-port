# Age of History 3 for Android

This project runs the original Age of History 3 game classes through libGDX's Android backend. It targets ARM64 Android devices and does not use a PC emulator, Wine, Box64, or a WebView.

## APK variants

GitHub Actions builds two separate APKs from the same source:

- **Internal**: includes the original game data inside the APK. On first launch, the app extracts it into private app storage.
- **External**: contains only the Android app. On first launch, select the original \`aoh3-game-input.tar.gz\` archive from the \`game-input-v1\` GitHub Release. The app validates and imports it into private app storage.
  - The import screen offers both the Android system document picker (`ACTION_OPEN_DOCUMENT`, unrestricted `*/*`) and an app chooser (`ACTION_GET_CONTENT`, unrestricted `*/*`) so installed file managers can provide the selection UI. The importer reads the returned URI through `ContentResolver`; the archive format remains `.tar.gz`.

The APKs have separate application IDs (\`org.aoh3.android.internal\` and \`org.aoh3.android.external\`) and can be installed side by side. The External APK does not contain the game data archive.

## Build requirements

- JDK 17
- Gradle wrapper / Gradle 8.9
- Android SDK Platform 35 and Build Tools 35.0.0
- Original game installation, including \`game.jar\`, \`game/\`, \`map/\`, and \`gfx/\`

The game installation is a build input and is never modified. The build filters desktop-only classes and libraries from the game JAR, then uses libGDX 1.10.0's Android backend and ARM64 native libraries.

## Build locally

Set \`AOH3_GAME_DIR\` to the original game installation directory, or pass \`-Paoh3GameDir=/path/to/game\`:

\`\`\`sh
./gradlew -Paoh3GameDir="/path/to/Age of History 3" \\
  :app:assembleInternalDebug :app:assembleExternalDebug
\`\`\`

APK output paths:

- \`app/build/outputs/apk/internal/debug/app-internal-debug.apk\`
- \`app/build/outputs/apk/external/debug/app-external-debug.apk\`

The private GitHub Actions workflow downloads the game input archive and its SHA-256 file from the \`game-input-v1\` release, verifies the checksum, builds both variants, runs Android Lint, inspects the APK contents, and uploads each APK as a separate artifact.

## Runtime data safety

Imported data is first written to a staging directory. The app checks the required game/map JSON files and non-empty graphics directory, verifies declared archive entry sizes, rejects unsafe paths and TAR links/special files, checks available storage while extracting, then switches the staged directory into place. Existing data is retained as a backup until the new data is activated.

The app stores game data in its private internal storage. No broad external-storage permission is requested by this launcher.

## Verification

A successful CI build and static APK inspection do not prove that the game renders or plays correctly on every device. Actual game startup, graphics, sound, save/load, and mod compatibility still require runtime testing on a physical Android device.
