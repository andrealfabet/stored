# Tasks: vault-foundation (spec 1 dari 5)

Status: **disetujui** (review 16 Des 2026)
Requirements: [requirements.md](requirements.md) (disetujui) · Design: [design.md](design.md) (disetujui)

## Aturan

- Setiap task maksimal sekitar setengah hari kerja dan membawa test-nya sendiri. Tidak ada task "tulis semua test di akhir".
- Kerjakan berurutan. Satu task per langkah: jalankan test, laporkan hasil, tunggu persetujuan sebelum commit, push, atau PR.
- Setiap kelompok = satu tiket = satu feature branch dari `main` (git-workflow.md). Nomor tiket berurutan; STR-4 dipakai spec ini.
- Task selesai bila: acceptance criteria REQ terkait lulus test, unit test + lint + build lulus, tidak ada rahasia di log, layar baru dicek (FLAG_SECURE, label TalkBack, target 48 dp), dan file ini diperbarui.

Legenda: `[ ]` belum, `[x]` selesai.

## STR-5 Bootstrap proyek · `feature/STR-5-bootstrap`

Pengecualian Prompt C: commit bootstrap boleh langsung ke `main`, hanya setelah disetujui pengguna.

- [x] **5.1 Kerangka proyek.** Proyek Android satu modul `:app`, Gradle Kotlin DSL, `gradle/libs.versions.toml` dengan versi dari design.md bagian 11 (dicek ulang saat itu), paket `crypto/ data/ domain/ security/ ui/`, `minSdk 29`, `compileSdk`/`targetSdk` dikonfirmasi di SDK Manager. Test: `./gradlew assembleDebug` dan satu unit test kosong lulus. _REQ-NF.4_
- [x] **5.2 Uji build lokal Windows.** Jalankan build di laptop; jika `aapt2.exe` dari cache diblokir, pakai `android.aapt2FromMavenOverride` ke SDK build-tools. Catat hasilnya di README. Test: APK debug terbentuk secara lokal. _ADR-10_
- [x] **5.3 Lint.** ktlint (plugin 15.0.1, ktlint 2.0.0), detekt 1.23.8 dengan `ForbiddenImport` untuk Dialog/AlertDialog/Popup/ModalBottomSheet di luar `designsystem/secure` dan `ForbiddenMethodCall` untuk `fallbackToDestructiveMigration` dan `android.util.Log` di luar util debug, Android Lint dengan `warningsAsErrors`. Test: file contoh yang melanggar gagal di lint. _REQ-NF.4, ADR-5_
- [x] **5.4 Manifest aman.** Tanpa `INTERNET`, `allowBackup=false`, `dataExtractionRules` + `fullBackupContent` mengecualikan semua, hanya launcher yang `exported`. Task Gradle `verifyMergedManifest` yang gagal bila aturan dilanggar. Test: task lulus; menambah permission INTERNET membuat task gagal. _REQ-8.1, REQ-8.2, REQ-8.3_
- [x] **5.5 Release build.** R8 full mode, `-assumenosideeffects` untuk `android.util.Log`, task CI yang memeriksa dex release tidak memanggil `Log`. Test: task cek dex lulus. _REQ-8.4, REQ-8.5_
- [x] **5.6 Ikon.** Salin `design/icon/android/res` ke `app/src/main/res`, hapus ikon template. Test: `processDebugResources` lulus; ikon tampil di emulator. _REQ-8.6_
- [x] **5.7 CI GitHub Actions.** Setiap PR: build, unit test, ktlint, detekt, Android Lint, `verifyMergedManifest`. PR ke `release/*` dan `main`: ditambah instrumented test di emulator API 29 dan API terbaru. `workflow_dispatch` menghasilkan artefak APK debug. Test: workflow hijau di PR bootstrap. _REQ-NF.4, ADR-10_

## STR-6 Primitif kripto · `feature/STR-6-crypto-primitives`

- [x] **6.1 `AesGcm`.** AES-256-GCM, nonce 96-bit acak, AAD. Test: round trip; ciphertext, nonce, tag, atau AAD diubah 1 byte ditolak. _REQ-5.9, REQ-NF.5_
- [x] **6.2 `Hkdf`.** HKDF-SHA256 dengan HMAC javax. Test: vektor RFC 5869 kasus 1-3; label "stored/db/v1" dan "stored/field/v1" menghasilkan kunci berbeda. _REQ-5.6, REQ-NF.5_
- [x] **6.3 `Argon2idKdf`.** Bungkus `Argon2BytesGenerator` Bouncy Castle, input PIN sebagai `CharArray`/`ByteArray` yang di-wipe. Test: vektor RFC 9106 Argon2id; buffer input berisi nol setelah dipakai. _REQ-5.5_
- [x] **6.4 `Argon2Calibrator`.** Aturan ADR-1 (m 64 MiB, t naik sampai 300-500 ms, fallback 32 MiB) dengan jam yang bisa disuntik. Test: dengan jam palsu, parameter yang dipilih sesuai untuk perangkat cepat, sedang, dan lambat. _REQ-5.5_

