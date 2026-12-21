# Requirements: vault-foundation (spec 1 dari 5)

Status: **disetujui** (review 16 Des 2026, dengan revisi: jeda setelah 3 kali salah)
Tiket: STR-4 · Branch: `feature/STR-4-spec-vault-foundation`
Sumber kebenaran: `.kiro/steering/` (product.md, tech.md, security.md, git-workflow.md)
Desain yang disetujui: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (halaman "Desain UI")

## Pengantar

Spec ini membangun fondasi keamanan Stored: hierarki kunci, database terenkripsi, pembuatan PIN,
buka kunci dengan PIN dan sidik jari, kunci otomatis, perlindungan layar, dan pengerasan manifest/build.
Semua spec berikutnya (entri, riwayat, backup, rilis) bergantung pada spec ini.

**Di dalam scope**
- Onboarding: Buat PIN, konfirmasi PIN, tawaran sidik jari.
- Layar kunci: PIN, sidik jari, jeda setelah PIN salah, opsi hapus vault.
- Hierarki kunci (VK, pinKey, kunci Keystore, dbKey, fieldKey) dan database Room + SQLCipher dengan skema awal.
- Sesi: VK di memori, kunci otomatis, wipe saat terkunci.
- Anti-capture (FLAG_SECURE, dialog aman, filterTouchesWhenObscured).
- Bagian "Keamanan" di layar Pengaturan: sidik jari, Ganti PIN, Kunci otomatis, Hapus vault setelah 10 kali gagal.
- Manifest dan build: tanpa INTERNET, tanpa backup Android, komponen tidak diekspor, log bersih di release.
- Tema Compose dari lembar "Fondasi desain" (warna, tipografi, bentuk) dan ikon aplikasi dari STR-1.

**Di luar scope (spec lain)**
- Daftar entri, cari, salin, popup lihat password, geser, urutkan, multi-select, clipboard: spec 2 `vault-entries`.
- Riwayat versi: spec 3 `entry-history`.
- Backup dan import, termasuk baris "Data" di Pengaturan: spec 4 `backup-restore`.
- Baseline Profile, Macrobenchmark, audit keamanan dan aksesibilitas menyeluruh, konfigurasi rilis: spec 5 `hardening-release`.

Setelah unlock, spec ini cukup menampilkan layar "Daftar kosong" (artboard `ui-05`) sebagai tujuan sementara.

## Glosarium

| Istilah | Arti |
| --- | --- |
| Vault | Seluruh data Stored di perangkat: database terenkripsi dan blob kunci. |
| VK (Vault Key) | 32 byte acak dari `SecureRandom`, dibuat sekali saat setup. Akar semua kunci data. |
| pinKey | Kunci 256-bit hasil Argon2id(PIN, salt_pin). |
| Kunci wrap PIN | Kunci AES di AndroidKeyStore, non-exportable, tanpa user authentication. |
| Kunci biometrik | Kunci AES di AndroidKeyStore dengan user authentication `BIOMETRIC_STRONG`, batal jika sidik jari baru didaftarkan. |
| dbKey, fieldKey | HKDF-SHA256(VK, "stored/db/v1") dan HKDF-SHA256(VK, "stored/field/v1"). |
| Sesi terbuka | Keadaan saat VK ada di memori dan database terbuka. |
| Jeda | Periode keypad PIN dinonaktifkan setelah PIN salah berulang. |

## Requirements

### REQ-1 Membuat PIN saat pertama kali

