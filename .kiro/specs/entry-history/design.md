# Design: entry-history (spec 3 dari 5)

Status: **disetujui** (review 22 Des 2026)
Tiket: STR-23 · Requirements: [requirements.md](requirements.md) (disetujui 22 Des 2026)
Spec sebelumnya: [vault-foundation/design.md](../vault-foundation/design.md) (ADR-1 sampai ADR-11),
[vault-entries/design.md](../vault-entries/design.md) (ADR-12 sampai ADR-19)
Desain visual: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (artboard `ui-10` "Riwayat versi")

## 1. Ringkasan

Spec ini hanya membaca dan menambah: semua data yang dibutuhkan sudah ditulis spec 2 di `entry_versions`, dan
**skema database tidak berubah** (tetap versi 1, tanpa migrasi).

Tiga aturan membentuk desain ini:
1. **Riwayat dibaca tanpa ciphertext.** Daftar versi memakai proyeksi kolom non-rahasia. Satu-satunya dekripsi di layar
   riwayat adalah perbandingan password antar versi berurutan, yang hanya menghasilkan ya/tidak (ADR-20).
2. **Pulihkan = simpan versi baru.** Pulihkan memakai jalur tulis yang sama dengan simpan edit (`appendVersion` dalam
   satu transaksi), dengan password dienkripsi ulang untuk id versi baru. Versi lama tidak pernah disentuh (ADR-21).
3. **Layar riwayat hidup di cabang vault**, di bawah form edit, sehingga lock membuangnya bersama form (REQ-25.1).

Nomor ADR melanjutkan spec 2 (ADR-20 dan seterusnya).

## 2. Arsitektur dan komponen

```mermaid
flowchart TB
  subgraph ui["ui/ (cabang vault, dibuang saat lock)"]
    Editor["editor/: EntryEditorScreen (baris versi jadi tombol)"]
    History["history/: HistoryScreen + HistoryViewModel"]
  end
  subgraph domain["domain/"]
    Read["ReadHistory"]
    Restore["RestoreVersion"]
    Save["SaveEntryVersion (spec 2)"]
  end
  subgraph data["data/"]
    Repo["EntryRepository (+ observeVersions, passwordChanges, decryptVersion)"]
    Dao["EntryDao (+ 3 kueri)"]
  end
  subgraph crypto["crypto/"]
    EC["EntryCipher (spec 2)"]
  end
  Editor -->|"history/{entryId}"| History
  History --> Read & Restore
  Read --> Repo
  Restore --> Repo
  Repo --> Dao & EC
```

| Komponen | Tanggung jawab | REQ |
| --- | --- | --- |
| `EntryDao` | Tiga kueri baru: proyeksi versi tanpa ciphertext (Flow), ciphertext semua versi berurutan, satu versi per nomor. | REQ-22.3, REQ-23, REQ-24.2 |
| `EntryRepository` | `observeVersions`, `passwordChanges` (dekripsi berpasangan dalam satu salinan fieldKey, ADR-20), `decryptVersion`, `newVersion(..., changeNote)`. | REQ-23.6, REQ-23.7, REQ-24.2, REQ-24.3 |
| `ReadHistory` | Menggabungkan proyeksi + hasil perbandingan password menjadi `HistoryItem` (perubahan, nilai lama → baru, asal pulihkan). Murni selain dua panggilan repository. | REQ-23.1 sampai REQ-23.5 |
| `RestoreVersion` | Membaca versi N, membandingkan dengan versi saat ini, menulis versi baru atau `Unchanged`. | REQ-24.2 sampai REQ-24.7 |
| `HistoryViewModel` | State layar, pesan, satu pulihkan pada satu waktu. Tidak pernah memegang password. | REQ-22.5, REQ-24.5, REQ-24.6 |
| `HistoryScreen` | `ui-10`: top bar, timeline kartu, penanda, baris lama → baru, tombol Pulihkan, catatan. | REQ-22.3, REQ-23, REQ-25.3, REQ-25.4 |
| `EntryEditorScreen` / `EntryEditorViewModel` | Baris versi jadi tombol; dialog buang perubahan sebelum membuka riwayat; muat ulang sesudah kembali. | REQ-22.1, REQ-22.2, REQ-22.4 |