## STR-7 Hierarki kunci · `feature/STR-7-key-hierarchy`

- [x] **7.1 `KeystoreKeys` + `FakeKeystoreKeys`.** Interface wrap/unwrap untuk kunci PIN dan biometrik; implementasi palsu untuk test JVM. Test: kontrak interface dipakai bersama oleh fake. _REQ-5.2_
- [x] **7.2 `AndroidKeystoreKeys`.** Kunci `stored.pin.wrap` (tanpa user auth) dan `stored.bio.wrap` (cabang API 29/30+ sesuai ADR-2, `setInvalidatedByBiometricEnrollment(true)`), StrongBox dengan fallback TEE, hapus semua kunci. Test instrumented: wrap/unwrap kunci PIN; fallback ketika StrongBox tidak ada; `deleteAll` menghapus alias. _REQ-5.2, REQ-5.3, REQ-5.4_
- [x] **7.3 `KeyBlobStore`.** Format `keys.json` v1 di `noBackupFilesDir/vault`, tulis atomik (pola `AtomicFile`), `setupComplete`, `wipe()`. Test: round trip; file rusak terbaca sebagai error, bukan crash; tidak ada field metadata vault. _REQ-1.8, REQ-5.1_
- [x] **7.4 `KeyHierarchy` jalur PIN.** Buat VK, bungkus dua lapis dengan AAD "stored/pin/v1", buka bungkus, turunkan dbKey/fieldKey. Test (fake keystore): PIN benar membuka; PIN salah gagal di tag GCM; VK tidak pernah ditulis polos. _REQ-1.6, REQ-3.10, REQ-5.1, REQ-5.2, REQ-5.6_
- [x] **7.5 Ganti PIN.** Bungkus ulang dengan salt dan kalibrasi baru. Test: dbKey sama sebelum dan sesudah; PIN lama tidak lagi membuka; PIN baru membuka. _REQ-9.2_
- [x] **7.6 Jalur biometrik.** Bungkus VK dengan Cipher terautentikasi, AAD "stored/bio/v1", hapus jalur biometrik. Test (fake): round trip; blob bio tidak bisa dibuka lewat jalur PIN dan sebaliknya. _REQ-2.3, REQ-4.3, REQ-9.1_

## STR-8 Database terenkripsi · `feature/STR-8-sqlcipher-db`

- [x] **8.1 Entity dan DAO dasar.** `entries` (dengan `sort_index`) dan `entry_versions` sesuai design.md bagian 5, `exportSchema=true`, skema JSON di-commit. Test: skema JSON v1 cocok dengan entity. _REQ-5.8_
- [x] **8.2 `StoredDatabase` + SQLCipher.** `System.loadLibrary("sqlcipher")` di `StoredApp`, `SupportOpenHelperFactory(dbKey)`, buka/tutup dikendalikan pemanggil. Test instrumented: database terbuka dengan dbKey; file tidak terbaca sebagai SQLite biasa; kunci salah gagal membuka. _REQ-5.7, ADR-4, ADR-8_
- [x] **8.3 Kerangka migrasi.** `MigrationTestHelper` disiapkan, aturan detekt melarang destructive migration (dari 5.3). Test instrumented: membuat database v1 dari skema JSON dan memvalidasinya. _REQ-5.8_

## STR-9 Sesi, percobaan, kunci otomatis · `feature/STR-9-session`

