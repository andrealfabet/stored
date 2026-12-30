# Audit keamanan Stored

Diperiksa 29 Desember 2026 pada branch `feature/STR-34-security-audit` (REQ-34.1, REQ-34.7). Dokumen ini memetakan
setiap butir `.kiro/steering/security.md` ke bukti yang bisa dijalankan ulang, ke batasan, atau ke temuan.

**Cara membaca status**

- **Terbukti:** ada test otomatis atau pemeriksaan build yang gagal bila butir itu dilanggar.
- **Sebagian:** sebagian butir hanya dijaga oleh kode, fake, atau pemeriksaan manual; catatannya menyebut bagian mana.
- **Batasan:** tidak bisa dijamin; alasannya di bagian "Batasan".
- **Temuan:** ada kelemahan; lihat bagian "Temuan".

**Kapan bukti berjalan**

- (J) test JVM dan task Gradle: di setiap PR, lewat `check` dan `verifyReleaseArtifact`.
- (D) test di perangkat: di CI hanya untuk PR ke `main` dan `release/*` (emulator API 29 dan 36), dan manual di HP acuan.

## Ringkasan temuan

| No. | Temuan | Tingkat | Keputusan |
| --- | --- | --- | --- |
| T1 | Kalibrasi Argon2id PIN memilih biaya di bawah target bila perangkat sibuk | Sedang | Diperbaiki |
| T2 | Aturan backup Android tidak menyebut penyimpanan device-protected | Rendah | Diperbaiki |
| T3 | API pembuka window lain (misalnya `DropdownMenu`) belum dilarang | Rendah | Diperbaiki |
| T4 | Pembatalan kunci sidik jari sungguhan tidak diuji otomatis | Rendah | Test ditambahkan; cek manual lulus |

`SecretLeakTest` dan `SecureWindowCoverageTest` tidak menemukan kebocoran atau window tanpa `FLAG_SECURE`.

## Model ancaman

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| 1. Malware tanpa root membaca file aplikasi atau backup | `StoredDatabaseTest.fileIsNotPlainSqlite` (D), `KeyHierarchyTest.vaultKeyIsNeverWrittenInTheClear` (J), `BackupContainerTest.everyChangedByteIsRejected` (J) | Terbukti | Sandbox Android adalah lapis pertama |
| 2. Penyerang memegang file `.stored` | `BackupContainerTest.passwordRoundTripAndWrongPassword`, `BackupContainerTest.headerSaysNothingAboutTheContent`, `BackupKdfCalibratorTest.neverBelowTheMinimum` (J) | Terbukti | Kekuatannya bergantung pada password backup, lihat "Batasan" |
| 3. Perangkat hilang saat terkunci | `KeyHierarchyTest.blobNeedsThisDevicesKeystore`, `AttemptLimiterTest` (J), `SessionManagerDeviceTest.lockClosesTheRealDatabase` (D) | Terbukti | Biaya tebakan PIN: T1, diperbaiki |
| 4. Screenshot, rekaman, Recents, overlay | `SecureWindowCoverageTest`, `PinKeypadTest.windowFiltersObscuredTouchesOnlyWhileKeypadIsShown` (D) | Terbukti | |
| 5. Aplikasi lain membaca clipboard | `ClipboardGuardTest` (J), `AndroidSystemClipboardTest.secretIsMarkedSensitiveAndCarriesTheToken` (D) | Batasan | Waktu bacanya dibatasi, tetapi pembacaan tidak bisa dicegah |
| 6. ADB backup atau cloud backup | `verifyReleaseArtifact`, `ApkManifestCheckTest` (J) | Terbukti | T2, diperbaiki |