## 3. Alur utama

### Membuka riwayat (REQ-22)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant E as EntryEditorScreen / VM
  participant N as VaultNavHost
  participant H as HistoryViewModel
  U->>E: ketuk "Versi N · diubah ..."
  alt form punya perubahan belum disimpan
    E->>U: dialog "Buang perubahan?"
    U->>E: Buang (Batal = tetap di form)
  end
  E->>N: navigate("history/{entryId}")
  N->>H: buat ViewModel (entryId)
  H->>H: collect ReadHistory(entryId) [Dispatchers.Default]
  H-->>U: Content(title, items) atau Gone (entri sudah tidak ada) -> kembali ke daftar
  U->>N: Kembali
  N->>E: hasil "history_restored" = true bila ada pulihkan
  E->>E: muat ulang dari versi saat ini (REQ-22.4)
```

### Membaca riwayat (REQ-23, ADR-20)

1. `EntryDao.observeVersions(entryId)` memancarkan proyeksi semua versi (tanpa `password_ct`/`password_nonce`),
   `version_no` menurun. Room memancarkan ulang setelah pulihkan menulis versi baru.
2. Untuk setiap emisi, `ReadHistory` memanggil `EntryRepository.passwordChanges(entryId)` di `Dispatchers.Default`:
   satu salinan fieldKey (ADR-18), dekripsi versi 1, 2, ... berurutan; setiap password dibandingkan waktu-konstan
   dengan password versi sebelumnya, lalu yang lama diisi nol. Paling banyak dua `CharArray` hidup sekaligus.
   Hasilnya `Map<versionNo, PasswordState>` dengan nilai `Same`, `Changed`, atau `Unreadable`.
3. `ReadHistory` menghitung perubahan judul, URL, dan username dari proyeksi (non-rahasia), membaca asal pulihkan dari
   `change_note` (ADR-21), dan menyusun `HistoryItem`. Versi 1 selalu "Dibuat".

### Pulihkan (REQ-24, ADR-21)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant H as HistoryViewModel
  participant R as RestoreVersion
  participant Repo as EntryRepository
  participant DB as Room (transaksi)
  U->>H: Pulihkan versi N
  H->>R: restore(entryId, N) [Dispatchers.Default]
  R->>Repo: version(entryId, N) + decryptVersion(entryId, versionId_N)
  R->>Repo: currentInfo(entryId) + decryptCurrent(entryId)
  alt field dan password sama dengan versi saat ini
    R-->>H: Unchanged -> "Versi N sama dengan versi saat ini"
  else
    R->>Repo: newVersion(entryId, fields_N, password_N, changeNote = "restored:N")
    Repo->>Repo: versionId baru (UUID), seal(password_N, AAD baru)
    Repo->>DB: appendVersion: INSERT version_no = MAX+1, UPDATE current_version_id
    R-->>H: Restored(N, newNo) -> "Versi N dipulihkan"
  end
  R->>R: semua CharArray diisi nol (finally)
  DB-->>H: Flow memancarkan riwayat baru (versi baru di atas)
```

Kegagalan (GCM gagal, vault terkunci, entri sudah dihapus) tidak menulis apa pun: dekripsi terjadi sebelum transaksi,
dan transaksi `appendVersion` gagal utuh bila database tertutup (REQ-24.6).

## 4. Model data dan kueri

Skema tetap versi 1; tabel `entry_versions` (spec 1) sudah punya `change_note`.