**User story:** Sebagai pengguna baru, saya ingin membuat PIN saat pertama membuka Stored, agar vault saya terkunci sejak awal.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-1.1 | WHEN aplikasi dibuka AND belum ada vault, THE SYSTEM SHALL menampilkan layar "Buat PIN" (langkah 1 dari 2) sebelum layar lain mana pun. |
| REQ-1.2 | THE SYSTEM SHALL menerima PIN berupa digit 0-9 sepanjang 6 sampai 16 digit, dimasukkan lewat keypad di dalam aplikasi (bukan keyboard sistem). |
| REQ-1.3 | WHILE PIN yang dimasukkan kurang dari 6 digit, THE SYSTEM SHALL menonaktifkan tombol "Lanjut". |
| REQ-1.4 | WHEN pengguna menekan "Lanjut", THE SYSTEM SHALL meminta PIN yang sama diketik ulang di layar "Ulangi PIN". |
| REQ-1.5 | IF PIN konfirmasi tidak sama, THEN THE SYSTEM SHALL menampilkan "PIN tidak sama, coba lagi", mengosongkan isian, dan kembali ke langkah membuat PIN. |
| REQ-1.6 | WHEN PIN terkonfirmasi, THE SYSTEM SHALL membuat VK, menurunkan pinKey, membungkus VK dua lapis (REQ-5.2), dan membuat database terenkripsi, lalu baru melanjutkan ke langkah 2. |
| REQ-1.7 | WHILE pembuatan vault berjalan, THE SYSTEM SHALL menampilkan status proses dan mengabaikan input keypad. |
| REQ-1.8 | IF proses setup terhenti sebelum selesai (aplikasi ditutup, proses dimatikan, error), THEN THE SYSTEM SHALL pada pembukaan berikutnya menghapus sisa setup yang tidak lengkap dan memulai lagi dari REQ-1.1. |

### REQ-2 Menawarkan sidik jari

**User story:** Sebagai pengguna, saya ingin membuka Stored dengan sidik jari, agar lebih cepat daripada mengetik PIN.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-2.1 | WHEN setup PIN selesai AND perangkat mendukung `BIOMETRIC_STRONG` dengan minimal satu sidik jari terdaftar, THE SYSTEM SHALL menampilkan layar "Buka dengan sidik jari?" (langkah 2 dari 2). |
| REQ-2.2 | IF perangkat tidak mendukung `BIOMETRIC_STRONG` atau belum ada sidik jari terdaftar, THEN THE SYSTEM SHALL melewati langkah 2 dan membuka sesi. |
| REQ-2.3 | WHEN pengguna menekan "Aktifkan sidik jari", THE SYSTEM SHALL membuat kunci biometrik (REQ-5.3), menampilkan BiometricPrompt dengan CryptoObject, dan setelah berhasil menyimpan VK yang dibungkus kunci tersebut. |
| REQ-2.4 | IF BiometricPrompt dibatalkan atau gagal, THEN THE SYSTEM SHALL membiarkan sidik jari nonaktif, menghapus kunci biometrik yang baru dibuat, dan membuka sesi. |
| REQ-2.5 | WHEN pengguna menekan "Nanti saja", THE SYSTEM SHALL membuka sesi tanpa mengaktifkan sidik jari. |
| REQ-2.6 | THE SYSTEM SHALL memungkinkan sidik jari diaktifkan atau dimatikan kemudian dari Pengaturan (REQ-9.1). |

### REQ-3 Membuka kunci dengan PIN

**User story:** Sebagai pengguna, saya ingin membuka vault dengan PIN, sebagai cara utama yang selalu tersedia.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-3.1 | WHEN aplikasi dibuka atau kembali ke foreground AND vault terkunci, THE SYSTEM SHALL menampilkan layar kunci ("Stored terkunci"). |
| REQ-3.2 | THE SYSTEM SHALL menampilkan jumlah digit yang sudah dimasukkan sebagai titik, tanpa menampilkan digitnya. |
| REQ-3.3 | WHEN PIN yang dimasukkan benar, THE SYSTEM SHALL membuka sesi dan menampilkan layar setelah unlock. |
| REQ-3.4 | IF PIN salah, THEN THE SYSTEM SHALL memberi umpan balik singkat (getar dan pesan), mengosongkan titik, dan menambah hitungan gagal. |
| REQ-3.5 | THE SYSTEM SHALL menyimpan hitungan gagal secara persisten, sehingga tidak ter-reset karena aplikasi ditutup atau proses dimatikan. |
| REQ-3.6 | WHEN hitungan gagal mencapai 3, THE SYSTEM SHALL memulai jeda 30 detik, lalu menggandakan durasi jeda untuk setiap kegagalan berikutnya (60, 120, ... detik). |
| REQ-3.7 | WHILE jeda berlangsung, THE SYSTEM SHALL menonaktifkan tombol angka, menampilkan hitung mundur, dan tetap mengizinkan sidik jari bila aktif. |
| REQ-3.8 | THE SYSTEM SHALL menghitung jeda dengan jam monotonic, sehingga mengubah jam sistem tidak mempersingkat jeda. |
| REQ-3.9 | WHEN unlock berhasil (PIN atau sidik jari), THE SYSTEM SHALL mengatur ulang hitungan gagal ke 0. |
| REQ-3.11 | THE SYSTEM SHALL tidak menghitung kegagalan sidik jari sebagai percobaan PIN gagal. |
| REQ-3.10 | THE SYSTEM SHALL memverifikasi PIN hanya dengan mencoba membuka bungkus VK, tanpa menyimpan hash PIN terpisah. |
| REQ-3.12 | WHEN jumlah digit yang dimasukkan mencapai panjang PIN yang tersimpan (REQ-5.11), THE SYSTEM SHALL memverifikasi PIN secara otomatis tanpa tombol konfirmasi, dan mengabaikan digit tambahan. |