## Hierarki kunci

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| VK 32 byte acak, tidak pernah disimpan polos | `KeyHierarchyTest.vaultKeyIsNeverWrittenInTheClear`, `KeyHierarchyTest.blobCarriesCalibratedParamsAndFreshSalt`, `KeyBlobStoreTest.fileHoldsOnlyKeyMaterialFields` (J) | Terbukti | |
| Jalur PIN: Argon2id, lalu AES-GCM, lalu kunci Keystore | `Argon2idKdfTest.rfc9106Argon2idVector`, `KeyHierarchyTest.wrongPinFailsAtInnerTag`, `KeyHierarchyTest.damagedOuterLayerIsNotAWrongPin` (J), `AndroidKeystoreKeysTest` (D) | Terbukti | |
| Jalur biometrik: kunci terpisah, `BiometricPrompt` dengan `CryptoObject` | `KeyHierarchyTest.bioBlobDoesNotOpenThroughPinPath`, `BiometricOfferViewModelTest` (J), `LockScreenTest.fingerprintPromptOpensOnceAndUnlocks` (D) | Sebagian | Test memakai `FakeBiometricGate`; sifat kunci asli diperiksa `AndroidKeystoreKeysTest` di perangkat yang punya sidik jari |
| Sidik jari baru membatalkan kunci, PIN tetap bekerja | `KeyHierarchyTest.newEnrollmentInvalidatesBiometric` (J), `LockScreenTest.newEnrollmentTurnsFingerprintOffAndPinStillWorks`, `AndroidKeystoreKeysTest.fingerprintKeyNeedsAuthPerUseAndDiesWithANewEnrolment` (D) | Terbukti | T4: cek manual lulus 29 Desember 2026; diulang setiap rilis |
| `dbKey` dan `fieldKey` dari HKDF-SHA256 | `HkdfTest.rfc5869Case1`, `HkdfTest.dbAndFieldLabelsGiveDistinct32ByteKeys` (J) | Terbukti | Kunci snapshot punya label sendiri: `HkdfTest.snapshotLabelGivesAThirdDistinctKey` |
| Ganti PIN hanya membungkus ulang VK | `KeyHierarchyTest.changePinKeepsDbKeyAndSwapsPin`, `SessionManagerTest.changePinRewrapsWithoutTouchingTheDatabase` (J) | Terbukti | |
| StrongBox bila ada, selain itu TEE | `AndroidKeystoreKeysTest.strongBoxRequestFallsBackToTeeWhenUnavailable` (D) | Terbukti | |

## Enkripsi data

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Seluruh database dienkripsi SQLCipher | `StoredDatabaseTest.fileIsNotPlainSqlite`, `StoredDatabaseTest.wrongKeyFailsToOpen` (D) | Terbukti | |
| Kolom password: AES-256-GCM, nonce 96-bit baru, AAD ID entri dan versi | `AesGcmTest.nonceIs96BitsAndFreshEachTime`, `EntryCipherTest.ciphertextMovedToAnotherVersionIsRejected`, `EntryCipherTest.aadCannotBeShiftedBetweenIds` (J), `EntryRepositoryTest.ciphertextMovedToAnotherEntryIsRejected` (D) | Terbukti | |
| Password tidak didekripsi saat memuat daftar | `EntryRepositoryTest.listRowsNeverTouchTheFieldKey`, `EntryRepositoryTest.rowsHaveNoPasswordAndFollowTheCurrentVersion` (D) | Terbukti | |