| Kueri baru di `EntryDao` | SQL (ringkas) | Dipakai |
| --- | --- | --- |
| `observeVersions(entryId): Flow<List<VersionProjection>>` | `SELECT id, version_no, title, url, username, created_at, change_note FROM entry_versions WHERE entry_id = :id ORDER BY version_no DESC` | Daftar riwayat |
| `versionSecrets(entryId): List<VersionSecret>` | `SELECT id, version_no, password_ct, password_nonce FROM entry_versions WHERE entry_id = :id ORDER BY version_no` | `passwordChanges` |
| `version(entryId, versionNo): EntryVersionEntity?` | `SELECT * FROM entry_versions WHERE entry_id = :id AND version_no = :no` | `RestoreVersion` |

`VersionProjection` tidak punya kolom ciphertext, jadi layar riwayat tidak pernah memegang ciphertext. Indeks unik
`(entry_id, version_no)` dari spec 1 melayani ketiga kueri.

Perubahan di `EntryRepository` dan `EntryVersions`:
- `newVersion(entryId, fields, password, changeNote: String? = null)`: parameter baru dengan default, jadi pemanggil
  spec 2 tidak berubah.
- `decryptVersion(entryId, versionId): CharArray?`: seperti `decryptCurrent`, untuk versi tertentu.
- `passwordChanges(entryId): Map<Int, PasswordState>` (ADR-20).

`entries.current_version_id` dan `entries.created_at` tidak berubah oleh spec ini kecuali lewat `appendVersion`.

## 5. Keputusan teknis (ADR)

### ADR-20 "Password diubah": dekripsi berpasangan, hasil ya/tidak
- **Konteks:** ciphertext dua versi selalu berbeda (nonce acak, AAD berisi id versi), jadi tidak bisa dibandingkan.
  Versi tulisan spec 2 tidak punya penanda perubahan.
- **Pilihan:** `EntryRepository.passwordChanges` mengambil satu salinan fieldKey, mendekripsi semua versi berurutan, dan
  membandingkan setiap password dengan versi sebelumnya memakai perbandingan waktu-konstan (`SaveEntryVersion.
  constantTimeEquals` dari spec 2). Setelah dibandingkan, password versi sebelumnya diisi nol; yang terakhir diisi nol
  di `finally`. Dekripsi yang gagal (GCM) memberi `Unreadable` untuk versi itu, dan versi sesudahnya dibandingkan
  dengan versi terbaca terakhir sebelumnya.
- **Alasan:** berlaku untuk semua versi yang sudah ada tanpa migrasi; hanya ya/tidak yang keluar dari repository.
- **Konsekuensi:** membuka riwayat N versi = N dekripsi AES-GCM kecil (target 50 versi < 300 ms, REQ-NF.10). Selama
  perbandingan, paling banyak dua password plaintext ada di memori, di luar main thread. Dihitung ulang di setiap emisi
  Room (setelah pulihkan), bukan disimpan.

### ADR-21 Pulihkan sebagai versi baru dengan `change_note = "restored:N"`
- **Konteks:** product.md mewajibkan riwayat append-only; requirements meminta penanda "Dipulihkan dari versi M".
- **Pilihan:** `RestoreVersion` mendekripsi password versi N, membandingkan isi dengan versi saat ini (sama dengan aturan
  `SaveEntryVersion.Unchanged`), lalu memanggil `newVersion` dengan field versi N, password versi N, dan
  `change_note = "restored:N"`. `newVersion` membuat id versi baru dan mengenkripsi ulang dengan AAD baru, jadi
  ciphertext lama tidak pernah disalin. `change_note` tidak rahasia dan formatnya mesin: `ReadHistory` mengurai
  `restored:<angka>`, nilai lain diabaikan.
- **Alasan:** satu jalur tulis untuk simpan dan pulihkan; transaksi, nomor versi, dan `current_version_id` sudah teruji
  di spec 2.
- **Konsekuensi:** format `change_note` jadi bagian data yang ikut ke backup (spec 4) dan harus dibaca ulang saat import.

