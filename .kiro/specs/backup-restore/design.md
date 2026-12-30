# Design: backup-restore (spec 4 dari 5)

Status: **disetujui** (review 22 Des 2026)
Tiket: STR-27 · Branch: `feature/STR-27-spec-backup-restore`
Requirements: [requirements.md](requirements.md) (REQ-26 sampai REQ-31, REQ-NF.12 sampai REQ-NF.14, disetujui 22 Des 2026)
Keputusan sebelumnya yang dipakai: ADR-1 sampai ADR-11 (vault-foundation), ADR-12 sampai ADR-19 (vault-entries),
ADR-20 sampai ADR-23 (entry-history).
Desain visual: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (artboard `ui-11` bagian "Data", `ui-12`, `ui-13`, `ui-14`)

## 1. Ringkasan

- Backup dan snapshot memakai **satu format container** (`.stored` versi 1, security.md) dengan dua cara menurunkan
  kunci: Argon2id dari password backup (`kdf_id = 1`) untuk file backup, dan HKDF dari VK (`kdf_id = 2`) untuk
  snapshot internal (ADR-27).
- Isi body adalah **payload biner sendiri** yang dikompresi Deflate, bukan JSON, agar password tidak pernah menjadi
  `String` (ADR-24).
- Backup ditulis ke file sementara internal, diverifikasi dengan mendekripsi ulang, disalin ke lokasi pilihan, lalu
  dibaca balik (ADR-26).
- Import mengganti seluruh vault dalam **satu transaksi Room** setelah snapshot berhasil (ADR-28). Membatalkan import
  memakai jalur yang sama dengan snapshot sebagai sumber.
- Kunci otomatis **ditunda paling lama 2 menit** selama pemilih file yang dibuka Stored tampil (ADR-29).
- Tidak ada dependency baru dan tidak ada perubahan skema Room.

Nomor ADR melanjutkan spec 3 (ADR-24 dan seterusnya).

## 2. Arsitektur dan komponen

```mermaid
flowchart TB
  subgraph ui["ui/ (cabang vault, dibuang saat lock)"]
    Settings["settings/: bagian Data, dialog Batalkan import"]
    Backup["backup/: BackupScreen + BackupViewModel"]
    Import["backup/: ImportScreen + ImportViewModel"]
  end
  subgraph domain["domain/"]
    Export["ExportBackup"]
    Open["OpenBackup"]
    Apply["ImportBackup"]
    Undo["UndoImport"]
  end
  subgraph data["data/backup/"]
    Header["BackupHeader"]
    Payload["BackupPayload + PayloadCodec"]
    Container["BackupContainer"]
    Snap["SnapshotStore"]
    Repo["EntryRepository (+ exportAll, replaceAll)"]
  end
  subgraph crypto["crypto/"]
    Kdf["Argon2idKdf + BackupKdfCalibrator"]
    Gcm["AesGcm (+ seal dengan nonce tertentu)"]
    Hkdf["Hkdf (+ stored/snapshot/v1)"]
  end
  subgraph security["security/"]
    Session["SessionManager (+ matchesPin, snapshotKeyCopy)"]
    Auto["AutoLockObserver (+ jeda pemilih file)"]
  end
  Backup --> Export
  Import --> Open & Apply
  Settings --> Undo
  Export --> Repo & Container
  Open --> Container
  Apply --> Snap & Repo
  Undo --> Snap & Repo
  Container --> Header & Payload & Kdf & Gcm
  Snap --> Container & Session
  Backup & Import --> Auto
```

