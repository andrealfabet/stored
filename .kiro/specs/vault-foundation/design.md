# Design: vault-foundation (spec 1 dari 5)

Status: **disetujui** (review 16 Des 2026)
Tiket: STR-4 · Requirements: [requirements.md](requirements.md) (disetujui)
Desain visual: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (halaman "Desain UI": `ui-00` sampai `ui-05`, `ui-11`)

## 1. Ringkasan

Satu modul `:app`, single-activity, Compose. Semua rahasia bermula dari satu Vault Key (VK) acak yang hanya ada
di memori saat sesi terbuka. Di disk hanya ada VK yang dibungkus: satu bungkus untuk jalur PIN (Argon2id lalu
Keystore) dan satu, opsional, untuk jalur sidik jari (Keystore dengan autentikasi biometrik). Database Room
dienkripsi penuh oleh SQLCipher memakai kunci turunan dari VK.

Akar aplikasi hanya mengenal dua keadaan: **terkunci** (layar kunci atau onboarding) dan **terbuka** (graf
navigasi aplikasi). Perpindahan antara keduanya dikendalikan satu komponen, `SessionManager`.

## 2. Arsitektur dan komponen

```mermaid
flowchart TB
  subgraph ui["ui/"]
    MainActivity["MainActivity (FragmentActivity)\nFLAG_SECURE sebelum setContent"]
    Root["StoredRoot: Locked | Unlocked"]
    Onb["onboarding/: Buat PIN, Ulangi PIN, Sidik jari"]
    Lock["lock/: Layar kunci, Jeda"]
    Settings["settings/: bagian Keamanan, Ganti PIN"]
    DS["designsystem/: tema, komponen, SecureDialog, SecureBottomSheet"]
  end
  subgraph security["security/"]
    Session["SessionManager\nStateFlow<SessionState>"]
    AutoLock["AutoLockObserver\nProcessLifecycle + SCREEN_OFF"]
    Attempts["AttemptLimiter\nhitungan gagal + jeda"]
    Bio["BiometricGate\nBiometricPrompt + CryptoObject"]
  end
  subgraph crypto["crypto/ (murni Kotlin, bisa diuji di JVM)"]
    KH["KeyHierarchy"]
    Argon["Argon2idKdf + Calibrator"]
    Hkdf["Hkdf (HMAC-SHA256)"]
    Gcm["AesGcm"]
    KS["KeystoreKeys (interface)\nAndroidKeystoreKeys (impl)"]
  end
  subgraph data["data/"]
    Blob["KeyBlobStore\nnoBackupFilesDir/vault/keys.json"]
    Db["StoredDatabase (Room + SQLCipher)"]
    Prefs["SecurityPrefs (DataStore, non-rahasia)"]
  end
  MainActivity --> Root
  Root --> Onb & Lock & Settings
  Onb & Lock & Settings --> Session
  Lock --> Bio
  Session --> KH & Db & Attempts
  AutoLock --> Session
  KH --> Argon & Hkdf & Gcm & KS & Blob
  Attempts --> Prefs
```

| Komponen | Tanggung jawab | REQ |
| --- | --- | --- |
| `KeyHierarchy` | Membuat VK, membungkus dan membuka bungkus VK lewat PIN atau biometrik, menurunkan dbKey dan fieldKey. | REQ-1.6, REQ-3.10, REQ-4.3, REQ-5.1 sampai REQ-5.6, REQ-9.2 |
| `Argon2idKdf`, `Argon2Calibrator` | Argon2id dari Bouncy Castle; kalibrasi parameter saat setup. | REQ-5.5 |
| `Hkdf`, `AesGcm` | HKDF-SHA256 (RFC 5869) dan AES-256-GCM dengan nonce 96-bit acak. | REQ-5.6, REQ-5.9 |
| `KeystoreKeys` | Kunci wrap PIN dan kunci biometrik di AndroidKeyStore, StrongBox bila ada. Diabstraksikan agar `crypto/` bisa diuji di JVM. | REQ-5.2 sampai REQ-5.4 |
| `KeyBlobStore` | Menyimpan blob kunci dan parameter KDF, tulis atomik (file `.new` + fsync + rename atomik, pola yang sama dengan `AtomicFile`), penanda setup selesai. | REQ-1.8, REQ-5.1 |
| `StoredDatabase` | Room di atas SQLCipher; dibuka dengan dbKey, ditutup saat kunci. | REQ-5.7, REQ-5.8 |
| `SessionManager` | Satu-satunya pemilik VK di memori; `unlockWithPin`, `unlockWithBiometric`, `lock`; menerbitkan `SessionState`. | REQ-3.3, REQ-6.1, REQ-6.4 sampai REQ-6.6 |
| `AttemptLimiter` | Hitungan gagal persisten, jeda bertingkat dengan jam monotonic, pemicu hapus vault. | REQ-3.4 sampai REQ-3.9, REQ-3.11, REQ-9.6 |
| `AutoLockObserver` | Mengunci saat background melewati batas atau layar mati. | REQ-6.2, REQ-6.3 |
| `BiometricGate` | Ketersediaan biometrik, prompt, penanganan kunci yang tidak valid. | REQ-2, REQ-4 |
| `designsystem/` | Tema dari lembar Fondasi; `SecureDialog`, `SecureBottomSheet`, `SecurePopup`; `PinKeypad` dengan `filterTouchesWhenObscured`. | REQ-7, REQ-10 |

