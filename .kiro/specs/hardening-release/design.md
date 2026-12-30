# Design: hardening-release (spec 5 dari 5)

Status: **disetujui** (review 23 Des 2026)
Tiket: STR-32 · Branch: `feature/STR-32-spec-hardening-release-design`
Requirements: [requirements.md](requirements.md) (REQ-32 sampai REQ-36, REQ-NF.15 sampai REQ-NF.17, disetujui 23 Des 2026)
Keputusan sebelumnya yang dipakai: ADR-1 sampai ADR-11 (vault-foundation), ADR-12 sampai ADR-19 (vault-entries),
ADR-20 sampai ADR-23 (entry-history), ADR-24 sampai ADR-32 (backup-restore).
Desain visual: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (belum ada artboard untuk layar "Tentang Stored",
lihat ADR-46 dan usulan D5).

## 1. Ringkasan

- Satu modul test baru **`:benchmark`** (`com.android.test`) berisi Macrobenchmark dan pembuat Baseline Profile.
  `:app` tetap satu-satunya modul aplikasi (usulan 1 requirements, ADR-33).
- Data uji benchmark masuk lewat **import file `.stored` contoh** yang dibuat generator deterministik dari kode format
  produksi, lewat pemilih file sistem yang dikendalikan UiAutomator. Build release tidak punya jalur masuk tambahan (ADR-35).
- Hasil Macrobenchmark diringkas otomatis ke `docs/perf/` (median, p90, min-maks, perangkat, Android, commit) (ADR-37).
- Audit keamanan berupa **pemeriksaan otomatis**: artefak release (manifest, `Log`, profil, tanda tangan), dependensi
  terlarang, `FLAG_SECURE` di setiap window yang daftarnya dibuat dari kode, dan kebocoran rahasia ke log, notifikasi,
  nama file, dan saved state. `docs/security-audit.md` memetakan setiap butir security.md ke buktinya (ADR-38 sampai ADR-41).
- Pemindaian keamanan di CI: Dependency Review + OWASP Dependency-Check (kerentanan dependensi), Gradle dependency
  verification (integritas), CodeQL (analisis statis Kotlin), gitleaks (rahasia ter-commit) (ADR-42).
- Aksesibilitas: `enableAccessibilityChecks()` di semua Compose UI test, test huruf 200% per layar, daftar periksa
  TalkBack manual (ADR-43).
- Rilis: versi dari tag atau branch rilis, `versionCode = major*10000 + minor*100 + patch`, kunci rilis dari luar repo,
  workflow tag `v*` yang membuat APK bertanda tangan dan GitHub Release draf, `docs/release.md` (ADR-44 sampai ADR-46).
- Layar baru kecil "Tentang Stored" di Pengaturan: versi dan lisensi pihak ketiga dari file yang dibuat saat build (ADR-47).
- Tidak ada perubahan skema Room, format `.stored`, atau hierarki kunci. Dependensi runtime baru hanya
  `androidx.profileinstaller` (REQ-NF.17).

Nomor ADR melanjutkan spec 4 (ADR-33 dan seterusnya).

## 2. Arsitektur dan komponen

```mermaid
flowchart LR
  subgraph repo["Repo"]
    App[":app (aplikasi)"]
    Bench[":benchmark (com.android.test)"]
    Cfg["config/: security, licenses, release-cert"]
    Docs["docs/: perf, security-audit, accessibility-audit, release"]
  end
  subgraph gradle["Task Gradle di :app"]
    Ban["checkBannedDependencies"]
    Art["verifyReleaseArtifact"]
    Lic["generateLicenseNotices"]
    Inv["generateSecureWindowInventory"]
    Fix["writeBenchmarkFixture"]
  end
  subgraph ci["GitHub Actions"]
    CI["ci.yml: check, artefak, :benchmark build, instrumented"]
    Sec["security.yml: dependency review, Dependency-Check, CodeQL, gitleaks"]
    Rel["release.yml: tag v*, APK bertanda tangan, Release draf"]
  end
  Bench -->|"targetProjectPath"| App
  Bench -->|"baseline-prof.txt, startup-prof.txt"| App
  Fix -->|"assets/bench-vault.stored"| Bench
  Cfg --> Ban & Lic & Art
  CI --> Ban & Art
  Rel --> Art
```

| Komponen | Tanggung jawab | REQ |
| --- | --- | --- |
| `:benchmark` `BaselineProfileGenerator` | Skenario jalur utama untuk `BaselineProfileRule` (profil + startup profile). | REQ-32.1, REQ-32.3, REQ-32.4 |
| `:benchmark` `StartupBenchmark`, `UnlockBenchmark`, `ScrollBenchmark`, `CopyBenchmark`, `HistoryBenchmark`, `BackupBenchmark` | Macrobenchmark per target, masing-masing ≥ 10 iterasi. | REQ-33.1 sampai REQ-33.6, REQ-34.6 |
| `:benchmark` `VaultFixture`, `StoredUi` | Membuat vault lewat UI dengan PIN palsu, mendorong file contoh ke `Download`, import lewat pemilih file, helper UiAutomator. | REQ-33.8, REQ-32.4 |
| `:benchmark` `UnlockToFrameMetric` | `TraceMetric` kustom: akhir `stored.unlock.pinKdf` sampai frame pertama selesai setelah `stored.unlock.open`. | REQ-33.2 |
| `:benchmark:summarizeBenchmarks` | JSON hasil Macrobenchmark ke tabel Markdown di `docs/perf/`. | REQ-33.6 |
| `:app:writeBenchmarkFixture` | Generator deterministik file `.stored` contoh (1.000 entri × 5 versi + 1 entri 50 versi, data palsu). | REQ-33.8 |
| `:app:checkBannedDependencies` | Menolak dependensi terlarang di classpath runtime release, termasuk transitif. | REQ-34.3 |
| `:app:verifyReleaseArtifact` | Memeriksa APK release jadi: manifest, `Log`, profil, tanda tangan. | REQ-34.2, REQ-32.2, REQ-36.1 |
| `:app:generateSecureWindowInventory` + `SecureWindowCoverageTest` | Daftar window dari kode, lalu cek `FLAG_SECURE` di perangkat untuk setiap window. | REQ-34.4 |
| `SecretLeakTest` | Penanda rahasia palsu dilacak ke logcat, notifikasi, nama file, dan saved state. | REQ-34.5 |
| `storedComposeRule()` + `LargeFontTest` | Pemeriksaan ATF di semua Compose UI test; huruf 200% per layar. | REQ-35.1, REQ-35.2, REQ-35.4 |
| `:app:generateLicenseNotices` + `ui/about/` | Daftar lisensi dari classpath runtime; layar "Tentang Stored". | REQ-36.6 |
| `security.yml`, `release.yml`, `ci.yml` | Pemindaian, rilis, dan CI lengkap untuk PR ke `release/*`/`main`. | REQ-34.8 sampai REQ-34.11, REQ-36.4 |

## 3. Baseline Profile dan Macrobenchmark

### 3.1 Modul dan build type