| Komponen | Tanggung jawab | REQ |
| --- | --- | --- |
| `BackupHeader` | Encode/decode 52 byte header, cek magic, versi, `kdf_id`, dan batas aman parameter. | REQ-27.1, REQ-28.2, REQ-NF.13 |
| `BackupPayload`, `PayloadCodec` | Model isi vault (password sebagai `ByteArray` UTF-8), encode/decode biner, validasi skema. | REQ-26.9, REQ-28.6 |
| `BackupContainer` | `seal(payload, key, header)` dan `open(bytes, key)`: Deflate + AES-256-GCM dengan AAD = header. | REQ-27.2, REQ-27.8 |
| `BackupKdfCalibrator` | Memilih `iterations` agar Argon2id sekitar 1 detik dengan m = 64 MiB, minimal t = 3. | REQ-27.3 |
| `SnapshotStore` | `snapshot.stored` di `noBackupFilesDir/vault`, tulis atomik, baca, hapus, waktu dibuat. | REQ-30.4, REQ-30.5 |
| `EntryRepository` | `exportAll()` (dekripsi semua versi dengan satu salinan fieldKey), `replaceAll(payload)` (satu transaksi). | REQ-26.9, REQ-26.11, REQ-29.4, REQ-29.5 |
| `ExportBackup` | Kalibrasi, susun payload, seal, verifikasi, salin ke URI, baca balik, bersihkan. | REQ-26.7, REQ-26.8, REQ-27.7 |
| `OpenBackup` | Baca header lalu, dengan password, dekripsi dan validasi; hasilnya `OpenedBackup` (ringkasan + payload). | REQ-28 |
| `ImportBackup` | Snapshot, `replaceAll`, mode urutan. | REQ-29.3 sampai REQ-29.6 |
| `UndoImport` | Buka snapshot, `replaceAll`, hapus snapshot. | REQ-30.3, REQ-30.6 |
| `SessionManager` | `matchesPin(candidate)` tanpa limiter; `snapshotKeyCopy()` = HKDF(VK, "stored/snapshot/v1"). | REQ-26.4, REQ-30.4 |
| `AutoLockObserver` | `allowExternalActivity()` sebelum membuka pemilih file; jeda paling lama 2 menit. | REQ-31.2 |
| `BackupScreen` / `ImportScreen` | `ui-12`, `ui-13`, `ui-14`, status proses, pesan. | REQ-26.2 sampai REQ-26.8, REQ-28, REQ-29, REQ-31 |

## 3. Alur utama

### Membuat backup (REQ-26, REQ-27)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant S as BackupScreen / VM
  participant A as AutoLockObserver
  participant P as Pemilih file (SAF)
  participant E as ExportBackup
  participant R as EntryRepository
  U->>S: ketik password 2x, centang, "Pilih lokasi dan simpan"
  S->>S: matchesPin? (hanya jika semua angka dan panjangnya = PIN) -> tolak
  S->>A: allowExternalActivity()
  S->>P: CreateDocument("stored-backup-YYYY-MM-DD.stored")
  P-->>S: uri (atau batal: tetap di layar)
  S->>E: export(uri, password) [Dispatchers.Default / IO]
  E->>E: params = calibrator (m 64 MiB, t >= 3, ~1 dtk); salt, nonce acak
  E->>R: exportAll() -> payload (password ByteArray)
  E->>E: key = Argon2id(password, salt); sealed = Deflate + GCM(AAD = header)
  E->>E: tulis cache/backup-*.tmp; buka lagi dengan key yang sama; bandingkan payload
  E->>P: salin ke uri; baca balik; bandingkan byte
  E->>E: wipe password, key, payload; hapus file sementara
  E-->>S: Saved / Failed (hapus dokumen uri bila sudah dibuat)
  S-->>U: "Backup tersimpan" -> kembali ke Pengaturan
```

### Import (REQ-28, REQ-29)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant I as ImportScreen / VM
  participant O as OpenBackup
  participant B as ImportBackup
  participant N as SnapshotStore
  participant R as EntryRepository
  U->>I: "Import backup" (dari Pengaturan)
  I->>U: pemilih file (OpenDocument), jeda kunci otomatis
  U-->>I: uri
  I->>O: readHeader(uri) -> HeaderOk(nama, ukuran) / NotStored / Unsupported / Unsafe
  U->>I: password, "Buka file"
  I->>O: open(uri, password) -> Opened(ringkasan, payload) / WrongPassword / Corrupt
  I-->>U: ringkasan ui-14
  U->>I: "Ganti vault dengan backup"
  I->>B: apply(payload)
  B->>R: exportAll() vault saat ini
  B->>N: write(snapshot dengan snapshotKey) (gagal -> berhenti)
  B->>R: replaceAll(payload) dalam satu transaksi (gagal -> rollback)
  B->>B: ListPrefs.setSortMode(payload.sortMode); wipe payload
  B-->>I: Imported
  I-->>U: daftar entri + "Vault dipulihkan dari backup"
```

