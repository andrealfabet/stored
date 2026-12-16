---
inclusion: always
---
# Security: Stored

## Model ancaman
Dilindungi:
1. Malware tanpa root yang mencoba membaca file aplikasi atau file backup.
2. Penyerang yang mendapatkan file backup .stored.
3. Perangkat hilang atau dicuri saat vault terkunci.
4. Screenshot, rekaman layar, pratinjau Recents, overlay (tapjacking).
5. Aplikasi lain yang membaca clipboard.
6. Ekstraksi lewat ADB backup atau cloud backup Android.
Tidak bisa dijamin (tulis di design.md sebagai batasan):
- Malware dengan root atau accessibility service jahat yang aktif saat vault terbuka (bisa membaca memori atau input).

## Hierarki kunci
- Vault Key (VK): 32 byte acak dari SecureRandom, dibuat sekali saat setup. VK tidak pernah disimpan dalam bentuk polos.
- Jalur PIN: pinKey = Argon2id(PIN, salt_pin). VK dibungkus AES-256-GCM dengan pinKey, lalu hasilnya dibungkus lagi
  dengan kunci AndroidKeyStore non-exportable (tanpa user auth). Akibatnya brute force PIN hanya bisa dilakukan di perangkat itu.
- Jalur biometrik: kunci AndroidKeyStore terpisah dengan setUserAuthenticationRequired(true),
  setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG), setInvalidatedByBiometricEnrollment(true).
  VK dibungkus kunci ini; unlock memakai BiometricPrompt + CryptoObject. Jika sidik jari baru didaftarkan,
  kunci batal dan pengguna wajib masuk dengan PIN lalu mengaktifkan ulang biometrik.
- Turunan: dbKey = HKDF-SHA256(VK, "stored/db/v1") sebagai raw key SQLCipher.
  fieldKey = HKDF-SHA256(VK, "stored/field/v1") untuk enkripsi kolom password.
- Ganti PIN = bungkus ulang VK. Data tidak perlu dienkripsi ulang.
- Gunakan StrongBox bila tersedia, fallback ke TEE.

## Enkripsi data
- Seluruh database dienkripsi SQLCipher (dbKey).
- Kolom password di entry_versions dienkripsi lagi AES-256-GCM (fieldKey), nonce 96-bit acak per nilai,
  AAD = entry_id + version_id agar ciphertext tidak bisa dipindah ke baris lain.
- Password hanya didekripsi saat disalin atau ditampilkan, tidak saat memuat daftar.

## PIN dan percobaan gagal
- PIN minimal 6 digit, boleh lebih panjang.
- Setelah 3 kali salah: jeda 30 detik, berlipat dua setiap gagal berikutnya. Jeda tetap berlaku walaupun opsi hapus vault aktif.
- Kegagalan sidik jari tidak dihitung sebagai percobaan PIN gagal; batasnya diatur sistem Android.
- Opsi (default mati): hapus vault setelah 10 kali gagal berturut-turut, dengan peringatan jelas saat diaktifkan.
- Argon2id untuk PIN: kalibrasi agar sekitar 300-500 ms di perangkat menengah; simpan parameternya.

## Sesi dan memori
- VK hanya ada di memori saat vault terbuka; ByteArray di-wipe (fill(0)) saat lock.
- Lock otomatis: background melewati batas waktu, layar mati, proses dimatikan.
- Password tidak disimpan di UiState daftar. Hindari String untuk rahasia bila API memungkinkan.

## Anti-capture
- WindowManager.LayoutParams.FLAG_SECURE dipasang di Activity sebelum setContent.
- Semua Dialog, Popup, dan ModalBottomSheet Compose memakai securePolicy = SecureFlagPolicy.SecureOn,
  karena masing-masing membuat window sendiri.
- filterTouchesWhenObscured pada PIN pad dan konfirmasi hapus.
- Jangan tampilkan rahasia di Toast atau notifikasi.

