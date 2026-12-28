# Tasks: hardening-release (spec 5 dari 5)

Status: **disetujui** (review 23 Des 2026)
Requirements: [requirements.md](requirements.md) (disetujui) · Design: [design.md](design.md) (disetujui)

## Aturan

- Setiap task maksimal sekitar setengah hari kerja dan membawa test atau pemeriksaannya sendiri. Tidak ada task
  "tulis semua test di akhir".
- Kerjakan berurutan, kecuali dengan skill `parallel-tasks`. Satu task per langkah: jalankan test, laporkan hasil,
  tunggu persetujuan sebelum commit, push, atau PR.
- Setiap kelompok = satu tiket = satu feature branch (git-workflow.md). Nomor tiket berurutan; STR-32 dipakai spec ini,
  STR-33 sampai STR-37 dipesan untuk kelompok di bawah. Branch dibuat dari `develop`, seperti spec sebelumnya.
  Kelompok dikerjakan menurut urutan di file ini; STR-37 terakhir karena metadata verifikasi dependensi dibuat setelah
  semua dependensi baru masuk.
- Task dicentang di `tasks.md` dalam commit task itu sendiri.
- Task selesai bila: acceptance criteria REQ terkait lulus test atau pemeriksaannya, `./gradlew check assembleDebug`
  lulus, tidak ada PIN, password, kunci, atau judul entri di log, layar baru dicek (label TalkBack, target 48 dp, dialog
  lewat wrapper aman), dan file ini diperbarui.
- Versi library dan alat dicek ulang ke rilis stabil terbaru saat task yang memakainya dimulai, dicatat di
  `gradle/libs.versions.toml` dan design.md bagian 13.
- Logika task Gradle yang lebih dari beberapa baris ditulis sebagai fungsi Kotlin murni di `buildSrc` dengan unit test.
- HP acuan: test instrumented dan Macrobenchmark dijalankan lepas dari adb dengan penjaga yang membuka ulang aplikasi
  saat dibekukan sistem. Layar HP tidak boleh dimatikan atau dikunci: `AutoLockObserverDeviceTest` dikecualikan,
  tidak ada `KEYCODE_SLEEP`/`KEYCODE_POWER`, `stay_on_while_plugged_in` dinyalakan selama jalan lalu dikembalikan.
  Otomasi UI hanya menyentuh Stored dan DocumentsUI.
- Macrobenchmark dan Baseline Profile dijalankan di emulator AVD `Pixel_10` (ADR-48), karena `Usf_Hiber` di HP acuan
  membekukan proses benchmark. Di task 33.x, "HP acuan" untuk Macrobenchmark berarti emulator ini.
- Temuan audit (keamanan, performa, aksesibilitas) yang mengubah keputusan atau tampilan yang disetujui dilaporkan
  dulu, tidak diperbaiki diam-diam (REQ-33.7, REQ-34.7, REQ-35.5).

Legenda: `[ ]` belum, `[x]` selesai.

## STR-33 Benchmark dan Baseline Profile · `feature/STR-33-benchmark`