### Batalkan import (REQ-30)

1. Pengaturan membaca `SnapshotStore.createdAt()` (waktu modifikasi file, tanpa dekripsi). Jika ada, baris
   "Batalkan import terakhir" tampil.
2. Dialog aman "Batalkan import?"; "Kembalikan" memakai `filterTouchesWhenObscured`.
3. `UndoImport`: baca snapshot, buka dengan `snapshotKeyCopy()`, validasi, `replaceAll`, mode urutan, lalu hapus
   snapshot. Gagal buka = "Snapshot tidak bisa dibuka."; gagal transaksi = vault dan snapshot tidak berubah.

## 4. Format file dan payload

### Header (52 byte, big-endian, AAD seluruhnya)

| Offset | Ukuran | Field | Nilai v1 |
| --- | --- | --- | --- |
| 0 | 4 | magic | `STRD` (0x53 0x54 0x52 0x44) |
| 4 | 2 | `format_version` | 1 |
| 6 | 1 | `kdf_id` | 1 = Argon2id (backup), 2 = HKDF dari VK (snapshot, hanya file internal) |
| 7 | 4 | `memory_kib` | Argon2id m; 0 untuk `kdf_id` 2 |
| 11 | 4 | `iterations` | Argon2id t; 0 untuk `kdf_id` 2 |
| 15 | 1 | `parallelism` | Argon2id p; 0 untuk `kdf_id` 2 |
| 16 | 16 | salt | acak |
| 32 | 12 | nonce | acak |
| 44 | 8 | cadangan | nol, ikut diautentikasi (ruang untuk versi berikut tanpa mengubah panjang header) |

Body: `AES-256-GCM(key, nonce, AAD = header[0..52))` atas `Deflate(payload)`, tag 128 bit di akhir.
`OpenBackup` menolak `kdf_id` 2 dari file pilihan pengguna: snapshot tidak pernah dibuka dari luar.

Batas aman sebelum KDF (REQ-NF.13): ukuran file ≤ 64 MiB; untuk `kdf_id` 1: 8 MiB ≤ m ≤ 1 GiB, 1 ≤ t ≤ 32,
1 ≤ p ≤ 8. Payload hasil inflate dibatasi 256 MiB (inflate berhenti dan file dianggap rusak). `OutOfMemoryError`
saat KDF atau inflate ditangkap dan dilaporkan sebagai "File backup tidak bisa dibuka."

### Payload v1 (sebelum kompresi)

Semua angka big-endian. `str` = u32 panjang + byte UTF-8. `str?` = u8 ada/tidak + `str`. `bytes` = u32 panjang + byte.

```
u16  payload_version = 1
i64  created_at (epoch ms)
str  app_version
u8   sort_mode (0 = A-Z, 1 = Z-A, 2 = Terakhir diubah, 3 = Manual; nilai sama dengan SortMode.ordinal tidak dipakai,
     ada tabel tetap di PayloadCodec)
u32  entry_count
  per entri:
  str  id
  i64  created_at
  i64  sort_index
  u32  version_count
    per versi (version_no menaik):
    str   id
    u32   version_no
    i64   created_at
    str   title
    str?  url
    str?  username
    bytes password (UTF-8)
    str?  change_note
```

Validasi (REQ-28.6): `payload_version` = 1; `sort_mode` dikenal; id entri dan versi tidak kosong dan unik;
setiap entri punya ≥ 1 versi dengan `version_no` 1, 2, …, n tanpa lubang; judul tidak kosong; password tidak kosong;
tidak ada byte sisa setelah entri terakhir. `entries.current_version_id` = id versi terbesar.

## 5. Keputusan teknis (ADR)

### ADR-24 Payload biner sendiri, bukan JSON
- **Konteks:** payload memuat password semua versi. kotlinx.serialization (sudah dipakai untuk `keys.json`) membuat
  setiap nilai menjadi `String` yang tidak bisa diisi nol.
- **Pilihan:** codec biner kecil di atas `DataOutputStream`/`DataInputStream` dengan password sebagai `ByteArray`
  UTF-8. Password diubah ke `CharArray` langsung saat dienkripsi ulang, lalu kedua buffer diisi nol.