- `:benchmark` memakai plugin `com.android.test` (AGP yang sama dengan `:app`) dan `androidx.baselineprofile`.
  `targetProjectPath = ":app"`. Modul ini tidak punya kode produksi dan tidak ikut APK aplikasi.
- `:app` memakai plugin `androidx.baselineprofile` (sisi konsumen) dan dependensi runtime `androidx.profileinstaller`,
  agar profil dipasang juga untuk APK yang dipasang di luar Play (GitHub Release). Ini satu-satunya dependensi runtime baru.
- Plugin Baseline Profile membuat build type `nonMinifiedRelease` (untuk membuat profil) dan `benchmarkRelease`
  (kode release, R8, kunci debug, `profileable` dari shell) secara otomatis. Build type `benchmark` buatan sendiri
  (task 12.5) menjadi duplikat dari `benchmarkRelease`. Usulan D1: hapus `benchmark`, pindahkan catatan cara ukur ke
  `benchmarkRelease`. Ini mengubah asumsi 4 requirements, jadi menunggu persetujuan.
- Build `release` tidak `profileable` dan tidak `debuggable`; diperiksa oleh `verifyReleaseArtifact` (ADR-38).

### 3.2 Pembuatan profil

- Satu perintah: `./gradlew :app:generateBaselineProfile` dengan perangkat acuan terhubung (`useConnectedDevices = true`).
  Hasil ditulis plugin ke `app/src/release/generated/baselineProfiles/baseline-prof.txt` dan `startup-prof.txt`,
  lalu di-commit apa adanya (REQ-32.3). Profil tidak disunting tangan.
- `BaselineProfileRule` butuh Android 13+ tanpa root; perangkat acuan memakai Android 16. Emulator tidak dipakai
  untuk membuat profil. (Diganti ADR-48: HP acuan membekukan proses benchmark, jadi profil dibuat di emulator.)
- Skenario (REQ-32.1): cold start ke layar kunci, unlock PIN, gulir daftar ke bawah dan kembali, ketuk entri (salin),
  ketuk dua kali (popup "Lihat password") lalu tutup, swipe kiri ke form edit lalu kembali, buka riwayat lalu kembali.
  Skenario cold start dijalankan dengan `includeInStartupProfile = true`.
- Data skenario dibuat oleh skenario itu sendiri dari `VaultFixture` (ADR-35); PIN dan isi entri palsu (REQ-32.4).

### 3.3 Skenario dan metrik

| Benchmark | Mode | Metrik | Target | REQ |
| --- | --- | --- | --- | --- |
| `StartupBenchmark` | `StartupMode.COLD`, `CompilationMode.None()` dan `Partial(BaselineProfileMode.Require)` | `StartupTimingMetric` (`timeToInitialDisplayMs`) | < 500 ms | REQ-33.1, REQ-NF.1 |
| `UnlockBenchmark` | Cold start (vault terkunci), ketik PIN | `TraceSectionMetric("stored.unlock.pinKdf")`, `TraceSectionMetric("stored.unlock.open")`, `UnlockToFrameMetric` | KDF 300-500 ms; sisa < 300 ms | REQ-33.2, REQ-NF.2, REQ-34.6 |
| `ScrollBenchmark` | Daftar 1.000 entri, fling ke bawah lalu ke atas | `FrameTimingMetric` | p95 `frameOverrunMs` ≤ 0 dan p99 `frameDurationCpuMs` < 16 ms | REQ-33.3, REQ-NF.6 |
| `CopyBenchmark` | Ketuk baris | `TraceSectionMetric("stored.copy")` | < 100 ms | REQ-33.4, REQ-NF.7 |
| `HistoryBenchmark` | Buka riwayat entri 50 versi | `TraceSectionMetric("stored.history")` | < 300 ms | REQ-33.4, REQ-NF.10 |
| `BackupBenchmark` | Export, buka, import vault 1.000 × 5 | `TraceSectionMetric` untuk `stored.backup.export`, `.export.calibrate`, `.export.argon2`, `stored.backup.open`, `.open.argon2`, `stored.backup.import` | < 3 detik di luar Argon2id | REQ-33.5, REQ-NF.12 |

- Setiap benchmark `iterations = 10` minimal (REQ-33.6). Nama section `stored.*` dipertahankan agar bisa dibandingkan
  dengan catatan perf sebelumnya.
- `UnlockToFrameMetric` adalah `TraceMetric` (API eksperimental Macrobenchmark) dengan kueri Perfetto: dari akhir slice
  `stored.unlock.pinKdf` sampai akhir slice `DrawFrame` pertama di RenderThread yang mulai setelah `stored.unlock.open`
  selesai. Ini definisi yang sama dengan pengukuran manual di `docs/perf/2026-12-21-vault-foundation-baseline.md`.
- "Di luar Argon2id" untuk backup dihitung dari section luar dikurangi section Argon2id-nya (sudah dipisah di task 30.4).
- Setelah setiap iterasi yang mengubah vault (import), skenario mengembalikan keadaan lewat `VaultFixture`, tidak lewat
  kode khusus di aplikasi.
- Skenario tidak pernah mengirim `KEYCODE_SLEEP`/`KEYCODE_POWER` dan tidak mematikan layar (asumsi 2). Lock dicapai dengan
  `killProcess` (cold start selalu `Locked`, REQ-6.4).

### 3.4 Hasil

- Macrobenchmark menulis JSON ke `benchmark/build/outputs/connected_android_test_additional_output/`.
  `./gradlew :benchmark:summarizeBenchmarks` membaca JSON itu dan menulis `docs/perf/<tanggal>-macrobenchmark.md`:
  per metrik median, p90 (dihitung dari nilai per iterasi di `runs`), min-maks, target, status, perangkat
  (`Build.MODEL`, SoC), versi Android, dan commit (`git rev-parse --short HEAD`) (REQ-33.6).
- Target yang tidak tercapai ditulis sebagai temuan di dokumen yang sama dengan file trace Perfetto-nya
  (`*.perfetto-trace` dari output yang sama) sebelum ada perubahan desain (REQ-33.7).
- Macrobenchmark tidak dijalankan di CI (asumsi 3). CI hanya membangun `:benchmark` (`:benchmark:assemble`) agar
  modul itu tidak rusak diam-diam.

## 4. Audit keamanan

### 4.1 `docs/security-audit.md`

Struktur: satu tabel per bagian security.md (model ancaman 1-6, hierarki kunci, enkripsi data, PIN, sesi, anti-capture,
popup, clipboard, format backup, import, manifest dan build). Kolom: butir, bukti (kelas test, task Gradle, atau
pemeriksaan CI), status (terbukti / batasan / temuan), catatan. Butir "tidak bisa dijamin" (root, accessibility service
jahat) dan batasan dari spec sebelumnya (design.md bagian 8 setiap spec) dikumpulkan di bagian "Batasan". Temuan
memakai tingkat tinggi/sedang/rendah, usulan perbaikan, dan status keputusan pengguna (REQ-34.1, REQ-34.7).