- [x] **33.1 Modul `:benchmark` dan startup benchmark.** Buktikan dulu plugin `androidx.baselineprofile` 1.5.0 jalan dengan AGP 9.5.3; bila tidak, pakai jalan cadangan ADR-33 dan laporkan. Tambah `:benchmark` (`com.android.test`, `targetProjectPath = ":app"`, detekt dan ktlint ikut), plugin Baseline Profile di kedua modul, `androidx.profileinstaller` di `:app`, uiautomator; hapus build type `benchmark` lama (D1) dan perbarui catatan cara ukur yang merujuknya; `StartupBenchmark` (COLD, `CompilationMode.None` dan `Partial(BaselineProfileMode.Require)`, `StartupTimingMetric`, 10 iterasi); CI `ci.yml` membangun `:benchmark:assemble`. Pemeriksaan: `check assembleDebug :benchmark:assemble` lulus; `StartupBenchmark` jalan di HP acuan (diganti emulator, ADR-48); manifest release tetap tanpa `profileable`. _REQ-33.1, REQ-NF.17, ADR-33_
- [x] **33.2 File vault contoh dan `VaultFixture`.** `:app:writeBenchmarkFixture` (JavaExec di classpath test JVM, `PayloadCodec` dan `BackupContainer` produksi, seed tetap, 1.000 entri × 5 versi + 1 entri 50 versi, data palsu, Argon2id minimum) menulis `benchmark/src/main/assets/bench-vault.stored`; `BenchmarkFixtureTest` (JVM) membuka file yang di-commit dan mencocokkan 1.001 entri dan 5.050 versi. `StoredUi` (helper UiAutomator, cek paket foreground sebelum setiap aksi) dan `VaultFixture`: onboarding dengan PIN palsu, dorong file ke `/sdcard/Download/` lewat `executeShellCommandRw`, import lewat Pengaturan dan DocumentsUI, hapus file di akhir. Pemeriksaan: test JVM lulus; skenario setup jalan di HP acuan dan daftar berisi 1.001 entri. _REQ-33.8, REQ-32.4, ADR-35_
- [x] **33.3 Baseline Profile.** `BaselineProfileGenerator` dengan skenario REQ-32.1 (cold start dengan `includeInStartupProfile`, unlock, gulir, salin, popup "Lihat password", form edit, riwayat) memakai `VaultFixture`; jalankan `./gradlew :app:generateBaselineProfile` di HP acuan dan commit `baseline-prof.txt` dan `startup-prof.txt` apa adanya. Pemeriksaan: APK release memuat `assets/dexopt/baseline.prof` dan `.profm`; `StartupBenchmark` dengan dan tanpa profil dibandingkan dan dilaporkan. _REQ-32.1 sampai REQ-32.4, REQ-33.1, ADR-34_
- [ ] **33.4 Benchmark unlock, gulir, salin, riwayat.** `UnlockToFrameMetric` (`TraceMetric` kustom, definisi design.md 3.3); `UnlockBenchmark` (`stored.unlock.pinKdf`, `stored.unlock.open`, unlock sampai frame), `ScrollBenchmark` (`FrameTimingMetric`, 1.000 entri), `CopyBenchmark` (`stored.copy`), `HistoryBenchmark` (`stored.history`, entri 50 versi), masing-masing 10 iterasi. Pemeriksaan: semua jalan di HP acuan; angka unlock sebanding dengan catatan perf 21 Des 2026. _REQ-33.2 sampai REQ-33.4, ADR-36_
- [ ] **33.5 Benchmark backup dan ringkasan hasil.** `BackupBenchmark` (export, buka, import; section luar dan Argon2id); buat `buildSrc` dengan `BenchmarkSummary` (median, p90 dari `runs`, min-maks; unit test dengan JSON contoh) dan task `:benchmark:summarizeBenchmarks`; jalankan semua benchmark di HP acuan dan `UnlockBenchmark` di emulator API 29 (dicatat sebagai perkiraan), tulis `docs/perf/<tanggal>-macrobenchmark.md` dengan target dan status. Target yang tidak tercapai atau KDF di luar 300-500 ms dilaporkan sebagai temuan dengan trace-nya. _REQ-33.5 sampai REQ-33.7, REQ-34.6, REQ-NF.15, ADR-37_

## STR-34 Audit keamanan · `feature/STR-34-security-audit`

