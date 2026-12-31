# ARMSX2 core integration contract (shell v0.8, stage 8)

User decision 31 Dec 2026: the previous in-house engine is thrown
away. The v0.8 APK must contain **no** `libtekken5runtime.so` and no
fallback to it. Emulation is the ARMSX2 core only. This document is
the interface the integration worker builds against; the shell side
is `app/src/main/java/id/satirr/tekken5native/Armsx2Core.java`.

Until the integration worker proves a core build, the shell builds
and runs honestly without a core: Play shows "ARMSX2 core not
installed in this shell build yet". Do not claim the core is
installed before that proof exists.

## Library slot

- File: `libarmsx2core.so`, packaged to `lib/arm64-v8a/` by
  `build-apk.sh` from `../armsx2-core/libarmsx2core.so` or
  `$TEKKEN5_CORE_SO`. Shell-only build warns loudly.
- If the core ships under a different name or needs extra
  libraries/assets, update `Armsx2Core.CORE_LIBRARY` and
  `build-apk.sh` together, and ship the core's GPL license texts
  and corresponding-source offer with it (About panel already
  credits ARMSX2/PCSX2 under GPL v3).
- Package stays `id.satirr.tekken5native`, versionCode 8 /
  versionName 0.8, minSdk 26, arm64-v8a only, **zero permissions**,
  fully offline. v0.7 APK is the archive; v0.1–v0.6 are gone and
  must not be reused. `build-apk.sh` refuses v0.1–v0.7 output names.

## JNI surface (class `id.satirr.tekken5native.Armsx2Core`)

Symbols are `Java_id_satirr_tekken5native_Armsx2Core_<name>`:

| Method | Meaning |
|---|---|
| `nativeInit(isoPath, biosPath, memcardPath, settingsJson) -> int` | Start emulation. Paths are the user's imported files (null/empty when missing). No shell verification of ISO/BIOS. Return a status code. |
| `nativeSurfaceCreated(Surface)` / `nativeSurfaceChanged(w,h)` / `nativeSurfaceDestroyed()` | Render surface lifecycle. |
| `nativeKey(button, down)` | DualShock 2 button codes 0–15 (SELECT..SQUARE, see Armsx2Core). Tekken: Square=LP, Triangle=RP, Cross=LK, Circle=RK. |
| `nativeAxis(axis, value)` | 0=LX 1=LY 2=RX 3=RY, -1.0..1.0, right/down positive. |
| `nativePause()` / `nativeResume()` | Activity pause/resume. |
| `nativeStatus() -> int`, `nativeStatusText() -> String` | English status for the overlay. |
| `nativeFrameCount() -> long` | Guest frames since init (shell fps/session math). |
| `nativeShutdown()` | Stop emulation **completely** (see lifecycle). |
| `nativeDiagnostics() -> String` | Multi-line English report, shown verbatim in Diagnostics/COPY LOG. Include core version, renderer actually used, internal resolution actually used, fps, cache state. |
| `nativeBootDiagnostics() -> String` | Optional; may return null. |
| `nativeSetPerformance(frameSkip, performanceMode)` | Live setting forward; safe any time. |
| `nativeSetGraphics(renderer, internalMode)` | Live setting forward; safe any time. |
| `nativeSetEeCycleScale(percent)` | 100/75/50; safe any time. |

Status codes: 0 uninitialized, 1 waiting ISO, 2 waiting BIOS,
3 error, 4 generating/loading, 5 ready, 6 running, 7 paused.
If the core requires a BIOS and `biosPath` is null/missing, return
2 with an English status text telling the user to import it in
Settings > BIOS. Do not crash.

## settingsJson keys (sent at every Play, read fresh)

`language:"en"`, `video:"ntsc60"|"480p"|"pal50"`, `cacheDir`,
`cacheKey`, `region:"USA"|"PAL"`, `serial`, `bootFile`, `volume`
0–100, `frameSkip:"off"|"auto"|"1"|"2"`,
`performanceMode:"balanced"|"fast"`,
`renderer:"auto"|"vulkan"|"opengl"`,
`internalResolution:"auto"|"0.5x"|"1x"`, `internalResPermille`
0/500/1000, `eeCycleScalePercent:100|75|50`, `sessionNumber`
(persistent Play-session counter), `gpuRenderer`, `gpuTier`
(`low|medium|high|unknown` launcher hint), `isoPath`, `biosPath`.

