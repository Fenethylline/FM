# Architecture

MVVM, one-way data flow: Compose screen -> ViewModel (StateFlow) -> use case -> repository -> data source.

| Module | Role | Exists |
|---|---|---|
| app | entry point, navigation host, DI wiring | yes |
| core:common | pure Kotlin logic, JVM-testable | yes |
| core:design | tokens, theme, neumorphic components | yes |
| core:settings, database, storage, permissions, media | shared services | with the phase that needs them |
| feature:* | one module per feature; features never depend on each other | with the phase that needs them |

Domain models and repository interfaces live in pure Kotlin modules; Android implementations depend on them.
Modules are created only when they have real code. DI: Hilt, added with the first ViewModel.
minSdk 28: hardware-accelerated blur masks for shadows work from API 28.

# Technical risks and Android restrictions

- **All-files access.** SAF and MediaStore do not give a full file browser. MANAGE_EXTERNAL_STORAGE does, but Google Play restricts it to approved uses. Plan: SAF/MediaStore by default, all-files access optional. `Android/data` and `Android/obb` stay largely inaccessible.
- **Media permissions** differ by version; Android 14+ can grant only selected photos and videos.
- **Trash.** MediaStore trash needs API 30 and covers media only; other files need app-managed moves, which SAF providers may not support atomically.
- **Deleting or editing** media owned by other apps needs a system confirmation on Android 10+.
- **Equalizer, bass boost, virtualizer** vary by device; virtualizer is deprecated since Android 12.
- **Video:** codec and subtitle support depends on the device and on Media3's parsers.
- **Vault:** AES-GCM with Android Keystore keys, streamed in chunks. Uninstalling or clearing data destroys the keys, so files become unrecoverable without an export feature.
- **ZIP passwords:** java.util.zip has none; zip4j (Apache 2.0) is the candidate.
- **Theme contrast:** user-chosen colours can be unreadable; foregrounds are derived by WCAG contrast.
- **Neumorphism** is inherently low-contrast; controls also need icons, labels or borders.