### 4.2 Pemeriksaan artefak release (ADR-38)

`./gradlew :app:verifyReleaseArtifact` bergantung pada `assembleRelease` dan memeriksa APK jadi, bukan manifest
sumber (REQ-34.2):

| Pemeriksaan | Cara |
| --- | --- |
| Tidak `debuggable`, tidak `profileable` shell | `aapt2 dump xmltree --file AndroidManifest.xml` dari build-tools |
| Tanpa permission jaringan | Tidak ada `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_NETWORK_STATE`, `CHANGE_WIFI_STATE` |
| Backup Android mati | `allowBackup="false"`, `dataExtractionRules` dan `fullBackupContent` ada; isi XML-nya mengecualikan semua domain |
| Komponen diekspor | Hanya launcher activity (aturan sama dengan `verifyReleaseMergedManifest`) |
| Tanpa `android.util.Log` | Logika `verifyReleaseNoLog` dipakai ulang (dexdump) |
| Profil ada | `assets/dexopt/baseline.prof` dan `baseline.profm` ada di APK (REQ-32.2) |
| Tanda tangan | `apksigner verify --print-certs`: skema v2/v3 sah; SHA-256 sertifikat sama dengan `config/release/release-cert.sha256` (sidik jari publik, di-commit). Sertifikat debug (`CN=Android Debug`) selalu gagal. |

Tanpa kunci rilis (PR biasa, mesin lokal), APK release tidak bertanda tangan: pemeriksaan tanda tangan dilewati dengan
peringatan "bukan artefak rilis". Dengan `-Pstored.requireReleaseSignature=true` (workflow tag) pemeriksaan itu wajib
(REQ-36.1).

### 4.3 Dependensi terlarang (ADR-39)

`./gradlew :app:checkBannedDependencies` (bagian dari `check`) menelusuri `releaseRuntimeClasspath` yang sudah
di-resolve, termasuk transitif, dan gagal bila ada modul yang cocok dengan `config/security/banned-dependencies.txt`
(REQ-34.3): `androidx.security:security-crypto`, `net.zetetic:android-database-sqlcipher`, `com.google.firebase`,
`com.google.android.gms`, `com.crashlytics`, `io.sentry`, `com.bugsnag`, `com.datadoghq`, `com.squareup.okhttp3`,
`com.squareup.retrofit2`, `io.ktor`, `com.android.volley`, `com.google.android.gms:play-services-ads*`, `com.facebook`,
`com.appsflyer`, `com.adjust`, `com.mixpanel`, `com.amplitude`, `io.branch`. Daftar ini melengkapi pemeriksaan
`INTERNET` di manifest (library jaringan tanpa permission tetap ditolak).

### 4.4 `FLAG_SECURE` di setiap window (ADR-40)

- `:app:generateSecureWindowInventory` memindai `src/main` untuk pemanggilan `SecureDialog(`, `SecureAlertDialog(`,
  `SecurePopup(`, `SecureBottomSheet(` dan menulis daftar fungsi `@Composable` yang memanggilnya ke aset androidTest
  `secure-windows.txt`. Pemakaian `Dialog`/`Popup`/`AlertDialog`/`ModalBottomSheet` mentah sudah ditolak detekt.
- `SecureWindowCoverageTest` (instrumented) punya katalog: nama fungsi → cara menampilkannya (komposisi langsung
  dengan state palsu). Test gagal bila ada nama di `secure-windows.txt` yang tidak ada di katalog, jadi window baru
  tidak bisa lolos tanpa diuji.
- Untuk setiap entri katalog, test menampilkan window itu lalu memeriksa semua root view dari
  `android.view.inspector.WindowInspector.getGlobalWindowViews()` (API 29+): setiap `WindowManager.LayoutParams`
  milik proses harus punya `FLAG_SECURE` (REQ-34.4). Activity utama ikut diperiksa.

### 4.5 Rahasia tidak bocor (ADR-41)

`SecretLeakTest` (instrumented, `MainActivity` sungguhan dengan vault test) memakai penanda palsu yang unik: PIN,
password entri, judul, username, URL, password backup. Alurnya: buat entri, salin, buka "Lihat password", edit, buka
riwayat, backup ke dokumen palsu, buka dan import. Setelah setiap layar:

- **Saved state:** `Application.ActivityLifecycleCallbacks.onActivitySaveInstanceState` menangkap `Bundle` setelah
  `ActivityScenario.recreate()`; `Bundle` diserialisasi lewat `Parcel` dan dicari penanda dalam UTF-8 dan UTF-16. Ini
  mencakup `SavedStateHandle`, `rememberSaveable`, dan state navigasi.
- **Log:** `logcat -d` dari `UiAutomation.executeShellCommand` tidak memuat penanda.
- **Notifikasi:** `NotificationManager.activeNotifications` kosong.
- **Nama file:** isi rekursif `filesDir`, `cacheDir`, `noBackupFilesDir` tidak memuat penanda di nama file.
- **Toast:** `android.widget.Toast` ditambahkan ke `ForbiddenImport` detekt di `src/main` (usulan D4), jadi tidak ada
  jalur toast sama sekali.

Temuan dari test ini diperlakukan sesuai REQ-34.7 (dicatat, diusulkan, baru diperbaiki).

### 4.6 Kalibrasi Argon2id PIN

`UnlockBenchmark` mencatat `stored.unlock.pinKdf` di perangkat acuan dan di emulator API 29 (dengan
`androidx.benchmark.suppressErrors=EMULATOR`, dicatat sebagai perkiraan kasar, usulan 8). Durasi di luar 300-500 ms
dilaporkan sebagai temuan; kalibrasi tidak diubah tanpa keputusan (REQ-34.6).

## 5. Pemindaian keamanan di CI (ADR-42)

Workflow baru `.github/workflows/security.yml`, berjalan pada setiap PR, push ke `develop`/`main`/`release/**`,
jadwal mingguan, dan `workflow_dispatch`:

| Job | Isi | Gagal bila | REQ |
| --- | --- | --- | --- |
| `dependency-review` (PR) | `gradle/actions/dependency-submission` lalu `actions/dependency-review-action` | Dependensi baru atau berubah punya advisory dengan tingkat apa pun (`fail-on-severity: low`) | REQ-34.8 |
| `dependency-check` | Plugin `org.owasp.dependencycheck` (`dependencyCheckAggregate`), data NVD di-cache, `scanBuildEnv = true` (plugin Gradle) | Ada CVE dengan CVSS > 0 (`failBuildOnCVSS = 0`) yang tidak ada di daftar pengecualian | REQ-34.8 |
| `codeql` | `github/codeql-action` v4, bahasa `java-kotlin`, `build-mode: manual` (`./gradlew assembleDebug`), suite `security-extended` | SARIF berisi temuan dengan `security-severity` ≥ 7.0 (tinggi atau kritis) | REQ-34.10 |
| `gitleaks` | `gitleaks/gitleaks-action` v3, `fetch-depth: 0` (seluruh riwayat), konfigurasi `.gitleaks.toml` | Ada rahasia yang tidak ada di allowlist | REQ-34.11 |

