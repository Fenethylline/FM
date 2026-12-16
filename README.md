# Fellas File

Offline, ad-free Android file manager and media app. **Status: early foundation, not a usable file manager yet.**

## Build the APK
**GitHub (no local setup):** push this folder to a repository, open Actions > "Build NOVA", download `nova-debug-apk`.

**Android Studio:** open the folder, let it sync, then Build > Build APK(s), or run `./gradlew :app:assembleDebug`.
Needs JDK 17+ and Android SDK 36. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Tests
`./gradlew :core:common:test`, or `tools/test-common.sh` without network access (needs a Gradle install).

See `docs/ARCHITECTURE.md`, `docs/ROADMAP.md` and `docs/PROGRESS.md`.