### REQ-4 Membuka kunci dengan sidik jari

**User story:** Sebagai pengguna yang mengaktifkan sidik jari, saya ingin vault terbuka dengan satu sentuhan.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-4.1 | WHEN layar kunci tampil AND sidik jari aktif, THE SYSTEM SHALL menampilkan BiometricPrompt sekali secara otomatis. |
| REQ-4.2 | WHEN pengguna menekan tombol sidik jari di keypad, THE SYSTEM SHALL menampilkan BiometricPrompt lagi. |
| REQ-4.3 | WHEN autentikasi sidik jari berhasil, THE SYSTEM SHALL membuka bungkus VK dengan Cipher dari CryptoObject dan membuka sesi. |
| REQ-4.4 | IF BiometricPrompt dibatalkan, THEN THE SYSTEM SHALL tetap di layar kunci dengan keypad PIN siap dipakai. |
| REQ-4.5 | IF kunci biometrik tidak valid lagi (sidik jari baru didaftarkan atau semua sidik jari dihapus), THEN THE SYSTEM SHALL menonaktifkan sidik jari, menghapus kunci dan blob biometrik, dan menampilkan pesan "Sidik jari di perangkat berubah. Masukkan PIN, lalu aktifkan lagi di Pengaturan." |
| REQ-4.6 | THE SYSTEM SHALL selalu menyediakan PIN sebagai cara membuka kunci, termasuk saat sidik jari aktif. |

### REQ-5 Hierarki kunci dan penyimpanan terenkripsi

**User story:** Sebagai pengguna, saya ingin data saya tidak bisa dibaca tanpa PIN atau sidik jari saya, bahkan jika file aplikasi disalin keluar perangkat.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-5.1 | THE SYSTEM SHALL tidak pernah menyimpan VK, pinKey, dbKey, atau fieldKey dalam bentuk polos di disk. |
| REQ-5.2 | THE SYSTEM SHALL membungkus VK dengan AES-256-GCM memakai pinKey, lalu membungkus hasilnya lagi dengan kunci wrap PIN di AndroidKeyStore. |
| REQ-5.3 | THE SYSTEM SHALL membuat kunci biometrik dengan `setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`, dan `setInvalidatedByBiometricEnrollment(true)`. |
| REQ-5.4 | WHERE StrongBox tersedia, THE SYSTEM SHALL membuat kunci Keystore di StrongBox; selain itu di TEE. |
| REQ-5.5 | WHEN setup berjalan, THE SYSTEM SHALL mengkalibrasi parameter Argon2id agar derivasi pinKey memakan sekitar 300-500 ms di perangkat itu, lalu menyimpan parameter dan salt bersama blob. |
| REQ-5.6 | THE SYSTEM SHALL menurunkan dbKey dan fieldKey dari VK dengan HKDF-SHA256 memakai label "stored/db/v1" dan "stored/field/v1". |
| REQ-5.7 | THE SYSTEM SHALL mengenkripsi seluruh database dengan SQLCipher (`net.zetetic:sqlcipher-android`) memakai dbKey sebagai raw key, lewat Room `openHelperFactory`. |
| REQ-5.8 | THE SYSTEM SHALL membuat skema database versi 1 berisi tabel `entries` (termasuk `sort_index`) dan `entry_versions` sesuai model data di tech.md, dengan strategi migrasi eksplisit (tanpa destructive migration). |
| REQ-5.9 | IF blob kunci atau ciphertext gagal diautentikasi GCM, THEN THE SYSTEM SHALL menolaknya dan tidak pernah memakai hasil dekripsi parsial. |
| REQ-5.10 | THE SYSTEM SHALL tidak memakai `androidx.security:security-crypto` maupun `net.zetetic:android-database-sqlcipher`. |
| REQ-5.11 | WHEN PIN dibuat (REQ-1.6) atau diganti (REQ-9.2), THE SYSTEM SHALL menyimpan panjang PIN (6-16) di blob kunci bersama parameter KDF. Panjang PIN adalah satu-satunya informasi tentang PIN yang disimpan; IF nilainya tidak ada atau di luar 6-16, THEN THE SYSTEM SHALL memperlakukan blob kunci sebagai rusak. |