- **Kotlin untuk CodeQL (29 Desember 2026):** CodeQL 2.27.7 mendukung Kotlin sampai 2.4.2x, sedangkan aplikasi memakai
  2.5.0. Hanya job `codeql` yang mengompilasi kode yang sama dengan Kotlin 2.4.21. Langkah itu dihapus begitu CodeQL
  mendukung versi di `libs.versions.toml`. Fitur bahasa khusus 2.5 akan menggagalkan job ini.
- **Pengecualian kerentanan:** `config/security/dependency-check-suppressions.xml`. Setiap entri wajib punya komentar
  alasan dan atribut `until="YYYY-MM-DD"` (tanggal tinjau ulang); setelah tanggal itu, Dependency-Check otomatis
  menganggap pengecualian kedaluwarsa dan CI gagal lagi. Positif palsu (CPE yang salah cocok, umum di artefak AndroidX)
  dicatat dengan cara yang sama, tidak dimatikan per plugin.
- **Gradle wrapper dan plugin:** `distributionSha256Sum` di `gradle-wrapper.properties`; jar wrapper divalidasi
  `gradle/actions/wrapper-validation`. Kerentanan Gradle sendiri tidak dicakup NVD dengan baik; `docs/release.md`
  memuat pemeriksaan advisory Gradle dan AGP manual sebelum setiap rilis.
- **Integritas dependensi (REQ-34.9):** Gradle dependency verification, `gradle/verification-metadata.xml` dengan SHA-256
  untuk semua artefak dan tanda tangan PGP bila penerbit menandatangani, kunci publik di
  `gradle/verification-keyring.keys`. Artefak yang checksum-nya berubah membuat build gagal di semua job dan di mesin
  lokal. Setiap kenaikan versi dependensi wajib memperbarui metadata dengan langkah di `docs/release.md` bagian 5 dan
  meninjau diff-nya. Metadata dibuat dua tahap (`sha256`, lalu `pgp,sha256`): perintah `pgp,sha256` saja tidak mencatat
  SHA-256 untuk artefak bertanda tangan. Kunci hanya dibaca dari keyring di repo, tidak dari server kunci.
- **Pengaturan repo** (dilakukan pengguna di GitHub, dicatat di `docs/release.md`): Dependabot alerts, secret scanning
  dengan push protection, dan code scanning. Repo publik, jadi semuanya tanpa biaya.
- **Secret** yang dibutuhkan: `NVD_API_KEY` (gratis dari NVD; tanpa kunci, unduhan data NVD sangat lambat dan sering
  dibatasi), usulan D6.

`ci.yml` tetap untuk build dan test; job `checks` menambah `checkBannedDependencies` (lewat `check`),
`verifyReleaseArtifact`, dan `:benchmark:assemble`. PR ke `release/*` dan `main` menjalankan `ci.yml` (termasuk
instrumented API 29 dan 36) dan `security.yml` (REQ-36.4).

## 6. Aksesibilitas (ADR-43)

- Dependensi test `androidx.compose.ui:ui-test-junit4-accessibility` (dari Compose BOM yang sama). Helper
  `storedComposeRule()` di `androidTest` membuat `createComposeRule()` atau `createAndroidComposeRule<MainActivity>()`
  lalu memanggil `enableAccessibilityChecks()`. Semua Compose UI test yang ada dipindah ke helper ini, jadi setiap aksi
  (`performClick`, dan seterusnya) ikut menjalankan pemeriksaan ATF: ukuran target sentuh, label, kontras, elemen bisa
  diklik tanpa peran (REQ-35.1).
- Yang perlu ditambahkan di atas library (35.1): pemeriksaannya hanya jalan di API 34 ke atas dan hanya sebelum aksi,
  jadi helper memeriksa sekali lagi di akhir setiap test yang lulus; elemen bisa diklik tanpa peran tidak dicari ATF,
  jadi diperiksa sendiri dari semantics Compose; kontras dibaca ATF dari gambar layar dan hanya menghasilkan
  peringatan, jadi peringatan kontras ikut menggagalkan test. `StoredA11yValidatorTest` membuktikan keempat jenis temuan
  benar-benar gagal. Warna teks di field tidak terbaca dari gambar, jadi diuji `StoredColorsContrastTest`.
- Kontras di dialog (35.2): sesaat setelah dialog terbuka, posisi elemen bisa masih dihitung dari sudut jendela dialog,
  bukan dari sudut layar, sehingga gambar bawaan ATF dibaca di sebelah teksnya. `StoredA11yValidator` membuat gambarnya
  sendiri sesuai posisi yang dilaporkan. Test `lowTextContrastInADialogFails` menjaganya.
- Pengecualian hanya di satu file, `A11yExceptions.kt`, lewat `setSuppressingResultMatcher` dengan matcher sempit per
  elemen (tag test + jenis pemeriksaan) dan komentar alasan yang merujuk keputusan desain. Tidak ada pemeriksaan yang
  dimatikan global.
- Cakupan layar dan dialog: onboarding (buat PIN, konfirmasi, tawaran sidik jari), kunci, daftar kosong, daftar, mode
  pilih, urutkan, popup "Lihat password", form tambah/edit, riwayat, Pengaturan, ganti PIN, pilihan waktu (bottom
  sheet), backup, import, dialog Batalkan import, dialog hapus vault, "Tentang Stored". Layar yang belum punya test
  layar mendapat satu test (`EmptyVaultScreen`, `BiometricOfferScreen`, layar "Tentang").
- `LargeFontTest`: setiap layar di atas dirender dengan `fontScale = 2f` di konfigurasi activity (bukan
  `DeviceConfigurationOverride.FontScale`, yang tidak sampai ke jendela dialog), lalu dikembalikan. Untuk setiap tombol
  aksi utama, test memanggil `performScrollTo()` bila perlu lalu `assertIsDisplayed()` dan memeriksa bahwa batasnya
  tidak terpotong oleh induknya. Teks panjang harus berada dalam wadah yang bisa digulir (REQ-35.2). Test juga gagal
  bila teks terpotong atau patah di tengah kata.
- Aturan yang sudah disetujui tetap diuji oleh test lama dan tidak boleh hilang saat test dipindah: field password
  tersembunyi tidak terbaca, popup tanpa live region, aksi kustom "Pindah ke atas"/"Pindah ke bawah" (REQ-35.4).
- `docs/accessibility-audit.md`: tabel per layar (urutan fokus, label, aksi kustom, pengumuman pesan, huruf 200%),
  diisi dari pemeriksaan manual TalkBack di perangkat acuan, dengan tanggal dan versi build (REQ-35.3). Temuan yang
  mengubah tampilan diusulkan dulu (REQ-35.5).

## 7. Konfigurasi rilis

### 7.1 Versi (ADR-44)

