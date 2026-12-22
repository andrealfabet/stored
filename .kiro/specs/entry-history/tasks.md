# Tasks: entry-history (spec 3 dari 5)

Status: **disetujui** (review 22 Des 2026)
Requirements: [requirements.md](requirements.md) (disetujui) · Design: [design.md](design.md) (disetujui)

## Aturan

- Setiap task maksimal sekitar setengah hari kerja dan membawa test-nya sendiri. Tidak ada task "tulis semua test di akhir".
- Kerjakan berurutan. Satu task per langkah: jalankan test, laporkan hasil, tunggu persetujuan sebelum commit, push, atau PR.
- Setiap kelompok = satu tiket = satu feature branch (git-workflow.md). Nomor tiket berurutan; STR-23 dipakai spec ini,
  STR-24 dan STR-25 dipesan untuk kelompok di bawah. Branch dibuat dari `develop`, seperti spec 2.
- Task dicentang di `tasks.md` dalam commit task itu sendiri.
- Task selesai bila: acceptance criteria REQ terkait lulus test, `./gradlew check assembleDebug` lulus, tidak ada
  password atau judul entri di log, layar baru dicek (label TalkBack, target 48 dp, dialog lewat wrapper aman), dan
  file ini diperbarui.

Legenda: `[ ]` belum, `[x]` selesai.

## STR-24 Data riwayat · `feature/STR-24-history-data`

- [x] **24.1 Kueri riwayat dan `newVersion` dengan catatan.** `EntryDao`: `observeVersions` (proyeksi `VersionProjection` tanpa ciphertext, `version_no` menurun, `Flow`), `versionSecrets` (id, nomor, ciphertext, nonce, menaik), `version(entryId, versionNo)`. `EntryRepository` dan `EntryVersions`: `observeVersions`, `decryptVersion(entryId, versionId)`, `newVersion(..., changeNote = null)`; `FakeEntryVersions` ikut diperbarui. Test instrumented (SQLCipher): proyeksi tidak memuat kolom password; urutan menurun; Flow memancarkan ulang setelah versi baru; `decryptVersion` membaca versi lama yang benar dan menolak entri lain; `change_note` tersimpan; pemanggil spec 2 tetap menulis null. _REQ-22.3, REQ-23.1, REQ-24.2, REQ-25.2_
- [x] **24.2 `passwordChanges` (ADR-20).** Satu salinan fieldKey, dekripsi berurutan, perbandingan waktu-konstan dengan versi terbaca sebelumnya, `Same`/`Changed`/`Unreadable`, setiap `CharArray` diisi nol. Test instrumented: sama, berubah, berubah lalu kembali ke nilai lama; versi dengan ciphertext dirusak jadi `Unreadable` dan versi sesudahnya dibandingkan dengan versi terbaca terakhir; fieldKey diambil sekali; buffer yang diserahkan cipher berisi nol setelahnya. _REQ-23.6, REQ-23.7_
- [x] **24.3 `ReadHistory`.** Menggabungkan proyeksi dan `passwordChanges` menjadi `HistoryItem` (Dibuat, field berubah, `FieldDiff` lama → baru tanpa password, "(kosong)", `restoredFrom` dari `restored:N`, `unreadable`, `canRestore`). Berjalan di `Dispatchers.Default`, dihitung ulang setiap emisi. Test JVM (`FakeEntryVersions`): setiap field sendiri dan bersamaan, tidak ada perubahan selain password, `change_note` tak dikenal diabaikan, versi saat ini tidak bisa dipulihkan, versi tak terbaca tidak bisa dipulihkan. _REQ-23.1 sampai REQ-23.5, REQ-23.7, REQ-24.1_
- [x] **24.4 `RestoreVersion` (ADR-21).** Dekripsi versi N dan versi saat ini, bandingkan field dan password, `Unchanged` bila sama, else `newVersion(fields_N, password_N, "restored:N")`; `Restored(n, newNo)` atau `Failed` (GCM, terkunci, entri hilang); semua `CharArray` diisi nol di `finally`. Test JVM: tepat satu versi dengan field versi N dan catatan; isi sama tidak menulis; GCM gagal tidak menulis; buffer berisi nol. Test instrumented: ciphertext baru berbeda dari versi N, lolos dekripsi dengan AAD versi baru dan gagal dengan AAD versi N; versi lama tidak berubah byte per byte; `current_version_id` pindah; "Terakhir diubah" memakai waktu versi baru. _REQ-24.2 sampai REQ-24.4, REQ-24.6 sampai REQ-24.8, REQ-20.3_