- **Alasan:** satu-satunya jalur yang tidak meninggalkan password sebagai `String`; format tetap dan mudah diuji
  dengan test vector.
- **Konsekuensi:** versi format berikutnya harus menaikkan `payload_version` dan menulis pembaca untuk versi lama.
  Judul, URL, dan username tetap `String` (tidak rahasia, sama dengan daftar).

### ADR-25 Kalibrasi Argon2id backup: satu sampel, skala iterasi
- **Konteks:** security.md meminta minimal m = 64 MiB, t = 3, p = 1 dan sekitar 1 detik. Kalibrator PIN (spec 1)
  mencari t dengan beberapa sampel untuk 300-500 ms; mengulanginya untuk 1 detik akan memakan beberapa detik.
- **Pilihan:** `BackupKdfCalibrator` mengukur satu derivasi m = 64 MiB, t = 3, lalu t = clamp(round(3 × 1000 ms /
  hasil), 3, 32). Hasilnya disimpan di memori selama proses hidup, jadi backup kedua tidak mengukur ulang.
- **Alasan:** satu sampel tambahan (< 1 detik di perangkat menengah) cukup akurat karena waktu Argon2id linear
  terhadap t pada m tetap.
- **Konsekuensi:** backup pertama dalam satu sesi butuh kira-kira dua kali waktu KDF. Perangkat lambat tetap memakai
  t = 3 (tidak pernah di bawah minimum).

### ADR-26 Tulis sementara, verifikasi, salin, baca balik
- **Konteks:** security.md: "Tulis ke file sementara, lalu verifikasi dengan mendekripsi ulang". Lokasi pilihan
  pengguna adalah URI SAF yang tidak mendukung rename atomik.
- **Pilihan:** (1) tulis file terenkripsi ke `cacheDir/backup/<acak>.tmp`; (2) baca file itu, buka dengan kunci yang
  sama, bandingkan payload hasil buka dengan payload asal (waktu konstan, lalu wipe); (3) salin byte ke URI dengan
  `openOutputStream(uri, "wt")`; (4) baca balik URI dan bandingkan byte dengan file sementara; (5) hapus file
  sementara di `finally`. Gagal di (3) atau (4) = `DocumentsContract.deleteDocument` atas URI, sebisanya.
- **Alasan:** membuktikan file yang tersimpan bisa dibuka dengan password yang diketik, sebelum pengguna mengira
  backup-nya aman.
- **Konsekuensi:** file sementara berisi ciphertext (bukan plaintext) sebentar di penyimpanan internal; `cacheDir`
  dikecualikan dari backup Android oleh aturan manifest spec 1.

### ADR-27 Snapshot: container yang sama, kunci dari VK
- **Konteks:** snapshot harus terenkripsi (security.md) tanpa meminta password baru dari pengguna.
- **Pilihan:** `snapshotKey = HKDF-SHA256(VK, "stored/snapshot/v1")`, header `kdf_id = 2`, salt acak (tidak dipakai
  untuk kunci, tetap ada agar header seragam). File `noBackupFilesDir/vault/snapshot.stored`, ditulis ke
  `snapshot.stored.tmp` lalu `rename` atomik. Waktu "sebelum import" diambil dari `lastModified` file.
- **Alasan:** satu pembaca/penulis untuk dua kegunaan; snapshot hanya bisa dibuka di perangkat ini dengan vault ini.
- **Konsekuensi:** `VaultStorage.eraseAll()` ikut menghapus snapshot (REQ-30.5). Ganti PIN tidak memengaruhi
  snapshot karena VK tetap.

### ADR-28 Import: snapshot dulu, lalu satu transaksi `replaceAll`
- **Pilihan:** `EntryDao.replaceAll(entries, versions)` dengan `@Transaction`: hapus semua versi dan entri, sisipkan
  entri lalu versi (FK `entry_versions.entry_id`). Password setiap versi dienkripsi ulang dengan fieldKey perangkat
  ini (`EntryCipher.seal`, nonce baru, AAD entri + versi), id tetap sama sehingga AAD tetap sah. Semua enkripsi
  dilakukan sebelum transaksi dibuka; transaksi hanya menulis baris. Mode urutan ditulis ke `ListPrefs` setelah
  commit.
