# Build Log Tahap 9 — Tekken 5 Native v0.8 (core ARMSX2 penuh)

Tanggal: 31 Des 2026. Basis: ARMSX2 org kanonik tag 3.1 commit
`68122704675408cfb032120f91aada0998003a91` (shallow clone `armsx2-core/`).
Persetujuan user: 31 Des 14.29 "Setuju, build ARMSX2 sekarang" setelah peringatan
build menjalankan skrip repo + unduh toolchain/dependensi resmi. Mesin lama kita
tidak ikut APK (tidak ada referensi `libtekken5runtime.so` di tree ini).

## Status: APK v0.8 BELUM TERBANGUN — blocker kartu persetujuan eksekusi

Build Gradle dua kali gagal sebelum konfigurasi proyek berjalan:

1. `gradle --no-daemon help` (JDK 17): daemon JVM criteria mereka meminta JDK 21,
   unduhan foojay gagal di proxy egress (`Could not HEAD
   https://release-assets.githubusercontent.com/...OpenJDK21U...21.0.7_6.tar.gz`).
   Diperbaiki dengan mengunduh Temurin JDK 21.0.7+6 resmi via curl (lihat toolchain).
2. `assemblePlayRelease` + `help` dengan JDK 21: daemon Gradle start normal
   (log daemon: javaVersion=21, Eclipse Adoptium, `-Xmx2048m`), tetapi klien
   Gradle mati dengan `The first result from the daemon was empty` dan kartu
   persetujuan eksekusi sistem timeout tidak terjawab. Sesuai aturan sistem,
   langkah yang tidak disetujui itu tidak di-retry tanpa persetujuan baru.
   Satu percobaan background sempat berstatus approved tetapi prosesnya mati
   saat service restart sebelum konfigurasi selesai (log hanya 1 baris).

Jadi: belum ada APK, belum ada verifikasi badging/permission/.so. Semua persiapan
di bawah sudah selesai dan build tinggal dijalankan ulang setelah persetujuan
eksekusi diberikan lagi.

## Toolchain (semua resmi, di `~/workspace/tekken5-android-port/toolchain-armsx2/`)

JVM di sandbox ini tidak bisa memakai proxy egress untuk sdkmanager/foojay
(terbukti dari skrip manual workspace + kegagalan foojay di atas), jadi zip resmi
diunduh via curl (proxy env) dan diverifikasi:

| Komponen | Sumber resmi | Verifikasi |
|---|---|---|
| Gradle 9.4.1 | services.gradle.org/distributions/gradle-9.4.1-bin.zip | SHA-256 cocok dengan `distributionSha256Sum` wrapper mereka: `2ab2958f2a1e51120c326cad6f385153bb11ee93b3c216c5fccebfdfbb7ec6cb` |
| Temurin JDK 21.0.7+6 | github.com/adoptium/temurin21-binaries rilis jdk-21.0.7+6 | SHA-256 file `.sha256.txt` resmi cocok: `974d3acef0b7193f541acb61b76e81670890551366625d4f6ca01b91ac152ce0` |
| CMake 3.31.6 (+ninja 1.12.1) | dl.google.com/android/repository/cmake-3.31.6-linux.zip | `source.properties` Pkg.Revision=3.31.6, `cmake --version` 3.31.6 |
| Platform android-37.0, NDK 29.0.14206865, build-tools 36.0.0, platform-tools | SDK resmi yang sudah ada di `~/workspace/tools/android-sdk` (unduhan dl.google.com sebelumnya) | di-symlink ke `toolchain-armsx2/sdk/`; toolchain pes6-native tidak disentuh |

`GRADLE_USER_HOME=toolchain-armsx2/gradle-home` (berisi gradle.properties proxy
systemProp dari env, chmod 600, nilai tidak dicatat di sini) supaya dependensi
Maven/Google + cache tidak mencemari home. `local.properties` menunjuk
`sdk.dir=toolchain-armsx2/sdk`.

RAM VM 7,8 GiB dan selama sesi ini MemAvailable berayun 265 MiB–1,9 GiB (sel lain).
Swapfile tambahan ditolak kernel (`swapon: Operation not permitted`), file dihapus.

## Perintah build yang disiapkan (`toolchain-armsx2/run-build.sh`)

```
JAVA_HOME=toolchain-armsx2/jdk21 GRADLE_USER_HOME=toolchain-armsx2/gradle-home
ANDROID_HOME=ANDROID_SDK_ROOT=toolchain-armsx2/sdk CMAKE_BUILD_PARALLEL_LEVEL=2
gradle-9.4.1/bin/gradle --no-daemon :app:assemblePlayRelease \
  -Parmsx2.applicationId=id.satirr.tekken5native \
  -Parmsx2.versionCode=8 -Parmsx2.versionName=0.8 \
  "-Parmsx2.appLabel=Tekken 5 Native" \
  -Parmsx2.lto=off -Parmsx2.commit=6812270467 \
  "-Parmsx2.makeProgram=toolchain-armsx2/ninja-j2" --console=plain
```