### REQ-6 Sesi dan kunci otomatis

**User story:** Sebagai pengguna, saya ingin vault terkunci sendiri saat saya tidak memakainya, agar aman jika ponsel ditinggal.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-6.1 | WHILE sesi terbuka, THE SYSTEM SHALL menyimpan VK hanya di memori sebagai ByteArray. |
| REQ-6.2 | WHEN aplikasi berada di background lebih lama dari batas kunci otomatis (Langsung, 30 detik, 1 menit, 5 menit; default 30 detik), THE SYSTEM SHALL mengunci vault. |
| REQ-6.3 | WHEN layar perangkat mati WHILE aplikasi di foreground, THE SYSTEM SHALL mengunci vault saat itu juga. WHEN aplikasi pindah ke background WHILE layar sudah atau sedang mati, THE SYSTEM SHALL mengunci vault saat itu juga, tanpa menunggu batas REQ-6.2. WHEN layar mati WHILE aplikasi sudah di background, THE SYSTEM SHALL mengunci vault paling lambat pada batas REQ-6.2 (lihat keputusan review 9). |
| REQ-6.4 | WHEN proses aplikasi dimulai, THE SYSTEM SHALL memulai dalam keadaan terkunci. |
| REQ-6.5 | WHEN vault dikunci, THE SYSTEM SHALL mengisi VK dan kunci turunan dengan nol, menutup database, membersihkan state UI yang memuat data vault, dan menampilkan layar kunci dengan back stack dikosongkan. |
| REQ-6.6 | WHEN vault terbuka kembali setelah kunci otomatis, THE SYSTEM SHALL kembali ke layar setelah unlock, bukan ke layar terakhir sebelum terkunci. |

### REQ-7 Perlindungan layar

**User story:** Sebagai pengguna, saya ingin isi Stored tidak bisa di-screenshot, direkam, atau terlihat di Recents.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-7.1 | THE SYSTEM SHALL memasang `FLAG_SECURE` pada Activity sebelum `setContent`. |
| REQ-7.2 | THE SYSTEM SHALL menyediakan pembungkus Dialog, Popup, dan ModalBottomSheet yang selalu memakai `SecureFlagPolicy.SecureOn`, dan semua layar wajib memakainya. |
| REQ-7.3 | THE SYSTEM SHALL memasang `filterTouchesWhenObscured` pada keypad PIN dan pada tombol konfirmasi aksi berbahaya. |
| REQ-7.4 | THE SYSTEM SHALL tidak menampilkan rahasia di Toast atau notifikasi. |

### REQ-8 Manifest dan build