- Properti Gradle `stored.version`, berisi `X.Y.Z` atau nama branch rilis. CI mengisinya: dari tag `vX.Y.Z` di
  workflow rilis, dan dengan `release/X.Y` (dibangun sebagai `X.Y.0`) untuk build PR ke branch rilis. Tanpa properti (develop, mesin lokal):
  `0.0.0-dev`, `versionCode = 1`.
- `versionCode = major*10000 + minor*100 + patch`; minor dan patch wajib < 100, dicek saat konfigurasi. `1.0.0` →
  `10000`, lebih besar dari `v0.1.0` (versionCode 1) yang sudah ada.
- Workflow rilis gagal bila tag tidak cocok dengan pola atau commit tag tidak ada di `main`.

### 7.2 Penandatanganan (ADR-45)

- `signingConfigs.release` dibaca dari variabel lingkungan `STORED_KEYSTORE_FILE`, `STORED_KEYSTORE_PASSWORD`,
  `STORED_KEY_ALIAS`, `STORED_KEY_PASSWORD`, atau dari properti dengan nama yang sama di `~/.gradle/gradle.properties`
  (di luar repo). Bila salah satu kosong, `release` dibangun tanpa tanda tangan (REQ-36.1). `ReleaseSigning` di
  `buildSrc` menyebut nama yang kosong bila hanya sebagian terisi, dan menolak keystore di dalam repo.
- Kunci: RSA 4096, masa berlaku 30 tahun, dibuat pengguna dengan `keytool` (perintah di `docs/release.md`). Skema
  tanda tangan v2 dan v3; v1 dimatikan (minSdk 29). Sidik jari SHA-256 sertifikat di-commit ke
  `config/release/release-cert.sha256`.
- `.gitignore` sudah menolak `*.jks`, `*.keystore`, `.env*`; ditambah `keystore.properties` dan `*.p12`.
- Kehilangan keystore berarti tidak bisa merilis pembaruan yang bisa dipasang di atas versi lama; `docs/release.md`
  meminta dua salinan cadangan offline.

### 7.3 R8 dan artefak (ADR-46)

- R8 full mode sudah bawaan AGP 9; `gradle.properties` tidak boleh memuat `android.enableR8.fullMode=false`
  (diperiksa `checkForbiddenPatterns`). `proguard-rules.pro` ditinjau: setiap aturan keep punya komentar alasan
  (REQ-36.3).
- `dependenciesInfo { includeInApk = false; includeInBundle = false }` dan `vcsInfo.include = false`: blok metadata
  dependensi Google dan info VCS tidak dibutuhkan untuk APK di luar Play.
- `mapping.txt` dari `app/build/outputs/mapping/release/` dilampirkan ke GitHub Release draf dan disimpan sebagai
  artifact workflow 90 hari. Mapping hanya membuka nama kelas kode yang memang publik (usulan D3).

### 7.4 Workflow rilis

`.github/workflows/release.yml`, dipicu `push` tag `v*`:

1. Job `verify-tag`, tanpa secret: cek pola tag dan bahwa commit tag ada di `origin/main`, jadi tag yang salah tidak
   pernah meminta persetujuan.
2. Job `release` memakai GitHub Environment `release` dengan reviewer wajib = pemilik repo (usulan D2), jadi secret kunci hanya
   terbuka setelah disetujui manual.
3. Keystore dari secret `STORED_KEYSTORE_B64` didekode ke `$RUNNER_TEMP`, password dari secret lain.
4. `./gradlew check assembleRelease verifyReleaseArtifact -Pstored.version=X.Y.Z -Pstored.requireReleaseSignature=true`.
5. Hitung `sha256sum`, lalu `gh release create vX.Y.Z --draft` dengan `stored-X.Y.Z.apk`, `stored-X.Y.Z.apk.sha256`,
   dan `mapping-X.Y.Z.txt`. Keystore dihapus di langkah `always()`.

Pengguna menerbitkan draf secara manual setelah memeriksanya. Permission workflow: `contents: write` hanya di job ini.

### 7.5 `docs/release.md`

Langkah sesuai git-workflow.md: buat `release/X.Y` dari `main`; PR feature yang siap ke `release/X.Y`; QA (CI lengkap
+ Macrobenchmark + daftar periksa TalkBack); PR `release/X.Y` ke `main`; tag `vX.Y.0` di `main`; setujui job rilis;
periksa APK draf (`apksigner verify --print-certs`, sha256); terbitkan. Ditambah: membuat keystore, mengisi secret dan
Environment, mengaktifkan fitur keamanan repo, memperbarui `verification-metadata.xml`, cek advisory Gradle/AGP manual,
dan membuat ulang Baseline Profile.

## 8. Layar "Tentang Stored" (ADR-47)

- **Masuk:** bagian baru "Tentang" di bawah bagian "Data" di Pengaturan, satu baris "Tentang Stored" dengan chevron,
  memakai `SectionHeading`, `SettingsCard`, `SettingsRow` yang sudah ada. Route `settings/about` di graf vault.
- **Isi layar** (tanpa artboard, mengikuti gaya layar Pengaturan; usulan D5): top bar "Tentang Stored" dengan tombol
  kembali; kartu identitas (`StoredMark`, "Stored", "Versi 1.0.0 (10000)"); bagian "Lisensi pihak ketiga" berisi satu
  kartu per lisensi (Apache 2.0, MIT, BSD, dan seterusnya) dengan daftar library di bawahnya, dan baris "Lihat teks
  lisensi" yang membuka teks lengkap di layar yang sama (expand), dapat digulir.
- **Data:** `:app:generateLicenseNotices` membaca `releaseRuntimeClasspath` yang di-resolve, mencocokkan setiap modul
  dengan `config/licenses/licenses.txt` (pola grup/nama → id lisensi), lalu menulis aset `licenses/notices.txt`
  (`[id] Judul lisensi`, lalu satu baris `nama library` dan versinya; modul `-android`/`-jvm` dan BOM tidak diulang). Teks lengkap ada di `config/licenses/texts/<id>.txt`
  (termasuk pemberitahuan hak cipta Bouncy Castle dan SQLCipher) dan disalin ke aset. Build gagal bila ada modul
  runtime tanpa lisensi yang terdaftar, jadi dependensi baru tidak bisa lupa dicantumkan.
- **State UI:** `Loading` (membaca aset di `Dispatchers.IO`), `Ready(version, groups)`. Tidak ada data vault di layar
  ini. Teks UI: "Tentang", "Tentang Stored", "Versi %1$s (%2$d)", "Lisensi pihak ketiga", "Lihat teks lisensi",
  "Sembunyikan teks lisensi".
- Aksesibilitas: judul bagian sebagai heading, baris expand memakai `Role.Button` dan state "diperluas/diciutkan".

## 9. Keputusan teknis (ADR)

### ADR-33 Modul `:benchmark` terpisah
- **Konteks:** tech.md meminta satu modul `:app`, tetapi Macrobenchmark harus berjalan di proses lain dari modul
  `com.android.test`.
