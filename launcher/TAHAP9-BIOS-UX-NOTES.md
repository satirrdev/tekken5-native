# Tahap 9 — catatan kulit/BIOS-UX untuk TAHAP9-REPORT.md

Pekerja kulit/BIOS-UX, 31 Des 2026. Kepemilikan: `launcher/` saja;
`armsx2-core/` dan APK v0.7/v0.8 tidak disentuh. File ini bahan
gabungan koordinator ke `../TAHAP9-REPORT.md` (pekerja build menulis
bagian core/A1 di sana).

## Jawaban pertanyaan user "tidak bisa skip bios kah?"

Tidak bisa. ARMSX2/PCSX2 tidak punya mode HLE/no-BIOS dan tidak ada
opsi skip BIOS: core mengemulasi hardware PS2 asli, dan PS2 asli boot
dari firmware BIOS-nya, jadi game tidak bisa mulai tanpa file itu.
Karena user menjalankan AetherSX2 50 fps di HP yang sama, file BIOS
hampir pasti sudah ada di HP-nya; file yang sama persis bisa diimpor
ke v0.8, tidak perlu file lain. Impor hanya sekali lewat file picker
pilihan eksplisit user (SAF); aplikasi tidak pernah membaca/mengambil
file dari folder aplikasi lain secara otomatis.

## Perubahan file-per-file

1. `app/src/main/java/id/satirr/tekken5native/BiosGuide.java` (BARU)
   Semua teks UI BIOS Inggris dalam satu modul Java murni (tanpa
   import Android): status ready/missing, penjelasan no-skip,
   panduan folder AetherSX2 (umum, tanpa klaim path persis),
   teks panel Play-tanpa-BIOS, teks core-waiting-BIOS, baris status
   home/Settings/Diagnostics, `isAcceptedName` (nama apa pun
   diterima), `safeStoredName` (nama tersimpan aman, ekstensi
   dipertahankan). Portabel apa adanya ke frontend A1.
2. `app/src/main/java/id/satirr/tekken5native/MainActivity.java`
   - Home: baris status BIOS selalu tampil di bawah status utama
     (hijau ready / kuning missing), bisa diketuk -> dialog panduan
     + tombol Import/Replace BIOS. Sebelumnya status BIOS hanya
     menempel di baris utama bila ISO ada dan core terpasang.
   - Settings > BIOS: baris status persis "BIOS ready/missing",
     teks panduan penuh, tombol Import BIOS/Replace BIOS, Delete
     tetap ada.
   - Impor: salin ke temp `.bios-import.part` dulu, slot lama hanya
     diganti setelah salinan sukses (impor ulang gagal tidak
     menghancurkan BIOS lama); nama null/kosong ditangani; file
     0-byte ditolak dengan pesan Inggris yang mengarahkan ke file
     AetherSX2 (satu-satunya penolakan; bukan gerbang hash/ukuran/
     ekstensi); sukses -> dialog "BIOS ready" + nama/ukuran + arahan
     Play; gagal -> dialog dengan tombol Try again (bukan buntu).
   - `RESULT_IMPORT_BIOS` dari RuntimeActivity -> picker dibuka
     langsung, sukses kembali ke home (bukan Settings).
   - Diagnostics: baris `BIOS: ready/missing ...` dari BiosGuide.
   - About: kalimat no-skip + file AetherSX2 yang sama bisa dipakai.
   - `biosFile()` melewati file `.part` (salinan setengah jadi tidak
     pernah dihitung ready).
3. `app/src/main/java/id/satirr/tekken5native/RuntimeActivity.java`
   - Urutan state Play: tanpa ISO -> panel Waiting for ISO (plus
     status BIOS); ISO ada tapi BIOS kosong -> panel panduan
     "BIOS missing" + Back/Import BIOS, core TIDAK distart (tidak
     crash, tidak dialog buntu, tidak layar hitam); ISO+BIOS ada
     tapi core belum terpasang -> panel core-not-installed yang
     menyebut BIOS ready; lengkap -> `startCore()` seperti semula.
   - Tombol Import BIOS di top bar saat ISO ada tapi BIOS kosong.
   - `idleStatus()` menyebut BIOS missing/ready.
   - Hasil `nativeInit` status 2/1/3 (waiting BIOS/ISO/error) ->
     panel panduan + teks status core + aksi impor ulang/Back,
     bukan hanya pill status di atas permukaan hitam.
   - Panel tengah diperlebar (maks 760dp / 78% lebar layar) dan
     pesannya bisa di-scroll (maks 230dp / 44% tinggi) supaya judul
     + tombol selalu terlihat di HP landscape.
