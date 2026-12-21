# Tasks: vault-entries (spec 2 dari 5)

Status: **disetujui** (review 21 Des 2026)
Requirements: [requirements.md](requirements.md) (disetujui) · Design: [design.md](design.md) (disetujui)

## Aturan

- Setiap task maksimal sekitar setengah hari kerja dan membawa test-nya sendiri. Tidak ada task "tulis semua test di akhir".
- Kerjakan berurutan. Satu task per langkah: jalankan test, laporkan hasil, tunggu persetujuan sebelum commit, push, atau PR.
- Setiap kelompok = satu tiket = satu feature branch (git-workflow.md). Nomor tiket berurutan; STR-17 dipakai spec ini,
  STR-18 sampai STR-22 dipesan untuk kelompok di bawah. Branch dibuat dari `develop` selama spec 1 belum ada di `main`
  (keputusan review requirements 13).
- Task dicentang di `tasks.md` dalam commit task itu sendiri.
- Task selesai bila: acceptance criteria REQ terkait lulus test, `./gradlew check assembleDebug` lulus, tidak ada
  password atau judul entri di log, layar baru dicek (FLAG_SECURE pada window dialog/sheet, label TalkBack, target
  48 dp), dan file ini diperbarui.

Legenda: `[ ]` belum, `[x]` selesai.

## STR-18 Data entri · `feature/STR-18-entry-data`

- [x] **18.1 `EntryCipher`.** AES-GCM di atas `AesGcm` spec 1, AAD `stored/entry/v1` | 0x00 | entry id | 0x00 | version id, `CharArray` <-> UTF-8 lewat `CharsetEncoder` dengan buffer yang di-wipe. Test JVM: round trip (termasuk karakter non-ASCII); ciphertext, nonce, atau tag diubah 1 byte ditolak; ciphertext dipindah ke entry id atau version id lain ditolak; buffer perantara berisi nol. _REQ-20.1, REQ-20.2, REQ-20.8, REQ-NF.9_
- [x] **18.2 `SessionManager`: `fieldKeyCopy` dan hook purge.** `fieldKeyCopy()` mengembalikan salinan di dalam `guard` atau null saat terkunci (ADR-18). `lock()` menjalankan purge baris `deleted_at IS NOT NULL` lewat `SupportSQLiteDatabase` sebelum menutup database; unlock menjalankan purge yang sama setelah database terbuka (ADR-15). Kegagalan purge tidak menghalangi lock. Test: salinan utuh setelah `lock()` mem-nol-kan kunci asli; null saat terkunci; instrumented: baris hapus sementara hilang setelah lock dan setelah unlock. _REQ-16.7, REQ-20.6_
- [x] **18.3 `EntryDao` dan `EntryRepository`: tulis dan baca.** Kueri proyeksi daftar tanpa kolom password, `currentVersion`, `maxVersionNo`, `minSortIndex`, `insertVersionAndPoint` (transaksi). Repository: `create`, `newVersion`, `decryptCurrent` (dekripsi di `Dispatchers.Default`, salinan fieldKey di-wipe). Test instrumented (SQLCipher): proyeksi tidak memuat kolom password; versi 1 lalu 2 berurutan; versi lama tetap sama byte per byte setelah edit; entri baru mendapat `sort_index` di bawah minimum. _REQ-11.4, REQ-13.7, REQ-13.8, REQ-13.14, REQ-20.3 sampai REQ-20.6_
- [x] **18.4 Hapus sementara, urungkan, purge, urutan massal.** `softDelete(ids, now)`, `restore(ids)`, `purge(ids)` (hapus versi lalu entri secara eksplisit), `sortIndexes()`, `setSortIndexes(map)` dalam satu transaksi, dan `applyManualOrder(orderedIds)` di repository (renumber 0..n-1, hanya baris yang berubah). Test instrumented: soft delete hilang dari proyeksi dan kembali setelah restore tanpa versi baru; purge menghapus semua versi; `applyManualOrder` menulis dalam satu transaksi dan tidak menyentuh `entry_versions`. _REQ-16.4, REQ-16.5, REQ-17.5, REQ-18.6, REQ-18.10_
- [x] **18.5 `ListOrder`, `SortMode`, `ListPrefs`.** Fungsi murni filter + urut (ADR-17): `Collator` locale perangkat strength SECONDARY, tie-break id, Terakhir diubah, Manual. `ListPrefs` DataStore `list_prefs` (default A-Z), dihapus oleh `VaultStorage.eraseAll()`. Test JVM: urutan A-Z/Z-A dengan huruf besar/kecil dan aksen, judul sama, cari di judul/URL/username saja, tidak pernah password (proyeksi tidak punya field itu); prefs default, simpan, terhapus saat wipe. _REQ-12.1 sampai REQ-12.3, REQ-18.2 sampai REQ-18.4_
- [x] **18.6 Use case `SaveEntryVersion` dan `CopyPassword`.** Normalisasi (trim, kosong -> null, password apa adanya), hasil `Created`/`Updated`/`Unchanged`, perbandingan password dengan `CharArray`; `CopyPassword` dekripsi lalu serahkan ke penerima clipboard (interface, implementasi di STR-19) dan wipe. Test JVM dengan repository palsu: setiap aturan normalisasi, tidak berubah = tidak menulis, GCM gagal = `ReadFailed` tanpa salin, `CharArray` berisi nol setelah salin. _REQ-13.9, REQ-13.10, REQ-14.1, REQ-14.4_