## PIN dan percobaan gagal

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| PIN minimal 6 digit | `KeyHierarchyTest.pinOutsideSixToSixteenDigitsIsRejectedAndWiped`, `CreatePinViewModelTest.continueIsOffBelowSixDigits` (J) | Terbukti | Maksimum 16 digit |
| Jeda 30 detik setelah 3 kali salah, lalu berlipat dua | `AttemptLimiterTest.thirdFailureStartsThirtySecondCooldown`, `AttemptLimiterTest.cooldownDoublesForEachFurtherFailure`, `AttemptLimiterTest.rebootRestartsTheFullCooldown` (J) | Terbukti | Ganti PIN memakai hitungan yang sama: `SessionManagerTest.verifyPinCoolsDownLikeTheLockScreen` |
| Gagal sidik jari tidak dihitung | `SessionManagerTest.biometricUnlockWorksAndItsFailuresAreNotCounted` (J) | Terbukti | |
| Hapus vault setelah 10 kali gagal, default mati, dengan peringatan | `AttemptLimiterTest.tenthFailureRequiresWipeWhenOptionIsOn`, `SessionManagerTest.tenthWrongPinWipesWhenOptionIsOn` (J), `SecuritySettingsScreenTest.wipeOptionNeedsConfirmationInASecureDialog` (D) | Terbukti | |
| Argon2id PIN 300-500 ms, parameter disimpan | `Argon2CalibratorTest`, `PinRecalibrationTest` (J), `UnlockBenchmark` (manual, emulator) | Sebagian | T1, diperbaiki. Durasi di perangkat hanya diukur manual |

## Sesi dan memori

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Kunci hanya di memori saat terbuka, diisi nol saat lock | `SessionManagerTest.lockZeroesKeysAndClosesDatabase`, `KeyHierarchyTest.wipeZeroesAllKeys` (J) | Terbukti | Salinan buatan JVM: lihat "Batasan" |
| Lock saat batas waktu background, layar mati, atau proses mati | `AutoLockObserverTest`, `SessionManagerTest.processStartsLocked` (J), `AutoLockObserverDeviceTest.screenOffInTheForegroundLocks` (D) | Terbukti | `AutoLockObserverDeviceTest` hanya di emulator CI, karena HP acuan punya kunci layar |
| Layar dan ViewModel vault dibuang saat lock | `StoredRootTest.lockClearsBackStackAndViewModels` (D) | Terbukti | |
| Rahasia bukan di `UiState` dan sebisa mungkin bukan `String` | `LockViewModelTest.digitsAreNeverInUiState`, `PinBufferTest.wipeZeroesEverySlot`, `CopyPasswordTest.passwordIsWipedAfterCopying` (J), `SecretLeakTest.noSecretLeavesTheApp` (D) | Sebagian | `ClipData` dan field form tetap memakai `String`, lihat "Batasan" |

## Anti-capture

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| `FLAG_SECURE` di Activity sebelum `setContent` | `MainActivityTest.windowHasFlagSecure`, `SecureWindowCoverageTest.everyWindowIsSecure` (D) | Sebagian | Test membuktikan flag aktif; urutannya terhadap `setContent` hanya terlihat di kode `MainActivity` |
| Semua dialog, popup, dan bottom sheet aman | `SecureWindowCoverageTest.catalogueMatchesTheCode`, `SecureWindowsTest` (D), `generateSecureWindowInventory`, `SecureWindowInventoryTest`, detekt `ForbiddenImport` (J) | Terbukti | T3, diperbaiki |
| Sentuhan lewat overlay ditolak di PIN pad dan konfirmasi hapus | `PinKeypadTest.windowFiltersObscuredTouchesOnlyWhileKeypadIsShown`, `EntryEditorCloseTest.deleteAsksInASecureFilteringDialogThenSoftDeletes`, `ImportScreenTest.replaceIgnoresTouchesThroughOverlays` (D) | Terbukti | |
| Tidak ada rahasia di toast atau notifikasi | `checkForbiddenPatterns`, detekt `ForbiddenImport` (J), `SecretLeakTest.noSecretLeavesTheApp` (D) | Terbukti | Toast dilarang seluruhnya |

## Popup "Lihat password"

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Window aman, tanpa live region | `RevealPasswordDialogTest.opensInASecureWindowWithoutLiveRegions` (D) | Sebagian | Pembacaan TalkBack diperiksa manual di STR-35 |
| `CharArray`, diisi nol saat ditutup | `RevealPasswordDialogTest.lockClosesAndWipes` (D) | Terbukti | |
| Tutup otomatis 60 detik, background, dan lock | `RevealPasswordDialogTest.closesAfter60SecondsWithAVisibleCountdown`, `RevealPasswordDialogTest.closesWhenTheAppGoesToTheBackground`, `RevealPasswordDialogTest.lockClosesAndWipes` (D) | Terbukti | Layar mati mengunci vault, jadi popup ikut tertutup |
| Layar tetap menyala hanya selama popup terbuka | `RevealPasswordDialogTest.keepsTheScreenOnOnlyWhileOpen` (D) | Terbukti | |

