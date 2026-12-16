# Security and permissions report (0.17.0)

Source review only. No penetration test, dependency CVE scan or on-device security test was run.

## Permissions
| Permission | Why |
|---|---|
| MANAGE_EXTERNAL_STORAGE | A file manager must list and edit any file (Android 11+). Google Play requires a declaration form for it. |
| READ/WRITE_EXTERNAL_STORAGE (up to API 29) | Same purpose on Android 9 and 10. |
| REQUEST_INSTALL_PACKAGES | Opening an APK from the file list. The system still asks the user. |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK | Background music. |

No INTERNET permission, so the app cannot send data anywhere itself.

## Exported components
- MainActivity: launcher and file intents; see "Files from other apps" below.
- PlayerService: exported so system media controls can reach it. Other installed apps can also connect and control playback.
- FileProvider: not exported; access is granted per file when you open or share it.

## Dependencies
Versions are pinned in gradle/libs.versions.toml (AndroidX Compose, Activity, Core, Media3 1.8.0 including Transformer and Effect). Not scanned for known vulnerabilities.

## Protections in the code
- ZIP extraction rejects entries that leave the target folder (unit tested).
- Vault files are encrypted with AES-GCM.
- Backups are disabled (allowBackup=false).

## Remaining risks
- The APK is a debug build signed with a test key that is committed to the repository. Anyone with the repository can sign an update with it. Do not publish this build; a release needs a private key kept outside the repository.
- Debug builds are debuggable.
- There is no app lock (removed at the owner's request): anyone holding the unlocked phone can open the app and restore vault files.
- Uninstalling deletes the vault key: restore vault files first.

## Files from other apps (0.18.0)
MainActivity now accepts VIEW, SEND, SEND_MULTIPLE and GET_CONTENT. Incoming names are reduced to a plain file name,
file:// links into this app's private folder are refused, and temporary copies live in cache/incoming.

## Release signing (0.21.0)
app/release.keystore is committed so builds install over each other. Anyone with the repository can sign an update.
For a store release, make a private key, keep it out of the repository and set RELEASE_STORE_PASSWORD / RELEASE_KEY_PASSWORD as secrets.
New libraries (all open source, run offline): commons-compress, xz, zip4j, junrar. Not scanned for known vulnerabilities.
