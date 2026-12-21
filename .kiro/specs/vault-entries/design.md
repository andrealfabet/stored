# Design: vault-entries (spec 2 dari 5)

Status: **disetujui** (review 21 Des 2026; ADR-14 opsi "tetap hapus di background")
Tiket: STR-17 · Requirements: [requirements.md](requirements.md) (disetujui 21 Des 2026)
Spec sebelumnya: [vault-foundation/design.md](../vault-foundation/design.md) (ADR-1 sampai ADR-11)
Desain visual: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (halaman "Desain UI": `ui-05` sampai `ui-09`, `ui-11`,
`ui-15` sampai `ui-17`)

## 1. Ringkasan

Spec ini menambah lapisan entri di atas fondasi spec 1 tanpa mengubah skema database (tetap versi 1). Kolom yang
dibutuhkan (`current_version_id`, `deleted_at`, `sort_index`, `password_ct`, `password_nonce`) sudah ada sejak spec 1.

Tiga aturan membentuk desain ini:
1. **Password hanya didekripsi pada satu titik:** saat disalin, saat popup Lihat password dibuka, atau saat form edit
   dibuka. Daftar, pencarian, dan pengurutan bekerja dari kolom non-rahasia saja.
2. **Versi append-only:** setiap simpan yang mengubah sesuatu menulis baris `entry_versions` baru dan memindahkan
   `current_version_id` dalam satu transaksi. Tidak ada `UPDATE` pada `entry_versions`.
3. **Semua yang memegang data vault hidup di cabang vault** (`ScopedViewModels` di `StoredRoot`), sehingga lock
   membuangnya. Hanya dua komponen yang hidup sepanjang proses: `ClipboardGuard` (harus bisa menghapus clipboard
   setelah vault terkunci) dan hook pembersih hapus sementara di `SessionManager`.

Nomor ADR melanjutkan spec 1 (ADR-12 dan seterusnya).

## 2. Arsitektur dan komponen

```mermaid
flowchart TB
  subgraph ui["ui/ (cabang vault, dibuang saat lock)"]
    Graph["VaultNavHost: list, editor/new, editor/{id}, settings, change-pin"]
    List["vault/: EntryListScreen + EntryListViewModel"]
    Row["vault/: EntryRow (gestur ADR-12), ReorderState (ADR-13)"]
    Reveal["vault/: RevealPasswordDialog + RevealState"]
    Sheet["vault/: SortSheet (SecureBottomSheet)"]
    Editor["editor/: EntryEditorScreen + EntryEditorViewModel"]
    Settings["settings/: baris Hapus clipboard"]
  end
  subgraph domain["domain/"]
    Copy["CopyPassword"]
    Save["SaveEntryVersion"]
    Order["ListOrder (urut + cari, murni)"]
  end
  subgraph data["data/"]
    Repo["EntryRepository"]
    Dao["EntryDao (kueri baru)"]
    ListPrefs["ListPrefs (DataStore: mode urutan)"]
    SecPrefs["SecurityPrefs (+ clipboardClear)"]
  end
  subgraph crypto["crypto/"]
    EC["EntryCipher (AES-GCM, AAD entry+versi)"]
  end
  subgraph security["security/ (sepanjang proses)"]
    Session["SessionManager (+ fieldKeyCopy, beforeClose)"]
    Clip["ClipboardGuard (ADR-14)"]
  end
  Graph --> List & Editor & Settings
  List --> Row & Reveal & Sheet
  List --> Copy & Order & Repo & ListPrefs
  Reveal --> Repo
  Editor --> Save & Repo & Clip
  Copy --> Repo & Clip
  Save --> Repo
  Repo --> Dao & EC & Session
  Clip --> SecPrefs & Session
  Settings --> SecPrefs
```