## Clipboard

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Clip ditandai sensitif | `AndroidSystemClipboardTest.secretIsMarkedSensitiveAndCarriesTheToken` (D) | Terbukti | |
| Hapus otomatis setelah 15, 30, atau 60 detik | `ClipboardGuardTest.clearsAfterTheChosenTime`, `ClipboardGuardTest.newProcessAfterTheDeadlineClearsItsOwnLeftoverClip` (J), `SecuritySettingsScreenTest.clipboardClearChoiceIsShownAndSaved` (D) | Terbukti | |
| Hapus dari background di API 29+ | `ClipboardBackgroundSpikeTest.clearPrimaryClipWorksFromTheBackground` (D) | Terbukti | |
| Isi dari aplikasi lain tidak ikut terhapus | `ClipboardGuardTest.withFocusAnotherAppsClipIsNotCleared`, `ClipboardGuardTest.newProcessLeavesAnotherAppsClipAlone` (J) | Batasan | Dari background pemilik clip tidak bisa diperiksa |
| Tanpa toast ganda | `checkForbiddenPatterns` (J) | Terbukti | |

## Format backup

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Header sesuai spesifikasi dan diautentikasi | `BackupHeaderTest.layoutMatchesTheSpec`, `BackupContainerTest.everyChangedByteIsRejected`, `BackupContainerTest.committedV1SampleOpens` (J) | Terbukti | |
| Argon2id minimal 64 MiB, t = 3, p = 1, sekitar 1 detik | `BackupKdfCalibratorTest.neverBelowTheMinimum`, `BackupKdfCalibratorTest.scalesIterationsToAboutOneSecond` (J) | Terbukti | |
| Password backup minimal 12 karakter, dua kali, berbeda dari PIN | `BackupScreenTest.saveNeedsTwelveCharactersTheSameTwiceAndTheBox`, `BackupScreenTest.theSameAsThePinIsRefused` (D) | Terbukti | |
| Diverifikasi dengan dibaca ulang; gagal tidak meninggalkan file | `ExportBackupTest.differentBytesOnReadBackLeaveNothing`, `ExportBackupTest.failedReadBackLeavesNothing` (J) | Terbukti | |
| Header tanpa metadata sensitif | `BackupContainerTest.headerSaysNothingAboutTheContent` (J) | Terbukti | Ukuran file tetap terlihat, lihat "Batasan" |
| Tidak ada ekspor plaintext | `ExportBackupTest.savedFileOpensWithThePasswordAndHoldsTheVault` (J) | Sebagian | Tidak adanya jalur ekspor lain diperiksa lewat pembacaan kode: penulisan dokumen hanya dari `ExportBackup` |

## Import

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Versi tak dikenal ditolak; biaya KDF berlebihan ditolak | `BackupHeaderTest.unknownVersionKdfOrReservedIsUnsupported`, `BackupHeaderTest.costsOutOfBoundsAreUnsafe` (J) | Terbukti | |
| Password salah mendapat pesan umum | `ImportBackupTest.wrongPasswordCanBeRetried` (J), `ImportScreenTest.wrongPasswordThenTheRightOne` (D) | Terbukti | |
| Validasi isi, ringkasan, dan konfirmasi sebelum menulis | `PayloadCodecTest.ruleViolationsAreInvalid`, `ImportBackupTest.openingChangesNothing` (J), `ImportScreenTest.batalAndKembaliChangeNothing` (D) | Terbukti | |
| Snapshot terenkripsi sebelum menulis, simpan satu | `ImportBackupTest.importSnapshotsFirstThenReplacesAndAppliesTheOrder`, `ImportBackupTest.noSnapshotMeansNoChange`, `SnapshotStoreTest.aNewSnapshotReplacesTheOldOne` (J) | Terbukti | |
| Satu transaksi, gagal berarti tidak ada yang berubah | `EntryBackupDataTest.failedReplaceLeavesTheVaultUntouched` (D) | Terbukti | |
| Dienkripsi ulang dengan kunci perangkat ini | `EntryBackupDataTest.replaceAllWritesTheSameVaultWithNewCiphertext` (D) | Terbukti | |