- **Alasan:** semua atau tidak sama sekali (security.md "Import"); transaksi pendek karena kerja kripto di luar.
- **Konsekuensi:** jika menulis mode urutan gagal setelah commit, isi vault sudah benar dan hanya urutan tampilan
  yang tertinggal; ini dicatat sebagai keterbatasan kecil, tidak di-rollback.

### ADR-29 Kunci otomatis ditunda selama pemilih file
- **Konteks:** membuka pemilih file SAF membuat proses masuk background. Dengan "Langsung" vault terkunci seketika
  dan cabang vault (termasuk layar backup) dibuang (REQ-31.2, usulan 1 yang diterima).
- **Pilihan:** `AutoLockObserver.allowExternalActivity(maxMillis = 120_000)` dipanggil tepat sebelum launcher
  pemilih file. Saat masuk background berikutnya, kunci karena timeout diganti satu timer 2 menit (monotonic);
  kembali ke foreground mencabut izin. Layar mati (`ACTION_SCREEN_OFF` atau `isInteractive` false) tetap mengunci
  seketika.
- **Alasan:** pengguna tidak dipaksa mengubah pengaturan keamanannya hanya untuk backup.
- **Konsekuensi:** selama paling lama 2 menit, vault tetap terbuka di belakang pemilih file. Izin hanya berlaku untuk
  satu kali ke background dan hanya bisa diminta dari layar backup/import.

### ADR-30 Cek "password backup ≠ PIN" tanpa limiter
- **Pilihan:** `SessionManager.matchesPin(candidate)` hanya berjalan jika kandidat seluruhnya angka dan panjangnya
  sama dengan panjang PIN (`pinLength()`), lalu mencoba `KeyHierarchy.unlockWithPin` tanpa mencatat ke
  `AttemptLimiter`. Hasil true = tolak (REQ-26.4).
- **Alasan:** pengguna yang sudah membuka vault tidak sedang menebak PIN; kandidat yang bukan angka tidak mungkin sama
  dengan PIN sehingga Argon2id tidak dijalankan sama sekali.
- **Konsekuensi:** satu derivasi Argon2id PIN tambahan (300-500 ms) hanya untuk password backup berupa angka.

### ADR-31 Navigasi dan hasil import
- **Pilihan:** route `settings/backup` dan `settings/import` di `VaultNavHost`. Setelah import berhasil,
  `popBackStack(LIST)` dan `VAULT_REPLACED_KEY = true` di `SavedStateHandle` daftar; `EntryListViewModel` membuang
  Urungkan hapus, Urungkan urutan, dan mode pilih, lalu menampilkan "Vault dipulihkan dari backup" (REQ-29.6, REQ-29.8).
  Batalkan import dari Pengaturan memakai kunci yang sama dengan pesan "Import dibatalkan".
- **Alasan:** pola yang sama dengan `DELETED_ENTRY_KEY` dan `history_restored`.

### ADR-32 Pemilih file dan URI
- **Pilihan:** `rememberLauncherForActivityResult` dengan `ActivityResultContracts.CreateDocument("application/octet-stream")`
  dan `OpenDocument()` dengan filter `*/*` (ekstensi `.stored` tidak punya MIME terdaftar). Nama dan ukuran file
  untuk kartu `ui-13` dibaca dari `OpenableColumns`. Izin URI tidak dipersist (sekali pakai).
- **Alasan:** tanpa permission penyimpanan; sesuai tech.md.

## 6. State UI

| Layar | State |
| --- | --- |
| Backup | `Editing(passwordOk, matches, confirmed, pinError)`; `Picking`; `Working` ("Membuat backup…", Kembali nonaktif); `Failed(message)`; `Saved` (navigasi). Password di dua `TextFieldState` layar, disalin ke `CharArray` hanya saat ekspor, lalu diisi nol; kedua field dikosongkan di `onCleared`. |
| Import | `Picking`; `HeaderError(NotStored / Unsupported / Unsafe)`; `Password(file: FileInfo, error: Boolean)`; `Opening` ("Membuka file…"); `Summary(createdAt, entries, versions, currentEntries)`; `Applying`; `Failed(message)`. Payload terbuka hanya di ViewModel (bukan UiState), diisi nol saat Batal, Kembali, sesudah import, atau `onCleared`. |
| Pengaturan | Bagian "Data": "Backup vault", "Import backup", dan "Batalkan import terakhir" (bila `SnapshotStore.createdAt()` tidak null); dialog `ConfirmUndoImport`; `Undoing`. |
| Daftar | Pesan sekali `VaultReplaced(imported: Boolean)` dari `VAULT_REPLACED_KEY`. |