### ADR-22 Navigasi: `history/{entryId}` di atas form edit, hasil lewat `SavedStateHandle`
- **Pilihan:** route baru `history/{entryId}` di `VaultNavHost`, dibuka dari form edit. Sebelum membuka, form yang punya
  perubahan meminta "Buang perubahan?" (dialog yang sama dengan REQ-13.12, dengan aksi lanjutan "buka riwayat").
  Saat ada pulihkan, layar riwayat menulis `history_restored = true` ke `SavedStateHandle` entri back stack form; form
  membacanya saat kembali aktif dan memuat ulang dari versi saat ini (REQ-22.4). Bila entri ternyata sudah tidak ada,
  riwayat kembali ke route daftar.
- **Alasan:** pola yang sama dengan `DELETED_ENTRY_KEY` di spec 2; tidak ada state bersama di luar back stack.
- **Konsekuensi:** form tidak perlu mengamati database; muat ulang terjadi sekali, setelah dibuang perubahannya.

### ADR-23 Pesan dan satu pulihkan pada satu waktu
- **Pilihan:** `HistoryViewModel` menolak pulihkan kedua selama satu berjalan (tombol Pulihkan dinonaktifkan), dan
  menampilkan pesan lewat `StoredSnackbar` dengan timer 4 detik seperti `ListNotice` spec 2. Pesan: "Versi N dipulihkan",
  "Versi N sama dengan versi saat ini", "Versi belum dipulihkan. Coba lagi." (umum, tanpa detail; REQ-24.6).
- **Alasan:** mencegah dua versi baru dari dua ketukan cepat; konsisten dengan pesan daftar.

## 6. State UI

| Layar | State |
| --- | --- |
| Riwayat | `Loading` (top bar saja); `Content(entryTitle, items: List<HistoryItem>, restoring: Boolean)`; `Gone` (navigasi ke daftar); pesan `Restored(n)` / `Same(n)` / `Failed`. |
| `HistoryItem` | `versionId`, `versionNo`, `at`, `current: Boolean`, `created: Boolean`, `changes: Set<Field>` (Title, Url, Username, Password), `diffs: List<FieldDiff(field, old, new)>` (tanpa password), `restoredFrom: Int?`, `unreadable: Boolean`, `canRestore` (= `!current && !unreadable`). Tidak ada password di state. |
| Form edit | Baris versi jadi tombol; dialog `DiscardChanges` mendapat aksi lanjutan `OpenHistory`; `reload()` saat `history_restored`. |

Label TalkBack kartu (REQ-25.4): "Versi 3, 2 Nov 2026, 09.15, Username diubah, budi-dev menjadi dev.budi"; tombol:
"Pulihkan versi 3". Garis dan titik timeline `clearAndSetSemantics {}`.

## 7. Strategi testing