**User story:** Sebagai pengguna, saya ingin yakin Stored tidak bisa mengirim data saya ke mana pun.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-8.1 | THE SYSTEM SHALL tidak mendeklarasikan permission `INTERNET` di merged manifest, termasuk dari dependency. |
| REQ-8.2 | THE SYSTEM SHALL mengatur `android:allowBackup="false"` dan memakai `dataExtractionRules` serta `fullBackupContent` yang mengecualikan semua data. |
| REQ-8.3 | THE SYSTEM SHALL mengatur `exported="false"` untuk semua komponen kecuali launcher activity. |
| REQ-8.4 | WHEN build release dibuat, THE SYSTEM SHALL menjalankan R8 full mode yang menghapus pemanggilan `android.util.Log`. |
| REQ-8.5 | THE SYSTEM SHALL tidak menulis PIN, kunci, password, title, atau username ke log di build mana pun. |
| REQ-8.6 | THE SYSTEM SHALL memakai ikon adaptive dari STR-1 (`design/icon/android/res`). |

### REQ-9 Pengaturan keamanan

**User story:** Sebagai pengguna, saya ingin mengatur cara Stored mengunci diri.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-9.1 | THE SYSTEM SHALL menyediakan switch "Buka dengan sidik jari"; menyalakannya menjalankan alur REQ-2.3, mematikannya menghapus kunci dan blob biometrik. |
| REQ-9.2 | WHEN pengguna memilih "Ganti PIN", THE SYSTEM SHALL meminta PIN lama, lalu PIN baru dua kali, lalu membungkus ulang VK tanpa mengenkripsi ulang data. |
| REQ-9.3 | IF PIN lama salah saat Ganti PIN, THEN THE SYSTEM SHALL memperlakukannya sebagai percobaan gagal (REQ-3.4 sampai REQ-3.7). |
| REQ-9.4 | THE SYSTEM SHALL menyediakan pilihan "Kunci otomatis" (Langsung, 30 detik, 1 menit, 5 menit) yang langsung berlaku. |
| REQ-9.5 | THE SYSTEM SHALL menyediakan switch "Hapus vault setelah 10 kali gagal" (default mati); menyalakannya meminta konfirmasi dengan peringatan bahwa data akan hilang permanen. |
| REQ-9.6 | WHILE opsi hapus vault aktif, WHEN hitungan gagal mencapai 10 berturut-turut (dengan jeda REQ-3.6 tetap berlaku sebelumnya), THE SYSTEM SHALL menghapus database, semua blob, dan semua kunci Keystore milik Stored, lalu kembali ke REQ-1.1. |

### REQ-10 Tampilan dan aksesibilitas layar fondasi

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-10.1 | THE SYSTEM SHALL menerapkan tema Compose dari lembar "Fondasi desain": token warna, tipografi Space Grotesk dan Inter, dan bentuk; bukan tema Material default. |
| REQ-10.2 | THE SYSTEM SHALL menampilkan layar sesuai artboard `ui-01` (Buat PIN), `ui-02` (Aktifkan sidik jari), `ui-03` (Layar kunci), `ui-04` (Jeda), `ui-05` (Daftar kosong), dan bagian Keamanan dari `ui-11` (Pengaturan). |
| REQ-10.3 | THE SYSTEM SHALL memberi label TalkBack pada setiap tombol keypad dan ikon, dan mengumumkan jumlah digit terisi tanpa menyebut digitnya. |
| REQ-10.4 | THE SYSTEM SHALL memakai target sentuh minimal 48 dp. |

### REQ-NF Non-fungsional

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-NF.1 | WHEN aplikasi cold start di perangkat kelas menengah, THE SYSTEM SHALL menampilkan layar kunci dalam waktu kurang dari 500 ms. |
| REQ-NF.2 | WHEN PIN atau sidik jari berhasil diverifikasi, THE SYSTEM SHALL menampilkan layar setelah unlock dalam waktu kurang dari 300 ms, di luar waktu Argon2id. |
| REQ-NF.3 | THE SYSTEM SHALL menjalankan Argon2id dan operasi database di luar main thread. |
| REQ-NF.4 | THE SYSTEM SHALL lulus ktlint, detekt, dan Android Lint, serta unit test dan instrumented test untuk setiap REQ di spec ini. |
| REQ-NF.5 | THE SYSTEM SHALL lulus uji kripto: known-answer test HKDF dan AES-GCM, ciphertext atau blob yang diubah 1 byte ditolak, PIN salah ditolak. |

