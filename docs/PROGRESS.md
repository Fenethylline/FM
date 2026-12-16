# Progress (2026-12-13)

## Done
- Phase 1: project structure, Gradle Kotlin DSL, version catalog, wrapper, CI workflow.
- core:common: hex/contrast colour math, byte formatting, file sorting. 6 unit tests pass.

## Written but NOT compiled or run
- core:design (tokens, theme, raised card), app (real internal-storage card, English and Persian strings), all Gradle build files, CI workflow.
- Reason: no Android SDK, and Google/Maven repositories were blocked in the authoring environment.

## Partial
- Phase 2: no navigation, no pressed/recessed surfaces or controls yet.

## Notes
- Dependency versions were chosen from memory as a compatible set and are not verified or necessarily the newest.
- Storage figures are for the data partition and may differ from the device's advertised capacity.

## 0.2.0: renamed to Fellas File, no logo yet
- Added: all-files permission flow, browser, categories, search, sort, hidden files, new folder, rename, copy, move, delete (permanent, confirmed), share, open with other apps, theme mode and English/Persian switch.
- core:common tests cover file operations. The Android code has not been compiled here.
- Not yet: in-app music/video players, gallery, editor, trash, ZIP, vault, grid view, favourites, full theme engine.

## 0.3.0
- Added: trash and restore, ZIP create/extract, favourites, large files, image viewer, video player, background music with mini player, accent/background colours.
- core:common tests cover trash and ZIP. Android code and Media3 dependencies have not been compiled here.
- Not implemented: playlists, equalizer, lyrics, subtitle file loading, PiP, video gestures, gallery albums/thumbnails, image editor, duplicate finder, vault, app lock, grid view, theme export/import, full neumorphic controls, logo.

## 0.4.0
- Added: PIN lock, encrypted vault, duplicate finder, thumbnails, image editor (rotate, flip, brightness, contrast, saturation, undo/redo, compare, save copy), LRC lyrics, equalizer presets, sidecar subtitles, picture-in-picture.
- core:common tests cover vault crypto, LRC and duplicates. Android code not compiled here.
- Not implemented: playlists, video swipe gestures, albums/timeline, crop/resize/filters in editor, biometrics, grid view, theme export/import, full neumorphic controls, logo.

## 0.5.0
- Added: launcher icon and home logo from the owner artwork, matching default colours, grid view, saved playlists. Not compiled here.

## 0.6.0
- Added: centred crop ratios in the editor, fingerprint unlock with PIN fallback. Not compiled here.

## 0.7.0
- Added: photo albums, cards that sink when pressed, depth and corner settings, theme code export/import. Not compiled here.
- Still missing: video swipe gestures, photo timeline, saved named themes, custom gradients, resize and filters.

## 0.8.0 (redesign, stage 1)
- The owner reported 0.7.0 built in CI and ran on a device.
- Added: vector icons in place of emoji, permission gate and animated splash, dashboard, bottom navigation with transitions, settings screen with theme presets, photo timeline and albums, video gallery, music library and Now Playing, fixed debug signing key.
- 0.8.0 Android code not compiled here.
- Next: video player controls, music tag/cover editor, equalizer studio, photo editor filters and layers, video editor (trim first), document/PDF/archive viewers.

## 0.9.0 (stage 2)
- Video player: lock, rotate, fit/zoom/stretch, speed, subtitle size, info, PiP.
- Photo editor: filters and warmth. Android code not compiled here.

## 0.10.0 (design system pass, not yet built)
- Shared tokens and components, adaptive navigation and grids, Home/Gallery/Video/Music/Settings per reference images, compact view, breadcrumb, select all, details, playlists, history, favorites.
- Checked here: core:common tests (24), XML parse, string and drawable references. Android code was not compiled or run; no device or tablet layout was verified.

## 0.11.0 (not yet built)
- PDF viewer, copy/move percentage and cancel, MP3 tag and cover editor, video trim (no re-encode), drawing and text on photos.
- Checked here: 28 core tests; MP3 tag writer verified with ffmpeg-made v2.3 and v2.4 files. Android code not compiled or run here.
- Open: video merge/crop/filters/overlays/music, photo layers and stickers, tag editing for formats other than MP3, release signing, UI and device tests.

## 0.12.0 (not yet built)
- Photo editor: shape stickers, mark size, layer list (reorder, delete). Draws are layers too.