| Komponen | Tanggung jawab | REQ |
| --- | --- | --- |
| `EntryCipher` | Seal/open password satu versi dengan fieldKey, nonce acak 96-bit, AAD `stored/entry/v1` + entry id + version id. Input/output `CharArray`; buffer UTF-8 di-wipe. | REQ-20.1, REQ-20.2, REQ-20.8 |
| `EntryDao` (tambahan) | Kueri daftar tanpa kolom password, baca satu versi terbaru, tulis versi, hapus sementara/urungkan/hapus permanen, tulis `sort_index` massal. | REQ-11, REQ-13, REQ-16, REQ-17, REQ-18, REQ-20 |
| `EntryRepository` | Satu-satunya pintu ke tabel entri: memetakan baris ke `EntrySummary` (tanpa password), membuat entri dan versi, dekripsi sesuai permintaan, transaksi urutan. | REQ-11.4, REQ-13.7, REQ-13.8, REQ-18.6, REQ-20 |
| `ListOrder` | Fungsi murni: filter pencarian dan urutan A-Z, Z-A, Terakhir diubah, Manual (ADR-17). | REQ-12.1 sampai REQ-12.3, REQ-18.2, REQ-18.3 |
| `CopyPassword` | Dekripsi password versi terbaru lalu serahkan ke `ClipboardGuard`; wipe `CharArray` setelahnya. | REQ-14.1, REQ-14.4 |
| `SaveEntryVersion` | Normalisasi field, deteksi "tidak berubah", tulis entri baru atau versi baru. | REQ-13.7 sampai REQ-13.10, REQ-13.14 |
| `ClipboardGuard` | Salin dengan tanda sensitif dan token, jadwal hapus, hapus saat lock, pemulihan setelah proses mati. | REQ-19 |
| `EntryListViewModel` | State daftar, cari, mode pilih, snackbar hapus/urungkan, tanda "Disalin", mode urutan. | REQ-11, REQ-12, REQ-14, REQ-16, REQ-17, REQ-18 |
| `EntryRow` + `ReorderState` | Gestur ketuk/ketuk dua kali/tekan lama/seret dan geser; aksi TalkBack. | REQ-14, REQ-15.1, REQ-16, REQ-17.1, REQ-18.5 sampai REQ-18.9 |
| `RevealPasswordDialog` | Popup Lihat password di `SecureDialog`, hitung mundur 60 detik, keep-screen-on, wipe saat ditutup. | REQ-15 |
| `EntryEditorViewModel` | Form tambah/edit, password di `TextFieldState`, konfirmasi buang perubahan, hapus entri. | REQ-13 |
| `ListPrefs` | Mode urutan sebagai preferensi non-rahasia, dihapus bersama vault. | REQ-18.4 |

## 3. Enkripsi password per versi

```mermaid
flowchart LR
  VK["VK (memori)"] -->|"HKDF 'stored/field/v1' (spec 1)"| FK["fieldKey"]
  FK -->|"salinan sementara (ADR-18)"| EC["EntryCipher"]
  PW["password: CharArray"] --> EC
  AAD["AAD = 'stored/entry/v1' | 0x00 | entry_id | 0x00 | version_id"] --> EC
  EC --> CT["password_ct (ciphertext+tag)"]
  EC --> N["password_nonce (12 byte acak)"]
```

- `AesGcm` dari spec 1 dipakai apa adanya; `EntryCipher` hanya menyusun AAD dan mengubah `CharArray` ke byte UTF-8
  dengan `CharsetEncoder` ke `ByteBuffer` yang di-wipe setelah dipakai (tanpa `String`).
- id entri dan versi adalah UUID acak (`UUID.randomUUID()`), dibuat sebelum enkripsi karena id versi masuk AAD.
- Ciphertext yang dipindah ke baris lain gagal karena AAD berbeda; ciphertext yang diubah gagal karena tag. Keduanya
  dilaporkan sebagai `AuthenticationFailedException` dan UI menampilkan pesan umum "Password tidak bisa dibaca" (REQ-14.4).

## 4. Alur utama

### Ketuk untuk salin dan ketuk dua kali (REQ-14, REQ-15)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant R as EntryRow
  participant VM as EntryListViewModel
  participant C as CopyPassword
  participant Repo as EntryRepository
  participant G as ClipboardGuard
  U->>R: ketuk (up sebelum long-press timeout)
  R->>VM: onTap(id, uptime)
  alt ketukan sebelumnya di baris yang sama < doubleTapTimeout
    VM->>VM: buka RevealState(id) (tanpa salin kedua)
  else ketukan pertama
    VM->>C: copy(id)
    C->>Repo: decryptCurrent(id) [Dispatchers.Default]
    Repo-->>C: CharArray
    C->>G: copySecret(chars)
    C->>C: chars.fill(0)
    VM->>R: tanda "Disalin" 1,5 dtk + pengumuman TalkBack
  end
```

Salin terjadi di ketukan pertama tanpa menunggu (ADR-12). Ketukan kedua hanya membuka popup; clipboard sudah berisi
password yang sama.

### Simpan entri (REQ-13)

```mermaid
sequenceDiagram
  participant VM as EntryEditorViewModel
  participant S as SaveEntryVersion
  participant Repo as EntryRepository
  participant DB as Room (transaksi)
  VM->>S: save(entryId?, draft)
  S->>S: trim judul/url/username, kosong -> null
  alt entri ada AND semua field sama dengan versi terbaru
    S-->>VM: Unchanged (tidak menulis)
  else
    S->>Repo: newVersion(entryId?, draft)
    Repo->>Repo: versionId = UUID, seal(password, AAD)
    Repo->>DB: BEGIN
    alt entri baru
      DB->>DB: INSERT entries (sort_index = MIN(sort_index) - 1)
      DB->>DB: INSERT entry_versions (version_no = 1)
    else entri ada
      DB->>DB: INSERT entry_versions (version_no = MAX + 1)
      DB->>DB: UPDATE entries SET current_version_id
    end
    DB->>DB: COMMIT
  end