- **Pilihan:** satu modul `:benchmark` tanpa kode produksi; plugin `androidx.baselineprofile` di kedua modul.
- **Alasan:** satu-satunya cara resmi memenuhi tech.md "Wajib: ... Baseline Profile, Macrobenchmark"; disetujui di usulan 1.
- **Konsekuensi:** `settings.gradle.kts` memuat `:benchmark`; detekt dan ktlint dikonfigurasi juga untuk modul itu.
  Kompatibilitas plugin Baseline Profile 1.5.0 dengan AGP 9.5.3 belum terbukti; task pertama membuktikannya. Bila gagal,
  jalan cadangan: `BaselineProfileRule` tetap dipakai, profil disalin ke `app/src/main/baseline-prof.txt` (didukung AGP
  tanpa plugin) lewat task salin kecil, dan `benchmark` build type lama dipertahankan.

### ADR-34 Profil di-commit, dibuat di perangkat acuan
- **Konteks:** profil harus bisa dibuat ulang satu perintah dan bukan suntingan tangan (REQ-32.3).
- **Pilihan:** `generateBaselineProfile` dengan perangkat terhubung; output plugin di-commit apa adanya.
- **Alasan:** Gradle Managed Device butuh image emulator besar di Windows dan tidak mewakili perangkat acuan.
- **Konsekuensi:** profil dibuat ulang saat jalur utama berubah dan sebelum rilis (`docs/release.md`).

### ADR-35 Data uji lewat import file contoh
- **Konteks:** benchmark butuh vault 1.000 entri dan entri 50 versi tanpa pintu belakang di release (REQ-33.8).
- **Pilihan:** `:app:writeBenchmarkFixture` (JavaExec di classpath test JVM `:app`) memakai `PayloadCodec` dan
  `BackupContainer` produksi untuk menulis `benchmark/src/main/assets/bench-vault.stored` secara deterministik (seed
  tetap, data palsu, password contoh yang juga ada di modul benchmark). Test JVM `BenchmarkFixtureTest` membuka file
  yang di-commit dan mencocokkan jumlah entri dan versi, agar perubahan format tidak diam-diam merusak fixture.
  `VaultFixture` membuat vault lewat UI onboarding (PIN palsu), mendorong file ke `/sdcard/Download/` lewat
  `UiAutomation.executeShellCommandRw` (`cat >`), lalu import lewat Pengaturan → "Import backup" → DocumentsUI.
- **Alasan:** usulan 2 yang disetujui; build yang diukur sama dengan release.
- **Konsekuensi:** helper DocumentsUI mencari file menurut nama (`By.text`) dan bisa perlu penyesuaian per versi
  DocumentsUI; file contoh dihapus dari `Download` di akhir. Argon2id file contoh memakai minimum (64 MiB, t = 3) agar
  setup tidak lama.

### ADR-36 Metrik dan ambang
- **Konteks:** target tech.md perlu definisi terukur yang sama setiap kali.
- **Pilihan:** tabel 3.3; frame: p95 `frameOverrunMs` ≤ 0 dan p99 `frameDurationCpuMs` < 16 ms (usulan 3); unlock
  memakai `UnlockToFrameMetric` kustom.
- **Alasan:** definisi unlock sama dengan catatan perf manual, jadi angkanya bisa dibandingkan.
- **Konsekuensi:** `TraceMetric` berlabel eksperimental; bila API-nya berubah di versi Macrobenchmark berikutnya, metrik
  ini ikut disesuaikan.

### ADR-37 Ringkasan hasil otomatis
- **Konteks:** REQ-33.6 meminta median, p90, min-maks, perangkat, Android, commit.
- **Pilihan:** task Gradle `summarizeBenchmarks` membaca JSON Macrobenchmark (p90 dihitung dari `runs`).
- **Konsekuensi:** format catatan perf baru sedikit berbeda dari catatan manual sebelumnya; catatan lama tidak diubah.

### ADR-38 Pemeriksaan artefak di APK jadi
- **Konteks:** manifest sumber bisa berbeda dari APK akhir (merger, R8, plugin).
- **Pilihan:** `verifyReleaseArtifact` membaca APK dengan `aapt2`, `dexdump`, `apksigner` dari build-tools SDK.
- **Konsekuensi:** CI perlu build-tools (sudah ada di runner). `verifyReleaseNoLog` digabung ke task ini dan tetap
  tersedia sebagai alias agar perintah di CLAUDE.md tetap jalan.

### ADR-39 Daftar dependensi terlarang di file konfigurasi
- **Pilihan:** pola grup/modul di `config/security/banned-dependencies.txt`, diperiksa pada classpath yang di-resolve.
- **Alasan:** mencakup transitif; menambah larangan tidak perlu mengubah kode build.

### ADR-40 Inventaris window dari kode
- **Konteks:** REQ-34.4 meminta daftar window dari kode, bukan daftar tangan.
- **Pilihan:** pindai pemanggilan wrapper aman di `src/main` saat build; test instrumented wajib punya katalog yang
  mencakup semuanya, lalu memeriksa `FLAG_SECURE` di setiap root view lewat `WindowInspector`.
- **Konsekuensi:** pemindaian berbasis teks, bukan AST; wrapper yang dipanggil lewat alias akan terlewat, jadi wrapper
  hanya boleh dipanggil dengan nama aslinya (dicek oleh task yang sama: alias import wrapper ditolak).

### ADR-41 Penanda rahasia palsu
- **Pilihan:** nilai unik yang tidak mungkin muncul kebetulan, dilacak di saved state (lewat `Parcel`), logcat,
  notifikasi, dan nama file.
- **Alasan:** bukti positif untuk security.md "tidak ada rahasia atau title entri di log mana pun" dan saved state
  yang bisa ditulis sistem ke disk.
- **Konsekuensi:** test hanya melihat jalur yang dijalankannya; jalur lain tetap dijaga detekt dan review.

### ADR-42 Alat pemindaian keamanan
- **Pilihan:** usulan 9 yang disetujui: Dependency Review + OWASP Dependency-Check, Gradle dependency verification,
  CodeQL `java-kotlin` manual build, gitleaks.
- **Alasan:** semua gratis untuk repo publik, berjalan hanya di CI, tidak menambah dependensi aplikasi.
- **Konsekuensi:** Dependency-Check sering memberi positif palsu untuk artefak Android; setiap pengecualian wajib punya
  alasan dan tanggal tinjau. Dependency verification menambah langkah di setiap kenaikan versi. CodeQL tidak mendukung
  `build-mode: none` untuk Kotlin, jadi job ini membangun `assembleDebug` (sekitar beberapa menit tambahan per PR).

### ADR-43 Pemeriksaan aksesibilitas di semua Compose UI test
- **Pilihan:** `ui-test-junit4-accessibility` + `enableAccessibilityChecks()` lewat satu helper; huruf 200% lewat
  `fontScale` di konfigurasi activity (lihat bagian 6).
- **Konsekuensi:** test lama bisa gagal karena temuan nyata; perbaikan yang tidak mengubah tampilan dikerjakan di spec
  ini, sisanya diusulkan (REQ-35.5). ATF tidak menggantikan pemeriksaan TalkBack manual.

