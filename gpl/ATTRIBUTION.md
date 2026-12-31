# Attribution and Third-Party Licenses — Tekken 5 Native Launcher v0.8

This document accompanies the Corresponding Source package for
**Tekken 5 Native Launcher v0.8** (the "App"), an Android application by
Satirr Dev. It records where the code came from, under which licenses, and
which prebuilt binary components are included. The full GPL-3.0 text is in
`COPYING.GPLv3` next to this file. Components that were deliberately
**removed / not bundled** are listed in `REMOVED-COMPONENTS.md`.

Nothing in this document is legal advice; it is a good-faith inventory taken
from the license files present in the source tree at packaging time. The
license file inside each component's directory is authoritative for that
component.

## 1. The App as a whole: GPL-3.0

The App as distributed (APK) is licensed under the **GNU General Public
License version 3 (GPL-3.0)**. That covers the emulator core and the
launcher/overlay/settings "skin" code linked into the same application.
Anyone who receives the APK is entitled to this Corresponding Source
package (source + build scripts) and may redistribute the App and its
source under GPL-3.0. No additional restrictions (non-commercial clauses,
"do not redistribute" terms, DRM) are imposed.

The App uses its own name and identity. It is **not** an official PCSX2 or
ARMSX2 release, and nothing here implies endorsement by the PCSX2 or ARMSX2
projects. Their copyright and attribution notices are retained, as GPL-3.0
requires.

## 2. Upstream emulator core: ARMSX2 (fork of PCSX2)

- **ARMSX2** — <https://github.com/ARMSX2/ARMSX2>
  - Pinned release: tag **3.1**, commit
    **`68122704675408cfb032120f91aada0998003a91`** (26 Dec 2026).
  - License: **GPL-3.0** (see `armsx2-core/COPYING.GPLv3` in this package).
  - ARMSX2 is a fork of PCSX2 that adds native ARM64 JIT recompilers
    (EE, VU/COP2, IOP) and an Android frontend. Our modifications on top of
    the pinned commit are listed in the package `README.md` and, in exact
    form, in the generated `MODIFICATIONS.txt` /
    `changes-vs-upstream.patch` files produced at packaging time.
- **PCSX2** — <https://github.com/PCSX2/pcsx2>
  - The upstream project ARMSX2 is based on. PCSX2's own core code is
    LGPLv3, but the combined work contains GPL-licensed parts, so PCSX2 —
    and therefore this App — is distributed under **GPL-3.0** as a whole.
    See <https://pcsx2.net/intellectualproperty/>.
  - Copyright notices of the PCSX2 team are retained throughout the tree.

No code from AetherSX2 or NetherSX2 (closed-source) is used anywhere in
this App.

## 3. Vendored third-party libraries (source in this package)

The ARMSX2 tree vendors its dependencies under `armsx2-core/3rdparty/` and
`armsx2-core/platforms/android/app/src/main/cpp/3rdparty/`. The table below
lists the principal ones with the license stated in each component's own
license file in the tree. Not every vendored component is necessarily
compiled into the Android APK (some are desktop/test-only); all are
included in this source package because they are part of the tree the APK
was built from.

| Component | License (per its license file in tree) | Location in tree |
|---|---|---|
| fmt | MIT | `3rdparty/fmt/LICENSE` |
| SDL3 | zlib | `cpp/3rdparty/sdl3/LICENSE.txt` |
| shaderc | Apache-2.0 | `cpp/3rdparty/shaderc/LICENSE` |
| VIXL | BSD-3-Clause | `3rdparty/vixl/LICENCE` |
| zstd | BSD-3-Clause / GPL-2.0 dual | `cpp/3rdparty/zstd/LICENSE`, `COPYING` |
| Oboe | Apache-2.0 | `cpp/3rdparty/oboe/LICENSE` |
| adrenotools | BSD-2-Clause | `cpp/3rdparty/adrenotools/LICENSE` |
| cpuinfo | BSD-2-Clause | `3rdparty/cpuinfo/LICENSE` |
| cubeb | ISC | `3rdparty/cubeb/LICENSE` |
| Dear ImGui | MIT | `3rdparty/imgui/LICENSE.txt` |
| libzip | BSD-3-Clause | `3rdparty/libzip/LICENSE` |
| LZ4 | BSD-2-Clause (lib) / GPL-2.0-or-later (other files) | `cpp/3rdparty/lz4/LICENSE` |
| miniupnpc | BSD-3-Clause (remote-play only; see REMOVED-COMPONENTS.md) | `cpp/3rdparty/miniupnpc/LICENSE` |
| FreeType | FreeType License / GPL-2.0 dual | `cpp/3rdparty/freetype/LICENSE.TXT` |
| libpng | PNG Reference Library License v2 | `cpp/3rdparty/libpng/LICENSE.md` |
| libwebp | BSD-3-Clause | `cpp/3rdparty/libwebp/COPYING` |
| libjpeg-turbo | BSD-style / IJG | `cpp/3rdparty/libjpeg-turbo/LICENSE.md` |
| RapidJSON | MIT | `3rdparty/rapidjson/license.txt` |
| SoundTouch | LGPL-2.1 | `3rdparty/soundtouch/COPYING.TXT` |
| libchdr | BSD-3-Clause | `3rdparty/libchdr/LICENSE.txt` |
| RAInterface / rcheevos (RetroAchievements) | MIT | `3rdparty/rainterface/LICENSE`, `3rdparty/rcheevos/LICENSE` |
| PlutoSVG / PlutoVG | MIT | `3rdparty/plutosvg/LICENSE`, `3rdparty/plutovg/LICENSE` |
| SimpleIni | MIT | `3rdparty/simpleini/LICENCE.txt` |
| Vulkan headers/loader bits | Apache-2.0 / MIT (per file) | `3rdparty/vulkan/LICENSE.md` |
| Zydis / Zycore | MIT | `3rdparty/zydis/LICENSE` |
| dxbc (DXVK-derived shader code) | zlib | `cpp/3rdparty/dxbc/LICENSE.md` |
| fast_float | Apache-2.0 / MIT / Boost (triple) | `3rdparty/fast_float/LICENSE-*` |
| LZMA SDK | Public domain | `3rdparty/lzma/LICENSE.txt` |
| PromptFont | SIL OFL-1.1 | `3rdparty/promptfont/LICENSE.txt` |
| discord-rpc (open-source RPC lib; **not** the proprietary Discord Social SDK) | MIT | `3rdparty/discord-rpc/LICENSE` |
| GLAD | (WTFPL OR CC0-1.0) AND Apache-2.0 (SPDX in headers) | `3rdparty/glad/include/` |
| demangler | GPL / LGPL (per file) | `3rdparty/demangler/DemanglerLicense*.txt` |
| FreeSurround | GPL | `3rdparty/freesurround/GPL.txt` |
| GoogleTest (tests only) | BSD-3-Clause | `3rdparty/googletest/LICENSE` |
| D3D12MemoryAllocator, WIL, WinPixEventRuntime (Windows only, not in Android APK) | MIT / Microsoft terms in tree | `3rdparty/d3d12memalloc/`, `winwil/`, `winpixeventruntime/` |