## Manifest dan build

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Tanpa permission jaringan | `verifyReleaseArtifact`, `verifyReleaseMergedManifest`, `checkBannedDependencies` (J) | Terbukti | Diperiksa di APK jadi, termasuk library transitif |
| `allowBackup="false"` dan aturan pengecualian | `verifyReleaseArtifact`, `ApkManifestCheckTest` (J) | Terbukti | T2, diperbaiki |
| Hanya launcher activity yang diekspor | `verifyReleaseArtifact`, `verifyReleaseMergedManifest` (J) | Terbukti | Komponen ber-permission `DUMP` diterima, karena aplikasi biasa tidak bisa memilikinya |
| Tanpa panggilan `Log` di APK release, tanpa rahasia di log | `verifyReleaseArtifact`, detekt `ForbiddenImport` (J), `SecretLeakTest.noSecretLeavesTheApp` (D) | Terbukti | `SecretLeakTest` memeriksa log seluruh perangkat, pada build debug |
| Field password: keyboard password, tanpa autocorrect dan learning | `FormFieldsTest.passwordFieldAsksForPasswordKeyboardWithoutLearning` (D) | Batasan | Keyboard pihak ketiga bisa mengabaikan permintaan itu |

## Rantai pasok dan CI

Ditambahkan di STR-37. (C) berarti job di `.github/workflows/security.yml`: di setiap PR, push ke branch utama, dan setiap
Senin.

| Butir | Bukti | Status | Catatan |
| --- | --- | --- | --- |
| Kerentanan dependensi dan plugin Gradle (REQ-34.8) | Dependency Review dan OWASP Dependency-Check (C) | Sebagian | 15 pengecualian sampai 31 Maret 2027 di `config/security/dependency-check-suppressions.xml`. Bouncy Castle 1.80.2 bawaan AGP (CVE-2026-8763, CVE-2026-13506, CVE-2026-12860; hanya alat build, termasuk Android Lint) dinaikkan ke 1.87. Guava, Wire, jose4j, jsoup, dan OpenTelemetry (hanya alat build dan tes) dinaikkan ke versi yang sudah diperbaiki, dan `org.lz4:lz4-java` di ktlint diganti penerusnya, `at.yawk.lz4:lz4-java`. SQLite di dalam SQLCipher, Gradle, dan AGP dicek manual sebelum rilis |
| Integritas artefak dan wrapper (REQ-34.9) | `gradle/verification-metadata.xml`, `distributionSha256Sum`, `wrapper-validation` (J) | Terbukti | Checksum yang dirusak menggagalkan build, dicoba 29 Desember 2026 pada artefak bertanda tangan dan yang tidak |
| Analisis kode Kotlin (REQ-34.10) | CodeQL `security-extended`, gagal mulai tingkat 7.0 (C) | Terbukti | PR hanya memindai baris yang berubah; seluruh kode dipindai saat push ke branch utama dan setiap Senin. Temuan di bawah 7.0 hanya tampil di code scanning |
| Tidak ada rahasia di repo (REQ-34.11) | gitleaks (C) | Terbukti | PR dan push memindai commit baru; seluruh riwayat setiap Senin. Seluruh riwayat bersih pada 29 Desember 2026 |

## Temuan

### T1. Kalibrasi Argon2id PIN memilih biaya di bawah target bila perangkat sibuk (sedang)