4. `tests/BiosGuideTest.java` (BARU) — 39 cek host: label persis,
   no-skip + hardware asli di semua teks panduan, file AetherSX2
   sama, folder umum (ellipsis, bukan path persis) + fallback
   Download, janji SAF-only, nama apa pun diterima, sanitiser nama.
5. `ARMSX2-CORE-CONTRACT.md` — bagian baru "BIOS import UX (stage 9)".
6. `README.md` — pipeline Import BIOS + daftar tes diperbarui.
7. `build/launcher-v08-stage9-bios-shell-test.apk` (artefak tes,
   shell-only, 145K) — bukan v0.8 final, tidak menimpa apa pun.

Tidak diubah: manifest (tetap 0 izin, offline), overlay DS2,
Settings grafis/kontrol, Armsx2Core/JNI contract, versionCode 8.

## Teks UI persis (Inggris, dari BiosGuide.java)

Status home ready: `? BIOS ready ? <name>`
Status home missing: `? BIOS missing ? tap here to import (the same BIOS file as AetherSX2 works)`
Status Settings ready: `BIOS ready - <name> (<size>). Its path is passed to the ARMSX2 core at Play.`
Status Settings missing: `BIOS missing - no BIOS imported yet. Import it below; Play will ask for it until then.`
Diagnostics ready: `BIOS: ready ? <name> ? <size> (imported by the user, not verified)`
Diagnostics missing: `BIOS: missing (import it in Settings > BIOS; the same BIOS file as AetherSX2 works)`

Penjelasan no-skip (panel/About):

> There is no "skip BIOS" option in this core: it emulates the real PlayStation 2 hardware, and a real PS2 boots from its BIOS firmware, so the game cannot start without that file.

Panduan penuh (Settings > BIOS + dialog home):

> There is no "skip BIOS" option in this core: it emulates the real PlayStation 2 hardware, and a real PS2 boots from its BIOS firmware, so the game cannot start without that file.
> 
> Import the PS2 BIOS file from your own console once, and Play will boot straight into the game from then on.
> 
> Already use AetherSX2 on this phone? The same BIOS file you use there works here - you do not need a different one. Tap Import BIOS and, in the file picker, look in the bios folder you chose in AetherSX2, or in a bios folder inside AetherSX2's app data on your phone storage (for example under Android/data/.../bios). The exact folder depends on where you put the file; if you are not sure, check the BIOS folder shown in AetherSX2's settings. If the picker cannot open that folder, copy the BIOS file to your Download folder or another folder in internal storage with your file manager first, then pick it from there.
> 
> Any file name works (.bin, .rom, .img, or another name) and the file is not checked by hash or size. This app never reads another app's folder by itself: you pick the file, and only that file is copied into this app. No BIOS is bundled or downloaded.

Panel Play tanpa BIOS (judul "BIOS missing", tombol Back/Import BIOS):