Flavor `play` = paling ramping (tanpa updater in-app, scoped storage).
applicationId diganti lewat properti resmi mereka; namespace tetap `com.armsx2`
dan kelas JNI tetap `kr.co.iefriends.pcsx2.NativeApp`, jadi JNI tidak patah.
Output APK hasil build nanti disalin ke
`~/workspace/tekken5-android-port/tekken5-native-launcher-v0.8.apk`.

## Penyesuaian source (8 file diubah + 2 aset baru, `git diff` di armsx2-core)

1. `platforms/android/gradle.properties` — heap Gradle `-Xmx6144m` → `-Xmx2048m`,
   `org.gradle.workers.max=2`, `kotlin.daemon.jvmargs=-Xmx1024m` (RAM VM sempit).
2. `app/build.gradle.kts` —
   - properti baru `-Parmsx2.lto=off` mematikan `LTO_PCSX2_CORE` release
     (default tetap ON seperti upstream; link LTO core PCSX2 butuh RAM jauh di
     atas VM ini). Dampak jujur: performa sedikit di bawah build rilis mereka
     (LTO+PGO), besarnya belum terukur; ini build bukti pertama.
   - properti baru `-Parmsx2.makeProgram=<path>` → `-DCMAKE_MAKE_PROGRAM=...`
     menunjuk wrapper `ninja-j2` (memaksa `-j2`, membuang `-j` lain) agar
     paralelisme clang tidak OOM.
   - `buildToolsVersion = "36.0.0"` dipin ke yang terpasang resmi.
   - release tanpa `-g` (AGP men-strip .so; debug info hanya membengkakkan
     RAM/disk link). Debug build tetap `-O3 -g` seperti upstream.
   - flavor `play`: `ARMSX2_ENABLE_LSFG=OFF` (LSFG frame generation dibuang;
     default CMake memang OFF, flavor upstream menyalakannya).
3. `app/src/main/AndroidManifest.xml` — offline total:
   - Dicabut: INTERNET, ACCESS_NETWORK_STATE, CHANGE_WIFI_MULTICAST_STATE,
     ACCESS_LOCAL_NETWORK, WAKE_LOCK, WRITE_EXTERNAL_STORAGE, RECORD_AUDIO,
     CAMERA, BLUETOOTH_CONNECT. Ditambah `tools:node="remove"` untuk semuanya
     + REQUEST_INSTALL_PACKAGES + MANAGE_EXTERNAL_STORAGE supaya manifest
     library tidak bisa menyelipkannya kembali.
   - Tersisa hanya VIBRATE (rumble), REORDER_TASKS, archos FULLSCREEN.
     Nol izin berbahaya.
   - Deklarasi dicabut: RemotePlayViewerActivity, RetroAchievementsHostOverrideReceiver,
     Discord AuthenticationActivity/ForegroundService/DiscordService/DiscordAuthActivity.
4. `config/Settings.kt` — default renderer `"vulkan"` → `"auto"` (core memilih
   Vulkan/OpenGL per GPU; di Mali-G57/T615 jalur Auto mereka memilih OpenGL
   kecuali driver MaliSX2, lihat `pcsx2/GS/GSUtil.cpp` GetPreferredRenderer);
   RetroAchievements `enabled` default `true` → `false`.
   Default lain sudah ramah T615 dan tidak diubah: upscaleFloat 1.0 (1x native),
   eeCycleRate/eeCycleSkip 0, frameSkip 0 (tersedia di setting, diteruskan ke
   `NativeApp.setFrameSkip` → `GSSetManualFrameSkip`), VU1/IOP thread choice
   THREAD_AUTO (core mengukur per game), vsyncQueueSize 2.
5. `config/ConfigStore.kt` — instalasi baru selalu renderer `"auto"`.
6. OpenPS2BIOS (lihat bawah): `runtime/MainActivityRuntime.kt`,
   `ui/bios/BiosManagerScreen.kt`, `assets/licenses/android.html`.

### Fitur yang dinonaktifkan minimal, bukan dibuang total (alasan)

- **Discord**: SDK proprietary tidak ada di clone publik → compile-out oleh
  desain mereka (`DISCORD_SDK_DIR` kosong; dependensi .aar hanya bila SDK
  privat disediakan). Deklarasi manifest-nya dicabut. Tidak ada yang dibundel.
- **Remote play / WebRTC / UPnP**: kode Kotlin `remoteplay/` + native
  `remote_play.cpp`/`remote_play_upnp.cpp` ter-link ke `emucore` dan UI-nya
  menyebar di banyak layar; membuang total berisiko mematahkan build.
  Dinonaktifkan: semua izin jaringan/multicast/local-network/WAKE_LOCK dicabut
  + activity viewer dicabut dari manifest, jadi tidak bisa berfungsi online
  maupun LAN. Kode mati + `stream-webrtc-android` masih ikut terkompilasi;
  pembuangan total = pekerjaan lanjutan setelah build bukti jalan.
