---
inclusion: always
---
# Tech: Stored

## Platform
- Android saja. minSdk 29 (Android 10). targetSdk dan compileSdk = API stabil terbaru saat proyek dimulai.
- Bahasa: Kotlin. Build: Gradle Kotlin DSL dengan version catalog (gradle/libs.versions.toml).

## Stack
- UI: Jetpack Compose + Material 3 sebagai fondasi komponen, dengan tema kustom dari desain yang disetujui (bukan tema default).
- Arsitektur: single-activity, Unidirectional Data Flow (ViewModel + StateFlow + immutable UiState).
- DI: Hilt.
- Persistence: Room di atas SQLCipher (net.zetetic:sqlcipher-android) lewat openHelperFactory.
- Kripto: javax.crypto (AES-256-GCM), AndroidKeyStore (StrongBox bila tersedia), Argon2id dari Bouncy Castle (bcprov) untuk derivasi kunci dari PIN dan password backup.
- Biometrik: androidx.biometric BiometricPrompt dengan CryptoObject.
- File backup: Storage Access Framework (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT).
- Background kecil (hapus clipboard): WorkManager atau coroutine terikat lifecycle, sesuai keputusan di design.md.

## Dilarang
- androidx.security:security-crypto (EncryptedSharedPreferences, EncryptedFile, MasterKey): deprecated.
- net.zetetic:android-database-sqlcipher: deprecated, gunakan sqlcipher-android.
- Library analytics, crash reporting, iklan, atau apa pun yang butuh jaringan.
- Menebak versi library. Cek versi stabil terbaru saat implementasi dan catat di version catalog.

## Struktur kode (satu modul :app, paket terpisah)
- crypto/   : hierarki kunci, AES-GCM, Argon2id, Keystore. Murni dan bisa di-unit-test.
- data/     : Room entities, DAO, repository, format backup.
- domain/   : model dan use case (CopyPassword, SaveEntryVersion, ExportBackup, ImportBackup).
- ui/       : layar Compose per fitur (lock, vault, editor, history, backup, settings) + design system.
- security/ : session lock, auto-lock, FLAG_SECURE, clipboard.

## Model data minimum
- entries: id (UUID), current_version_id, created_at, deleted_at (soft delete untuk undo), sort_index (urutan manual,
  bukan bagian dari versi).
- entry_versions: id, entry_id, version_no, title, url, username, password_ct (ciphertext), password_nonce, created_at, change_note.
- Satu entri = banyak versi; versi tidak pernah di-update atau dihapus kecuali entrinya dihapus permanen.

## Target performa (perangkat kelas menengah)
- Cold start sampai layar kunci tampil: di bawah 500 ms.
- Unlock berhasil sampai daftar tampil: di bawah 300 ms (di luar waktu KDF).
- Scroll daftar 1.000 entri tanpa frame drop (LazyColumn dengan key stabil, tanpa dekripsi password per baris).
- Salin password dari ketukan: di bawah 100 ms.
- Wajib: R8 full mode, Baseline Profile, Macrobenchmark untuk startup dan scroll.

## Testing
- Unit test kripto: known-answer test, ciphertext dimodifikasi harus ditolak, password salah harus ditolak.
- Instrumented test: Room + SQLCipher, migrasi skema, alur backup lalu import bolak-balik.
- Compose UI test: ketuk = salin, ketuk dua kali = popup lihat password (salin tetap terjadi di ketukan pertama),
  swipe kiri = edit, swipe kanan = hapus + undo, tekan lama = multi-select.
- Lint: ktlint + detekt + Android Lint, semua wajib lulus di PR.
- Compose UI test urutkan: tekan lama + seret memindahkan baris dan menyimpan sort_index dalam satu transaksi setelah dilepas
  (bukan per frame), tekan lama tanpa seret = multi-select, seret nonaktif saat mencari, aksi TalkBack pindah atas/bawah.