Further components vendored in the tree (ccc, rapidyaml, xbyak, libretro
headers, stb and other single-header libraries under `3rdparty/include/`,
fonts and icon sets under `bin/resources/`, etc.) carry their own license
notices in-tree. ARMSX2/PCSX2's own consolidated third-party license
document is included in this package at
`armsx2-core/bin/docs/ThirdPartyLicenses.html` (with `GPL.html` beside it),
and the Android app's bundled license page source is at
`armsx2-core/platforms/android/app/src/main/assets/licenses/android.html`.

## 4. Prebuilt binary components (binary blobs)

The following prebuilt binaries ship in the APK or sit in the tree. They
are **not** built from source in this package; they are included here
exactly as they ship, with their upstream source locations noted so
recipients can obtain the corresponding source from the original projects.

Shipped in the Android APK (`armsx2-core/platforms/android/app/src/main/jniLibs/arm64-v8a/`):

| File | What it is | License | Upstream source |
|---|---|---|---|
| `libEGL_angle.so` (311,960 bytes) | ANGLE EGL implementation | BSD-3-Clause | <https://chromium.googlesource.com/angle/angle> |
| `libGLESv2_angle.so` (6,288,024 bytes) | ANGLE OpenGL ES implementation | BSD-3-Clause | <https://chromium.googlesource.com/angle/angle> |
| `libandroidx.graphics.path.so` (10,096 bytes) | AndroidX graphics-path native lib | Apache-2.0 | <https://github.com/androidx/androidx> (graphics-path) |

Present in the tree but **not** shipped in the Android APK:

- `armsx2-core/platforms/android/gradle/wrapper/gradle-wrapper.jar` —
  Gradle wrapper (Apache-2.0), used only to bootstrap the build.
- `WinPixEventRuntime.dll` under `3rdparty/winpixeventruntime/` (and the
  duplicate under `cpp/3rdparty/`) — Windows-only, Microsoft terms in tree.
- Sample/test Gradle wrapper jars inside vendored `libwebp`, `oboe`, and
  `sdl3` directories — not built or shipped.
- `armsx2-core/platforms/android/pgo/armsx2.profdata` — profile-guided
  optimization data (not code), if present in the snapshot.

If the ANGLE libraries are removed from the final APK (system GLES driver
instead), this section must be updated at packaging time to match what
actually ships; the packaging script snapshots `jniLibs/` as-is, so the
archive always contains exactly the blobs that were in the tree.

## 5. Build-time fetched dependencies

The build scripts fetch some components at build time rather than vendoring
them: the Gradle distribution and AndroidX/Kotlin/Compose libraries from
Google Maven / Maven Central (versions pinned in
`platforms/android/gradle/` and the module build files), the Android SDK /
NDK / CMake toolchain, and optionally FFmpeg and librashader via CMake
fetch logic pinned in `cpp/3rdparty/ffmpeg/CMakeLists.txt` and
`cpp/3rdparty/librashader/CMakeLists.txt`. Those fetched artifacts are not
redistributed in this package; the pinned versions and fetch scripts that
retrieve them are. Their licenses are the upstream ones (mostly
Apache-2.0 for AndroidX/Kotlin; FFmpeg LGPL/GPL depending on configuration;
librashader GPL-3.0). **Coordinator note:** before final packaging, confirm
whether FFmpeg/librashader were actually linked into the shipped APK; if
they were, either add their pinned sources to this package or record the
exact pinned revisions here.

## 6. What is NOT in this package or the APK

- No PlayStation 2 BIOS, no game ISO/disc image, and no Sony or Bandai
  Namco assets. The user supplies their own legally dumped BIOS and game
  disc image, imported on-device. GPL-3.0 over the emulator grants no
  rights over BIOS/game content.
- No proprietary Discord Social SDK, no LSFG frame generation, no remote
  play / WebRTC stack — see `REMOVED-COMPONENTS.md`.
- No custom GPU drivers (MaliSX2/Turnip). The App uses the device system
  driver (with ANGLE as shipped above).
- No signing keys. The APK is signed with the distributor's own key, which
  is not part of the Corresponding Source.