- [ ] **34.1 Pemeriksaan artefak release.** `ApkManifestCheck` di `buildSrc` (aturan design.md 4.2 atas output `aapt2 dump xmltree`) dengan unit test untuk setiap aturan (manifest contoh yang lolos dan yang melanggar: debuggable, profileable shell, setiap permission jaringan, allowBackup, aturan backup, komponen diekspor); task `:app:verifyReleaseArtifact` (manifest APK, `Log` lewat dexdump, profil ada, tanda tangan bila ada; sertifikat debug selalu gagal; `-Pstored.requireReleaseSignature=true` mewajibkan tanda tangan); `verifyReleaseNoLog` jadi alias; `dependenciesInfo` dan `vcsInfo` dimatikan; `checkForbiddenPatterns` menolak `android.enableR8.fullMode=false`; tinjau `proguard-rules.pro` dan beri alasan setiap keep. CI `ci.yml` menjalankan `verifyReleaseArtifact`. Pemeriksaan: unit test lulus; task lulus untuk APK release saat ini. _REQ-34.2, REQ-32.2, REQ-36.3, ADR-38, ADR-46_
- [ ] **34.2 Dependensi terlarang dan larangan Toast.** `config/security/banned-dependencies.txt` (design.md 4.3), `BannedDependencies` di `buildSrc` dengan unit test (cocok grup, grup+nama, awalan, transitif), task `:app:checkBannedDependencies` atas `releaseRuntimeClasspath` yang di-resolve, bagian dari `check`; `android.widget.Toast` ditambahkan ke `ForbiddenImport` detekt untuk `src/main` (D4). Pemeriksaan: unit test lulus; task lulus untuk proyek saat ini dan gagal dengan pesan jelas saat dependensi terlarang ditambahkan sementara secara lokal. _REQ-34.3, ADR-39_
- [ ] **34.3 `FLAG_SECURE` di setiap window.** `SecureWindowInventory` di `buildSrc` (pindai pemanggilan empat wrapper aman di `src/main`, tolak alias import wrapper) dengan unit test; task `:app:generateSecureWindowInventory` menulis `secure-windows.txt` ke aset androidTest; `SecureWindowCoverageTest` (instrumented) dengan katalog semua window: gagal bila inventaris memuat window yang tidak ada di katalog, lalu memeriksa `FLAG_SECURE` di setiap root view `WindowInspector.getGlobalWindowViews()` milik proses, termasuk activity utama. Pemeriksaan: test instrumented lulus di HP acuan; menambah pemanggilan wrapper baru tanpa katalog membuat test gagal. _REQ-34.4, REQ-7.1, REQ-7.2, ADR-40_
- [ ] **34.4 Rahasia tidak bocor.** `SecretLeakTest` (instrumented, `MainActivity` dengan vault test): penanda palsu untuk PIN, password, judul, username, URL, password backup; alur buat, salin, lihat password, edit, riwayat, backup, buka, import; setelah setiap layar `recreate()` dan cari penanda di `Bundle` saved state (lewat `Parcel`, UTF-8 dan UTF-16), `logcat -d`, notifikasi aktif, dan nama file di `filesDir`, `cacheDir`, `noBackupFilesDir`. Temuan dicatat dan dilaporkan sebelum diperbaiki. Pemeriksaan: test lulus di HP acuan, atau temuan dilaporkan. _REQ-34.5, REQ-34.7, ADR-41_
- [ ] **34.5 `docs/security-audit.md`.** Peta setiap butir security.md (model ancaman 1-6, hierarki kunci, enkripsi, PIN, sesi, anti-capture, popup, clipboard, format backup, import, manifest dan build) ke test, task Gradle, atau pemeriksaan CI yang membuktikannya; bagian "Batasan" dari security.md dan bagian 8 design.md spec 1-5; bagian "Temuan" dengan tingkat, usulan, dan keputusan. Pemeriksaan: setiap bukti yang dirujuk ada di repo (nama kelas dan task dicek dengan grep). _REQ-34.1, REQ-34.7_

## STR-35 Audit aksesibilitas · `feature/STR-35-accessibility`

- [ ] **35.1 Pemeriksaan ATF di semua Compose UI test.** Dependensi test `ui-test-junit4-accessibility` (dari BOM); helper `storedComposeRule()` dan `storedAndroidComposeRule()` dengan `enableAccessibilityChecks()`; semua Compose UI test yang ada dipindah ke helper; `A11yExceptions.kt` untuk pengecualian sempit beralasan. Perbaiki temuan yang tidak mengubah tampilan; temuan yang mengubah tampilan dilaporkan. Pemeriksaan: semua test instrumented lulus di HP acuan; test lama untuk field password tersembunyi, popup tanpa live region, dan aksi "Pindah ke atas"/"Pindah ke bawah" tetap ada dan lulus. _REQ-35.1, REQ-35.4, REQ-35.5, ADR-43_
- [ ] **35.2 Layar tanpa test dan huruf 200%.** Test layar untuk `EmptyVaultScreen` dan `BiometricOfferScreen` (dengan pemeriksaan ATF); `LargeFontTest` dengan `DeviceConfigurationOverride.FontScale(2f)` untuk setiap layar dan dialog di design.md bagian 6: setiap tombol aksi utama bisa dijangkau (`performScrollTo`) dan tampil utuh, teks panjang dalam wadah yang bisa digulir. Pemeriksaan: test lulus di HP acuan, atau temuan dilaporkan. _REQ-35.1, REQ-35.2, REQ-35.5_
- [ ] **35.3 Daftar periksa TalkBack.** `docs/accessibility-audit.md`: tabel per layar v1 (urutan fokus, label, aksi kustom, pengumuman pesan, huruf 200%) diisi dari pemeriksaan manual TalkBack di HP acuan bersama pengguna, dengan tanggal dan versi build; temuan dicatat dengan usulan. Pemeriksaan: setiap layar di design.md bagian 6 punya baris yang terisi. _REQ-35.3, REQ-35.5_