## Keputusan review

Semua asumsi draft dikonfirmasi pengguna pada 16 Des 2026, dengan satu revisi.

1. **Konfirmasi PIN (REQ-1.4): disetujui.** Langkah "Ulangi PIN" memakai tata letak layar Buat PIN dengan judul berbeda, masih langkah 1.
2. **Panjang PIN (REQ-1.2): minimal 6, maksimal 16 digit.**
3. **Jeda (REQ-3.6): direvisi, jeda dimulai setelah 3 kali salah** (sebelumnya 5). security.md ikut diubah.
4. **Hapus vault setelah 10 kali gagal (REQ-9.6):** jeda bertingkat tetap berlaku sebelum percobaan ke-10.
5. **Sidik jari (REQ-3.11):** kegagalan sidik jari tidak dihitung sebagai percobaan PIN gagal.
6. **Asal branch:** spec dibuat dari `main`, karena `main` berisi yang sudah disetujui. STR-1 sampai STR-3 masuk `main` lewat `release/0.1`.
7. **`sort_index`** (STR-3 disetujui) masuk skema versi 1 (REQ-5.8).
8. **Kirim PIN di layar kunci (REQ-3.12, REQ-5.11), 21 Des 2026.** Artboard `ui-03` tidak punya tombol kirim dan
   panjang PIN bervariasi (6-16). Pengguna memilih menyimpan panjang PIN di `keys.json` dan memverifikasi otomatis
   saat digit terakhir masuk, bukan tombol "Buka" atau tombol Enter di keypad. Konsekuensi keamanannya dicatat di
   design.md ADR-11 dan bagian 9.
9. **Kunci saat layar mati (REQ-6.3), STR-16, 21 Des 2026.** Pengujian di Infinix Note 50 (Android 16) menunjukkan
   `ACTION_SCREEN_OFF` dibuang (`SKIPPED`, "Hiber/broadcast restricted queue") untuk aplikasi yang sudah cached di
   background, sedangkan saat aplikasi di foreground broadcast sampai dalam sekitar 130 ms. Pengguna memilih: tetap
   memakai broadcast, ditambah kunci saat `ON_STOP` bila `PowerManager.isInteractive` bernilai false. Layar mati saat
   aplikasi sudah di background tidak lagi dijanjikan mengunci saat itu juga; jaminannya batas REQ-6.2. Rincian di
   design.md ADR-6 dan bagian 9.

Asumsi lain dari draft tetap berlaku:
- Sidik jari tetap bisa dipakai saat jeda PIN (REQ-3.7), sesuai desain `ui-04`.
- Prompt sidik jari muncul otomatis sekali saat layar kunci tampil (REQ-4.1).
- Jeda dihitung dengan jam monotonic; setelah restart perangkat, sisa jeda dimulai ulang penuh (REQ-3.8).
- Layar setelah unlock di spec ini adalah "Daftar kosong"; spec 2 menggantinya dengan daftar sungguhan.
- Pengaturan di spec ini hanya berisi bagian Keamanan.

## Keterlacakan ke steering

| Steering | REQ |
| --- | --- |
| product.md: Kunci aplikasi | REQ-1, REQ-2, REQ-3, REQ-4, REQ-6 |
| product.md: Privasi layar | REQ-7 |
| security.md: Hierarki kunci | REQ-5, REQ-9.2 |
| security.md: PIN dan percobaan gagal | REQ-1.2, REQ-3.4 sampai REQ-3.11, REQ-9.5, REQ-9.6 |
| security.md: Sesi dan memori | REQ-6 |
| security.md: Anti-capture | REQ-7 |
| security.md: Manifest dan build | REQ-8 |
| tech.md: Stack, Dilarang | REQ-5.7, REQ-5.10 |
| tech.md: Target performa | REQ-NF.1 sampai REQ-NF.3 |
| tech.md: Testing | REQ-NF.4, REQ-NF.5 |
