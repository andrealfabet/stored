# Tasks: backup-restore (spec 4 dari 5)

Status: **disetujui** (review 22 Des 2026)
Requirements: [requirements.md](requirements.md) (disetujui) · Design: [design.md](design.md) (disetujui)

## Aturan

- Setiap task maksimal sekitar setengah hari kerja dan membawa test-nya sendiri. Tidak ada task "tulis semua test di akhir".
- Kerjakan berurutan. Satu task per langkah: jalankan test, laporkan hasil, tunggu persetujuan sebelum commit, push, atau PR.
- Setiap kelompok = satu tiket = satu feature branch (git-workflow.md). Nomor tiket berurutan; STR-27 dipakai spec ini,
  STR-28, STR-29, dan STR-30 dipesan untuk kelompok di bawah. Branch dibuat dari `develop`, seperti spec 2 dan 3.
- Task dicentang di `tasks.md` dalam commit task itu sendiri.
- Task selesai bila: acceptance criteria REQ terkait lulus test, `./gradlew check assembleDebug` lulus, tidak ada
  password, kunci, atau judul entri di log, layar baru dicek (label TalkBack, target 48 dp, dialog lewat wrapper aman,
  field password tidak terbaca aksesibilitas), dan file ini diperbarui.
- Test instrumented dijalankan di HP lepas dari adb (`nohup am instrument`) dengan penjaga yang membuka ulang
  aplikasi saat dibekukan sistem, seperti di spec 3.

Legenda: `[ ]` belum, `[x]` selesai.

## STR-28 Format dan data backup · `feature/STR-28-backup-format`

- [x] **28.1 `BackupHeader` dan `AesGcm` dengan nonce tertentu.** Header 52 byte (magic, `format_version`, `kdf_id`, m/t/p, salt, nonce, cadangan), encode/decode big-endian, hasil baca `Ok` / `NotStored` / `Unsupported` / `Unsafe` dengan batas aman REQ-NF.13; `AesGcm.seal(key, plaintext, aad, nonce)` untuk nonce yang sudah ada di header; `Hkdf.INFO_SNAPSHOT_KEY`. Test JVM: bolak-balik, magic salah, versi dan `kdf_id` tak dikenal, setiap batas m/t/p di dalam dan di luar, cadangan bukan nol ditolak, nonce yang diberikan dipakai persis. _REQ-27.1, REQ-28.2, REQ-NF.13_
- [x] **28.2 `BackupPayload` dan `PayloadCodec`.** Model payload v1 (password `ByteArray` UTF-8), encode/decode biner sesuai design.md bagian 4, validasi REQ-28.6, `wipe()` yang mengisi semua password dengan nol. Test JVM: bolak-balik (null, Unicode, `change_note`, banyak versi), setiap aturan validasi, byte sisa, tabel `sort_mode` tetap, `wipe()` mengosongkan semua password. _REQ-26.9, REQ-28.6, REQ-27.6_
- [x] **28.3 `BackupContainer` dan `BackupKdfCalibrator`.** `seal` (Deflate lalu GCM dengan AAD = header) dan `open` (GCM lalu Inflate dengan batas 256 MiB), kunci dari Argon2id (`kdf_id` 1) atau kunci yang diberikan (`kdf_id` 2); kalibrator satu sampel dengan skala t, cache di memori. Test JVM: bolak-balik dengan kedua jenis kunci; mengubah setiap byte file kecil ditolak; password salah ditolak; inflate melebihi batas ditolak; salt dan nonce baru setiap seal; header tanpa metadata; kalibrator dengan jam palsu (minimum 3, skala, maksimum 32, cache). Test vector `src/test/resources/backup/v1-sample.stored` dibuat sekali, di-commit, dan dibuka di test. _REQ-27.2 sampai REQ-27.5, REQ-27.8, REQ-28.5, REQ-NF.14_
- [x] **28.4 `exportAll` dan `replaceAll` di repository.** `EntryDao`: entri hidup dengan semua versinya, `replaceAll(entries, versions)` dalam `@Transaction`. `EntryRepository.exportAll()` (satu salinan fieldKey, dekripsi semua versi, gagal GCM = `UnreadableEntryException`) dan `replaceAll(payload)` (enkripsi ulang di luar transaksi, id dan nomor versi tetap). `FakeEntryVersions` ikut diperbarui. Test instrumented (SQLCipher): bolak-balik 3 entri dengan beberapa versi, URL/username null, `change_note`, `sort_index`; entri yang sedang dihapus tidak ikut; ciphertext baru lolos dekripsi dengan AAD yang sama dan berbeda dari sebelumnya; versi rusak membatalkan export; `replaceAll` dengan versi ganda yang disuntik membatalkan transaksi dan vault sama byte demi byte. _REQ-26.9 sampai REQ-26.11, REQ-29.4, REQ-29.5_
- [x] **28.5 `SnapshotStore` dan kunci snapshot.** `SessionManager.snapshotKeyCopy()` (HKDF VK, "stored/snapshot/v1"); `SnapshotStore` di `noBackupFilesDir/vault/snapshot.stored` (tulis `.tmp` lalu rename atomik, baca, hapus, `createdAt()` dari `lastModified`); `VaultStorage.eraseAll()` ikut menghapus snapshot. Test JVM (`TestVault`, folder sementara): tulis lalu baca sama, hanya satu snapshot, `.tmp` tidak tertinggal saat gagal, snapshot rusak ditolak, `eraseAll` menghapusnya, kunci snapshot berbeda dari dbKey dan fieldKey. _REQ-30.4, REQ-30.5, REQ-30.6_