## STR-25 Layar riwayat · `feature/STR-25-history-screen`

- [x] **25.1 Layar "Riwayat versi" (baca).** Route `history/{entryId}`, `HistoryViewModel` (`Loading`/`Content`/`Gone`), `HistoryScreen` sesuai `ui-10`: top bar Kembali + "Riwayat versi" + judul entri, timeline kartu (titik dan garis sebagai hiasan), "Versi N", waktu, "Saat ini", penanda perubahan, baris lama → baru, catatan penutup; satu fokus TalkBack per kartu. Test Compose UI: isi dan urutan kartu, setiap penanda, "(kosong)", password tidak ada di semantics tree mana pun, entri yang dihapus kembali ke daftar, lock membuang layar. _REQ-22.3, REQ-22.5, REQ-23.1 sampai REQ-23.8, REQ-25.1, REQ-25.3, REQ-25.4_
- [x] **25.2 Pulihkan dari layar.** Tombol "Pulihkan" (label "Pulihkan versi N") di kartu selain versi saat ini, nonaktif di versi tak terbaca dan selama pulihkan berjalan; pesan "Versi N dipulihkan", "Versi N sama dengan versi saat ini", "Versi belum dipulihkan. Coba lagi." dengan timer 4 detik (ADR-23); versi baru tampil di atas sebagai "Saat ini" dengan "Dipulihkan dari versi N". Test Compose UI: pulihkan menulis satu versi dan memperbarui daftar kartu; dua ketukan cepat menulis satu versi; isi sama tidak menulis; gagal tidak menulis dan menampilkan pesan umum. _REQ-24.1, REQ-24.4 sampai REQ-24.6_
- [x] **25.3 Dari form edit ke riwayat dan kembali.** Baris "Versi N · diubah ..." jadi tombol dengan chevron (label "Riwayat versi"); dengan perubahan belum disimpan, dialog "Buang perubahan?" lebih dulu (Batal tetap di form); setelah pulihkan, `history_restored` membuat form memuat ulang versi saat ini (ADR-22). Test Compose UI: tanpa perubahan langsung membuka riwayat; dengan perubahan dialog dulu, Buang membuka riwayat, Batal tidak; kembali setelah pulihkan menampilkan isi versi yang dipulihkan dan "Versi N+1"; kembali tanpa pulihkan tidak memuat ulang. _REQ-22.1, REQ-22.2, REQ-22.4, REQ-24.8_
- [ ] **25.4 Ukur waktu buka riwayat.** Trace async `stored.history` dari layar dibuka sampai `Content` pertama; ukur entri 50 versi di build `benchmark` pada perangkat menengah, catat di `docs/perf`. Target < 300 ms. Bila tidak tercapai, laporkan dulu sebelum mengubah desain. _REQ-NF.10_

## Keterlacakan REQ ke task

| REQ | Task |
| --- | --- |
| REQ-22 | 24.1, 25.1, 25.3 |
| REQ-23 | 24.1 sampai 24.3, 25.1 |
| REQ-24 | 24.1, 24.3, 24.4, 25.2, 25.3 |
| REQ-25 | 24.1, 25.1 (label TalkBack dan target 48 dp dicek di setiap task layar) |
| REQ-NF.10 | 25.4 |
| REQ-NF.11 | setiap task |
| ADR-20 | 24.2 |
| ADR-21 | 24.4 |
| ADR-22 | 25.3 |
| ADR-23 | 25.2 |