## STR-19 Clipboard · `feature/STR-19-clipboard`

- [x] **19.1 Spike clipboard dari background.** Test instrumented di emulator API 29 dan 36: Stored menyalin clip bertanda, lalu activity lain mengambil fokus; panggil `clearPrimaryClip()` dari Stored; periksa isi clipboard dari activity uji yang berfokus. Bila ditolak, ulangi dengan `setPrimaryClip` kosong bertanda sensitif. Hasil dicatat di design.md ADR-14 sebelum 19.2. _ADR-14, REQ-19.2_
- [x] **19.2 `ClipboardGuard` inti.** `copySecret(chars)`: `ClipData` dengan `EXTRA_IS_SENSITIVE` (API 33+) atau extra `android.content.extra.IS_SENSITIVE`, token acak di extras, timer di `ApplicationScope` sesuai `clipboardClear`, salin ulang me-reset timer; `clearIfOurs()` memeriksa token lewat `getPrimaryClipDescription()` saat berfokus dan menghapus tanpa verifikasi saat di background (ADR-14); hapus segera saat `SessionState` menjadi `Locked`. Tanpa toast. Test JVM dengan clipboard, fokus, dan jam palsu: setiap aturan itu, termasuk token beda di foreground = tidak dihapus. _REQ-19.1 sampai REQ-19.5, REQ-19.7, REQ-19.8_
- [x] **19.3 Pengaturan dan pemulihan.** `SecurityPrefs` menambah `clipboardClear` (15/30/60, default 30) dan `pendingClip` (token + deadline); saat Stored pertama kali berfokus di proses baru, clip dengan token lama dihapus bila deadline lewat. Baris "Hapus clipboard · Setelah password disalin" di Pengaturan bagian Keamanan sesuai `ui-11`. Test: default dan simpan nilai; proses baru setelah deadline menghapus clip bertoken sama dan tidak menghapus clip lain; Compose UI baris pengaturan. _REQ-19.2, REQ-19.6, REQ-21.1_

## STR-20 Form entri · `feature/STR-20-entry-editor`

