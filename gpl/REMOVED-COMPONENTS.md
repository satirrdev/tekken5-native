# Removed / Not Bundled Components — Tekken 5 Native Launcher v0.8

Upstream ARMSX2 3.1 contains optional features that this App deliberately
does **not** build or bundle. This note records what was removed and why,
so the Corresponding Source package can be audited against the shipped
APK. Source files for some of these features may still exist in the
`armsx2-core/` tree snapshot (they are part of upstream); what matters is
that they are **not compiled into or shipped with the APK**. The exact
build-flag/flavor changes are visible in `changes-vs-upstream.patch`
(generated at packaging time).

## 1. Discord Social SDK (proprietary) — not bundled

- Upstream ARMSX2 can optionally link the proprietary **Discord Social
  SDK**. It is **not present in the public repository**: the Android build
  only enables it when a private SDK directory is supplied at build time
  (`DISCORD_SDK_DIR` in `platforms/android/app/build.gradle.kts`, expecting
  `include/discordpp.h` and a `discord_partner_sdk` AAR). Without it, the
  feature compiles out.
- For this App the SDK directory is **never supplied**: no Discord sign-in,
  no `libdiscord_partner_sdk.so`, no Discord AAR in the APK, and no Discord
  code in this source package beyond upstream's compile-out bridge stubs.
- Do not confuse this with `3rdparty/discord-rpc`, a small open-source
  (MIT) Discord Rich Presence library vendored upstream for desktop
  builds; it is not the proprietary SDK. (Coordinator: confirm at packaging
  time whether any discord-rpc code is linked into the Android build; the
  expectation is no.)

## 2. LSFG frame generation — removed

- Upstream enables LSFG in both Android flavors
  (`-DARMSX2_ENABLE_LSFG=ON` in `platforms/android/app/build.gradle.kts`).
  Its code comes from Eden / lsfg-vk (GPL-3.0-or-later) and DXVK (zlib),
  and it only functions on top of a user-imported proprietary Lossless
  Scaling DLL.
- For this offline, single-game App, LSFG is **disabled/removed** from the
  build: no frame-generation code path, no DLL import. This keeps the
  license surface and APK size down. Any LSFG source files remaining in
  the tree snapshot are upstream files that are not compiled into the APK.

## 3. Remote play (WebRTC + UPnP) — removed

- Upstream remote play (`cpp/remote_play.cpp`, `cpp/remote_play_upnp.cpp`)
  depends on a prebuilt libwebrtc (BSD/Apache-2.0, fetched from Maven) and
  miniupnpc (BSD-3-Clause, vendored) for UPnP port mapping.
- This App is **offline by design** (no INTERNET permission), so remote
  play is removed from the build: no WebRTC dependency fetched or shipped,
  miniupnpc not linked. The vendored miniupnpc source remains in the tree
  snapshot with its BSD license; it is simply not part of the APK.

## 4. Other network features — removed for offline build

Consistent with the no-INTERNET target, the following upstream online
features are removed/disabled in this App's flavor: in-app updater,
RetroAchievements networking, remote cover-artwork download, and
problem-report upload. Camera (EyeToy) and microphone features and their
permissions are likewise not part of this App. The final permission list
is whatever the shipped `AndroidManifest.xml` in the tree snapshot says;
audit it against the APK at packaging time.

## 5. Custom GPU drivers — not bundled

MaliSX2 (Mali) and Turnip (Adreno) custom Vulkan drivers are separate
projects with their own licenses. They are **not bundled** in the APK or
this package. The App uses the device's system driver (plus the ANGLE
libraries recorded in `ATTRIBUTION.md` §4, if shipped). The adrenotools
library (BSD-2-Clause) that upstream uses for custom-driver loading is
vendored in the tree; whether it remains linked in the final build is
visible in the packaging-time patch.

## 6. Previous in-house engine — not included

Earlier versions of this launcher (v0.1–v0.7) shipped a separate in-house
emulation engine. Per the v0.8 design decision, that engine is **not** in
the v0.8 APK (no fallback) and its source is **not** part of this
Corresponding Source package, because it is not part of the conveyed work.
The v0.8 APK's emulation core is ARMSX2 in full.

## 7. BIOS, game data, signing keys — never included

No PS2 BIOS dump, no Tekken 5 (or any game) disc image/assets, and no
signing keys/keystores are included in the APK or this package. The
packaging script explicitly excludes keystores and disc images.
