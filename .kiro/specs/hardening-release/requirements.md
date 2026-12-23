# Requirements: hardening-release (spec 5 dari 5)

Status: **disetujui** (review 23 Des 2026)
Tiket: STR-32 · Branch: `feature/STR-32-spec-hardening-release` (requirements), `feature/STR-32-spec-hardening-release-design` (design, tasks)
Sumber kebenaran: `.kiro/steering/` (product.md, tech.md, security.md, git-workflow.md)
Spec sebelumnya: [vault-foundation](../vault-foundation/requirements.md) (REQ-1 sampai REQ-10),
[vault-entries](../vault-entries/requirements.md) (REQ-11 sampai REQ-21),
[entry-history](../entry-history/requirements.md) (REQ-22 sampai REQ-25),
[backup-restore](../backup-restore/requirements.md) (REQ-26 sampai REQ-31), semuanya disetujui dan selesai.
Catatan perf yang menjadi titik awal: `docs/perf/2026-12-21-vault-foundation-baseline.md`,
`2026-12-22-tap-to-copy.md`, `2026-12-22-history-open.md`, `2026-12-23-backup-import.md`.

## Pengantar

Fitur v1 sudah lengkap. Spec ini tidak menambah fitur pengguna; ia membuktikan dan mengunci kualitas sebelum rilis
pertama: performa diukur otomatis dengan Macrobenchmark dan dipercepat dengan Baseline Profile (tech.md "Target
performa"), model ancaman di security.md diperiksa ulang satu per satu dengan bukti test, aksesibilitas diaudit di
semua layar, dan build release disiapkan untuk dibuat ulang dan ditandatangani tanpa rahasia di repo.

Nomor REQ melanjutkan spec 4 (REQ-32 dan seterusnya, REQ-NF.15 dan seterusnya).

**Di dalam scope**
- Baseline Profile untuk jalur utama dan dipasang di build release.
- Macrobenchmark untuk semua target performa tech.md dan REQ-NF sebelumnya.
- Audit keamanan: setiap butir model ancaman security.md dipetakan ke test atau ke batasan tertulis; pemeriksaan
  otomatis artefak release.
- Audit aksesibilitas: pemeriksaan otomatis di Compose UI test dan pemeriksaan manual TalkBack serta ukuran huruf besar.
- Konfigurasi rilis: penomoran versi, penandatanganan dari luar repo, artefak rilis, dan langkah rilis sesuai
  git-workflow.md.

**Di luar scope**
- Fitur baru (product.md "Di luar scope v1" tetap berlaku).
- Mengubah format file, skema database, atau hierarki kunci yang sudah disetujui, kecuali audit menemukan masalah;
  temuan seperti itu dilaporkan dulu sebagai usulan, bukan diperbaiki diam-diam.
- Publikasi ke toko aplikasi (Google Play, F-Droid); v1 hanya dirilis sebagai APK di GitHub Release.
- Uji penetrasi oleh pihak luar.

## Glosarium

| Istilah | Arti |
| --- | --- |
| Baseline Profile | Daftar kelas dan metode yang dikompilasi lebih dulu saat aplikasi dipasang, agar jalur utama tidak berjalan di interpreter. |
| Macrobenchmark | Test yang menjalankan build mirip release di perangkat sungguhan dan mengukur startup, frame, dan section trace. |
| Jalur utama | Cold start ke layar kunci, unlock PIN, daftar dan gulir, salin, lihat password, edit, riwayat, backup, import. |
| Perangkat acuan | Perangkat kelas menengah tempat target diukur; saat ini Infinix Note 50 (MT6789, Android 16). |
| Artefak release | APK yang ditandatangani kunci rilis, diunggah ke GitHub Release, dan siap dipasang pengguna. |

## Requirements

### REQ-32 Baseline Profile

**User story:** Sebagai pengguna, saya ingin aplikasi langsung cepat sejak pertama dipasang, tanpa menunggu sistem mengoptimalkannya.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-32.1 | THE SYSTEM SHALL membuat Baseline Profile dari skenario otomatis yang menjalani jalur utama: cold start ke layar kunci, unlock PIN, gulir daftar, salin, buka dan tutup "Lihat password", buka form edit, buka riwayat. |
| REQ-32.2 | THE SYSTEM SHALL menyertakan Baseline Profile (dan Startup Profile untuk tata letak dex bila didukung) di build release, dan memverifikasi saat build bahwa file profil ada di artefak. |
| REQ-32.3 | WHEN kode jalur utama berubah, THE SYSTEM SHALL bisa membuat ulang profil dengan satu perintah Gradle yang terdokumentasi; profil yang di-commit adalah hasil perintah itu, bukan suntingan tangan. |
| REQ-32.4 | THE SYSTEM SHALL tidak memasukkan PIN, password, atau judul entri asli ke skenario pembuat profil; data skenario adalah data palsu yang dibuat oleh skenario itu sendiri. |

### REQ-33 Macrobenchmark

**User story:** Sebagai pengembang, saya ingin target performa diukur dengan cara yang sama setiap kali, agar penurunan performa ketahuan sebelum rilis.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-33.1 | THE SYSTEM SHALL mengukur cold start sampai layar kunci tampil (time to initial display) dan membandingkannya dengan target < 500 ms (REQ-NF.1), dengan dan tanpa Baseline Profile. |
| REQ-33.2 | THE SYSTEM SHALL mengukur unlock PIN dari akhir section `stored.unlock.pinKdf` sampai daftar tampil, dengan target < 300 ms (REQ-NF.2), dan mencatat durasi `stored.unlock.pinKdf` terhadap rentang 300-500 ms (REQ-5.5). |
| REQ-33.3 | WHEN daftar berisi 1.000 entri, THE SYSTEM SHALL mengukur waktu frame saat menggulir dari atas ke bawah dan kembali, dengan target yang ditetapkan di usulan 3 (REQ-NF.6). |
| REQ-33.4 | THE SYSTEM SHALL mengukur section `stored.copy` (< 100 ms, REQ-NF.7) dan `stored.history` untuk entri 50 versi (< 300 ms, REQ-NF.10). |
| REQ-33.5 | THE SYSTEM SHALL mengukur `stored.backup.export`, `stored.backup.open`, dan `stored.backup.import` beserta section Argon2id-nya untuk vault 1.000 entri × 5 versi (< 3 detik di luar Argon2id, REQ-NF.12). |
| REQ-33.6 | THE SYSTEM SHALL menjalankan setiap pengukuran minimal 10 kali dan mencatat median, p90, serta min-maks, beserta perangkat, versi Android, dan commit, di `docs/perf`. |
| REQ-33.7 | IF satu target tidak tercapai di perangkat acuan, THEN THE SYSTEM SHALL dilaporkan sebagai temuan dengan angka dan profil trace-nya sebelum desain diubah. |
| REQ-33.8 | THE SYSTEM SHALL menyiapkan data uji benchmark (vault, PIN, 1.000 entri, 50 versi) tanpa jalur masuk tambahan di build release (lihat usulan 2). |

### REQ-34 Audit keamanan

**User story:** Sebagai pengguna, saya ingin yakin setiap janji keamanan Stored benar-benar diuji, bukan hanya ditulis.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-34.1 | THE SYSTEM SHALL memiliki dokumen audit `docs/security-audit.md` yang memetakan setiap butir model ancaman, hierarki kunci, enkripsi data, PIN, sesi, anti-capture, popup, clipboard, format backup, import, dan manifest di security.md ke test yang membuktikannya, atau ke batasan yang tidak bisa dijamin beserta alasannya. |
| REQ-34.2 | WHEN artefak release dibuat, THE SYSTEM SHALL memeriksanya secara otomatis: tidak `debuggable`, tidak ada permission `INTERNET` atau permission jaringan lain, `allowBackup="false"` dengan aturan backup yang mengecualikan semua data, hanya launcher activity yang diekspor, tidak ada pemanggilan `android.util.Log`, dan ditandatangani kunci rilis (bukan kunci debug). |
| REQ-34.3 | THE SYSTEM SHALL memeriksa bahwa dependensi release tidak memuat library yang dilarang tech.md (security-crypto, android-database-sqlcipher, analytics, crash reporting, iklan, jaringan), termasuk dependensi transitif. |
| REQ-34.4 | THE SYSTEM SHALL menguji di perangkat bahwa `FLAG_SECURE` aktif di activity dan di setiap dialog, popup, dan bottom sheet yang ada di aplikasi (REQ-7.1, REQ-7.2), dengan daftar window yang dihasilkan dari kode, bukan daftar tangan. |
| REQ-34.5 | THE SYSTEM SHALL menguji bahwa tidak ada PIN, password, kunci, judul entri, username, atau URL di log, notifikasi, toast, nama file sementara, atau `SavedStateHandle` (yang bisa ditulis ke disk saat proses dimatikan). |
| REQ-34.6 | THE SYSTEM SHALL memeriksa ulang kalibrasi Argon2id PIN (REQ-5.5) di perangkat acuan dan satu perangkat kelas bawah atau emulator API 29, dan mencatat hasilnya; IF durasi di luar 300-500 ms, THEN dilaporkan sebagai temuan. |
| REQ-34.7 | IF audit menemukan kelemahan, THEN THE SYSTEM SHALL mencatatnya di `docs/security-audit.md` dengan tingkat (tinggi/sedang/rendah) dan diusulkan perbaikannya ke pengguna sebelum diubah. |
| REQ-34.8 | WHEN CI berjalan dan sebelum setiap rilis, THE SYSTEM SHALL memindai semua dependensi (runtime, transitif, plugin Gradle, dan Gradle wrapper) terhadap basis data kerentanan publik (padanan `npm audit` untuk Gradle, usulan 9) dan gagal jika ada kerentanan yang diketahui; IF kerentanan belum punya versi perbaikan atau tidak bisa dieksploitasi di Stored, THEN dicatat di daftar pengecualian tertulis dengan alasan dan tanggal tinjau ulang, bukan dilewati diam-diam. |
| REQ-34.9 | THE SYSTEM SHALL memverifikasi integritas dependensi saat build (checksum dan tanda tangan artefak yang diunduh, serta checksum Gradle wrapper), sehingga artefak yang berubah di repositori Maven membuat build gagal. |
| REQ-34.10 | WHEN PR dibuka, THE SYSTEM SHALL menjalankan analisis keamanan statis kode Kotlin (usulan 9) dan gagal jika ada temuan tingkat tinggi atau kritis yang belum ditangani. |
| REQ-34.11 | THE SYSTEM SHALL memindai repo dan riwayat commit untuk rahasia yang ter-commit (token, keystore, password kunci rilis) dan gagal jika ditemukan; file lokal seperti `local.properties`, `.env*`, dan keystore tetap di-ignore. |

### REQ-35 Audit aksesibilitas

**User story:** Sebagai pengguna TalkBack atau pengguna yang memakai huruf besar, saya ingin bisa memakai semua fitur Stored.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-35.1 | THE SYSTEM SHALL menjalankan pemeriksaan aksesibilitas otomatis (Accessibility Test Framework lewat Compose UI test) di setiap layar dan dialog v1, dan gagal jika ada temuan: target sentuh < 48 dp, label hilang, kontras teks kurang, atau elemen yang bisa diklik tanpa peran. |
| REQ-35.2 | THE SYSTEM SHALL tetap bisa dipakai di ukuran huruf sistem 200% di setiap layar: tidak ada tombol aksi yang terpotong atau tidak terjangkau, dan teks penting bisa digulir. |
| REQ-35.3 | THE SYSTEM SHALL memiliki daftar periksa TalkBack di `docs/accessibility-audit.md` untuk setiap layar v1 (urutan fokus, label, aksi kustom, pengumuman pesan), diisi dari pemeriksaan manual di perangkat acuan. |
| REQ-35.4 | THE SYSTEM SHALL mempertahankan aturan yang sudah disetujui: password tidak dibacakan otomatis, field password tidak terbaca selama tersembunyi, dan aksi kustom "Pindah ke atas" / "Pindah ke bawah" tetap ada (REQ-15, REQ-18, REQ-31.5). |
| REQ-35.5 | IF audit menemukan masalah, THEN THE SYSTEM SHALL memperbaikinya dalam spec ini bila tidak mengubah desain yang disetujui; perubahan tampilan diusulkan dulu. |

### REQ-36 Konfigurasi rilis

**User story:** Sebagai pemilik proyek, saya ingin membuat rilis yang bisa diulang, ditandatangani dengan aman, dan mengikuti alur branch yang disepakati.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-36.1 | THE SYSTEM SHALL menandatangani build release dengan kunci yang dibaca dari luar repo (variabel lingkungan atau file lokal yang di-ignore); IF kunci tidak tersedia, THEN build release tetap bisa dibuat tanpa tanda tangan untuk diperiksa, tetapi tidak dianggap artefak rilis. |
| REQ-36.2 | THE SYSTEM SHALL menurunkan `versionName` dari tag atau nama branch rilis (contoh `release/1.0` -> `1.0.0`) dan `versionCode` dari skema yang selalu naik (usulan 5). |
| REQ-36.3 | THE SYSTEM SHALL memakai R8 full mode dengan aturan keep seminimal mungkin, menyimpan `mapping.txt` setiap rilis di luar APK, dan tidak menyertakan metadata dependensi yang tidak diperlukan. |
| REQ-36.4 | WHEN PR dibuka ke `release/*` atau `main`, THE SYSTEM SHALL menjalankan CI lengkap (check, instrumented API 29 dan 36, pemeriksaan artefak REQ-34.2, pemindaian REQ-34.8 sampai REQ-34.11); WHEN tag `vX.Y.Z` dibuat di `main`, THE SYSTEM SHALL membangun APK release yang ditandatangani dari secret CI dan mengunggahnya ke GitHub Release sebagai draf (usulan 4). |
| REQ-36.5 | THE SYSTEM SHALL mendokumentasikan langkah rilis di `docs/release.md`: membuat `release/x.y` dari `main`, PR feature ke release, QA, PR ke `main`, tag, dan membuat artefak; sesuai git-workflow.md. |
| REQ-36.6 | THE SYSTEM SHALL menampilkan versi aplikasi dan lisensi pihak ketiga (Bouncy Castle, SQLCipher, AndroidX) di aplikasi, karena lisensinya mewajibkan pemberitahuan (usulan 6). |

### REQ-NF Non-fungsional

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-NF.15 | THE SYSTEM SHALL memenuhi semua target performa tech.md dan REQ-NF.1, REQ-NF.2, REQ-NF.6, REQ-NF.7, REQ-NF.10, REQ-NF.12 menurut Macrobenchmark di perangkat acuan dengan build release yang memuat Baseline Profile. |
| REQ-NF.16 | THE SYSTEM SHALL lulus ktlint, detekt, Android Lint, unit test, instrumented test, pemeriksaan aksesibilitas otomatis, dan pemeriksaan artefak release untuk setiap REQ di spec ini. |
| REQ-NF.17 | THE SYSTEM SHALL tidak menambah permission, komponen yang diekspor, atau dependensi runtime baru selain yang dibutuhkan untuk memasang profil (ProfileInstaller). |

## Asumsi

1. **Tidak ada fitur pengguna baru**, kecuali layar kecil versi dan lisensi (REQ-36.6, usulan 6).
2. **Perangkat acuan** adalah Infinix Note 50 milik pengguna (sudah dipakai di catatan perf sebelumnya). Pengguna
   memasang kunci layar di perangkat ini, jadi skenario otomatis tidak boleh mematikan layar.
3. **Macrobenchmark dijalankan manual di perangkat acuan**, bukan di CI, karena hasil di emulator CI tidak bisa
   dipercaya untuk angka performa. CI hanya membangun modul benchmark agar tidak rusak.
4. **Build type `benchmark` yang sudah ada** (kode release, kunci debug, tidak debuggable) dipakai untuk Macrobenchmark
   dan pembuatan profil.
5. **Temuan audit yang mengubah keputusan yang sudah disetujui** (format, skema, kunci, desain) tidak diperbaiki diam-diam;
   dilaporkan dan menunggu keputusan pengguna.
6. **Skema Room dan format `.stored` tidak berubah** di spec ini.

## Keputusan review

Requirements disetujui pengguna pada 23 Des 2026; semua asumsi dan usulan di bawah diterima apa adanya. Saluran
distribusi v1 adalah APK di GitHub Release, dan rilis pertama bernomor `1.0.0` (dari `release/1.0`, tag `v1.0.0`,
`versionCode` 10000).

REQ-34.8 sampai REQ-34.11 dan usulan 9 ditambahkan atas permintaan pengguna setelah review (pemindaian kerentanan
dependensi seperti `npm audit`, dan pemeriksaan keamanan lain) dan disetujui pada 23 Des 2026.

## Usulan untuk diputuskan (diterima)

1. **Modul tambahan untuk benchmark.** tech.md menetapkan satu modul `:app`. Macrobenchmark dan Baseline Profile Gradle
   plugin butuh modul test terpisah (`com.android.test`) yang menjalankan aplikasi dari luar. Usulan: tambah satu modul
   `:benchmark` (Macrobenchmark + pembuat Baseline Profile), tanpa kode produksi; `:app` tetap satu-satunya modul
   aplikasi. Alternatif: tanpa Macrobenchmark, ukur manual dengan atrace seperti selama ini (tidak memenuhi tech.md
   "Wajib: ... Macrobenchmark").
2. **Data uji benchmark** (REQ-33.8). Build release tidak boleh punya pintu belakang untuk mengisi vault. Usulan:
   skenario benchmark membuat vault lewat UI (PIN palsu), lalu mengisi 1.000 entri dengan import file `.stored` contoh
   yang di-commit di modul `:benchmark`, lewat pemilih file sistem yang dikendalikan UiAutomator, dengan password yang
   juga ada di modul itu. Alternatif: kode pengisi data hanya di source set `benchmark` (tidak ikut release), dipicu
   dari skenario; lebih cepat dan stabil, tetapi build `benchmark` jadi berbeda dari release.
3. **Target "tanpa frame drop"** (REQ-33.3, REQ-NF.6). Usulan: `FrameTimingMetric` dengan p95 `frameOverrunMs` ≤ 0
   (tidak melewati batas frame pada refresh rate perangkat) dan p99 `frameDurationCpuMs` < 16 ms, selama gulir 1.000
   entri. Alternatif: hanya p90, atau target dalam ms tetap.
4. **Penandatanganan rilis di CI** (REQ-36.4). Usulan: keystore rilis dibuat dan disimpan pengguna; CI membaca
   keystore (base64) dan password dari GitHub Actions secrets hanya di job tag `v*`; artefak diunggah ke GitHub
   Release sebagai draf. Alternatif: tanpa CI signing, pengguna menandatangani di mesin sendiri dengan
   `docs/release.md`.
5. **Skema `versionCode`** (REQ-36.2). Usulan: `major * 10000 + minor * 100 + patch` dari tag (1.0.0 -> 10000). Alternatif:
   jumlah commit di `main`, atau angka manual di `gradle.properties`.
6. **Versi dan lisensi di aplikasi** (REQ-36.6). Bouncy Castle (MIT) dan SQLCipher (BSD) mewajibkan pemberitahuan hak
   cipta disertakan saat didistribusikan. Usulan: baris "Tentang Stored" di Pengaturan (bagian baru "Tentang") yang
   membuka layar berisi versi dan daftar lisensi pihak ketiga dari file teks yang dibuat saat build, tanpa library
   tambahan. Desain layar ini belum ada: dibuat mengikuti design system (seperti layar Pengaturan), atau Anda
   menyediakan artboard dulu.
7. **Pemeriksaan aksesibilitas otomatis** (REQ-35.1). Usulan: `enableAccessibilityChecks()` dari Compose UI test di
   semua test layar yang sudah ada, ditambah satu test per layar yang belum punya test. Temuan yang memang sesuai desain
   yang disetujui (misalnya warna yang sudah ditetapkan) dicatat sebagai pengecualian tertulis, bukan dimatikan diam-diam.
8. **Perangkat kelas bawah** (REQ-34.6). Tidak ada perangkat kelas bawah sungguhan. Usulan: emulator API 29 untuk
   memeriksa batas atas durasi KDF secara kasar, dicatat sebagai perkiraan. Alternatif: pengguna menyediakan perangkat.

9. **Alat pemindaian keamanan** (REQ-34.8 sampai REQ-34.11). Stored tidak memakai npm, jadi `npm audit` tidak berlaku;
   padanannya untuk Gradle dipakai. Usulan: GitHub dependency graph + Dependabot alerts dan `dependency-review-action`
   di setiap PR, ditambah OWASP Dependency-Check (plugin Gradle, data NVD) sebagai gerbang yang gagal di CI; Gradle
   dependency verification (`verification-metadata.xml`) untuk REQ-34.9; CodeQL untuk Kotlin untuk REQ-34.10; GitHub
   secret scanning + push protection, atau gitleaks di CI, untuk REQ-34.11. Semua alat hanya berjalan di CI dan tidak
   menambah dependensi aplikasi. Versi alat dicek ke rilis stabil terbaru saat design.

## Pertanyaan terbuka

- Tidak ada. Saluran distribusi (APK di GitHub Release) dan versi pertama (`1.0.0`) sudah diputuskan.