## 3. Hierarki kunci

```mermaid
flowchart LR
  PIN["PIN (6-16 digit)"] -->|"Argon2id(salt_pin, m, t, p)"| pinKey
  VK["VK: 32 byte SecureRandom"]
  pinKey -->|"AES-256-GCM wrap"| inner["innerPinWrap"]
  VK --> inner
  inner -->|"AES-GCM dengan kunci Keystore\n'stored.pin.wrap' (tanpa user auth)"| pinBlob[("pinBlob di disk")]
  VK -->|"AES-GCM dengan kunci Keystore\n'stored.bio.wrap' (BIOMETRIC_STRONG,\nbatal saat enrollment baru)"| bioBlob[("bioBlob di disk, opsional")]
  VK -->|"HKDF-SHA256 'stored/db/v1'"| dbKey["dbKey: raw key SQLCipher"]
  VK -->|"HKDF-SHA256 'stored/field/v1'"| fieldKey["fieldKey: kolom password (spec 2)"]
```

- Brute force PIN hanya bisa di perangkat itu: lapisan luar `pinBlob` membutuhkan kunci Keystore yang tidak bisa diekspor.
- Verifikasi PIN = mencoba membuka `innerPinWrap`. Kegagalan tag GCM berarti PIN salah. Tidak ada hash PIN terpisah (REQ-3.10).
- AAD untuk setiap bungkus berisi label jalur dan versi format (`"stored/pin/v1"`, `"stored/bio/v1"`), agar blob tidak bisa ditukar antar jalur.
- Ganti PIN: buka bungkus dengan PIN lama, buat salt baru, bungkus ulang, tulis atomik. Database tidak disentuh (REQ-9.2).

### Format `keys.json` (versi 1)

Disimpan di `noBackupFilesDir/vault/keys.json`. Ditulis atomik: isi baru ke `keys.json.new`, fsync, lalu rename atomik menimpa `keys.json` (pola `AtomicFile`, ditulis dengan java.nio agar bisa diuji di JVM).

```json
{
  "v": 1,
  "setupComplete": true,
  "pin": { "kdf": "argon2id", "m": 65536, "t": 3, "p": 1, "salt": "<b64 16 byte>",
           "len": 6, "outerIv": "<b64 12>", "outer": "<b64>" },
  "bio": { "iv": "<b64 12>", "ct": "<b64>" }
}
```

`outer` adalah segel kunci Keystore `stored.pin.wrap` atas `innerNonce || inner`, dengan `inner` = VK disegel pinKey. Lapisan dalam tidak pernah ditulis sendiri ke disk, sehingga brute force PIN tetap butuh Keystore perangkat (STR-7, koreksi dari draf yang sempat mencantumkan `innerNonce`/`inner` sebagai field terpisah). `bio` tidak ada jika sidik jari tidak aktif. Tidak ada metadata vault (jumlah entri, title) di file ini.

`len` adalah panjang PIN (6-16) untuk verifikasi otomatis di layar kunci (REQ-3.12, REQ-5.11, ADR-11). Ditulis saat
setup dan setiap Ganti PIN bersama salt baru. Pembaca menolak `len` yang tidak ada atau di luar 6-16 sebagai
`KeyBlobRead.Corrupt`. Field ini ditambahkan ke versi 1 tanpa menaikkan `v`, karena belum ada rilis yang menulis
`keys.json` (`main` belum berisi kode fondasi); vault di instalasi debug lama terbaca rusak dan perlu Clear data.