## STR-36 Konfigurasi rilis · `feature/STR-36-release-config`

- [ ] **36.1 Skema versi.** `VersionScheme` di `buildSrc` (parse `X.Y.Z`, minor dan patch < 100, `versionCode = major*10000 + minor*100 + patch`, default `0.0.0-dev` dan 1, nama branch `release/X.Y` → `X.Y.0`) dengan unit test; `:app` membaca properti `stored.version`; `ci.yml` mengisinya dari branch dasar untuk PR ke `release/*`. Pemeriksaan: unit test lulus; `assembleRelease -Pstored.version=1.0.0` menghasilkan versionName `1.0.0` dan versionCode 10000 (dicek dengan `aapt2 dump badging`). _REQ-36.2, ADR-44_
- [ ] **36.2 Penandatanganan dari luar repo.** `signingConfigs.release` dari variabel lingkungan atau `~/.gradle/gradle.properties` (`STORED_KEYSTORE_FILE`, `STORED_KEYSTORE_PASSWORD`, `STORED_KEY_ALIAS`, `STORED_KEY_PASSWORD`); tanpa nilai → APK tidak bertanda tangan; skema v2 dan v3, v1 mati; `.gitignore` ditambah `keystore.properties` dan `*.p12`; `config/release/release-cert.sha256`. Pemeriksaan: dengan keystore uji sementara di luar repo, `verifyReleaseArtifact -Pstored.requireReleaseSignature=true` gagal untuk sertifikat yang tidak cocok dan lulus setelah sidik jarinya dipasang sementara; tanpa keystore, build lulus dengan peringatan. Sidik jari kunci rilis asli diisi saat pengguna membuat keystore (36.5). _REQ-36.1, REQ-34.2, ADR-45_
- [ ] **36.3 Daftar lisensi dari classpath.** `config/licenses/licenses.txt` dan `config/licenses/texts/*.txt` (termasuk pemberitahuan hak cipta Bouncy Castle dan SQLCipher); `LicenseNotices` di `buildSrc` dengan unit test (cocok pola, modul tanpa lisensi gagal, format keluaran); task `:app:generateLicenseNotices` menulis aset `licenses/notices.txt` dan teks lisensi untuk varian release dan debug. Pemeriksaan: unit test lulus; task gagal saat dependensi tanpa lisensi ditambahkan sementara secara lokal. _REQ-36.6, ADR-47_
- [ ] **36.4 Layar "Tentang Stored".** Bagian "Tentang" dan baris "Tentang Stored" di Pengaturan; route `settings/about`; `AboutScreen` + `AboutViewModel` sesuai design.md bagian 8 (versi, kartu per lisensi, "Lihat teks lisensi"/"Sembunyikan teks lisensi"). Test Compose UI dengan pemeriksaan ATF dan huruf 200%: baris membuka layar, versi tampil, setiap lisensi punya library dan teksnya, expand dan ciut, heading dan peran dibaca TalkBack. _REQ-36.6, REQ-35.1, REQ-35.2_
- [ ] **36.5 Workflow rilis dan `docs/release.md`.** `.github/workflows/release.yml` sesuai design.md 7.4 (tag `v*`, cek pola dan `main`, Environment `release`, keystore dari secret ke `$RUNNER_TEMP`, `check assembleRelease verifyReleaseArtifact`, sha256, `gh release create --draft` dengan APK, sha256, dan mapping, artifact mapping 90 hari, keystore dihapus `always()`); `ci.yml` untuk PR ke `release/*`/`main` sesuai REQ-36.4; `docs/release.md` (alur branch dan tag, membuat keystore dengan `keytool`, cadangan, secret dan Environment, pengaturan keamanan repo, verifikasi APK, Macrobenchmark dan profil sebelum rilis, cek advisory Gradle/AGP, memperbarui metadata verifikasi). Pemeriksaan: `actionlint` bersih bila tersedia; percobaan sekali di branch uji dengan tag uji tanpa secret gagal dengan pesan jelas di langkah tanda tangan, lalu tag uji dihapus (dengan persetujuan pengguna). _REQ-36.4, REQ-36.5, ADR-45, ADR-46_