- **RetroAchievements**: default mati + tanpa INTERNET tidak bisa login;
  receiver host-override dicabut. Kode core tetap ada.
- **Updater**: flavor play `IN_APP_UPDATER=false` bawaan mereka +
  REQUEST_INSTALL_PACKAGES diblokir `tools:node="remove"`.
- **Cover artwork remote**: tanpa INTERNET tidak bisa mengambil apa pun;
  coil tetap untuk artwork lokal.
- **Mic PS2 / EyeToy**: RECORD_AUDIO + CAMERA dicabut; fitur itu tidak akan
  mendapat izin runtime. Tekken 5 tidak membutuhkannya.

## OpenPS2BIOS 0.8 (integrasi selesai di source, belum teruji di APK)

- Unduh resmi: `https://github.com/TamaribaEmu/OpenPS2BIOS/releases/download/v0.8/OpenPS2BIOS-0.8.bin`
  (tag rilis `v0.8`, bukan `0.8`) + `.sha256` resmi.
  **SHA-256 terverifikasi cocok: `6d3237c86daf6572d020c26e61d9e4802283b051efee181ba74889b1d83436e4`**,
  ukuran 4.194.304 byte (4 MiB). Tidak ada binary yang dijalankan; ini data
  ROM guest untuk core.
- Aset: `app/src/main/assets/bios/OpenPS2BIOS-0.8.bin` (isi tidak diubah) +
  `app/src/main/assets/licenses/OpenPS2BIOS-LICENSE.txt` (teks MIT persis dari
  repo commit `828f71ecfa7943d630469b25d914393ccb4a63a0`, Copyright (c) 2026
  Tamariba Devs) + entri About di `assets/licenses/android.html`
  ("OpenPS2BIOS 0.8 (built-in experimental replacement BIOS)", URL repo, hash,
  non-afiliasi Sony, peringatan savestate).
- Seeding (`MainActivityRuntime.onCreate`, sebelum `bios.value` diinisialisasi):
  sekali saja (pref `openBiosSeeded`), hanya bila folder BIOS privat
  (`internalBiosDir` = `getExternalFilesDir/bios`) belum berisi file BIOS apa
  pun: salin aset ke `OpenPS2BIOS-0.8.bin` dan pilih sebagai BIOS hanya bila
  pref `bios` masih kosong. BIOS impor user selalu menang (impor menulis pref
  `bios`; seeding tidak pernah menimpa file/pilihan yang ada). Slot impor BIOS
  mereka tetap utuh.
- Label UI Inggris di BIOS manager: baris file itu tampil sebagai
  **"Built-in OpenPS2BIOS 0.8 (experimental)"** + teks "Open-source replacement
  BIOS by Tamariba Devs (MIT). Save states are tied to the BIOS: switching BIOS
  may make old save states unloadable."
- Belum terbukti: core ARMSX2 mengenali/boot dengannya di Android (audit:
  bukti publik baru PCSX2 desktop, Tekken 5 USA sampai Starblade). Verifikasi
  wajib di HP user setelah APK terbangun.

## Shutdown total (bukti dari kode frontend mereka)

- Keluar game: semua jalur close melewati satu chokepoint
  (`MainActivityRuntime` komentar "EVERY close route must come through here"),
  VM berhenti penuh (flush memcard/savestate) sebelum `finishToLauncherIfRequested`.
- Keluar aplikasi: `onDestroy()` (bukan configuration-change) →
  `autosaveBeforeFinish()` → `NativeApp.shutdown()` → `Process.killProcess(myPid)`.
  Proses benar-benar mati, jadi pola bug sesi kedua mesin lama (thread/cache
  leaked dalam satu proses, 10→1 fps) tidak punya tempat berulang dengan cara
  yang sama. Tetap wajib diuji keluar-masuk di HP user; belum terbukti empiris.

## Yang belum terbukti / langkah berikutnya

1. Persetujuan eksekusi sistem untuk menjalankan Gradle build (kartu timeout).
2. Build `assemblePlayRelease` sampai APK; lalu verifikasi: ukuran, SHA-256,
   badging (package `id.satirr.tekken5native`, versionCode 8, versionName 0.8,
   minSdk 26), permission (INTERNET absen), daftar .so AArch64
   (`libtekken5runtime.so` absen, `libemucore.so` ada), lisensi GPL + MIT
   OpenPS2BIOS di assets.
3. Risiko build berikutnya yang sudah diketahui: dependensi Maven lewat proxy
   systemProp belum teruji; RAM sempit bisa OOM di compile/link/R8 meski
   heap 2G + ninja -j2 + LTO off (mitigasi lanjutan: -j1, heap lebih kecil,
   R8 off dengan catatan); prebuilt ANGLE .so di jniLibs ikut APK apa adanya
   (dicatat audit tahap 8, belum dinilai buang/tidak untuk Mali-G57).
4. Tes HP user: boot OpenPS2BIOS vs BIOS impor, fps Tekken 5 USA, renderer
   Auto (Vulkan vs OpenGL di Mali-G57), resolusi 1x, keluar-masuk sesi kedua.