> The game cannot start yet because no PS2 BIOS file has been imported into this app.
> 
> There is no "skip BIOS" option in this core: it emulates the real PlayStation 2 hardware, and a real PS2 boots from its BIOS firmware, so the game cannot start without that file.
> 
> Already use AetherSX2 on this phone? The same BIOS file you use there works here. Tap Import BIOS and pick it from the bios folder you chose in AetherSX2 (or a bios folder inside AetherSX2's app data, for example under Android/data/.../bios). Any file name works (.bin, .rom, .img, or another name); the file is not checked by hash or size, and only the file you pick is copied into this app.

Panel core waiting-BIOS (file terimpor tapi core gagal boot darinya):

> The core could not boot from the imported BIOS file. Import the BIOS again - the same BIOS file you use in AetherSX2 on this phone works here. Any file name works (.bin, .rom, .img, or another name) and the file is not checked by hash or size.

Dialog sukses impor: judul "BIOS ready", isi
"<nama> imported (<ukuran>).\n\nPress Play to boot straight into
the game." (dari Play) / "Press Play on the home screen to boot
straight into the game." (dari Settings/home).

## Tes + audit (host, 31 Des 2026)

- BiosGuideTest 39/39, PadMappingTest 48/48, IsoDiscTest 46/46,
  PerfStatsTest 68/68, GpuTierTest 49/49 — semua hijau.
- Audit kata Indonesia (daftar kata umum, word-boundary) di
  `app/src/main/`: 0 hit. Di `classes.dex` APK tes: 0 hit;
  string "BIOS ready" 6x, "BIOS missing" 5x, panduan AetherSX2 +
  no-skip terverifikasi ada di dex.
- Build shell-test: `./build-apk.sh
  build/launcher-v08-stage9-bios-shell-test.apk` dengan
  `TEKKEN5_CORE_SO=/nonexistent-shell-test-only` (sengaja shell-only
  supaya tidak menyentuh pekerjaan core): sukses, apksigner v2/v3
  verified, versionCode 8/versionName 0.8, minSdk 26, 0 izin
  (aapt2 dump permissions hanya baris package), tidak ada .so di
  APK (mesin lama tidak ikut, core tidak diklaim).
- APK v0.7 tidak berubah: sha256
  534c0eb0ba7155f2d87cbbf026c61e24e4ba5c221457b29adca17b80cd6e5d65
  sebelum dan sesudah; tidak ada APK v0.8 dibuat pekerja ini.
- Belum teruji di HP user: tampilan baris BIOS home, dialog panduan,
  panel Play-tanpa-BIOS, dan alur picker SAF sungguhan. Itu daftar
  tes HP v0.8, bukan klaim.

## Menempel kulit ini ke build A1 (frontend ARMSX2 mereka)

Bila APK final memakai frontend Android ARMSX2 (jalur A1) dan bukan
shell Java ini, bagian kulit yang portabel apa adanya:

1. **Teks panduan BIOS**: seluruh `BiosGuide.java` (status
   ready/missing, no-skip, folder AetherSX2 umum + fallback
   Download, SAF-only, nama apa pun tanpa gerbang hash/ukuran).
   Pasang sebagai: status BIOS selalu terlihat di home/first-run,
   panduan di layar impor BIOS, dan Play-tanpa-BIOS membuka panduan
   + tombol impor (bukan crash/dialog buntu). Aturan impornya ikut:
   hanya SAF picker eksplisit, jangan baca folder aplikasi lain
   otomatis, terima .bin/.rom/.img/nama bebas, tolak hanya 0-byte,
   ganti slot lama hanya setelah salinan sukses.
2. **Layout DualShock 2**: `TouchControlsView.java` +
   `PadMapping.java` (host-tested 48 cek): D-pad + analog kiri,
   Triangle/Circle/Cross/Square + analog kanan, L1/L2/R1/R2,
   Select/Start, L3/R3 double-tap knob, multi-touch kombinasi,
   deadzone + auto-centre; pemetaan Tekken Square=LP, Triangle=RP,
   Cross=LK, Circle=RK; kode tombol 0-15 urutan poll DS2 dan sumbu
   LX/LY/RX/RY -1..1 (kontrak di ARMSX2-CORE-CONTRACT.md).
3. **Setting default**: Renderer Auto (Vulkan bila driver sehat,
   OpenGL selainnya), Internal resolution Auto (tier rendah/Mali-G57
   mulai 0.5x, lain 1x, adaptif fps), Frame skip Auto (tier tinggi
   Off), Performance mode Balanced, EE cycle scale 100%, Video
   NTSC 60Hz, V-Sync on, FPS counter on, Mute off, Controls opacity
   60%, Controls size 100%. Tier GPU: `GpuTier.java` (Mali-G57 =
   low). Setting tidak pernah diubah otomatis antar sesi; seeding
   hanya mengisi kunci yang belum ada.
4. **Kulit launcher PES6**: home landscape Play/Saves/Import
   ISO/Cheats/Settings, "Created by Satirr Dev" + tombol YouTube
   @tirrdev, artwork hanya dari ISO/gambar pilihan user, Settings/
   Diagnostics Inggris + COPY/SAVE LOG (sesi, snapshot setting
   efektif sesi ini vs sebelumnya, sampel fps/thermal), About
   atribusi ARMSX2/PCSX2 GPL-3.0, offline 0 izin (cabut INTERNET/
   updater/remote-play/Discord dari manifest mereka).
5. Yang TIDAK portabel / harus ditulis ulang di A1: Activity Java
   shell ini sendiri (MainActivity/RuntimeActivity) dan slot
   `libarmsx2core.so` — di A1 frontend mereka yang menjalankan core,
   jadi permukaan JNI Armsx2Core diganti API frontend mereka; yang
   dipertahankan adalah perilaku + teks + default di atas.