## 4. Alur utama

### Setup (REQ-1, REQ-2)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant O as Onboarding
  participant S as SessionManager
  participant K as KeyHierarchy
  participant B as KeyBlobStore
  participant D as StoredDatabase
  U->>O: Buat PIN, Ulangi PIN
  O->>S: createVault(pin)
  S->>B: hapus sisa setup jika setupComplete != true
  S->>K: kalibrasi Argon2id, buat VK, bungkus dua lapis
  K->>B: tulis keys.json (setupComplete=false)
  S->>D: buat database dengan dbKey, skema v1
  S->>B: tulis setupComplete=true (atomik, langkah terakhir)
  S-->>O: Unlocked
  alt BIOMETRIC_STRONG tersedia
    O->>U: Langkah 2: tawarkan sidik jari
  else
    O->>U: Daftar kosong
  end
```

Jika proses mati sebelum `setupComplete=true`, saat start berikutnya `KeyBlobStore` dan file database dihapus, kunci Keystore milik Stored dihapus, lalu onboarding mulai lagi (REQ-1.8).

### Buka kunci dengan PIN (REQ-3)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant L as LockScreen
  participant A as AttemptLimiter
  participant S as SessionManager
  participant K as KeyHierarchy
  participant D as StoredDatabase
  U->>L: PIN
  L->>A: boleh mencoba?
  alt sedang jeda
    A-->>L: Cooldown(sisa)
  else
    L->>S: unlockWithPin(pin) di Dispatchers.Default
    S->>K: Keystore buka lapisan luar, Argon2id, buka lapisan dalam
    alt tag GCM gagal
      S->>A: recordFailure()
      A-->>L: WrongPin atau Cooldown atau Wiped
    else berhasil
      S->>A: reset()
      S->>D: buka dengan dbKey
      S-->>L: Unlocked
    end
  end
```

### Buka kunci dengan sidik jari (REQ-4)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant L as LockScreen
  participant G as BiometricGate
  participant S as SessionManager
  L->>G: prompt otomatis sekali (REQ-4.1)
  G->>G: Cipher DECRYPT dengan kunci 'stored.bio.wrap' + IV dari bioBlob
  alt KeyPermanentlyInvalidatedException
    G->>S: disableBiometric() hapus kunci dan bioBlob
    G-->>L: pesan "Sidik jari di perangkat berubah..."
  else prompt berhasil
    G->>S: unlockWithBiometric(authenticatedCipher)
    S-->>L: Unlocked
  else dibatalkan
    G-->>L: tetap di keypad PIN
  end
```

### Kunci (REQ-6)

```mermaid
sequenceDiagram
  participant P as ProcessLifecycleOwner
  participant R as SCREEN_OFF receiver
  participant O as AutoLockObserver
  participant S as SessionManager
  P->>O: ON_STOP
  alt layar mati (isInteractive false) atau batas "Langsung"
    O->>S: lock()
  else
    O->>O: catat elapsedRealtime, mulai timer batas
  end
  P->>O: ON_START
  O->>S: lock() jika jeda background > batas
  R->>O: ACTION_SCREEN_OFF
  O->>S: lock()
  S->>S: VK.fill(0), dbKey.fill(0), fieldKey.fill(0)
  S->>S: tutup database, state -> Locked