Teks dan label sesuai requirements (usulan 9). Kotak centang `ui-12` memakai `Modifier.toggleable` dengan
`Role.Checkbox` pada seluruh baris (≥ 48 dp). Penanda "Cocok" punya teks, bukan hanya warna.

## 7. Strategi testing

| Yang diuji | Jenis | REQ |
| --- | --- | --- |
| `BackupHeader`: encode/decode, magic salah, versi dan `kdf_id` tak dikenal, batas aman m/t/p dan ukuran | JVM | REQ-27.1, REQ-28.2, REQ-NF.13 |
| `PayloadCodec`: bolak-balik, nilai null, Unicode, byte sisa, versi berlubang, id ganda, judul/password kosong, sort mode tak dikenal | JVM | REQ-26.9, REQ-28.6 |
| `BackupContainer`: bolak-balik; setiap byte header dan body yang diubah (iterasi semua posisi pada file kecil) ditolak; password salah ditolak; inflate melebihi batas ditolak | JVM | REQ-27.2, REQ-27.8, REQ-28.5 |
| Test vector: `src/test/resources/backup/v1-sample.stored` (password dan isi tercatat di test) terbuka dan sama dengan isi yang diharapkan | JVM | REQ-NF.14 |
| `BackupKdfCalibrator` dengan jam palsu: t minimum 3, skala, batas 32, cache | JVM | REQ-27.3 |
| Salt dan nonce berbeda di dua backup isi sama; header tanpa metadata | JVM | REQ-27.4, REQ-27.5 |
| `ExportBackup` dengan penyimpanan palsu: gagal tulis, gagal baca balik, isi berbeda → dokumen dihapus, file sementara selalu hilang, buffer berisi nol | JVM | REQ-26.8, REQ-27.6, REQ-27.7 |
| `exportAll` dan `replaceAll` nyata: bolak-balik 3 entri dengan beberapa versi, `change_note`, null, entri yang sedang dihapus tidak ikut; ciphertext baru lolos dekripsi; versi tidak terbaca → backup batal | Instrumented (Room + SQLCipher) | REQ-26.9 sampai REQ-26.11, REQ-29.4 |
| `replaceAll` gagal di tengah (versi ganda disuntik) → rollback, vault sama byte demi byte | Instrumented | REQ-29.5 |
| `ImportBackup`: snapshot ditulis sebelum transaksi; snapshot gagal → tidak ada perubahan; mode urutan diterapkan | JVM + instrumented | REQ-29.3, REQ-29.6 |
| `SnapshotStore` + `UndoImport`: tulis atomik, satu snapshot, kembalikan, hapus sesudahnya, dihapus oleh `eraseAll`, snapshot rusak ditolak | JVM + instrumented | REQ-30 |
| `matchesPin`: angka sama dengan PIN → true tanpa menambah hitungan gagal; huruf → false tanpa KDF | JVM (`TestVault`) | REQ-26.4 |
| `AutoLockObserver`: dengan izin, background tidak mengunci sampai 2 menit; layar mati tetap mengunci; izin hanya sekali | JVM (jam palsu) | REQ-31.2 |
| Layar backup: tombol aktif hanya saat 12+ karakter, sama, dicentang; "Cocok"; pesan PIN; batal pemilih tetap di layar; pesan gagal; field password tidak terbaca aksesibilitas | Compose UI | REQ-26.2 sampai REQ-26.8, REQ-31.5 |
| Layar import: pesan header, password salah, file rusak, ringkasan dengan jumlah, Batal tidak mengubah apa pun, "Ganti vault" filter overlay, sesudah import daftar baru + pesan + Urungkan hilang | Compose UI | REQ-28, REQ-29 |
| Pengaturan: bagian Data, baris Batalkan import hanya saat ada snapshot, dialog aman | Compose UI | REQ-26.1, REQ-30.1, REQ-30.2 |
| Lock saat proses berjalan: operasi batal, tidak ada perubahan, dokumen dihapus | Instrumented | REQ-31.3 |
| Waktu backup, buka, dan import 1.000 entri × 5 versi | Ukur manual, `docs/perf` | REQ-NF.12 |