Mapping is the core's choice (e.g. renderer auto = Vulkan where
healthy else OpenGL; internal auto = tier/fps adaptive; frame skip
and EE cycle scale to the core's equivalents). Whatever the core
actually applies must be reported in `nativeDiagnostics()` so one
COPY LOG shows effective settings, not just requested ones.

## Lifecycle / second-session requirement

v0.7 bug report: first session ~10 fps, leave and play again
~1 fps. The shell now keeps no stale state between Play presses
(settings re-read fresh, session samples reset, activity state
cleared on destroy, settings never rewritten automatically —
tier seeding only fills absent keys). The core must match:

- `nativeShutdown()` stops all emulation threads and releases the
  surface; nothing keeps burning CPU in the background.
- A later `nativeInit()` in the **same process** starts cleanly at
  full speed (no latched queues, no half-dead threads, no stale
  renderer state). If the core genuinely cannot restart in-process,
  it must say so via status/error instead of running at 1 fps, and
  the integration worker must flag it to the coordinator.
- Pause/resume must not accumulate lag or duplicate threads.

## Shell data the core can rely on

- ISO: `files/game/tekken5.iso` (imported copy, any size/serial).
- BIOS: `files/bios/<original name>` (single slot, user-imported).
- Memory card: `files/saves/memcard.ps2` (may not exist yet; core
  creates/formats it).
- Cache: `files/core-cache/<iso identity>/` (identity = size +
  mtime + name, not a content hash).
- Diagnostics already records session number, effective-settings
  snapshot this vs previous session, fps-over-time samples and
  Android thermal status, so a second-session regression can be
  attributed from one COPY LOG.

## BIOS import UX (stage 9, user question "cannot skip BIOS?")

No: ARMSX2/PCSX2 has no HLE/no-BIOS mode and no skip-BIOS option;
the core emulates the real PS2 hardware, which boots from its BIOS
firmware. All shell BIOS wording lives in
`app/src/main/java/id/satirr/tekken5native/BiosGuide.java` (pure
Java, host-tested by `tests/BiosGuideTest.java`) so it can be copied
unchanged into the ARMSX2 frontend if path A1 is used instead of
this shell.

Shell behaviour the core/integration worker can rely on:

- Home screen always shows `BIOS ready · <name>` (green) or
  `BIOS missing · tap here to import ...` (amber, tappable guide).
  Settings > BIOS shows the same ready/missing status plus the full
  guide; Diagnostics/COPY LOG records `BIOS: ready/missing ...`.
- The guide says the same BIOS file used in AetherSX2 on the same
  phone works here, describes where it usually is in general terms
  (the bios folder chosen in AetherSX2, or a bios folder inside its
  app data, e.g. `Android/data/.../bios`; exact folder depends on
  the user, no exact path is claimed), and gives the copy-to-Download
  fallback if the picker cannot open that folder.
- Import is only the explicit SAF file picker (`ACTION_OPEN_DOCUMENT`,
  `*/*`). The app never reads/copies another app's folder by itself.
  Any file name is accepted (`.bin`/`.rom`/`.img`/free name); no
  hash/size/extension gate. Only a 0-byte file is refused. The copy
  goes to a `.part` temp first and replaces the old slot only after
  success, so a failed re-import keeps the previous BIOS.
- Play with ISO but no BIOS does **not** start the core: the runtime
  shows the "BIOS missing" guide panel with Back / Import BIOS.
  Import BIOS returns `RESULT_IMPORT_BIOS` to the launcher, which
  opens the picker immediately; after a successful import the home
  screen shows "BIOS ready" and Play boots. If the core still
  returns status 2 (waiting BIOS) / 1 (waiting ISO) / 3 (error)
  from `nativeInit`, the runtime shows a guide panel with the core
  status text and a re-import action instead of a black surface.