```

Batas "Langsung" mengunci saat `ON_STOP`, begitu juga `ON_STOP` yang terjadi saat layar sudah atau sedang mati
(ADR-6). Broadcast `SCREEN_OFF` hanya bisa diandalkan selama aplikasi tidak cached. Saat state menjadi `Locked`, `StoredRoot` mengganti seluruh graf navigasi dengan layar kunci, sehingga back stack dan ViewModel layar vault ikut dibuang (REQ-6.5, REQ-6.6).

## 5. Model data dan skema Room

Skema versi 1 (REQ-5.8). Kolom password sudah disiapkan untuk spec 2; spec ini tidak menulis entri.

| Tabel | Kolom |
| --- | --- |
| `entries` | `id` TEXT PK (UUID), `current_version_id` TEXT, `sort_index` INTEGER NOT NULL DEFAULT 0, `created_at` INTEGER, `deleted_at` INTEGER NULL |
| `entry_versions` | `id` TEXT PK, `entry_id` TEXT FK ke `entries.id` ON DELETE CASCADE, `version_no` INTEGER, `title` TEXT, `url` TEXT NULL, `username` TEXT NULL, `password_ct` BLOB, `password_nonce` BLOB, `created_at` INTEGER, `change_note` TEXT NULL |
| Indeks | `entry_versions(entry_id, version_no)` UNIQUE, `entries(sort_index)` |

**Strategi migrasi:** `exportSchema = true` dengan skema JSON di `app/schemas/` (di-commit). Setiap perubahan skema berikutnya wajib `Migration` atau `AutoMigration` eksplisit plus test `MigrationTestHelper`. `fallbackToDestructiveMigration` dilarang (detekt `ForbiddenMethodCall`).

**Data non-rahasia** di DataStore `security_prefs`: `failedAttempts`, `lockoutUntilElapsed`, `lockoutBootCount`, `autoLockTimeout`, `wipeAfterTenEnabled`, `biometricEnabled`. Tidak ada rahasia di sini.

## 6. Keputusan teknis (ADR)

### ADR-1 Parameter Argon2id untuk PIN

- **Konteks:** PIN hanya 6-16 digit, ruang tebakan kecil. Brute force sudah dibatasi Keystore (hanya di perangkat), jeda bertingkat, dan opsi hapus vault. Argon2id menambah biaya per tebakan tanpa membuat unlock terasa lambat.
- **Pilihan:** memori tetap `m = 64 MiB`, `p = 1`; `t` dikalibrasi saat setup: mulai `t = 2`, naikkan sampai satu derivasi memakan 300-500 ms (median 3 kali ukur), batas atas `t = 10`. Jika `t = 2` sudah lebih dari 500 ms (perangkat sangat lambat), turunkan `m` ke 32 MiB, batas bawah `m = 32 MiB, t = 2`.
- **Alasan:** memori 64 MiB membuat serangan GPU mahal tanpa berisiko OOM di perangkat menengah; mengkalibrasi `t` lebih stabil daripada mengkalibrasi `m`.
- **Konsekuensi:** parameter disimpan per vault di `keys.json`. Ganti PIN mengkalibrasi ulang. Unlock PIN yang KDF-nya di bawah 300 ms menaikkan biaya di belakang layar (hardening-release ADR-49). Unlock PIN = sekitar 400 ms KDF + operasi Keystore; target REQ-NF.2 diukur di luar waktu KDF.

### ADR-2 Biometrik di API 29

- **Konteks:** `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` hanya ada mulai API 30, sedangkan minSdk 29.
- **Pilihan:** API 30+ memakai `setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)`. API 29 memakai `setUserAuthenticationValidityDurationSeconds(-1)` (autentikasi per penggunaan, yang di API 29 berarti biometrik). Keduanya dengan `setInvalidatedByBiometricEnrollment(true)`.
- **Konsekuensi:** satu cabang `Build.VERSION.SDK_INT` di `AndroidKeystoreKeys`, diuji di emulator API 29 dan API terbaru.

### ADR-3 Hitungan gagal dan jeda

- **Konteks:** jeda harus tahan restart proses dan perubahan jam (REQ-3.5, REQ-3.8).
- **Pilihan:** simpan `failedAttempts` dan `lockoutUntilElapsed` (nilai `SystemClock.elapsedRealtime()`) di DataStore, bersama `Settings.Global.BOOT_COUNT`. Jika boot count berubah (perangkat restart), sisa jeda diulang penuh.
- **Konsekuensi:** penyerang dengan root bisa mengatur ulang hitungan; ini di luar model ancaman (lihat bagian 9). Brute force tetap terikat ke perangkat oleh Keystore dan diperlambat Argon2id.

### ADR-4 SQLCipher dengan Room

- **Konteks:** steering mewajibkan `net.zetetic:sqlcipher-android` lewat `openHelperFactory`.
- **Pilihan:** `SupportOpenHelperFactory(dbKey)` dari sqlcipher-android, `System.loadLibrary("sqlcipher")` saat aplikasi start, raw key 32 byte. Database dibuka hanya oleh `SessionManager` setelah unlock dan ditutup saat kunci.
- **Konsekuensi:** versi Room yang dipakai harus tetap mendukung `openHelperFactory` berbasis SupportSQLite (lihat bagian 11). Salinan `dbKey` yang diberikan ke factory di-wipe setelah database terbuka, sejauh API mengizinkan.

### ADR-5 Pembungkus dialog aman

- **Konteks:** setiap Dialog, Popup, dan ModalBottomSheet membuat window sendiri, sehingga `FLAG_SECURE` Activity tidak berlaku otomatis (REQ-7.2).
- **Pilihan:** `designsystem/secure/` menyediakan `SecureDialog`, `SecureAlertDialog`, `SecurePopup`, `SecureBottomSheet` yang selalu mengatur `securePolicy = SecureFlagPolicy.SecureOn`. detekt `ForbiddenImport` melarang import langsung `Dialog`, `AlertDialog`, `Popup`, dan `ModalBottomSheet` di luar paket itu.
- **Konsekuensi:** kesalahan terlihat di CI, bukan di review manual.

### ADR-6 Kunci saat layar mati

- **Pilihan:** `BroadcastReceiver` untuk `ACTION_SCREEN_OFF` yang didaftarkan lewat `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)` selama proses hidup; ditambah `ProcessLifecycleOwner` untuk batas waktu background.
- **Konsekuensi:** tidak perlu permission tambahan; receiver tidak diekspor (REQ-8.3).
- **Revisi STR-16 (21 Des 2026):** di Android 14+ dan pada manajer daya vendor (terlihat di Infinix Note 50, Android 16:
  `SKIPPED` dengan alasan "Hiber/broadcast restricted queue"), broadcast ini tidak sampai ke aplikasi yang sudah cached.
  Karena itu `AutoLockObserver` juga mengunci saat `ON_STOP` bila `PowerManager.isInteractive` bernilai false. Ini
  menutup kasus layar dimatikan saat Stored di foreground meskipun broadcast terlambat atau dibuang, karena proses
  pindah ke `ON_STOP` setelah layar mati. Layar mati saat Stored sudah di background hanya dijamin oleh batas
  REQ-6.2 (default 30 detik). Alternatif yang ditolak: heuristik tidur dalam (`elapsedRealtime` dibanding
  `uptimeMillis`, tidak andal saat dicas) dan default "Langsung" (mengubah keputusan produk).

### ADR-7 Font dibundel

- **Pilihan:** Space Grotesk dan Inter (lisensi OFL) dibundel di `res/font`, bukan Downloadable Fonts, agar tidak bergantung pada provider atau jaringan.
- **Konsekuensi:** ukuran APK naik beberapa ratus KB; diimbangi subset Latin.

### ADR-8 Room 2.8.5, bukan Room 3

- **Konteks:** Room 3 (`androidx.room3` 3.0.3) sudah stabil, tetapi menghapus SupportSQLite dan `openHelperFactory` serta mewajibkan `SQLiteDriver`. Steering menyebut integrasi lewat `openHelperFactory`.
- **Pilihan:** Room 2.8.5 dengan `net.zetetic.database.sqlcipher.SupportOpenHelperFactory(byte[])`. API ini masih ada dan tidak deprecated di Room 2.8.5.
- **Alasan:** sesuai steering, jalur integrasi SQLCipher yang paling banyak dipakai, dan `MigrationTestHelper` berbasis SupportSQLite tersedia.
- **Konsekuensi:** pindah ke Room 3 nanti (sqlcipher-android juga menyediakan `SQLCipherDriver` untuk Room 3) butuh tiket sendiri dan perubahan steering. Semua akses database lewat DAO dan repository agar perpindahan itu terlokalisasi.

### ADR-9 BiometricPrompt klasik

- **Konteks:** biometric 1.4.0 menambah API baru `registerForAuthenticationResult()` berbasis `ComponentActivity`.
- **Pilihan:** tetap memakai `BiometricPrompt` klasik dengan `CryptoObject`, sehingga `MainActivity` adalah `FragmentActivity` (fragment 1.9.1).
- **Konsekuensi:** pola CryptoObject yang terdokumentasi luas dan sesuai steering; evaluasi API baru bisa dilakukan di spec 5.

### ADR-10 Build lokal di Windows

- **Konteks:** di laptop pengembang, sebagian `.exe` diblokir kebijakan IT (build Flutter/Dart sebelumnya gagal dan dipindah ke GitHub Actions). Stored tidak memakai Dart. Build Android lewat Gradle memakai `java.exe` dari JDK di Program Files dan alat SDK seperti `aapt2.exe`.
- **Pilihan:** build lokal dengan JDK 21 dan Android SDK yang sudah terpasang, dicoba saat bootstrap (task pertama). Jika `aapt2.exe` dari cache Gradle diblokir, arahkan `android.aapt2FromMavenOverride` ke `aapt2.exe` di `build-tools` SDK. Workflow GitHub Actions tetap disiapkan dengan `workflow_dispatch` dan artefak APK debug sebagai jalur cadangan.
- **Konsekuensi:** task bootstrap mencatat hasil uji build lokal di README.

### ADR-11 Verifikasi PIN otomatis dengan panjang PIN tersimpan

- **Konteks:** artboard `ui-03` dan `ui-04` hanya berisi titik dan keypad, tanpa tombol kirim. PIN 6-16 digit dan
  sebelumnya tidak ada data yang menyebut panjangnya, sehingga layar kunci tidak tahu kapan PIN selesai diketik.
  Mencoba verifikasi di setiap digit mulai digit ke-6 tidak mungkin: setiap percobaan salah menambah hitungan gagal.
- **Pilihan:** simpan panjang PIN sebagai `pin.len` di `keys.json`; layar kunci memverifikasi saat digit ke-`len`
  masuk. Alternatif yang ditolak: tombol "Buka" seperti "Lanjut" di `ui-01` (mengubah desain yang disetujui, satu
  ketukan tambahan), dan tombol Enter di keypad (mengubah `PinKeypad` dan tata letak `ui-03`/`ui-04`).
- **Alasan:** sesuai desain yang disetujui (titik `ui-03` sudah menampilkan slot sebanyak panjang PIN) dan satu
  ketukan lebih sedikit. `keys.json` ada di penyimpanan internal aplikasi, yang tidak terbaca malware tanpa root
  (model ancaman 1) dan dikecualikan dari backup Android (REQ-8.2). Brute force tetap hanya bisa di perangkat,
  karena lapisan luar butuh kunci Keystore, dan setiap tebakan memakan waktu Argon2id serta tunduk pada jeda.
- **Konsekuensi:** siapa pun yang bisa membaca `keys.json` (root, ekstraksi fisik) mengetahui panjang PIN, sehingga
  ruang tebakan menyusut dari semua panjang 6-16 menjadi satu panjang. Panjang juga terlihat dari jumlah slot titik di
  layar. `len` tidak masuk AAD: mengubahnya hanya membuat verifikasi otomatis gagal (setara merusak file), tidak
  melemahkan bungkus. Tercatat di bagian 9.

## 7. State UI

| Layar | State |
| --- | --- |
| Buat PIN | `Entering(digits)`, `TooShort`, `Confirming(digits)`, `Mismatch`, `Creating` (proses, keypad diabaikan), `Failed(retry)` |
| Sidik jari (onboarding) | `Offer`, `Prompting`, `Cancelled` -> lanjut, `Enabled` -> lanjut |
| Layar kunci | `Idle(digitsCount, pinLength)` (verifikasi otomatis saat `digitsCount == pinLength`, ADR-11), `Verifying` (keypad diabaikan), `WrongPin(attemptsLeftBeforeCooldown)`, `Cooldown(remainingSec)` (angka nonaktif, sidik jari tetap aktif), `BiometricPrompting`, `BiometricInvalidated` (pesan), `Wiped` -> onboarding |
| Pengaturan Keamanan | `biometricEnabled`, `autoLockTimeout`, `wipeAfterTen`; dialog konfirmasi hapus vault (SecureAlertDialog); alur Ganti PIN: `OldPin` -> `NewPin` -> `ConfirmNewPin` -> `Rewrapping` -> `Done` |

UiState tidak pernah memuat digit PIN sebagai `String`; digit disimpan sebagai `CharArray` di ViewModel dan di-wipe setelah dipakai atau saat ViewModel dibersihkan.

## 8. Strategi testing

| Test | Jenis | REQ |
| --- | --- | --- |
| HKDF known-answer (RFC 5869 kasus 1-3) | Unit JVM | REQ-5.6, REQ-NF.5 |
| AES-GCM: round trip, ciphertext/nonce/AAD diubah 1 byte ditolak | Unit JVM | REQ-5.9, REQ-NF.5 |
| Argon2id known-answer (RFC 9106) dan kalibrator (dengan jam palsu) | Unit JVM | REQ-5.5 |
| KeyHierarchy dengan `FakeKeystoreKeys`: setup, PIN benar/salah, ganti PIN tanpa mengubah dbKey | Unit JVM | REQ-1.6, REQ-3.10, REQ-9.2 |
| AttemptLimiter: jeda di kegagalan ke-3, berlipat dua, jam palsu, boot count berubah, hapus di ke-10, sidik jari tidak dihitung | Unit JVM | REQ-3.4 sampai REQ-3.9, REQ-3.11, REQ-9.6 |
| AndroidKeystoreKeys: StrongBox fallback, kunci biometrik batal setelah enrollment (emulator `adb emu finger`) | Instrumented | REQ-4.5, REQ-5.3, REQ-5.4 |
| SQLCipher: file database tidak terbaca tanpa kunci, terbuka dengan dbKey, skema v1 cocok dengan JSON | Instrumented | REQ-5.7, REQ-5.8 |
| Setup terputus: marker belum tertulis, start ulang membersihkan sisa | Instrumented | REQ-1.8 |
| SessionManager: lock mengosongkan kunci (cek isi ByteArray nol), database tertutup | Unit + instrumented | REQ-6.1, REQ-6.5 |
| AutoLock: background melewati batas, layar mati | Instrumented | REQ-6.2, REQ-6.3 |
| Compose UI: Buat PIN, Ulangi PIN mismatch, tombol Lanjut nonaktif di bawah 6 digit, keypad jeda | Compose UI | REQ-1.2 sampai REQ-1.5, REQ-3.7 |
| FLAG_SECURE di Activity dan `SecureDialog` (cek `WindowManager.LayoutParams.flags`) | Instrumented | REQ-7.1, REQ-7.2 |
| Merged manifest: tidak ada `INTERNET`, `allowBackup=false`, hanya launcher yang exported | Task Gradle di CI | REQ-8.1 sampai REQ-8.3 |
| Release build: tidak ada `android.util.Log` di dex (cek dengan `apkanalyzer`/dexdump) | CI | REQ-8.4 |
| TalkBack label keypad, target 48 dp | Compose UI (semantics) | REQ-10.3, REQ-10.4 |
| Startup dan unlock diukur dengan Macrobenchmark | Spec 5, ukur awal di sini secara manual | REQ-NF.1, REQ-NF.2 |

CI di GitHub Actions: build, unit test, ktlint, detekt, Android Lint, cek manifest pada setiap PR; instrumented test (emulator API 29 dan API terbaru) pada PR ke `release/*` dan `main`, sesuai git-workflow.md.

## 9. Batasan keamanan yang tidak bisa dijamin

- **Root atau malware dengan akses root/accessibility saat vault terbuka** bisa membaca memori, input keypad, atau isi layar. Stored memperkecil jendela itu (kunci otomatis, wipe memori), tetapi tidak bisa mencegahnya.
- **Wipe memori tidak sempurna di JVM:** `String` dan salinan internal (misalnya di library atau JIT) bisa tertinggal sampai di-GC. Karena itu rahasia dipegang sebagai `ByteArray`/`CharArray`, tetapi jaminan penuh tidak mungkin.
- **Hitungan gagal bisa di-reset oleh root** (ADR-3). Perlindungan utamanya tetap Keystore (brute force hanya di perangkat) dan Argon2id.
- **StrongBox tidak tersedia di semua perangkat;** fallback ke TEE tetap hardware-backed di perangkat yang lulus sertifikasi, tetapi lebih lemah terhadap serangan fisik.
- **Panjang PIN tersimpan polos** di `keys.json` dan terlihat dari slot titik layar kunci (ADR-11). Penyerang dengan
  root atau akses fisik ke file hanya perlu menebak PIN sepanjang itu; tebakan tetap harus lewat Keystore perangkat,
  Argon2id, dan jeda.
- **Layar mati saat Stored sudah di background** tidak selalu mengunci saat itu juga: Android 14+ dan manajer daya
  vendor menahan atau membuang `ACTION_SCREEN_OFF` untuk aplikasi cached (ADR-6, revisi STR-16). Vault tetap terkunci
  paling lambat pada batas kunci otomatis (REQ-6.2), dan langsung terkunci jika batasnya "Langsung".
- **Lupa PIN = data hilang.** Tidak ada pemulihan; backup (spec 4) adalah satu-satunya jalan.

## 10. Struktur paket

```
app/src/main/java/.../stored/
  StoredApp.kt                  (Hilt, loadLibrary sqlcipher)
  MainActivity.kt               (FragmentActivity, FLAG_SECURE)
  crypto/  AesGcm, Hkdf, Argon2idKdf, Argon2Calibrator, KeyHierarchy, KeystoreKeys, AndroidKeystoreKeys
  data/    KeyBlobStore, StoredDatabase, entity/, dao/, SecurityPrefs
  security/ SessionManager, SessionState, AttemptLimiter, AutoLockObserver, BiometricGate
  ui/      StoredRoot, onboarding/, lock/, settings/, vault/EmptyVaultScreen
  ui/designsystem/ Theme, Color, Type, Shape, PinKeypad, PinDots, Buttons, secure/
```

## 11. Versi library dan sumber

_Diisi dari dokumentasi resmi (dicek 16 Des 2026)._

| Komponen | Versi stabil | Sumber |
| --- | --- | --- |
| Android Gradle Plugin | 9.5.3 (butuh Gradle 9.6.0, JDK 17+) | developer.android.com/build/releases/gradle-plugin |
| Kotlin / KSP | 2.5.0 / 2.3.15 | github.com/JetBrains/kotlin/releases, github.com/google/ksp/releases |
| Compose BOM | 2026.12.00 (material3 1.5.0, ui 1.13.1) | developer.android.com/develop/ui/compose/bom/bom-mapping |
| Room | 2.8.5 (lihat ADR-8) | developer.android.com/jetpack/androidx/releases/room |
| sqlcipher-android | 4.22.0 (androidx.sqlite 2.7.x) | github.com/sqlcipher/sqlcipher-android, Maven Central |
| androidx.biometric | 1.4.0 | developer.android.com/jetpack/androidx/releases/biometric |
| Dagger Hilt / androidx.hilt | 2.61 / 1.4.0 | github.com/google/dagger/releases, developer.android.com/jetpack/androidx/versions |
| bcprov-jdk18on | 1.87 (`Argon2BytesGenerator`, `Argon2Parameters` ada) | Maven Central |
| lifecycle (termasuk lifecycle-process) | 2.11.1 | developer.android.com/jetpack/androidx/versions |
| navigation-compose | 2.10.2 | sama |
| activity-compose / core-ktx / fragment | 1.13.0 / 1.19.1 / 1.9.1 | sama |
| datastore-preferences | 1.3.0 | sama |
| kotlinx-coroutines / kotlinx-serialization | 1.11.0 / 1.13.0 | Maven Central |
| ktlint / plugin Gradle | 2.0.0 (koordinat baru `io.github.ktlint.core`) / `org.jlleitschuh.gradle.ktlint` 15.0.1 | github.com/pinterest/ktlint/releases, plugins.gradle.org |
| detekt | 1.23.8 (2.x masih alpha, tidak dipakai) | github.com/detekt/detekt |
| benchmark, baselineprofile / profileinstaller | 1.5.0 / 1.4.1 | developer.android.com/jetpack/androidx/versions |
| compileSdk / targetSdk | 37 (Android 17); dikonfirmasi ulang di SDK Manager saat bootstrap. SDK lokal saat ini punya platform 36 dan build-tools 37.0.0 | developer.android.com/about/versions/17/setup-sdk |

API yang dikonfirmasi dari referensi resmi:
- `ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn)` tersedia di material3 (sejak 1.2.0, masih berlaku di 1.5.0).
- `setUserAuthenticationParameters` ditambahkan di API 30; di API 29 dipakai `setUserAuthenticationValidityDurationSeconds(-1)` (autentikasi per penggunaan, hanya lewat `BiometricPrompt.CryptoObject`). Mendukung ADR-2.
- sqlcipher-android mewajibkan `System.loadLibrary("sqlcipher")` sebelum operasi database apa pun.

Versi dicatat di `gradle/libs.versions.toml` saat bootstrap dan dicek ulang saat itu.
