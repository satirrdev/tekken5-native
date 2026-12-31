# Tekken 5 Native — shell v0.8 (ARMSX2 core slot)

Android launcher shell (Java, no Gradle; build method follows the PES 6
Native launcher proven on this machine) for Tekken 5 PS2 (USA SLUS-21059
primary, PAL SCES-53202 secondary) on the TECNO SPARK Go 1 (arm64,
Mali-G57). Fullscreen landscape PES6-style home: Play / Saves / Import
ISO / Cheats / Settings, "Created by Satirr Dev" + YouTube @tirrdev
button (external intent). Built-in artwork is generic; official artwork
only comes from the user's ISO/chosen image. **All user-visible text is
English. The app is fully offline with zero permissions.**

**Stage 8 decision (user, 31 Dec 2026): the previous in-house engine is
thrown away and must not be packaged in v0.8.** This is a shell only,
ready for the ARMSX2 core: home, full DualShock 2 multi-touch overlay
(D-pad + left stick, Triangle/Circle/Cross/Square + right stick, L1/L2/
R1/R2, Select/Start, L3/R3 by double-tapping a stick; Tekken Square=LP,
Triangle=RP, Cross=LK, Circle=RK), Settings (renderer Auto/Vulkan/
OpenGL, internal resolution, frame skip, performance mode, EE cycle
scale, video, controls, appearance, BIOS slot), Diagnostics with
COPY/SAVE LOG, and an About panel crediting ARMSX2/PCSX2 (GPL v3).

Until the integration worker proves an ARMSX2 core build, Play shows
"ARMSX2 core not installed in this shell build yet" — nothing claims
the game runs, and there is no fallback to the old engine. The core
interface is `ARMSX2-CORE-CONTRACT.md` + `Armsx2Core.java`
(Play → `nativeInit(isoPath, biosPath, memcardPath, settingsJson)`;
renderer/frame-skip/performance/EE-cycle settings forwarded).

## Pipeline

1. **Import ISO** (SAF): copied into app storage. **No verification
   gate:** no hash/size/serial check can reject the import or block
   Play. The serial is read only to detect the region (USA default).
2. **Import BIOS** (home BIOS line, Settings > BIOS, or the Play
   guide): there is no skip-BIOS/HLE in the ARMSX2 core (it emulates
   the real PS2 hardware, which boots from its BIOS firmware), so
   the user's own PS2 BIOS file is imported once via the SAF picker
   and stored in `files/bios/`; its path is passed to the core at
   Play. The same BIOS file used in AetherSX2 on the same phone
   works; the in-app guide (`BiosGuide.java`) says where that file
   usually is. Any file name is accepted, no hash/size gate, never
   bundled/downloaded, and the app never reads another app's folder
   by itself. Home/Settings always show "BIOS ready"/"BIOS missing";
   Play without a BIOS shows the import guide instead of starting
   the core.
3. **Play** → `RuntimeActivity`: core surface + DualShock 2 overlay,
   settings re-read fresh every Play. Leaving and playing again keeps
   no stale shell state; Diagnostics records the persistent session
   number, effective-settings snapshot of this vs the previous
   session, fps-over-time samples and Android thermal status
   (PowerManager, no permission) so a second-session frame-rate
   collapse can be attributed from one COPY LOG. Settings are never
   changed automatically between sessions (tier seeding only fills
   absent keys).

Package `id.satirr.tekken5native`, versionCode 8 / versionName 0.8,
minSdk 26, targetSdk 34, label "Tekken 5 Native", arm64-v8a only when
the core is packaged. v0.7 APK is the archive; v0.1–v0.6 are gone.

## Build

```sh
./build-apk.sh                                  # -> ../tekken5-native-launcher-v0.8.apk
./build-apk.sh build/launcher-v08-shell-test.apk # test build, clearly named
TEKKEN5_CORE_SO=/path/to/libarmsx2core.so ./build-apk.sh
```

Default output is the v0.8 APK; output paths ending v0.1–v0.7 are
refused. The ARMSX2 core is taken from `../armsx2-core/libarmsx2core.so`
or `$TEKKEN5_CORE_SO`; without it the build is shell-only with a loud
warning. The discarded engine (`libtekken5runtime.so`) is never
packaged. Toolchain from `../../pes6-native/toolchain` (JDK 17,
build-tools 34, platform 34; override with `TEKKEN5_TOOLCHAIN`).
Signing: throwaway debug keystore in `build/`. The coordinator builds
the final v0.8 APK once the core is proven.

## Tests

Host tests in `tests/` (compile with android.jar; see each file):
`PerfStatsTest` (settings mapping, two-session snapshot diff, fps
samples, thermal labels), `GpuTierTest`, `PadMappingTest` (48 checks),
`IsoDiscTest` (46 checks), `BiosGuideTest` (BIOS ready/missing status,
no-skip/AetherSX2 guide wording, any-name acceptance, stored-name
sanitiser; pure Java, no android.jar needed). Labeled English mock renders (not phone
screenshots): `../evidence/mock-*-en-v08.png` via
`tests/make_mock_v08.py`.