| Yang diuji | Jenis | REQ |
| --- | --- | --- |
| `ReadHistory`: "Dibuat", setiap field berubah, beberapa sekaligus, tidak ada yang berubah, asal pulihkan dari `change_note`, `change_note` tak dikenal diabaikan, nilai kosong "(kosong)" | JVM (`FakeEntryVersions`) | REQ-23.1 sampai REQ-23.4 |
| `passwordChanges`: sama/berubah, versi rusak jadi `Unreadable` dan versi sesudahnya dibandingkan dengan versi terbaca terakhir, semua `CharArray` berisi nol setelahnya, fieldKey dipakai sekali | Instrumented (Room + SQLCipher, `EntryRepositoryTest`) | REQ-23.6, REQ-23.7 |
| `RestoreVersion`: menulis tepat satu versi dengan field versi N dan `change_note`, `Unchanged` bila sama, gagal GCM tidak menulis, password diisi nol | JVM | REQ-24.2, REQ-24.4, REQ-24.6 |
| Pulihkan nyata: ciphertext baru berbeda dari versi N, lolos dekripsi dengan AAD versi baru, gagal dengan AAD versi N; versi lama tidak berubah byte demi byte; `current_version_id` pindah | Instrumented | REQ-24.3, REQ-24.7, REQ-20.3 |
| Layar riwayat: kartu, urutan, "Saat ini", penanda, baris lama → baru, catatan, Pulihkan tidak ada di versi saat ini dan nonaktif di versi tak terbaca, pesan setelah pulihkan, versi baru di atas | Compose UI | REQ-22.3, REQ-23, REQ-24.1, REQ-24.5 |
| Password tidak pernah muncul di semantics tree layar riwayat (cari string password di semua node) | Compose UI | REQ-23.5 |
| Form edit: baris versi membuka riwayat; dengan perubahan → dialog dulu, Batal tetap di form; kembali memuat versi hasil pulihkan | Compose UI | REQ-22.1, REQ-22.2, REQ-22.4 |
| Entri dihapus saat riwayat dibuka → kembali ke daftar; lock membuang layar riwayat | Compose UI | REQ-22.5, REQ-25.1 |
| Dua ketukan Pulihkan cepat menulis satu versi | JVM (ViewModel) | ADR-23 |
| Waktu buka riwayat 50 versi (trace `stored.history`) | Ukur manual, `docs/perf` | REQ-NF.10 |

## 8. Batasan keamanan yang tidak bisa dijamin

- Selama riwayat dibuka atau pulihkan berjalan, password plaintext (paling banyak dua) ada di memori sebentar sebagai
  `CharArray` di luar main thread, lalu diisi nol. Salinan yang dibuat JVM/ART di luar kendali kita (mis. saat GC
  memindahkan objek) tidak bisa dihapus.
- Nilai lama dan baru untuk judul, URL, dan username ditampilkan sebagai `String`; field itu memang tidak rahasia
  (sama dengan daftar).
- `change_note` tersimpan tanpa enkripsi kolom, seperti judul; isinya hanya nomor versi.

## 9. Struktur paket

```
domain/  ReadHistory, RestoreVersion (+ HistoryItem, Field, FieldDiff, RestoreResult)
data/    EntryRepository (+3 fungsi), EntryDao (+3 kueri), VersionProjection, VersionSecret
ui/history/  HistoryScreen, HistoryViewModel, HistoryCard
ui/editor/   EntryEditorScreen, EntryEditorViewModel (baris versi, OpenHistory, reload)
ui/VaultGraph.kt  route history/{entryId}, HISTORY_RESTORED_KEY
```

## 10. Versi library dan sumber

**Tidak ada dependency baru.** Semua API ada di versi yang sudah tercatat di `gradle/libs.versions.toml`
(Compose BOM 2026.12.00: material3 1.5.0, foundation 1.13.x; Room 2.8.5; sqlcipher-android 4.22.0), yang dicek
16 Des 2026 (spec 1 bagian 11) dan dipakai spec 2. Versi dicek ulang saat task pertama spec ini dimulai.

| API | Dipakai untuk | Sumber |
| --- | --- | --- |
| Room `@Query` yang mengembalikan `Flow` dan proyeksi kolom (POJO) | `observeVersions`, `versionSecrets` | developer.android.com/training/data-storage/room/async-queries, developer.android.com/training/data-storage/room/accessing-data#query-subset-cols |
| `FlowRow` (foundation layout) | Penanda perubahan | developer.android.com/develop/ui/compose/layouts/flow (sudah dipakai di popup spec 2) |
| `SavedStateHandle.getStateFlow` / `previousBackStackEntry` (Navigation Compose) | Hasil `history_restored` (ADR-22) | developer.android.com/guide/navigation/use-graph/programmatic#returning_a_result (pola sama dengan `DELETED_ENTRY_KEY` spec 2) |
| `clearAndSetSemantics`, `Modifier.semantics(mergeDescendants = true)` | Satu fokus per kartu, timeline hiasan (REQ-25.4) | developer.android.com/develop/ui/compose/accessibility/semantics |