Alur ujung ke ujung dengan pemilih file asli tidak diotomasi (pemilih file milik sistem); ViewModel menerima URI dan
akses dokumen lewat antarmuka `DocumentAccess` yang punya versi palsu di `sharedTest`.

## 8. Batasan keamanan yang tidak bisa dijamin

- Selama backup dan import, seluruh password vault ada di memori sebagai plaintext (payload `ByteArray` dan
  `CharArray` per versi) di luar main thread, lalu diisi nol. Salinan yang dibuat ART di luar kendali kita (GC,
  buffer internal `Inflater`/`Deflater` dan `Cipher`) tidak bisa dihapus.
- Kekuatan file backup sepenuhnya bergantung pada password backup. Argon2id memperlambat tebakan, tetapi password
  12 karakter yang lemah tetap bisa ditebak offline oleh siapa pun yang memegang file.
- Panjang file mengungkap kira-kira ukuran vault (kompresi lalu enkripsi). Jumlah entri tidak ditulis, tetapi bisa
  diperkirakan dari ukuran.
- Selama jeda kunci otomatis (ADR-29), vault terbuka di belakang pemilih file paling lama 2 menit.
- Lokasi file backup dipilih pengguna; Stored tidak bisa mencegah file itu disinkronkan ke cloud oleh aplikasi lain.

## 9. Struktur paket

```
crypto/        BackupKdfCalibrator; AesGcm.seal(..., nonce); Hkdf.INFO_SNAPSHOT_KEY
data/backup/   BackupHeader, BackupPayload, PayloadCodec, BackupContainer, SnapshotStore, DocumentAccess
data/          EntryRepository (+ exportAll, replaceAll), EntryDao (+ allLiveEntries, allVersionsOfLive, replaceAll)
domain/        ExportBackup, OpenBackup, ImportBackup, UndoImport
security/      SessionManager (+ matchesPin, snapshotKeyCopy), AutoLockObserver (+ allowExternalActivity)
ui/backup/     BackupScreen, BackupViewModel, ImportScreen, ImportViewModel
ui/settings/   bagian Data, dialog Batalkan import
ui/VaultGraph  route settings/backup, settings/import, VAULT_REPLACED_KEY
```

## 10. Versi library dan sumber

**Tidak ada dependency baru.** Semua API ada di platform Android (minSdk 29) atau di versi yang sudah tercatat di
`gradle/libs.versions.toml` (activity-compose 1.13.0, Room 2.8.5, Bouncy Castle 1.87), yang dicek 16 Des 2026
(spec 1 bagian 11). Versi dicek ulang saat task pertama spec ini dimulai.

| API | Dipakai untuk | Sumber |
| --- | --- | --- |
| `ActivityResultContracts.CreateDocument(mimeType)`, `OpenDocument` | Pemilih file simpan dan buka (ADR-32) | developer.android.com/training/data-storage/shared/documents-files |
| `ContentResolver.openOutputStream(uri, "wt")`, `openInputStream`, `OpenableColumns`, `DocumentsContract.deleteDocument` | Salin, baca balik, nama/ukuran, hapus dokumen gagal (ADR-26) | developer.android.com/reference/android/content/ContentResolver, developer.android.com/reference/android/provider/DocumentsContract |
| `java.util.zip.Deflater` / `Inflater` | Kompresi payload | developer.android.com/reference/java/util/zip/Deflater |
| `javax.crypto.Cipher` AES/GCM/NoPadding dengan `GCMParameterSpec` dan `updateAAD` | Body dan snapshot | developer.android.com/reference/javax/crypto/Cipher |
| Bouncy Castle `Argon2BytesGenerator` (sudah dipakai `Argon2idKdf`) | Kunci dari password backup | bouncycastle.org/documentation (versi di catalog) |
| Room `@Transaction` pada fungsi DAO `suspend` | `replaceAll` (ADR-28) | developer.android.com/training/data-storage/room/accessing-data |