## STR-37 Pemindaian keamanan · `feature/STR-37-security-scans`

- [ ] **37.1 Verifikasi dependensi dan wrapper.** `gradle/verification-metadata.xml` (SHA-256 semua artefak, PGP bila ditandatangani) dan `gradle/verification-keyring.keys` dari `./gradlew --write-verification-metadata pgp,sha256 --export-keys help` ditambah task yang dipakai CI dan benchmark; `distributionSha256Sum` di `gradle-wrapper.properties`; `gradle/actions/wrapper-validation` di CI. Pemeriksaan: `check assembleDebug :benchmark:assemble assembleRelease` lulus dengan verifikasi aktif; satu checksum yang sengaja dirusak secara lokal membuat build gagal, lalu dikembalikan. _REQ-34.9_
- [ ] **37.2 Kerentanan dependensi.** Plugin `org.owasp.dependencycheck` (`scanBuildEnv`, `failBuildOnCVSS = 0`, cache data NVD, `NVD_API_KEY` dari secret); `config/security/dependency-check-suppressions.xml` dengan alasan dan `until` per entri; `.github/workflows/security.yml` dengan job `dependency-review` (dependency-submission lalu `dependency-review-action`, `fail-on-severity: low`) dan `dependency-check`, pada PR, push `develop`/`main`/`release/**`, jadwal mingguan, dan manual. Pemeriksaan: `dependencyCheckAggregate` lokal lulus atau setiap temuan dicatat sebagai pengecualian beralasan dan dilaporkan; kedua job hijau di PR. _REQ-34.8, ADR-42_
- [ ] **37.3 CodeQL dan gitleaks.** Job `codeql` (`java-kotlin`, `build-mode: manual` dengan `./gradlew assembleDebug`, `security-extended`, langkah yang gagal bila SARIF memuat `security-severity` ≥ 7.0) dan job `gitleaks` (`fetch-depth: 0`, `.gitleaks.toml` dengan allowlist sempit untuk test vector dan file contoh benchmark) di `security.yml`. Pemeriksaan: kedua job hijau di PR, atau temuan dilaporkan; `docs/security-audit.md` diperbarui dengan bukti REQ-34.8 sampai REQ-34.11. _REQ-34.10, REQ-34.11, REQ-34.1_

## Keterlacakan REQ ke task

| REQ | Task |
| --- | --- |
| REQ-32 | 33.2, 33.3, 34.1 |
| REQ-33 | 33.1 sampai 33.5 |
| REQ-34.1, REQ-34.7 | 34.4, 34.5, 37.3 |
| REQ-34.2 | 34.1, 36.2 |
| REQ-34.3 | 34.2 |
| REQ-34.4 | 34.3 |
| REQ-34.5 | 34.4 |
| REQ-34.6 | 33.5 |
| REQ-34.8 | 37.2 |
| REQ-34.9 | 37.1 |
| REQ-34.10, REQ-34.11 | 37.3 |
| REQ-35 | 35.1 sampai 35.3, 36.4 |
| REQ-36.1 | 34.1, 36.2 |
| REQ-36.2 | 36.1 |
| REQ-36.3 | 34.1 |
| REQ-36.4, REQ-36.5 | 36.5 |
| REQ-36.6 | 36.3, 36.4 |
| REQ-NF.15 | 33.5 |
| REQ-NF.16 | setiap task |
| REQ-NF.17 | 33.1, setiap task |
| ADR-33 | 33.1 |
| ADR-34 | 33.3 |
| ADR-35 | 33.2 |
| ADR-36 | 33.4 |
| ADR-37 | 33.5 |
| ADR-38 | 34.1 |
| ADR-39 | 34.2 |
| ADR-40 | 34.3 |
| ADR-41 | 34.4 |
| ADR-42 | 37.2, 37.3 |
| ADR-43 | 35.1, 35.2 |
| ADR-44 | 36.1 |
| ADR-45 | 36.2, 36.5 |
| ADR-46 | 34.1, 36.5 |
| ADR-47 | 36.3, 36.4 |