```

Membandingkan password lama dan baru memakai `CharArray` (dekripsi versi terbaru saat form dibuka, dipegang
ViewModel sampai form ditutup, lalu di-wipe).

### Hapus, Urungkan, hapus permanen (REQ-16, REQ-17, ADR-15)

```mermaid
sequenceDiagram
  actor U as Pengguna
  participant VM as EntryListViewModel
  participant Repo as EntryRepository
  participant S as SessionManager
  U->>VM: geser kanan / konfirmasi hapus banyak
  VM->>Repo: softDelete(ids) (deleted_at = now, satu transaksi)
  VM->>VM: snackbar "<judul> dihapus" / "N entri dihapus", timer 5 dtk
  alt Urungkan dalam 5 dtk
    U->>VM: Urungkan
    VM->>Repo: restore(ids) (deleted_at = NULL)
  else timer habis atau hapus berikutnya
    VM->>Repo: purge(ids)
  else vault terkunci
    S->>S: beforeClose: purge semua deleted_at NOT NULL, lalu tutup DB
  end
  Note over S: unlock berikutnya juga purge sisa (proses mati di tengah jendela)
```

### Urutan manual dengan seret (REQ-18, ADR-13)

1. Tekan lama baris, lalu gerakan melewati touch slop: `ReorderState` mulai seret (bila pencarian kosong).
2. Selama seret, urutan hanya diubah di salinan lokal daftar (UI), dengan baris lain bergeser animasi dan gulir
   otomatis di dekat tepi. Tidak ada tulis database per frame.
3. Saat dilepas: ViewModel memanggil `Repo.applyManualOrder(orderedIds)` dalam satu transaksi yang menulis
   `sort_index = 0..n-1` hanya untuk baris yang nilainya berubah.
4. Bila mode sebelumnya bukan Manual: sebelum langkah 3 disimpan snapshot `sort_index` lama dan mode lama, mode
   diganti Manual, dan snackbar "Urutan diubah ke Manual" + "Urungkan" mengembalikan keduanya.

### Clipboard (REQ-19, ADR-14)

```mermaid
sequenceDiagram
  participant C as CopyPassword / form
  participant G as ClipboardGuard
  participant CM as ClipboardManager
  participant P as SecurityPrefs
  C->>G: copySecret(chars)
  G->>G: token = 16 byte acak (Base64)
  G->>CM: setPrimaryClip(ClipData, extras: IS_SENSITIVE, stored.clipToken = token)
  G->>P: simpan (token, deadline wall-clock)
  G->>G: batalkan job lama, job baru: delay(clipboardClear)
  alt job habis / vault terkunci (REQ-19.8)
    G->>G: clearIfOurs()
    alt Stored punya fokus
      G->>CM: primaryClipDescription.extras.token == token ? clearPrimaryClip()
    else Stored di background (tidak bisa membaca, API 29+)
      G->>CM: clearPrimaryClip() (ADR-14)
    end
    G->>P: hapus (token, deadline)
  end