### ADR-44 Versi dari tag atau branch rilis
- **Pilihan:** properti `stored.version` diisi CI; rumus `versionCode` dari usulan 5.
- **Alasan:** git-workflow.md: versionName mengikuti tag, tag hanya di `main`. Tanpa menjalankan `git` dari Gradle,
  sehingga configuration cache tetap aman.

### ADR-45 Kunci rilis di luar repo, dibuka lewat Environment
- **Pilihan:** env/`~/.gradle/gradle.properties` lokal; di CI secret milik Environment `release` dengan reviewer wajib.
- **Alasan:** usulan 4; mencegah tag yang dibuat tanpa sengaja langsung memakai kunci.

### ADR-46 R8 full mode, tanpa metadata tambahan, mapping disimpan
- Lihat 7.3. **Konsekuensi:** stack trace dari pengguna (tanpa crash reporting) hanya bisa dibaca dengan mapping
  versi yang sama, jadi mapping wajib tersimpan per rilis.

### ADR-47 Lisensi dari classpath, bukan library lisensi
- **Pilihan:** task Gradle kecil + file konfigurasi, tanpa plugin lisensi pihak ketiga (OSS Licenses Plugin butuh Play
  services).
- **Alasan:** REQ-NF.17 (tidak ada dependensi runtime baru) dan build gagal bila lisensi dependensi baru belum tercatat.

### ADR-48 Macrobenchmark di emulator, bukan di HP acuan
- **Konteks:** saat task 33.1 (2026-12-26), `Usf_Hiber` (Transsion) di HP acuan Infinix Note 50 membekukan proses APK
  `:benchmark` (uid sendiri, tanpa window) sekitar 1 detik setelah Perfetto mulai, sehingga iterasi pertama tidak
  pernah selesai. Tidak berhasil: `stay_on_while_plugged_in`, whitelist deviceidle, standby bucket, broadcast ke
  receiver APK benchmark, setelan baterai "tanpa batasan", membuka Stored di depan, dan foreground service dengan
  notifikasi. Tanpa root, pembekuan ini tidak bisa dimatikan.
- **Pilihan:** Macrobenchmark dan pembuatan Baseline Profile dijalankan di emulator AVD `Pixel_10` (API 37,
  x86_64) dengan `-e androidx.benchmark.suppressErrors EMULATOR`. Disetujui pengguna 2026-12-26.
- **Alasan:** emulator tidak punya pembeku vendor, jadi benchmark dan generator berjalan sampai selesai; profil
  berisi kelas dan method yang dipakai jalur utama, bukan waktu, sehingga tetap berlaku di HP.
- **Konsekuensi:** angka Macrobenchmark diberi label "emulator, bukan HP acuan" dan tidak dipakai untuk menyatakan
  target REQ-NF.15 tercapai di HP; angka HP tetap diambil dengan cara ukur manual yang sudah ada di `docs/perf/`.
  Bagian 3.2, ADR-34 dan task 33.3 sampai 33.5 yang menyebut HP acuan untuk Macrobenchmark dibaca sebagai emulator.
  Dinilai ulang bila tersedia HP uji tanpa pembeku vendor.
- **Catatan (task 33.3, 2026-12-28):** cold start berulang di emulator API 37 bisa meninggalkan window splash sistem di
  atas Stored; PIN pad lalu membuang semua sentuhan, sesuai REQ-7.3. Skenario yang mengetuk UI memakai rule
  `WindowAnimationsOff`, yang mematikan animasi window sistem selama test dan mengembalikannya sesudahnya.

### ADR-49 Biaya Argon2id PIN dinaikkan setelah unlock yang terlalu cepat
- **Konteks:** temuan audit T1. Vault yang dibuat saat perangkat sibuk mendapat biaya di bawah target 300-500 ms
  (REQ-5.5), dan biaya itu menetap sampai PIN diganti. Terukur di HP acuan: 190-230 ms.
- **Pilihan:** bila Argon2id pada unlock PIN yang benar selesai di bawah 300 ms, `SessionManager` mengkalibrasi ulang 2
  detik setelah vault terbuka, lalu membungkus ulang VK dengan PIN yang sama, salt baru, dan biaya baru. Disetujui
  pengguna 2026-12-29.
- **Pengaman:** biaya tidak pernah diturunkan. Blob baru dibuka sekali sebelum menggantikan yang lama, dan `keys.json`
  ditulis atomik. Lock, hapus vault, atau ganti PIN di tengah jalan membatalkan penulisan.
- **Konsekuensi:** salinan PIN tetap di memori beberapa detik setelah unlock, sampai selesai atau vault terkunci. Unlock
  yang memicunya memakai CPU beberapa detik. Vault yang hanya dibuka dengan sidik jari tidak diperbaiki sampai PIN
  dipakai lagi. Perangkat yang sudah di batas atas (64 MiB, `t = 10`) tidak dikalibrasi ulang.

## 10. Strategi testing

| Yang diuji | Jenis | REQ |
| --- | --- | --- |
| `BaselineProfileGenerator` menjalani semua langkah jalur utama | Macrobenchmark (perangkat acuan, manual) | REQ-32.1, REQ-32.4 |
| APK release memuat `baseline.prof`/`.profm` | `verifyReleaseArtifact` (CI) | REQ-32.2 |
| Benchmark startup, unlock, scroll, copy, history, backup | Macrobenchmark (manual) + `docs/perf` | REQ-33.1 sampai REQ-33.7, REQ-NF.15 |
| Fixture `.stored` terbuka dan berisi 1.001 entri, 5.050 versi | JVM | REQ-33.8 |
| `summarizeBenchmarks`: median, p90, min-maks dari JSON contoh | JVM (test task Gradle dengan JSON contoh) | REQ-33.6 |
| Manifest APK, `Log`, permission, ekspor, profileable, tanda tangan (APK contoh yang sengaja salah ikut diuji) | Task Gradle + test fungsional task | REQ-34.2, REQ-36.1 |
| Dependensi terlarang, termasuk transitif (proyek contoh dengan dependensi terlarang) | Test fungsional task | REQ-34.3 |
| `FLAG_SECURE` setiap window dari inventaris | Instrumented | REQ-34.4 |
| Penanda rahasia tidak muncul di saved state, logcat, notifikasi, nama file | Instrumented | REQ-34.5 |
| Durasi `stored.unlock.pinKdf` di perangkat acuan dan emulator API 29 | Macrobenchmark (manual) | REQ-34.6 |
| Dependency Review, Dependency-Check, CodeQL, gitleaks hijau; verification metadata menolak checksum salah | CI (`security.yml`) + percobaan sekali dengan checksum dirusak | REQ-34.8 sampai REQ-34.11 |
| ATF di semua Compose UI test; huruf 200% per layar | Compose UI test | REQ-35.1, REQ-35.2, REQ-35.4 |
| Daftar periksa TalkBack | Manual, `docs/accessibility-audit.md` | REQ-35.3 |
| Rumus `versionCode`, validasi `stored.version` | JVM (fungsi murni di `buildSrc`/skrip yang dapat diuji) | REQ-36.2 |
| `generateLicenseNotices` gagal untuk modul tanpa lisensi; layar "Tentang" menampilkan versi dan lisensi | Test fungsional task + Compose UI test | REQ-36.6 |
| Workflow rilis: tag uji `v0.0.1-test` di fork/branch uji tanpa secret menghasilkan kegagalan tanda tangan yang jelas | Manual sekali, dicatat di `docs/release.md` | REQ-36.4 |