- [x] **9.1 `SecurityPrefs`.** DataStore untuk nilai non-rahasia di design.md bagian 5. Test: nilai default (kunci otomatis 30 detik, hapus vault mati, biometrik mati). _REQ-6.2, REQ-9.4, REQ-9.5_
- [x] **9.2 `AttemptLimiter`.** Hitungan gagal persisten, jeda di kegagalan ke-3 (30 detik, berlipat dua), jam monotonic + boot count, pemicu hapus di ke-10 bila opsi aktif, sidik jari tidak dihitung. Test JVM dengan jam palsu untuk setiap aturan itu. _REQ-3.4 sampai REQ-3.9, REQ-3.11, REQ-9.6_
- [x] **9.3 `SessionManager`: setup.** `createVault(pin)` sesuai diagram setup, penanda `setupComplete` paling akhir, bersihkan sisa setup saat start. Test instrumented: proses dihentikan sebelum penanda tertulis, start berikutnya kembali ke onboarding tanpa sisa file atau kunci. _REQ-1.6, REQ-1.8_
- [x] **9.4 `SessionManager`: unlock dan lock.** `unlockWithPin` di `Dispatchers.Default`, `unlockWithBiometric`, `lock()` meng-nol-kan VK dan kunci turunan lalu menutup database, `SessionState` sebagai StateFlow, start selalu `Locked`. Test: setelah `lock()` semua ByteArray berisi nol dan database tertutup. _REQ-3.3, REQ-6.1, REQ-6.4, REQ-6.5, REQ-NF.3_
- [x] **9.5 Hapus vault.** `wipeVault()`: database, blob, kunci Keystore, prefs vault. Test instrumented: setelah wipe, start berikutnya masuk onboarding. _REQ-9.6_
- [x] **9.6 `AutoLockObserver`.** `ProcessLifecycleOwner` + receiver `ACTION_SCREEN_OFF` (`RECEIVER_NOT_EXPORTED`), batas Langsung/30 dtk/1 mnt/5 mnt. Test: unit dengan jam palsu untuk batas; instrumented untuk layar mati. _REQ-6.2, REQ-6.3_

## STR-10 Design system · `feature/STR-10-design-system`

- [x] **10.1 Tema.** Token warna, tipografi (Space Grotesk dan Inter dibundel, ADR-7), bentuk, jarak dari lembar Fondasi. Test: Compose preview/screenshot test untuk palet dan skala tipografi. _REQ-10.1_
- [x] **10.2 Komponen dasar.** Tombol (utama, gelap, bahaya, sekunder, teks, nonaktif), field, switch, snackbar, catatan peringatan. Test: semantics (role, label), target minimal 48 dp. _REQ-10.1, REQ-10.4_
- [x] **10.3 `PinKeypad` dan `PinDots`.** Keypad 76 dp, tombol sidik jari dan hapus, `filterTouchesWhenObscured`, titik mengumumkan jumlah digit tanpa digitnya, digit sebagai `CharArray`. Test: Compose UI untuk input, hapus, label TalkBack, state nonaktif. _REQ-1.2, REQ-3.2, REQ-7.3, REQ-10.3_
- [x] **10.4 Pembungkus aman.** `SecureDialog`, `SecureAlertDialog`, `SecurePopup`, `SecureBottomSheet` dengan `SecureFlagPolicy.SecureOn`. Test instrumented: window dialog dan sheet punya `FLAG_SECURE`. _REQ-7.2, ADR-5_

## STR-11 Onboarding · `feature/STR-11-onboarding`

- [x] **11.1 `MainActivity` dan `StoredRoot`.** `FragmentActivity`, `FLAG_SECURE` sebelum `setContent`, root memilih onboarding/kunci/aplikasi dari `SessionState`, graf aplikasi diganti saat `Locked`. Test: flag aktif; perubahan state ke `Locked` membersihkan back stack. _REQ-6.5, REQ-6.6, REQ-7.1_
- [x] **11.2 Layar Buat PIN dan Ulangi PIN.** Sesuai `ui-01`; tombol Lanjut nonaktif di bawah 6 digit, maksimal 16, mismatch kembali ke pembuatan, status proses saat vault dibuat. Test Compose UI untuk setiap kriteria. _REQ-1.1 sampai REQ-1.5, REQ-1.7_
- [x] **11.3 Layar sidik jari.** Sesuai `ui-02`; dilewati bila `BIOMETRIC_STRONG` tidak ada; Aktifkan, batal, Nanti saja. Test: UI dengan `BiometricGate` palsu untuk ketiga hasil. _REQ-2.1 sampai REQ-2.5_
- [x] **11.4 Daftar kosong.** Layar `ui-05` sebagai tujuan setelah unlock. Test: tampil setelah setup dan setelah unlock. _REQ-10.2_

## STR-12 Layar kunci · `feature/STR-12-lock-screen`