- [x] **20.1 `StoredSecureTextField` dan flag keyboard.** Komponen design system di atas `BasicSecureTextField` (`KeyboardType.Password`, autocorrect mati, ikon mata Hidden/Visible) dan pembungkus `InterceptPlatformTextInput` yang menambah `IME_FLAG_NO_PERSONALIZED_LEARNING` (ADR-16), dipakai juga untuk field teks lain di form. Test instrumented: `EditorInfo` memuat flag dan variasi password; ikon mata mengganti mode; label TalkBack "Tampilkan password". _REQ-13.4, REQ-13.5_
- [x] **20.2 Form Tambah entri.** Route `editor/new`, tombol "Tambah" di empty state `ui-05` (tombol di `ui-06` menyusul di 21.1) membuka form sesuai `ui-09` berjudul "Tambah entri" tanpa baris riwayat dan tanpa "Hapus entri"; Simpan nonaktif bila judul kosong/spasi atau password kosong; simpan lalu kembali. Test Compose UI dengan repository palsu: setiap kondisi tombol Simpan; simpan memanggil `SaveEntryVersion` sekali. _REQ-13.1, REQ-13.3, REQ-13.7_
- [x] **20.3 Form Edit entri.** Route `editor/{id}`: field dari versi terbaru (password didekripsi saat form dibuka), catatan "Password lama tetap tersimpan di riwayat.", baris "Versi N · diubah <tanggal, jam>" tanpa navigasi, tombol "Salin username" dan "Salin URL" lewat `ClipboardGuard`. Test Compose UI: nilai terisi, simpan tanpa perubahan tidak menulis, simpan dengan perubahan menulis versi baru, tombol salin memanggil guard. _REQ-13.2, REQ-13.6, REQ-13.8, REQ-13.9, REQ-13.11_
- [ ] **20.4 Buang perubahan, hapus entri, wipe.** Kembali dengan perubahan memunculkan `SecureAlertDialog` "Buang perubahan?"; "Hapus entri" meminta konfirmasi (`filterTouchesWhenObscured`), lalu hapus sementara dan kembali ke daftar dengan hasil `Deleted(id)` (snackbar Urungkan di daftar dikerjakan 21.5); `TextFieldState` dan `CharArray` password di-clear saat form ditutup karena sebab apa pun (termasuk lock). Test: dialog muncul hanya bila ada perubahan; window dialog punya `FLAG_SECURE`; buffer kosong setelah tutup dan setelah lock. _REQ-13.12, REQ-13.13, REQ-16.2_

## STR-21 Daftar entri · `feature/STR-21-entry-list`

- [ ] **21.1 Layar daftar.** `EntryListScreen` + `EntryListViewModel` menggantikan `EmptyVaultScreen` sebagai route `vault`: `ui-06` bila ada entri hidup, `ui-05` bila kosong; baris dengan avatar huruf, judul, subjudul "username · host" / host / "Tanpa username"; `LazyColumn` ber-key id; update otomatis dari Flow. Test Compose UI: kosong vs isi, setiap varian subjudul, daftar berubah setelah tambah; test bahwa pemetaan baris tidak memanggil `EntryCipher`. _REQ-11.1 sampai REQ-11.6, REQ-21.1, REQ-NF.6_
- [ ] **21.2 Cari.** Kolom "Cari judul, URL, atau username" memakai `ListOrder`, pesan "Tidak ada entri yang cocok", kosongkan = daftar penuh, mode urutan tetap berlaku, teks cari hilang saat lock. Test Compose UI untuk setiap kriteria. _REQ-12.1 sampai REQ-12.6_
- [ ] **21.3 Ketuk untuk salin.** Gestur baris ADR-12 (tap langsung saat up, tanpa menunggu double-tap), `CopyPassword`, tanda "Disalin" 1,5 detik, pengumuman TalkBack "Password <judul> disalin", pesan "Password tidak bisa dibaca" saat GCM gagal; trace `stored.copy`. Test Compose UI: satu ketukan = tepat satu salinan sebelum `doubleTapTimeout` lewat; ukur manual < 100 ms di perangkat menengah dan catat di `docs/perf`. _REQ-14.1 sampai REQ-14.4, REQ-NF.7_
- [ ] **21.4 Popup Lihat password.** Ketukan kedua di baris yang sama dalam `doubleTapTimeout` membuka `RevealPasswordDialog` (`SecureDialog`) sesuai `ui-15`: judul, username, panjang, grup 4 karakter bernomor, warna per kelas karakter + legenda, Salin, Tutup, hitung mundur 60 detik, `keepScreenOn` selama terbuka, tutup saat ON_STOP dan lock, `CharArray` di-wipe di `onDispose`, tanpa live region; aksi TalkBack "Lihat password". Test: ketuk dua kali = popup dan tetap satu salinan; `FLAG_SECURE` di window popup; tutup setelah 60 detik (jam palsu) dan saat ON_STOP; buffer berisi nol setelah tutup; `keepScreenOn` hilang setelah tutup. _REQ-15.1 sampai REQ-15.9, REQ-NF.9_
- [ ] **21.5 Geser edit dan hapus.** `SwipeToDismissBox`: kiri = buka `editor/{id}` dan baris kembali, kanan = hapus sementara + snackbar "<judul> dihapus" / "Urungkan" 5 detik (timer sendiri, ADR-19), purge saat timer habis atau saat hapus berikutnya, juga untuk hasil `Deleted(id)` dari form (20.4); label latar "Edit"/"Hapus" sesuai `ui-07`; aksi TalkBack "Edit" dan "Hapus". Test Compose UI: geser kiri, geser kanan + Urungkan, lepas sebelum ambang, hapus kedua mem-purge yang pertama, aksi TalkBack. _REQ-16.1 sampai REQ-16.6, REQ-16.9_
- [ ] **21.6 Mode pilih dan hapus banyak.** Tekan lama tanpa seret masuk mode pilih (`ui-08`): "Batal pilih", "N dipilih", "Pilih semua" (hanya hasil cari saat mencari), kotak "Pilih <judul>", "Hapus N entri" -> `SecureAlertDialog` dengan jumlah dan `filterTouchesWhenObscured` -> hapus sementara satu transaksi + snackbar "N entri dihapus" / "Urungkan"; ketukan = pilih, geser nonaktif; keluar saat 0 terpilih atau Kembali. Test Compose UI untuk setiap kriteria. _REQ-14.5, REQ-16.8, REQ-17.1 sampai REQ-17.6_