## STR-29 Membuat backup · `feature/STR-29-backup-export`

- [x] **29.1 `ExportBackup` dan `DocumentAccess`.** Antarmuka `DocumentAccess` (buka tulis/baca URI, hapus dokumen, nama dan ukuran) dengan versi Android (`ContentResolver`, `DocumentsContract`) dan versi palsu di `sharedTest`. `ExportBackup`: kalibrasi, `exportAll`, seal, tulis file sementara, verifikasi dekripsi ulang, salin, baca balik, bersihkan, hasil `Saved` / `Failed` / `Unreadable`. Test JVM: berhasil; gagal tulis, gagal baca balik, byte berbeda → dokumen dihapus; file sementara selalu hilang; password, kunci, dan payload berisi nol setelahnya; versi rusak → `Unreadable` tanpa dokumen; pembatalan coroutine menghapus dokumen. _REQ-26.7, REQ-26.8, REQ-26.11, REQ-27.6, REQ-27.7, REQ-31.3_
- [x] **29.2 `matchesPin` dan jeda kunci otomatis.** `SessionManager.matchesPin(candidate)` (hanya angka dengan panjang PIN, tanpa limiter, kandidat diisi nol); `AutoLockObserver.allowExternalActivity(120 s)`. Test JVM: PIN sama → true dan hitungan gagal tetap; huruf → false tanpa KDF; panjang berbeda → false; dengan izin, background tidak mengunci sebelum 2 menit dan mengunci sesudahnya; layar mati tetap mengunci; izin hanya untuk satu kali ke background; "Langsung" ikut ditunda. _REQ-26.4, REQ-31.2_
- [x] **29.3 Layar "Backup vault" dan bagian Data di Pengaturan.** Bagian "Data" (`ui-11`) dengan "Backup vault" dan "Import backup" (baris import belum aktif sampai STR-30); route `settings/backup`; `BackupScreen` + `BackupViewModel` sesuai `ui-12`: dua `StoredSecureTextField`, "Cocok", peringatan, kotak centang `toggleable` 48 dp, tombol aktif hanya saat syarat REQ-26.3, pesan PIN, pemilih file `CreateDocument` dengan nama awal, "Membuat backup…" dengan Kembali nonaktif, "Backup tersimpan" lalu kembali, "Backup gagal dibuat. Coba lagi.", "Backup gagal: ada data yang tidak bisa dibaca."; field dikosongkan di `onCleared`. Test Compose UI (pemilih file diganti callback test): setiap syarat tombol; "Cocok"; pesan PIN; batal pemilih tetap di layar dengan isi field; berhasil dan gagal; Kembali nonaktif saat proses; field password tidak terbaca aksesibilitas; lock membuang layar dan isinya. _REQ-26.1 sampai REQ-26.8, REQ-31.1, REQ-31.4, REQ-31.5, REQ-31.7_

## STR-30 Import dan membatalkan import · `feature/STR-30-backup-import`