- **Fakta:** di HP acuan, vault yang dibuat dalam keadaan biasa menghabiskan median 407 dan 469 ms per unlock. Vault
  yang dibuat saat HP dibebani menghabiskan 230 dan 191 ms. Targetnya 300-500 ms. Lihat
  `docs/perf/2026-12-29-pin-kdf-phone.md`. Di emulator pernah terukur 197 ms.
- **Sebab:** biaya dipilih sekali saat vault dibuat, dari tiga pengukuran per kandidat. Beban membuat pengukuran lebih
  lambat, sehingga biaya yang dipilih terlalu rendah.
- **Dampak:** tebakan PIN kira-kira dua kali lebih murah dari rancangan, sampai PIN diganti. Penyerang tetap harus
  menebak lewat Keystore perangkat itu, dan jeda percobaan tetap berlaku di aplikasi.
- **Usulan:** setelah unlock dengan PIN yang benar, bila Argon2id selesai di bawah 300 ms, kalibrasi ulang dan bungkus
  ulang VK dengan biaya baru, seperti saat ganti PIN. Biaya tidak pernah diturunkan. Ini juga memperbaiki vault yang
  sudah ada.
- **Keputusan:** disetujui dan diperbaiki 29 Desember 2026 (ADR-49 spec hardening-release). Di HP acuan, satu vault yang
  mulai dari 255 ms naik ke 474 ms setelah satu unlock.
- **Sisa risiko:** vault yang hanya dibuka dengan sidik jari tetap memakai biaya lama sampai PIN dipakai. Salinan PIN
  ada di memori beberapa detik setelah unlock yang memicu perbaikan, dan dihapus saat vault terkunci.

### T2. Aturan backup tidak menyebut penyimpanan device-protected (rendah)

- **Fakta:** `backup_rules.xml` dan `data_extraction_rules.xml` mengecualikan `root`, `file`, `database`, `sharedpref`,
  dan `external`, tetapi tidak domain `device_*`.
- **Dampak:** tidak ada data yang terpapar sekarang. Kode aplikasi tidak memakai penyimpanan device-protected, dan
  `allowBackup` sudah `false`.
- **Usulan:** tambahkan `device_root`, `device_file`, `device_database`, dan `device_sharedpref` ke kedua file, dan
  wajibkan di `ApkManifestCheck`.
- **Keputusan:** disetujui dan diperbaiki 29 Desember 2026.

### T3. API pembuka window lain belum dilarang (rendah)

- **Fakta:** detekt melarang `Dialog`, `Popup`, `AlertDialog`, `BasicAlertDialog`, dan `ModalBottomSheet` mentah. API
  Compose lain yang juga membuka window sendiri, misalnya `DropdownMenu`, `DatePickerDialog`, dan tooltip, belum ada di
  daftar. Inventaris window juga hanya mengenali wrapper aman.
- **Dampak:** tidak ada sekarang, karena kode aplikasi tidak memakainya. Pemakaian baru tidak akan ditolak build dan
  tidak akan diuji `SecureWindowCoverageTest`.
- **Usulan:** tambahkan API itu ke `ForbiddenImport`.
- **Keputusan:** disetujui dan diperbaiki 29 Desember 2026: 15 API ditambahkan ke `ForbiddenImport`.

### T4. Pembatalan kunci sidik jari sungguhan tidak diuji otomatis (rendah)

- **Fakta:** security.md mewajibkan uji "biometrik baru didaftarkan". Test yang ada memakai fake yang meniru kunci batal.
  Sifat kunci Keystore sungguhan (`setInvalidatedByBiometricEnrollment(true)`) tidak diperiksa test, dan pemeriksaan
  manual dengan sidik jari baru belum dilakukan (catatan task 12.4 spec 1).
- **Dampak:** bila nilai itu suatu saat berubah menjadi `false`, test tetap lulus, dan sidik jari yang baru didaftarkan
  bisa membuka vault.