- [x] **12.1 Panjang PIN di `keys.json`.** Field `pin.len` (ADR-11): ditulis oleh `KeyHierarchy` saat setup dan Ganti PIN, dibaca `KeyBlobStore` (tidak ada atau di luar 6-16 = `Corrupt`), diterbitkan `SessionManager` untuk layar kunci. Test: round trip; `len` hilang atau 5/17 terbaca rusak; Ganti PIN memperbarui `len`. _REQ-5.11, REQ-9.2_
- [x] **12.2 Layar kunci PIN.** Sesuai `ui-03`; slot titik sebanyak `len`, verifikasi otomatis di digit terakhir, benar, salah (getar dan pesan), status verifikasi. Test Compose UI dengan `SessionManager` palsu. _REQ-3.1 sampai REQ-3.4, REQ-3.12_
- [x] **12.3 Jeda.** Sesuai `ui-04`; angka nonaktif, hitung mundur, sidik jari tetap aktif. Test: UI dengan `AttemptLimiter` dan jam palsu. _REQ-3.6, REQ-3.7_
- [x] **12.4 `BiometricGate` di layar kunci.** Prompt otomatis sekali, tombol sidik jari, batal, `KeyPermanentlyInvalidatedException` menonaktifkan biometrik dan menampilkan pesan. Test instrumented: daftarkan sidik jari baru di emulator, lalu kunci biometrik dinyatakan batal dan PIN tetap bekerja. _REQ-4.1 sampai REQ-4.6_ Catatan: jalur kunci batal diuji otomatis dengan fake Keystore (`LockScreenTest`); pemeriksaan manual dengan pendaftaran sidik jari baru di perangkat belum dilakukan.
- [x] **12.5 Ukur awal performa.** Catat waktu cold start ke layar kunci dan unlock ke layar berikut (di luar KDF) di perangkat menengah; hasil masuk catatan untuk spec 5. _REQ-NF.1, REQ-NF.2_

## STR-13 Pengaturan Keamanan · `feature/STR-13-security-settings`

- [ ] **13.1 Layar Pengaturan bagian Keamanan.** Sesuai `ui-11` (hanya Keamanan): switch sidik jari, Ganti PIN, Kunci otomatis, Hapus vault setelah 10 kali gagal. Test Compose UI: nilai dari `SecurityPrefs` tampil dan tersimpan. _REQ-9.1, REQ-9.4, REQ-10.2_
- [ ] **13.2 Ganti PIN.** Alur PIN lama, PIN baru, ulangi; PIN lama salah dihitung sebagai percobaan gagal. Test: UI + integrasi dengan `KeyHierarchy` palsu. _REQ-9.2, REQ-9.3_
- [ ] **13.3 Konfirmasi hapus vault.** `SecureAlertDialog` dengan peringatan data hilang permanen, `filterTouchesWhenObscured` pada tombol konfirmasi. Test: dialog aman dan pengaturan tersimpan hanya setelah konfirmasi. _REQ-7.3, REQ-9.5_

## STR-16 Kunci saat layar mati · `feature/STR-16-screen-off-lock`

Temuan saat instrumented test STR-12 di Infinix Note 50: `AutoLockObserverDeviceTest.screenOffLocks` gagal 5 dari 7
kali karena `ACTION_SCREEN_OFF` dibuang untuk proses cached (requirements.md keputusan review 9, design.md ADR-6).

- [x] **16.1 Kunci saat `ON_STOP` dengan layar mati.** `AutoLockObserver` menerima `isInteractive` yang bisa disuntik (`PowerManager.isInteractive` di aplikasi); `ON_STOP` saat layar mati mengunci langsung, apa pun batasnya; layar menyala tetap memakai timer. Test JVM: `ON_STOP` dengan layar mati mengunci pada batas 30 detik dan 5 menit; layar menyala tidak mengunci sebelum batas; receiver tetap mengunci. _REQ-6.2, REQ-6.3_
- [x] **16.2 Test perangkat yang stabil.** `AutoLockObserverDeviceTest` menguji jalur yang dijanjikan: aplikasi di foreground (activity dibuka lewat `ActivityScenario`) lalu layar dimatikan, vault terkunci lewat broadcast atau `ON_STOP`; ditambah test `ON_STOP` setelah layar mati. Test: 10 kali berturut-turut lulus di Infinix Note 50. _REQ-6.3_

## Keterlacakan REQ ke task

| REQ | Task |
| --- | --- |
| REQ-1 | 7.3, 7.4, 9.3, 10.3, 11.2 |
| REQ-2 | 7.6, 11.3 |
| REQ-3 | 7.4, 9.2, 9.4, 10.3, 12.2, 12.3 |
| REQ-4 | 7.6, 12.4 |
| REQ-5 | 6.1 sampai 6.4, 7.1 sampai 7.4, 8.1 sampai 8.3, 12.1 |
| REQ-6 | 9.1, 9.4, 9.6, 11.1, 16.1, 16.2 |
| REQ-7 | 10.3, 10.4, 11.1, 13.3 |
| REQ-8 | 5.4, 5.5, 5.6 |
| REQ-9 | 7.5, 7.6, 9.1, 9.2, 9.5, 12.1, 13.1 sampai 13.3 |
| REQ-10 | 10.1 sampai 10.3, 11.4, 13.1 |
| REQ-NF | 5.1, 5.3, 5.7, 6.1, 6.2, 9.4, 12.5 |
