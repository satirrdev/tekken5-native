# Tekken 5 Native (Android)

A native Android port powered by the open-source **ARMSX2** core
(based on PCSX2, with ARM64 JIT recompilers), built for playing your own
Tekken 5 (USA, SLUS-21059) disc image on Android phones, including
low-end Mali / Unisoc devices as well as Adreno / Snapdragon and
MediaTek devices.

**Created by Satirr Dev** — YouTube: [@tirrdev](https://www.youtube.com/@tirrdev) · Telegram: [NewEra Ports](https://t.me/neweraports) · GitHub: [satirrdev/tekken5-native](https://github.com/satirrdev/tekken5-native)

## What is inside

**Our launcher is the app.** The landscape menu (Play / Saves /
Import ISO / Cheats / Settings), the DualShock 2 touch overlay, and
the English Settings/Diagnostics are the entry point and the only
frontend. The ARMSX2 core is only the emulation engine behind it
(`libemucore.so`, running in a separate `:core` process); its own
frontend/library/setup wizard never shows. (v0.8 mistakenly shipped
the ARMSX2 frontend as the entry point; v0.9 fixes that.)

- `armsx2-core/` — ARMSX2 3.1 (pinned commit `6812270467`) with our
  modifications: fully offline (no INTERNET permission), proprietary /
  remote-play components removed, defaults tuned for Mali-G57-class
  GPUs, the built-in experimental **OpenPS2BIOS 0.8** replacement
  BIOS, shell mode (`com.armsx2.shell.ShellMode`) that hides the
  ARMSX2 frontend and attaches our overlay, and our launcher sources
  in the app module (`id.satirr.tekken5native`).
- `launcher/` — the same launcher sources kept as the canonical
  shell tree (landscape menu, DualShock 2 touch overlay, English
  Settings/Diagnostics).
- `gpl/` — GPL-3.0 license text, attribution, removed-components note.
- `.github/workflows/build-v21.yml` — GitHub Actions CI that builds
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

Push to `main` or run the **Build Tekken 5 Native v0.22** workflow
manually. It uses JDK 21 (Temurin), Android SDK platform 37,
NDK 29.0.14206865 and CMake 3.31.6, runs
`:app:assemblePlayRelease` with applicationId
`id.satirr.tekken5native`, versionCode 22 / versionName 0.22,
verifies the APK (launchable activity is our launcher, no INTERNET
permission, `libemucore.so` present, no legacy engine library,
OpenPS2BIOS + license and the startup video present, fast boot
default on, locked defaults / frame skipping / upscale /
aspect ratio / exit fix / Target FPS / pad-layer strip /
frontend-audio gates / vertical-line fixes present in source), and uploads two
artifacts: the APK and the GPL source package.

## Locked defaults (v0.16)

The user's own settings are the defaults, applied on every Play:
Vulkan renderer, 1x upscale (options 0.25x-8x in Settings), frame
skipping 1 (Off-5 in Settings), Stretch aspect ratio (16:9 / 4:3 /
Auto in Settings), EE cycle rate -3 / cycle skip 3, MTVU on, VU1
instant on, fast CDVD off, frame limiter on at 105%, turbo 2.0,
slow-motion 1.0, host VSync off, PS2 texture filtering
(v0.14; forced bilinear caused vertical lines), HW mipmapping
on, trilinear/anisotropy off, accurate
blending Basic, texture preloading Full, display bilinear Smooth,
widescreen/no-interlacing patches off, FMV aspect off, StretchY
100. v0.14 also locks the vertical-line fixes (GameDB game fixes
on, manual user hacks off, Align Sprite on, Half Pixel Offset
Native, Native Scaling 1, Texture Inside RT 1), strips any
per-game Pad sections / InputProfileName so port 1 is always
DualShock2, and silences the core frontend's music/SFX in shell
mode. Settings gains Target FPS (Off / 30 / 45 / 60 Native /
90 / 120 Experimental Frame Generation; 90/120 use the core's
LSFG x2 on Vulkan and need your own imported Lossless.dll, a
supported GPU - stock Mali drivers are not supported - and a
90/120 Hz panel). Both analog sticks default to pure Analog mode (v0.16; D-Pad / Face Buttons stick modes remain selectable in Settings, and Tekken 5 may ignore pure analog for movement). The startup video preloads over the booting
game (tap to skip, game muted until it ends, toggle in
Settings), and Exit returns to the launcher. The Cheats menu is
wired to the core PNACH system: import your own .pnach files,
flip each cheat on/off, and the choices are written to the
per-game [Cheats] Enable list and applied at boot; bundled core
patches for the serial are listed after the first Play. No
cheat codes are bundled. "Affinity Performance
Cores" has no equivalent key in this core and is not faked.

## Official builds, forks, and the anti-piracy check

This project is free software under the **GPL-3.0** and its source
is public. Building it yourself, forking it, and redistributing it
with the credits and license intact is legitimate and welcome —
nothing in the app limits those rights. The in-app check described
here is only a deterrent against credit theft (someone modifying
or re-signing the official APK, removing/replacing the
**Created by Satirr Dev** credit, and passing it off as their
own). It recognises three kinds of build:

- **Official build** — package `id.satirr.tekken5native` signed
  with the official Satirr Dev key, SHA-256 certificate
  fingerprint
  `e16b76e39c66f18ae82ef85e18ff7767752e651302e032e40205a6176dc3c557`
  (verify any APK you download against this fingerprint). No
  anti-piracy screen, no label; Play starts directly.
- **Unofficial build (source build / fork)** — any build using
  its own package name, whatever key signed it. It is labelled
  "Unofficial build" in About/Diagnostics and Play starts
  directly, with **no countdown**. To fork the right way: change
  the package name so your build does not impersonate the
  official one, keep the **Created by Satirr Dev** credit and
  the GPL-3.0 license/attribution intact, and, if you want your
  build recognised as yours, replace the `OFFICIAL_PACKAGE` and
  `OFFICIAL_SIGNING_SHA256` constants in
  `launcher/app/src/main/java/id/satirr/tekken5native/BuildIntegrity.java`
  (same file in the app module under `armsx2-core/`) with your
  own package name and signing-certificate fingerprint. It will
  still be labelled "Unofficial build" — that label is honest,
  not an accusation.
- **Impersonating build** — the official package name
  `id.satirr.tekken5native` signed by a key that is **not** the
  official Satirr Dev key: the official APK modified/re-signed
  while keeping the official identity. The launcher stays fully
  usable, but every Play press first shows a "Nice Try" screen
  with a 30-second countdown before the game starts.

Want to see the screen without modifying anything? Settings ->
About -> **Simulate Anti Piracy** shows the exact "Nice Try"
screen with the full 30-second countdown on any build, official
included. It is a preview only: when the countdown finishes it
returns to Settings, it does not start the game, and it does not
change your build class or delay your next Play.

Honest limit: from inside an APK the app cannot prove whether a
fork kept its source credits; it only detects the
official-identity impersonation above, and a determined patcher
can remove any in-app check. Honest redistribution under the
GPL-3.0, with attribution and source, remains fully legitimate.

Official links: GitHub
https://github.com/satirrdev/tekken5-native · Telegram
https://t.me/neweraports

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