## STR-22 Urutan daftar · `feature/STR-22-list-order`

- [ ] **22.1 Chip dan bottom sheet Urutan.** Chip "Urutan: <mode>" (label "Ubah urutan, saat ini <mode>") membuka `SecureBottomSheet` "Urutkan daftar" sesuai `ui-17` dengan A-Z, Z-A, Terakhir diubah, Manual; pilihan langsung berlaku dan tersimpan di `ListPrefs`. Test: window sheet punya `FLAG_SECURE`; pilihan tersimpan dan dipakai setelah lock-unlock. _REQ-18.1 sampai REQ-18.4, REQ-21.2_
- [ ] **22.2 Seret-urutkan.** `ReorderState` (ADR-13): tekan lama + gerak melewati slop mengangkat baris (garis + bayangan, `ui-16`), baris lain bergeser dengan `animateItem`, gulir otomatis dekat tepi, `applyManualOrder` sekali saat dilepas. Test Compose UI: baris pindah ke posisi tujuan, repository dipanggil tepat sekali, tekan lama tanpa gerak tetap masuk mode pilih. _REQ-18.5, REQ-18.6, REQ-18.10_
- [ ] **22.3 Seret pertama, pencarian, aksi TalkBack.** Seret saat mode bukan Manual: snapshot `sort_index` + mode, ganti ke Manual dari urutan yang tampil, snackbar "Urutan diubah ke Manual" / "Urungkan" yang mengembalikan keduanya; seret nonaktif saat mencari; aksi "Pindah ke atas"/"Pindah ke bawah" dengan pengumuman posisi baru. Test Compose UI untuk setiap kriteria. _REQ-18.7 sampai REQ-18.9_

## Keterlacakan REQ ke task

| REQ | Task |
| --- | --- |
| REQ-11 | 18.3, 21.1 |
| REQ-12 | 18.5, 21.2 |
| REQ-13 | 18.3, 18.6, 20.1 sampai 20.4 |
| REQ-14 | 18.6, 21.3, 21.6 |
| REQ-15 | 21.4 |
| REQ-16 | 18.2, 18.4, 20.4, 21.5, 21.6 |
| REQ-17 | 18.4, 21.6 |
| REQ-18 | 18.4, 18.5, 22.1 sampai 22.3 |
| REQ-19 | 19.1 sampai 19.3, 20.3 |
| REQ-20 | 18.1 sampai 18.3 |
| REQ-21 | 19.3, 21.1, 22.1 (label dan target 48 dp dicek di setiap task layar) |
| REQ-NF.6 sampai REQ-NF.9 | 18.1, 21.1, 21.3, 21.4 (REQ-NF.8 berlaku di setiap task) |