```

## 5. Model data, kueri, dan preferensi

**Skema tidak berubah** (Room versi 1, spec 1 bagian 5). Tidak ada migrasi di spec ini; jika task menemukan perlu
indeks baru, itu migrasi 1 -> 2 dengan `MigrationTest` (REQ-20.7) dan harus kembali ke review.

Proyeksi daftar (tanpa kolom password, REQ-11.4):

```sql
SELECT e.id, e.sort_index, v.title, v.url, v.username, v.created_at AS changed_at
FROM entries e JOIN entry_versions v ON v.id = e.current_version_id
WHERE e.deleted_at IS NULL
```

Dikembalikan sebagai `Flow<List<EntryRowProjection>>`; Room menginvalidasi saat `entries` atau `entry_versions`
berubah (REQ-11.6).

| Kueri `EntryDao` | Kegunaan |
| --- | --- |
| `observeRows()` | Proyeksi di atas. |
| `currentVersion(entryId)` | Satu `EntryVersionEntity` versi terbaru (dengan ciphertext) untuk salin, popup, form. |
| `maxVersionNo(entryId)`, `minSortIndex()` | Nomor versi berikutnya; posisi entri baru di Manual. |
| `insertVersionAndPoint(version)` (`@Transaction`) | `INSERT` versi + `UPDATE entries SET current_version_id`. |
| `softDelete(ids, now)`, `restore(ids)` | `deleted_at`. |
| `purge(ids)`, `purgeAllSoftDeleted()` | `DELETE` versi lalu entri secara eksplisit (tidak bergantung pada `PRAGMA foreign_keys`). |
| `sortIndexes()`, `setSortIndexes(map)` (`@Transaction`) | Snapshot dan tulis massal urutan manual. |

Preferensi (keduanya non-rahasia, dihapus oleh `VaultStorage.eraseAll()`):

| Nilai | Tempat | Default |
| --- | --- | --- |
| `clipboardClear`: 15/30/60 detik | `SecurityPrefs` (`SecuritySettings`), karena tampil di bagian Keamanan | 30 detik |
| `pendingClip`: token + deadline | `SecurityPrefs` | kosong |
| `sortMode`: AZ/ZA/RECENT/MANUAL | `ListPrefs` baru (DataStore `list_prefs`) | AZ |

Token clip bukan rahasia: tanpa akses clipboard ia tidak berarti apa-apa, dan isinya acak.

## 6. Keputusan teknis (ADR)

### ADR-12 Gestur baris sendiri, bukan `combinedClickable`
- **Konteks:** `combinedClickable` dan `detectTapGestures` dengan `onDoubleTap` menunda `onClick` sampai jendela
  double-tap lewat. REQ-14.1 mewajibkan salin di ketukan pertama.
- **Pilihan:** satu `pointerInput` per baris: up sebelum long-press timeout = `onTap(uptime)` langsung; ViewModel
  membandingkan dengan ketukan sebelumnya pada baris yang sama dan `ViewConfiguration.doubleTapTimeoutMillis`.
  Long-press tanpa gerak = mode pilih; long-press lalu gerak melewati slop = seret (ADR-13). Setelah long-press,
  event dikonsumsi agar `SwipeToDismissBox` di luar tidak ikut bergerak.
- **Alasan:** satu-satunya cara memenuhi "salin tidak ditunda". Kerugian: ketukan kedua dalam jendela tidak menyalin
  ulang, sesuai REQ-15.1.
- **Konsekuensi:** pengguna TalkBack tidak bisa "ketuk dua kali" (itu gestur aktivasi TalkBack), jadi baris punya
  aksi kustom "Lihat password", "Edit", "Hapus", "Pindah ke atas", "Pindah ke bawah" (REQ-16.9, REQ-18.9, REQ-21.2).

### ADR-13 Seret-urutkan tanpa library
- **Konteks:** Compose belum punya reorder bawaan untuk `LazyColumn`. Library pihak ketiga ada, tetapi long-press
  di desain ini punya dua arti (pilih atau seret) dan penyimpanan harus satu transaksi saat dilepas.
- **Pilihan:** `ReorderState` sendiri di atas `LazyListState`: key baris yang diseret, offset Y, tukar posisi saat
  pusat baris melewati tetangga, gulir otomatis saat dalam 48 dp dari tepi, `Modifier.animateItem()` untuk baris lain.
  Setelah dilepas, satu panggilan `applyManualOrder` (renumber 0..n-1).
- **Alasan:** tanpa dependency baru, perilaku long-press tetap dalam kendali kita, dan mudah diuji dengan Compose UI test.
- **Konsekuensi:** kode gestur lebih banyak; renumber menulis hingga n baris per seret (1.000 baris dalam satu
  transaksi tetap di bawah puluhan ms di SQLCipher). Entri yang dihapus sementara mempertahankan `sort_index` lama,
  jadi Urungkan mengembalikannya ke posisi kira-kira semula; id entri jadi penentu bila nilai sama.

### ADR-14 Menghapus clipboard: coroutine proses + token di `ClipDescription`
- **Konteks:** sejak API 29 hanya aplikasi yang punya fokus (atau IME default) yang bisa membaca clipboard. Stored di
  background tidak bisa memastikan clip masih miliknya, dan listener perubahan clipboard tidak bisa diandalkan untuk
  aplikasi tanpa fokus. Padahal skenario utama justru background: salin di Stored, pindah ke aplikasi lain, tempel.
- **Pilihan:**
  1. Penjadwal: coroutine di `ApplicationScope` (bukan WorkManager). `deadline` disimpan di `SecurityPrefs`; saat proses
     baru dimulai dan Stored pertama kali dapat fokus, clip lama dengan token itu dihapus bila deadline lewat.
  2. Verifikasi: token acak di extras `ClipDescription`. Saat Stored punya fokus, hapus hanya jika token cocok.
     `getPrimaryClipDescription()` dipakai, bukan `getPrimaryClip()`, sehingga isi tidak dibaca.
  3. **Di background tanpa sinyal: tetap `clearPrimaryClip()`.** Ini satu-satunya keputusan di spec ini yang
     mengorbankan sebagian REQ-19.3; **disetujui pengguna 21 Des 2026.**
- **Alasan:** tidak menghapus di background berarti password tinggal di clipboard selama pengguna berada di aplikasi
  lain, yaitu kasus yang paling sering, dan REQ-19.2 gagal di intinya. Risiko kebalikannya terbatas: hanya isi yang
  disalin pengguna di aplikasi lain dalam 15-60 detik setelah menyalin dari Stored, dan dampaknya isi itu hilang, bukan bocor.
  WorkManager ditolak: menambah dependency dan `SystemJobService` yang `exported="true"` bertentangan dengan REQ-8.3,
  sedangkan timer di sini paling lama 60 detik.
- **Konsekuensi:** (a) bila proses dimatikan sebelum deadline, clip bertahan sampai Stored dibuka lagi (atau dihapus
  sistem; Android 13+ menghapus clipboard lama secara otomatis). Dicatat di bagian 9. (b) Perilaku `clearPrimaryClip()`
  dari background di API 29+ **belum terverifikasi dari dokumentasi resmi**; task pertama clipboard adalah spike
  instrumented di emulator API 29 dan 36. Bila ternyata ditolak, fallback-nya `setPrimaryClip` dengan clip kosong
  bertanda sensitif, dan hasil spike dicatat di sini sebelum lanjut.
- **Hasil spike (task 19.1, 21 Des 2026):** `ClipboardBackgroundSpikeTest` menyalin clip bertanda sensitif saat
  Stored berfokus, membuka aplikasi Settings, lalu dari background memanggil `clearPrimaryClip()` (test 1) atau
  `setPrimaryClip` dengan clip kosong bertanda sensitif (test 2), dan membaca ulang setelah Stored berfokus lagi.

  | Perangkat | API | `clearPrimaryClip()` dari background | Clip kosong dari background | Baca dari background |
  | --- | --- | --- | --- | --- |
  | Infinix X6855 (fisik) | 36 | berhasil, clipboard kosong | berhasil | ditolak ("Denying clipboard access ... not in focus") |
  | Emulator Pixel_10 | 37 | berhasil, clipboard kosong | berhasil | ditolak |
  | Emulator API 29 | 29 | belum diuji: image API 29 belum terpasang di mesin lokal | belum diuji | belum diuji |

  Kesimpulan: `clearPrimaryClip()` dipakai sebagai jalur utama; fallback tidak diperlukan di API 36 dan 37. Baris
  "Baca dari background" memastikan test benar-benar berjalan tanpa fokus. Test ini tetap di suite instrumented,
  sehingga API 29 ikut diuji oleh CI pada PR ke `release/*` dan `main` (matriks emulator API 29 dan terbaru), atau
  lebih awal bila image API 29 dipasang secara lokal.
- **Alternatif yang ditolak saat review:** di background tidak menghapus, dan menghapus segera saat Stored kembali ke
  foreground bila token masih cocok. REQ-19.2 lalu harus diubah menjadi "saat Stored di foreground atau terkunci".

### ADR-15 Hapus sementara dan titik hapus permanen
- **Pilihan:** `deleted_at` diisi saat geser/hapus banyak; hapus permanen (`purge`) saat timer 5 detik habis, saat
  snackbar diganti hapus berikutnya, di hook `beforeClose` milik `SessionManager.lock()`, dan tepat setelah database
  dibuka di setiap unlock.
- **Alasan:** saat proses mulai database masih tertutup (butuh dbKey), jadi "saat proses dimulai" (REQ-16.7)
  dijalankan sebagai langkah pertama setelah unlock. Hook di `lock()` memakai `SupportSQLiteDatabase` langsung
  (dua `DELETE` dalam satu transaksi), karena `lock()` bisa dipanggil dari main thread dan harus selesai sebelum database ditutup.
- **Konsekuensi:** `lock()` bisa tertahan sebentar bila transaksi lain sedang berjalan; kueri dibatasi ke baris
  `deleted_at IS NOT NULL` (biasanya 0-beberapa baris). Kegagalan purge di hook tidak menghalangi lock; sisa baris
  dibersihkan di unlock berikutnya.

### ADR-16 Field password: `BasicSecureTextField` + `InterceptPlatformTextInput`
- **Konteks:** REQ-13.5 meminta keyboard tanpa personalized learning. `KeyboardOptions` Compose tidak punya opsi untuk
  `EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING`.
- **Pilihan:** komponen design system baru `StoredSecureTextField` di atas `BasicSecureTextField`
  (`TextFieldState`, `KeyboardType.Password`, autocorrect mati, `TextObfuscationMode` Hidden/Visible untuk ikon mata),
  dibungkus `InterceptPlatformTextInput` yang memanggil `createInputConnection` asli lalu menambahkan
  `IME_FLAG_NO_PERSONALIZED_LEARNING` ke `EditorInfo.imeOptions`. Flag yang sama dipasang di Judul, URL, Username.
- **Alasan:** tetap Compose dan memakai tema; flag dipasang setelah `EditorInfo` diisi, sesuai pola sampel resmi
  `InterceptPlatformTextInput`. Alternatif `AndroidView(EditText)` ditolak (keluar dari design system).
- **Konsekuensi:** `InterceptPlatformTextInput` masih API eksperimental (`@ExperimentalComposeUiApi`), dikurung di satu
  file. Flag hanya permintaan: IME yang tidak patuh tetap bisa belajar (bagian 9). `TextFieldState` menyimpan teks
  sebagai buffer internal, dan clipboard butuh `String`: dua pengecualian REQ-20.8 yang tidak bisa di-wipe penuh.
  Teks di-clear (`clearText()`) saat form ditutup.

### ADR-17 Cari dan urut di memori, bukan SQL
- **Konteks:** A-Z harus sesuai bahasa perangkat dan tidak peka huruf besar (REQ-18.3); `ORDER BY ... COLLATE` SQLite
  tidak punya collation lokal di SQLCipher.
- **Pilihan:** `ListOrder` mengurutkan proyeksi dengan `java.text.Collator` (locale perangkat, strength SECONDARY,
  `CollationKey` dihitung sekali per emisi) dan memfilter dengan `contains(ignoreCase = true)` pada judul, URL, username.
  Dijalankan di `Dispatchers.Default` setiap kali daftar, kueri cari, atau mode berubah.
- **Alasan:** 1.000 baris tanpa password muat di memori dan murah diurutkan; logika murni mudah diuji di JVM.
- **Konsekuensi:** seluruh judul ada di memori selama vault terbuka (sudah begitu untuk ditampilkan).

### ADR-18 Akses fieldKey: salinan per operasi
- **Konteks:** `lock()` bisa berjalan kapan saja dan mengisi fieldKey dengan nol. Enkripsi dengan kunci yang sedang
  di-nol-kan akan menulis ciphertext rusak.
- **Pilihan:** `SessionManager.fieldKeyCopy(): ByteArray?` mengembalikan salinan di dalam `guard` (atau null bila
  terkunci). Pemanggil memakai salinan itu lalu `fill(0)` di `finally`.
- **Alasan:** salinan selalu utuh; bila lock terjadi di tengah, penulisan gagal karena database sudah tertutup,
  bukan menulis data rusak.
- **Konsekuensi:** ada salinan kunci kedua di memori selama beberapa milidetik per operasi.

### ADR-19 Tombol Tambah, form, dan navigasi
- **Pilihan:** route `editor/new` dan `editor/{entryId}` di `VaultNavHost`. Daftar (`ui-06`) dan empty state (`ui-05`)
  satu route (`vault`) yang memilih tampilan dari jumlah entri hidup. Geser kiri melepas baris kembali ke posisi lalu
  navigasi ke `editor/{id}`. Snackbar memakai `SnackbarHost` dengan `Indefinite` + timer 5 detik sendiri, karena durasi
  bawaan Material (4/10 detik) tidak sesuai REQ-16.2.

## 7. State UI

| Layar | State |
| --- | --- |
| Daftar | `Loading`; `Empty` (`ui-05`); `Content(rows, query, sortMode, selection: Set<id>?, copiedId?, reorder?)`; `NoMatch(query)` ("Tidak ada entri yang cocok"); snackbar `Deleted(ids, label)` / `OrderChanged(snapshot)`; pesan `ReadFailed` ("Password tidak bisa dibaca"). `rows` hanya berisi id, judul, subjudul, huruf avatar, `changedAt`, `sortIndex`. |
| Popup Lihat password | `RevealState(title, username, length, chars: CharArray, secondsLeft)`; dipegang di luar state daftar, di-wipe di `onDispose`. Tutup: tombol, 60 detik, `ProcessLifecycleOwner` ON_STOP, lock (cabang vault dibuang). |
| Bottom sheet Urutan | `open`, `selected: SortMode`. |
| Form | `Loading`; `Editing(title, url, username, passwordState: TextFieldState, passwordVisible, canSave, versionInfo?)`; `Saving`; dialog `DiscardChanges`, `ConfirmDelete`; `Failed`. |
| Pengaturan | tambahan `clipboardClear` (15/30/60). |

## 8. Strategi testing

| Test | Jenis | REQ |
| --- | --- | --- |
| `EntryCipher`: round trip; ciphertext/nonce/tag diubah 1 byte ditolak; ciphertext dipindah ke entry id atau version id lain ditolak; buffer di-wipe | Unit JVM | REQ-20.1, REQ-20.2, REQ-NF.9 |
| `ListOrder`: A-Z/Z-A case-insensitive dan locale (contoh "édith", "Zeta", "alpha"), tie-break id, Terakhir diubah, Manual, cari judul/URL/username dan tidak pernah password | Unit JVM | REQ-12.1 sampai REQ-12.3, REQ-18.2, REQ-18.3 |
| `SaveEntryVersion`: trim, kosong -> null, tidak berubah = tidak menulis, versi berurutan, entri baru paling atas di Manual | Unit JVM (repo palsu) | REQ-13.7 sampai REQ-13.10, REQ-13.14, REQ-20.4 |
| `EntryDao` + SQLCipher: proyeksi tanpa kolom password; versi lama tidak berubah setelah edit; soft delete/restore/purge (versi ikut terhapus); `setSortIndexes` satu transaksi | Instrumented | REQ-11.4, REQ-13.8, REQ-16.4, REQ-16.5, REQ-18.6, REQ-20.3 |
| `SessionManager`: purge di `lock()` dan setelah unlock; `fieldKeyCopy` null saat terkunci | Unit + instrumented | REQ-16.7, ADR-15, ADR-18 |
| `ClipboardGuard` (clock dan clipboard palsu): tanda sensitif per API, timer 15/30/60, salin ulang me-reset, hapus saat lock, token beda = tidak dihapus di foreground, deadline lewat setelah proses mati | Unit JVM | REQ-19.1 sampai REQ-19.4, REQ-19.8 |
| Spike clipboard di emulator API 29 dan 36: `clearPrimaryClip()` dan `setPrimaryClip` dari background | Instrumented (manual tercatat) | ADR-14 |
| Compose UI daftar: ketuk = salin (clipboard palsu menerima tepat 1 salinan), ketuk dua kali = popup + tetap 1 salinan, geser kiri = edit, geser kanan = hapus + Urungkan, tekan lama = mode pilih, Pilih semua saat mencari | Compose UI | REQ-14.1, REQ-15.1, REQ-16.1 sampai REQ-16.4, REQ-17, REQ-NF.8 |
| Compose UI urutan: tekan lama + seret memindah baris dan `applyManualOrder` dipanggil sekali saat dilepas; seret pertama ganti ke Manual + Urungkan; seret nonaktif saat mencari; aksi TalkBack pindah atas/bawah | Compose UI | REQ-18.5 sampai REQ-18.9 |
| Popup: `FLAG_SECURE` pada window dialog, tutup setelah 60 detik (jam palsu) dan saat ON_STOP, `keepScreenOn` hanya saat terbuka, `CharArray` berisi nol setelah tutup, tidak ada live region | Instrumented + Compose UI | REQ-15.5 sampai REQ-15.9, REQ-NF.9 |
| Form: Simpan nonaktif, ikon mata, Buang perubahan, Salin username/URL, `EditorInfo.imeOptions` memuat `IME_FLAG_NO_PERSONALIZED_LEARNING` dan `TYPE_TEXT_VARIATION_PASSWORD` | Compose UI + instrumented | REQ-13.3 sampai REQ-13.6, REQ-13.12 |
| Label TalkBack, target 48 dp pada baris, chip, kotak pilih | Compose UI (semantics) | REQ-21.2, REQ-21.3 |
| Salin < 100 ms: trace `stored.copy` dari ketukan sampai `setPrimaryClip`, diukur manual di perangkat menengah; Macrobenchmark di spec 5 | Manual + catatan perf | REQ-14.3, REQ-NF.7 |
| Daftar 1.000 entri: tes bahwa komposisi baris tidak memanggil `EntryCipher`; frame drop diukur di spec 5 | Unit/Compose UI | REQ-NF.6 |

## 9. Batasan keamanan yang tidak bisa dijamin

Tambahan untuk daftar spec 1 bagian 9:
- **Clipboard bisa dibaca aplikasi yang punya fokus atau IME** selama password ada di sana. Tanda sensitif hanya
  menyembunyikan pratinjau sistem; ia tidak mencegah pembacaan oleh aplikasi yang sah membaca clipboard.
- **Hapus clipboard dari background tidak bisa memverifikasi pemilik clip** (ADR-14): isi yang disalin pengguna dari
  aplikasi lain dalam 15-60 detik bisa ikut terhapus. Bila proses Stored dimatikan sebelum deadline, clip bertahan
  sampai Stored dibuka lagi atau sistem menghapusnya.
- **`String` tidak terhindarkan** di dua tempat: `ClipData` dan buffer `TextFieldState` form. Keduanya dibuang secepat
  mungkin, tetapi isinya bisa tinggal di heap sampai GC.
- **Personalized learning keyboard** hanya diminta lewat flag IME; keyboard pihak ketiga bisa mengabaikannya.
- **Judul, URL, dan username tidak dienkripsi per kolom**, hanya oleh SQLCipher (sesuai security.md). Selama vault
  terbuka, semuanya ada di memori untuk daftar dan pencarian.
- **Entri yang dihapus tepat sebelum lock tidak bisa diurungkan** (ADR-15, keputusan review 5).

## 10. Struktur paket

```
app/src/main/java/.../stored/
  crypto/   + EntryCipher
  data/     + EntryRepository, ListPrefs, dao/EntryDao (kueri baru), EntryRowProjection
  domain/   + CopyPassword, SaveEntryVersion, ListOrder, SortMode, EntryDraft, EntrySummary
  security/ + ClipboardGuard; SessionManager (+ fieldKeyCopy, beforeClose hook)
  ui/vault/ EntryListScreen, EntryListViewModel, EntryRow, ReorderState, RevealPasswordDialog, SortSheet
            (EmptyVaultScreen tetap untuk ui-05)
  ui/editor/ EntryEditorScreen, EntryEditorViewModel
  ui/settings/ + baris Hapus clipboard
  ui/designsystem/ + StoredSecureTextField, NoPersonalizedLearning (InterceptPlatformTextInput)
```

## 11. Versi library dan sumber

**Tidak ada dependency baru.** Semua API di bawah ada di versi yang sudah tercatat di `gradle/libs.versions.toml`
(Compose BOM 2026.12.00: material3 1.5.0, ui/foundation 1.13.x; dicek 16 Des 2026, spec 1 bagian 11). Versi dicek
ulang saat task pertama spec ini dimulai; bila BOM lebih baru tersedia, pembaruannya tiket terpisah.

API yang dipakai dan sumbernya (dicek 21 Des 2026):

| API | Dipakai untuk | Sumber |
| --- | --- | --- |
| `BasicSecureTextField`, `TextFieldState`, `TextObfuscationMode` (foundation) | Field password (ADR-16) | developer.android.com/reference/kotlin/androidx/compose/foundation/text/BasicSecureTextField.composable |
| `InterceptPlatformTextInput`, `PlatformTextInputMethodRequest` (ui, eksperimental) | Flag `IME_FLAG_NO_PERSONALIZED_LEARNING` (ADR-16) | developer.android.com/reference/kotlin/androidx/compose/ui/platform/InterceptPlatformTextInput.composable |
| `KeyboardOptions` (tidak punya opsi personalized learning) | Alasan ADR-16 | developer.android.com/reference/kotlin/androidx/compose/foundation/text/KeyboardOptions |
| `SwipeToDismissBox` (material3) | Geser edit/hapus | developer.android.com/jetpack/androidx/releases/compose-material3 (parameter persis dicek di task) |
| `Modifier.animateItem()` (foundation lazy) | Animasi seret (ADR-13) | developer.android.com/reference/kotlin/androidx/compose/foundation/lazy/LazyItemScope |
| `ClipDescription.EXTRA_IS_SENSITIVE` (API 33), `ClipboardManager.clearPrimaryClip()` (API 28), `getPrimaryClipDescription()` | Clipboard (ADR-14) | developer.android.com/privacy-and-security/risks/secure-clipboard-handling, developer.android.com/reference/android/content/ClipboardManager |
| Batasan baca clipboard API 29+ (hanya aplikasi berfokus atau IME default) | Konteks ADR-14 | developer.android.com/about/versions/10/privacy/changes (bagian clipboard), issuetracker.google.com/issues/137878823 |
| `java.text.Collator` | Urut A-Z (ADR-17) | docs.oracle.com/javase/8/docs/api/java/text/Collator.html (tersedia di Android sejak API 1) |

Yang belum terverifikasi dari sumber resmi dan diuji di task: `clearPrimaryClip()` dari aplikasi di background di
API 29+ (ADR-14; terverifikasi di API 36 dan 37 oleh task 19.1, API 29 menyusul), dan efek nyata flag
personalized learning di Gboard (ADR-16).