Logika task Gradle yang lebih dari beberapa baris (versi, lisensi, inventaris window, ringkasan benchmark, pemeriksaan
manifest APK) dipindah ke `buildSrc` sebagai fungsi Kotlin murni agar bisa di-unit-test dengan JUnit.

## 11. Batasan yang tidak bisa dijamin

- Angka Macrobenchmark berlaku untuk perangkat acuan; perangkat kelas bawah hanya diperkirakan lewat emulator API 29.
- Macrobenchmark tidak berjalan di CI, jadi penurunan performa hanya ketahuan saat benchmark dijalankan manual
  (minimal sebelum setiap rilis, tercatat di `docs/release.md`).
- Pemindaian kerentanan hanya menemukan kerentanan yang sudah dipublikasikan dan dicocokkan dengan benar ke artefak;
  kerentanan baru di Bouncy Castle, SQLCipher, atau AndroidX bisa ada sebelum terdaftar.
- gitleaks dan secret scanning berbasis pola; rahasia berformat tidak dikenal bisa lolos.
- ATF tidak menangkap semua masalah aksesibilitas (urutan fokus, makna label); karena itu ada pemeriksaan TalkBack manual.
- `SecretLeakTest` hanya mencakup jalur yang dijalankannya.
- Keamanan rilis bergantung pada keystore yang disimpan pengguna; GitHub Actions secrets dan reviewer Environment
  adalah batas kepercayaan.
- Batasan keamanan dari spec 1 sampai 4 tetap berlaku dan dikumpulkan di `docs/security-audit.md`.

## 12. Struktur file baru

```
benchmark/                         modul com.android.test
  src/main/java/.../benchmark/     BaselineProfileGenerator, *Benchmark, VaultFixture, StoredUi, UnlockToFrameMetric
  src/main/assets/bench-vault.stored
buildSrc/                          VersionScheme, ApkManifestCheck, LicenseNotices, SecureWindowInventory, BenchmarkSummary (+ test)
config/security/                   banned-dependencies.txt, dependency-check-suppressions.xml
config/licenses/                   licenses.txt, texts/*.txt
config/release/                    release-cert.sha256
gradle/                            verification-metadata.xml, verification-keyring.keys
app/src/release/generated/baselineProfiles/   baseline-prof.txt, startup-prof.txt
app/src/main/java/.../ui/about/    AboutScreen, AboutViewModel, LicenseNotices (parser aset)
app/src/androidTest/...            storedComposeRule, A11yExceptions, LargeFontTest, SecureWindowCoverageTest, SecretLeakTest
.github/workflows/                 security.yml, release.yml (ci.yml diubah)
.gitleaks.toml
docs/                              security-audit.md, accessibility-audit.md, release.md, perf/<tanggal>-macrobenchmark.md
```

## 13. Versi library, alat, dan sumber

Dicek 23 Des 2026. Versi dicek ulang saat task yang memakainya dimulai.

| Library / alat | Versi | Dipakai untuk | Sumber |
| --- | --- | --- | --- |
| `androidx.benchmark:benchmark-macro-junit4` | 1.5.0 | Macrobenchmark, `BaselineProfileRule` | https://developer.android.com/jetpack/androidx/releases/benchmark |
| Plugin `androidx.baselineprofile` | 1.5.0 | Pembuatan dan pemasangan profil | https://mvnrepository.com/artifact/androidx.baselineprofile/androidx.baselineprofile.gradle.plugin |
| `androidx.profileinstaller:profileinstaller` | 1.4.1 | Memasang profil di luar Play (runtime) | https://developer.android.com/jetpack/androidx/releases/profileinstaller |
| `androidx.test.uiautomator:uiautomator` | 2.4.1 | Skenario benchmark | https://developer.android.com/jetpack/androidx/releases/test-uiautomator |
| `androidx.compose.ui:ui-test-junit4-accessibility` | dari Compose BOM 2026.12.00 | Pemeriksaan ATF | https://developer.android.com/develop/ui/compose/accessibility/testing |
| Plugin `org.owasp.dependencycheck` | 13.1.0 | Pemindaian CVE | https://plugins.gradle.org/plugin/org.owasp.dependencycheck |
| `actions/dependency-review-action` | v5 (5.0.1) | Advisory dependensi di PR | https://github.com/actions/dependency-review-action/releases |
| `gradle/actions/dependency-submission`, `wrapper-validation` | v6 (6.5.0) | Graf dependensi Gradle, validasi wrapper | https://github.com/gradle/actions/releases |
| `github/codeql-action` | v4 | Analisis statis Kotlin | https://github.com/github/codeql-action |
| `gitleaks/gitleaks-action` | v3 (gitleaks 8.30.1) | Rahasia ter-commit | https://github.com/gitleaks/gitleaks-action/releases |
| Gradle dependency verification | bawaan Gradle 9.9.4 | Integritas artefak | https://docs.gradle.org/current/userguide/dependency_verification.html |
| `apksigner`, `aapt2`, `dexdump` | build-tools SDK yang sudah dipakai | Pemeriksaan artefak | https://developer.android.com/tools/apksigner |

## 14. Usulan untuk diputuskan (diterima)

Design disetujui pengguna pada 23 Des 2026; usulan D1 sampai D6 diterima apa adanya.

- **D1. Hapus build type `benchmark` lama** dan pakai `benchmarkRelease` dari plugin (mengubah asumsi 4). Alternatif:
  pertahankan keduanya.
- **D2. Environment `release` dengan reviewer wajib** (Anda) untuk job rilis. Alternatif: secret repo biasa tanpa
  persetujuan manual.
- **D3. `mapping.txt` dilampirkan ke GitHub Release** (publik setelah draf diterbitkan). Alternatif: hanya artifact
  workflow 90 hari plus salinan yang Anda simpan sendiri.
- **D4. `android.widget.Toast` ditambahkan ke import terlarang** di `src/main`.
- **D5. Layar "Tentang Stored" tanpa artboard**, mengikuti gaya Pengaturan seperti bagian 8. Alternatif: Anda
  menyediakan artboard dulu, task layar ini menunggu.
- **D6. Secret yang perlu Anda buat:** `NVD_API_KEY` (registrasi gratis di nvd.nist.gov), dan saat rilis
  `STORED_KEYSTORE_B64`, `STORED_KEYSTORE_PASSWORD`, `STORED_KEY_ALIAS`, `STORED_KEY_PASSWORD`. Juga mengaktifkan
  Dependabot alerts, secret scanning + push protection, dan code scanning di pengaturan repo.
