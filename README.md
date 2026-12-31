# Tekken 5 Native (Android)

A native Android port powered by the open-source **ARMSX2** core
(based on PCSX2, with ARM64 JIT recompilers), built for playing your own
Tekken 5 (USA, SLUS-21059) disc image on Android phones, including
low-end Mali / Unisoc devices as well as Adreno / Snapdragon and
MediaTek devices.

**Created by Satirr Dev** — YouTube: [@tirrdev](https://www.youtube.com/@tirrdev)

## What is inside

- `armsx2-core/` — ARMSX2 3.1 (pinned commit `6812270467`) with our
  modifications: fully offline (no INTERNET permission), proprietary /
  remote-play components removed, defaults tuned for Mali-G57-class
  GPUs, and the built-in experimental **OpenPS2BIOS 0.8** replacement
  BIOS bundled as an option.
- `launcher/` — launcher skin source (landscape menu, DualShock 2
  touch overlay, English Settings/Diagnostics).
- `gpl/` — GPL-3.0 license text, attribution, removed-components note.
- `.github/workflows/build-v08.yml` — GitHub Actions CI that builds
  the APK and the GPL corresponding-source package.

## BIOS and game data

- **No Sony BIOS, no game ISO, and no official artwork are included.**
- The bundled OpenPS2BIOS is an independent, MIT-licensed replacement
  BIOS by Tamariba Devs containing no Sony firmware. It is
  experimental; you can instead import your own BIOS dump from a
  PlayStation 2 you own — an imported BIOS always takes priority.
- You must supply your own legally obtained Tekken 5 disc image and
  import it in the launcher. Play starts directly, no verification
  gate.
- **Fast boot is ON by default** ("Skip BIOS" in Settings): the BIOS
  startup animation is skipped and the game boots directly.

## Build (CI)

Push to `main` or run the **Build Tekken 5 Native v0.8** workflow
manually. It uses JDK 21 (Temurin), Android SDK platform 37,
NDK 29.0.14206865 and CMake 3.31.6, runs
`:app:assemblePlayRelease` with applicationId
`id.satirr.tekken5native`, versionCode 8 / versionName 0.8, verifies
the APK (no INTERNET permission, no legacy engine library), and
uploads two artifacts: the APK and the GPL source package.

## Attribution and license

- **ARMSX2** — https://github.com/ARMSX2 — GPL-3.0. This project is a
  modified version; the complete corresponding source is this
  repository plus the source package produced by CI.
- **PCSX2** — https://pcsx2.net — the upstream project ARMSX2 is based on.
- **OpenPS2BIOS** — https://github.com/TamaribaEmu/OpenPS2BIOS — MIT
  License, Copyright (c) 2026 Tamariba Devs. Not affiliated with Sony
  Interactive Entertainment.
- Tekken is a trademark of Bandai Namco; PlayStation is a trademark
  of Sony Interactive Entertainment. This is an unofficial fan
  project, not affiliated with or endorsed by either company.

The combined work is distributed under the **GNU General Public
License v3.0**, the same license as ARMSX2 (see `LICENSE`, `gpl/COPYING.GPLv3` and `gpl/ATTRIBUTION.md`). The launcher skin in this repository is likewise GPL-3.0.