- **Usulan:** tambahkan test perangkat yang membaca `KeyInfo.isInvalidatedByBiometricEnrollment` dari kunci biometrik di
  perangkat yang punya sidik jari terdaftar, dan masukkan pendaftaran sidik jari ke daftar periksa rilis (36.5).
- **Keputusan:** disetujui 29 Desember 2026. Test `fingerprintKeyNeedsAuthPerUseAndDiesWithANewEnrolment` ditambahkan
  dan lulus di HP acuan; emulator tanpa sidik jari melewatinya. Pengguna mendaftarkan sidik jari baru di
  HP acuan pada hari yang sama: Stored menolak sidik jari dan PIN tetap membuka vault. Cek ini diulang setiap rilis
  (`docs/release.md` bagian 2.2).

### Dicatat di tempat lain

- Layar PIN tidak bisa digulir, sehingga angka 8 tidak terjangkau saat emulator mendatar; label field password terpisah
  dari kotak isiannya untuk pembaca layar. Keduanya masuk audit aksesibilitas (STR-35).
- Cold start dan gulir di luar target di emulator: `docs/perf/2026-12-28-macrobenchmark.md`. Perlu diukur di HP.

## Batasan

Dikumpulkan dari security.md dan bagian batasan di design.md setiap spec.

**Perangkat dan memori**

- Root, atau accessibility service jahat saat vault terbuka, bisa membaca memori, input, dan isi layar.
- Pengisian nol di JVM tidak sempurna. Salinan buatan ART, GC, `Cipher`, dan `Inflater`/`Deflater` tidak bisa dihapus.
- `String` tidak terhindarkan di `ClipData` dan `TextFieldState`; isinya bisa tertinggal di memori sampai GC.
- Selama riwayat dibuka, paling banyak dua password ada di memori sebagai plaintext. Selama backup dan import, semuanya.
- StrongBox tidak ada di semua perangkat. TEE lebih lemah terhadap serangan fisik.

**PIN dan sesi**

- Root bisa mengatur ulang hitungan gagal. Keystore dan Argon2id tetap berlaku.
- Panjang PIN tersimpan polos di `keys.json` dan terlihat dari titik di layar kunci.
- Layar mati saat Stored sudah di background tidak selalu langsung mengunci. Batasnya adalah waktu kunci otomatis.
- Vault tetap terbuka di belakang pemilih file, paling lama 2 menit.
- Lupa PIN berarti data hilang, kecuali ada file backup.

**Data dan clipboard**

- Aplikasi yang punya fokus, atau keyboard, bisa membaca clipboard selama password ada di sana.
- Penghapusan clipboard dari background bisa ikut menghapus isi yang disalin dari aplikasi lain. Bila proses Stored mati
  sebelum waktunya, clip bertahan sampai Stored dibuka lagi atau sistem menghapusnya.
- Keyboard pihak ketiga bisa mengabaikan permintaan untuk tidak belajar dari ketikan.
- Judul, URL, username, dan `change_note` hanya dilindungi SQLCipher, dan ada di memori selama vault terbuka.
- Entri yang dihapus tepat sebelum lock tidak bisa diurungkan.

**File backup**

- Password backup yang lemah bisa ditebak offline oleh siapa pun yang memegang filenya.
- Ukuran file mengungkap kira-kira ukuran vault.
- Aplikasi lain bisa menyinkronkan file backup ke cloud, tergantung lokasi yang dipilih pengguna.

**Cakupan audit**

- `SecretLeakTest` hanya memeriksa layar yang dijalankannya: buat PIN, tambah, salin, lihat, cari, edit, riwayat, ganti
  PIN, backup, import, dan buka kunci.
- Pemindaian window berbasis teks, bukan analisis kode penuh.
- Pemindaian kerentanan hanya mengenali yang sudah diterbitkan, dan bisa melewatkan kode yang terbungkus di dalam library.
- Sidik jari kunci rilis sudah tercatat (STR-38), tetapi APK yang ditandatangani kunci itu baru diperiksa saat rilis
  pertama.