## 0.13.0 (not yet built)
- Video editor (Media3 Transformer): trim, rotate, crop to ratio, filters, brightness, contrast, text, mute, music, join two clips, progress and cancel.
- 0.12.0 was reported by the owner to build without errors.

## 0.14.0 (not yet built)
- Manual equalizer with bass boost, surround and saved presets; lyrics editor with time stamping; ZIP contents preview; video swipe for seek, brightness, volume.
- 0.13.0 was reported by the owner to build without errors.

## 0.15.0 (not yet built)
- Video split, playlist reorder/remove/cover, genres (Android 11+), free crop and export size for photos.
- 0.14.0 was reported by the owner to build without errors.

## 0.16.0
- Fix: with a PIN set, opening a picture or music picker no longer locks the app and loses the choice (one-minute grace).
- 0.15.0 was reported by the owner to build without errors.

## 0.17.0
- Removed PIN, app lock and fingerprint. The vault stays, without a password.
- FLAC tag and cover editing; photo background removal and frames; video timeline strip and fades; subtitle position; viewer open animation.
- core:common 35 tests pass; FLAC output checked with ffmpeg. Android code not compiled or device-tested here.

## 0.18.0
- Other apps can open, share to, and pick files from FellasFile.
- Archive screen (ZIP, TAR, TAR.GZ, GZ): selection, destination, progress, cancel, path and size checks. ZIP level.
- New file, empty folder finder, mini video player, photo viewer actions, exposure, mini music player close/progress.
- Not done: RAR/7Z/BZ2/XZ, password archives, DocumentsProvider (OPEN_DOCUMENT/CREATE/TREE), release APK/AAB.
- core:common 39 tests pass. Android code not compiled or device-tested here.

## 0.19.0
- DocumentsProvider: FellasFile appears in the system open/save/folder chooser; deletes go to trash.
- Photo viewer: rename, copy, move. Android code still not compiled here.

## 0.20.0
- Photo viewer layouts: full, minimal, information. 0.19.x built without errors on GitHub.

## 0.21.0
- Archives: BZ2, TAR.BZ2, XZ, TAR.XZ, 7Z, RAR (v4), passwords for ZIP (AES), 7Z and RAR; create 7Z and password ZIP.
- M4A tag editing (tested with ffmpeg on both moov layouts). Transitions through black or white. Five photo viewer layouts.
- Auto background removal from corners. Release APK and AAB in the workflow, signed with a key stored in the repo.
- Untested here: 7Z/XZ (xz library missing offline), RAR, zip4j, all Android code.

## 0.22.0
- Four interface styles (neumorphic, glass, flat, soft 3D) chosen at the owner's request, which overrides the earlier "no glass" rule; neumorphic stays the default.
- Theme gallery with 25 presets in 5 groups, 16 accent colours, system (Material You) colours, text size 85-130%.
- Theme codes carry the style (FELLAS2); old FELLAS1 codes still load.

## 0.23.0
- Sort by last opened (in-app opens), large thumbnail view.
- Not added: date created (Android gives no reliable creation time to apps).

## 0.24.0
- Video gestures: double-tap skip (left/right), double-tap middle pause, hold for fast play, themed hint badges and progress bar. Music skip buttons. Skip seconds and hold speed in Settings.

## 0.25.0 — Theme engine expansion
- 14 real UI styles (neumorphic, glass, flat, soft 3D, skeuomorphic, liquid glass, aurora, cyberpunk, Fluent, Material 3, minimal outline, 3D premium, Soft UI, hybrid neo-glass), each drawn differently in `NeuCard`.
- Shadow engine: dark theme light-side shadow reduced to a faint lift; shadow strength and highlight strength sliders; `ThemeSpec` FELLAS3 code (secondary colour, shadow, highlight, gradient); FELLAS1/2 codes still decode.
- 20 named palettes, 8 hybrid themes, saved themes (save/rename/delete), live preview dialog before applying, gradient background, secondary colour.
- Settings split into 12 category pages (Appearance, Themes, Colours, Animations, File management, Storage, Video and music, Privacy, Performance, Accessibility, Language, About). Categories with no real settings (Notifications, Editor, Gallery, separate Music) are not shown; nothing is faked.
- Press spring animation and optional haptics on cards.
- Not compiled on Android here; only core tests (43) and syntax check ran.
- Video controls layout: classic / floating glass / colourful gradient / minimal (setting in Video and music).