## Popup lihat password (ketuk dua kali)
- Satu-satunya tempat password tampil penuh di luar form edit. Dialog wajib SecureFlagPolicy.SecureOn.
- Password didekripsi saat popup dibuka, dipegang sebagai CharArray di state popup (bukan UiState daftar),
  dan di-wipe (fill(0)) saat popup ditutup.
- Tutup otomatis: 60 detik, aplikasi ke background, layar mati, atau vault terkunci.
- FLAG_KEEP_SCREEN_ON hanya selama popup terbuka, dilepas saat ditutup.
- Isi password tidak diumumkan otomatis oleh aksesibilitas (tanpa live region); TalkBack membacanya per karakter
  hanya jika pengguna memfokuskan elemen password.
- Wajib diuji: FLAG_SECURE aktif di popup, tutup otomatis 60 detik dan saat background, state di-wipe setelah ditutup.

## Clipboard
- ClipData ditandai sensitif: ClipDescription.EXTRA_IS_SENSITIVE (API 33+), atau extra
  "android.content.extra.IS_SENSITIVE" di bawah API 33.
- Hapus otomatis setelah 30 detik (pilihan 15/30/60 dtk).
- design.md wajib memutuskan dan menguji cara menghapus clipboard dari background di API 29+, dan
  memastikan tidak menghapus isi yang kemudian disalin pengguna dari aplikasi lain.
- Di API 33+, andalkan konfirmasi sistem; jangan tampilkan toast ganda.

## Format file backup (.stored), versi 1
Header (polos, tetapi diautentikasi sebagai AAD):
- magic "STRD" (4 byte), format_version (u16), kdf_id (u8, 1 = Argon2id),
  argon2 memory_kib (u32), iterations (u32), parallelism (u8), salt (16 byte), nonce (12 byte).
Body: AES-256-GCM(key = Argon2id(password backup, salt), AAD = seluruh header)
  atas payload terkompresi berisi created_at, app_version, dan semua entri beserta seluruh versinya,
  serta mode urutan dan sort_index.
Aturan:
- Argon2id backup minimal m = 64 MiB, t = 3, p = 1; kalibrasi sekitar 1 detik; parameter disimpan di header.
- Password backup minimal 12 karakter, diketik dua kali, terpisah dari PIN.
- Tulis ke file sementara, lalu verifikasi dengan mendekripsi ulang sebelum dianggap berhasil.
- Tidak ada metadata sensitif (jumlah entri, title) di header.
- Tidak ada ekspor plaintext di v1.

## Import
- Baca header, tolak versi tak dikenal. Kegagalan GCM = pesan umum "Password salah atau file rusak".
- Dekripsi di memori, validasi skema, tampilkan ringkasan, minta konfirmasi.
- Buat snapshot terenkripsi vault saat ini (penyimpanan internal, simpan 1 terakhir) sebelum menulis.
- Terapkan dalam satu transaksi Room; gagal = rollback penuh.
- Entri hasil import dienkripsi ulang dengan VK perangkat ini.

## Manifest dan build
- Tidak ada permission INTERNET.
- android:allowBackup="false", dataExtractionRules dan fullBackupContent mengecualikan semua data.
- Semua komponen exported=false kecuali launcher activity.
- Release: R8 menghapus pemanggilan Log; tidak ada rahasia atau title entri di log mana pun.
- Field password memakai KeyboardType.Password dan autocorrect mati; verifikasi cara mematikan
  personalized learning keyboard yang didukung versi Compose yang dipakai.

## Wajib diuji
- Ciphertext atau header backup yang diubah 1 byte harus ditolak.
- Password backup salah harus ditolak tanpa membocorkan alasan.
- Biometrik baru didaftarkan: kunci biometrik batal, PIN tetap berfungsi.
- FLAG_SECURE aktif di Activity, dialog, dan bottom sheet.