- [x] **30.1 `OpenBackup`, `ImportBackup`, `UndoImport`.** `OpenBackup.readHeader(uri)` dan `open(uri, password)` (`Opened` dengan ringkasan, `WrongPassword`, `Corrupt`, `Unsafe` termasuk `OutOfMemoryError`), `ImportBackup.apply(payload)` (snapshot dulu, `replaceAll`, mode urutan, wipe), `UndoImport` (buka snapshot, `replaceAll`, hapus snapshot). Test JVM (`FakeEntryVersions`, penyimpanan palsu): pesan untuk setiap jenis header; password salah; payload tidak valid; snapshot gagal → tidak ada perubahan; snapshot ditulis sebelum `replaceAll`; mode urutan diterapkan; undo mengembalikan isi dan menghapus snapshot; snapshot rusak tidak mengubah apa pun; payload berisi nol di setiap jalur. Test instrumented: backup lalu import bolak-balik di SQLCipher menghasilkan vault sama (id, versi, waktu, password, urutan, mode). _REQ-28.2, REQ-28.4 sampai REQ-28.7, REQ-29.3 sampai REQ-29.6, REQ-30.3, REQ-30.6, REQ-NF.14_
- [x] **30.2 Layar "Import backup".** Route `settings/import`; `ImportScreen` + `ImportViewModel` sesuai `ui-13` dan `ui-14`: pemilih file `OpenDocument` langsung saat dibuka (batal = kembali ke Pengaturan), pesan header, kartu file dengan "Ganti", field password, "Membuka file…", "Password salah atau file rusak.", "File backup rusak dan tidak bisa diimport.", ringkasan dengan jumlah dan peringatan berisi jumlah entri saat ini, "Ganti vault dengan backup" (`filterTouchesWhenObscured`), "Batal"; sesudah berhasil `VAULT_REPLACED_KEY` dan daftar menampilkan "Vault dipulihkan dari backup" serta membuang Urungkan dan mode pilih. Test Compose UI (dokumen palsu): setiap pesan header; password salah lalu benar; file rusak; ringkasan; Batal dan Kembali tidak mengubah apa pun; konfirmasi menulis vault baru; daftar menampilkan isi backup dan pesan, tanpa Urungkan; tombol konfirmasi filter overlay; lock membuang layar dan payload. _REQ-28.1 sampai REQ-28.7, REQ-29.1, REQ-29.2, REQ-29.6 sampai REQ-29.8, REQ-31.1, REQ-31.4, REQ-31.7_
- [x] **30.3 Batalkan import dari Pengaturan.** Baris "Batalkan import terakhir" dengan waktu dari `SnapshotStore.createdAt()`, hanya saat snapshot ada; dialog aman "Batalkan import?" dengan "Kembalikan" (`filterTouchesWhenObscured`); berhasil → daftar dengan "Import dibatalkan"; gagal → "Vault belum dikembalikan. Coba lagi." / "Snapshot tidak bisa dibuka.". Test Compose UI: baris muncul dan hilang sesuai snapshot; dialog di window `FLAG_SECURE` dengan filter overlay; Batal tidak mengubah apa pun; Kembalikan mengembalikan vault sebelum import dan menghapus baris. _REQ-30.1 sampai REQ-30.3, REQ-30.6, REQ-31.7_
- [ ] **30.4 Ukur waktu backup dan import.** Trace async `stored.backup.export`, `stored.backup.open`, `stored.backup.import`, masing-masing dengan section terpisah untuk Argon2id; ukur vault 1.000 entri × 5 versi di build `benchmark` pada perangkat menengah, catat di `docs/perf`. Target < 3 detik di luar Argon2id. Bila tidak tercapai, laporkan dulu sebelum mengubah desain. _REQ-NF.12_

## Keterlacakan REQ ke task

| REQ | Task |
| --- | --- |
| REQ-26 | 28.2, 28.4, 29.1 sampai 29.3 |
| REQ-27 | 28.1 sampai 28.3, 29.1 |
| REQ-28 | 28.1 sampai 28.3, 30.1, 30.2 |
| REQ-29 | 28.4, 30.1, 30.2 |
| REQ-30 | 28.5, 30.1, 30.3 |
| REQ-31 | 29.1 sampai 29.3, 30.2, 30.3 (label TalkBack dan target 48 dp dicek di setiap task layar) |
| REQ-NF.12 | 30.4 |
| REQ-NF.13 | 28.1, 28.3 |
| REQ-NF.14 | 28.3, 30.1, setiap task |
| ADR-24 | 28.2 |
| ADR-25 | 28.3 |
| ADR-26 | 29.1 |
| ADR-27 | 28.3, 28.5 |
| ADR-28 | 28.4, 30.1 |
| ADR-29 | 29.2 |
| ADR-30 | 29.2 |
| ADR-31 | 30.2, 30.3 |
| ADR-32 | 29.1, 29.3, 30.2 |
