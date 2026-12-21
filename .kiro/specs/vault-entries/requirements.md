# Requirements: vault-entries (spec 2 dari 5)

Status: **disetujui** (review 21 Des 2026)
Tiket: STR-17 · Branch: `feature/STR-17-spec-vault-entries`
Sumber kebenaran: `.kiro/steering/` (product.md, tech.md, security.md, git-workflow.md)
Spec sebelumnya: [vault-foundation](../vault-foundation/requirements.md) (disetujui, REQ-1 sampai REQ-10)
Desain yang disetujui: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (halaman "Desain UI")

## Pengantar

Spec ini mengisi vault: daftar entri sebagai layar utama setelah unlock, cari, tambah dan edit entri, salin
password dengan satu ketukan, popup "Lihat password" dengan ketuk dua kali, geser untuk edit atau hapus, mode pilih
untuk hapus banyak, urutkan (termasuk seret), dan clipboard yang dibersihkan otomatis. Setiap simpan menulis versi
baru sejak awal, sehingga spec 3 (`entry-history`) tinggal membaca riwayat yang sudah ada.

Nomor REQ melanjutkan spec 1 (REQ-11 dan seterusnya) agar ID tetap unik di seluruh proyek.

**Di dalam scope**
- Daftar entri (`ui-06`) menggantikan "Daftar kosong" sebagai layar setelah unlock (REQ-6.6 spec 1); empty state `ui-05` tetap dipakai saat vault belum berisi entri.
- Cari berdasarkan judul, URL, dan username.
- Form tambah dan edit entri (`ui-09`), termasuk Hapus entri dari form.
- Ketuk baris = salin password; ketuk dua kali = popup Lihat password (`ui-15`).
- Geser kiri = edit, geser kanan = hapus + Urungkan (`ui-07`).
- Tekan lama = mode pilih, hapus banyak dengan konfirmasi jumlah (`ui-08`).
- Urutkan: chip "Urutan", bottom sheet "Urutkan daftar" (`ui-17`), seret untuk urutan manual (`ui-16`), aksi TalkBack pindah atas/bawah.
- Clipboard: tanda sensitif, hapus otomatis, dan baris "Hapus clipboard" di bagian Keamanan Pengaturan (`ui-11`).
- Penyimpanan entri: versi append-only, kolom password dienkripsi dengan fieldKey.

**Di luar scope (spec lain)**
- Layar riwayat versi dan pulihkan versi: spec 3 `entry-history`. Spec ini hanya menulis versi dan menampilkan baris ringkas "Versi N · diubah ..." di form edit.
- Backup dan import, termasuk menyertakan mode urutan dan `sort_index` di file backup: spec 4 `backup-restore`.
- Macrobenchmark scroll 1.000 entri, Baseline Profile, audit aksesibilitas menyeluruh: spec 5 `hardening-release`. Spec ini tetap memenuhi syarat desain yang membuat target itu mungkin (REQ-NF).
- Password generator, Autofill service, ekspor plaintext: di luar v1 (product.md).

## Glosarium

| Istilah | Arti |
| --- | --- |
| Entri | Satu baris di tabel `entries`. Field yang terlihat ada di versi terbarunya. |
| Versi | Satu baris di `entry_versions`. Tidak pernah diubah setelah ditulis (append-only). |
| Versi terbaru | Versi yang ditunjuk `entries.current_version_id`. |
| Entri hidup | Entri dengan `deleted_at` kosong. |
| Hapus sementara | Mengisi `deleted_at`; entri hilang dari daftar tetapi masih bisa diurungkan. |
| Hapus permanen | Menghapus baris `entries` beserta semua versinya (cascade). |
| Jendela Urungkan | 5 detik sejak snackbar hapus tampil. |
| Mode urutan | A-Z, Z-A, Terakhir diubah, atau Manual. Preferensi aplikasi, bukan bagian dari versi. |
| Clip milik Stored | Isi clipboard yang terakhir ditulis Stored dan belum diganti aplikasi lain. |

## Requirements

### REQ-11 Daftar entri

**User story:** Sebagai pengguna, saya ingin melihat semua entri saya dalam satu daftar yang cepat dipindai, agar bisa menemukan akun yang saya cari.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-11.1 | WHEN sesi terbuka AND ada minimal satu entri hidup, THE SYSTEM SHALL menampilkan layar daftar sesuai `ui-06`: judul "Stored", tombol Pengaturan, kolom cari, chip "Urutan", daftar entri, dan tombol "Tambah". |
| REQ-11.2 | WHEN sesi terbuka AND tidak ada entri hidup, THE SYSTEM SHALL menampilkan empty state `ui-05` yang menjelaskan cara menambah entri pertama, dengan tombol "Tambah". |
| REQ-11.3 | THE SYSTEM SHALL menampilkan setiap baris dengan huruf awal judul sebagai avatar, judul, dan baris kedua "username · host URL"; IF username kosong, THEN baris kedua memuat host URL saja; IF username dan URL kosong, THEN baris kedua berbunyi "Tanpa username". |
| REQ-11.4 | THE SYSTEM SHALL memuat daftar tanpa mendekripsi kolom password, dan tidak memasukkan password ke state UI daftar. |
| REQ-11.5 | THE SYSTEM SHALL menampilkan daftar dengan `LazyColumn` ber-key id entri yang stabil. |
| REQ-11.6 | WHEN data entri berubah (tambah, edit, hapus, urungkan, ubah urutan), THE SYSTEM SHALL memperbarui daftar tanpa perlu dimuat ulang manual. |

### REQ-12 Cari

**User story:** Sebagai pengguna dengan banyak entri, saya ingin mencari dengan mengetik sebagian judul, URL, atau username.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-12.1 | WHEN pengguna mengetik di kolom cari ("Cari judul, URL, atau username"), THE SYSTEM SHALL menampilkan hanya entri hidup yang judul, URL, atau username-nya memuat teks tersebut, tanpa membedakan huruf besar dan kecil. |
| REQ-12.2 | THE SYSTEM SHALL tidak pernah mencocokkan pencarian dengan password. |
| REQ-12.3 | WHILE pencarian aktif, THE SYSTEM SHALL mempertahankan mode urutan yang dipilih untuk hasil pencarian. |
| REQ-12.4 | IF pencarian tidak menemukan entri, THEN THE SYSTEM SHALL menampilkan pesan "Tidak ada entri yang cocok" sebagai pengganti daftar. |
| REQ-12.5 | WHEN pengguna mengosongkan kolom cari, THE SYSTEM SHALL menampilkan seluruh daftar lagi. |
| REQ-12.6 | WHEN vault dikunci, THE SYSTEM SHALL membuang teks pencarian bersama state daftar (REQ-6.5). |

### REQ-13 Tambah dan edit entri

**User story:** Sebagai pengguna, saya ingin menambah dan mengubah entri, dengan jaminan data lama tidak hilang.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-13.1 | WHEN pengguna menekan "Tambah", THE SYSTEM SHALL membuka form "Tambah entri" dengan tata letak `ui-09` dan field Judul, URL, Username, Password yang kosong, tanpa baris riwayat dan tanpa tombol "Hapus entri". |
| REQ-13.2 | WHEN pengguna membuka edit entri (geser kiri, REQ-16.1), THE SYSTEM SHALL membuka form "Edit entri" sesuai `ui-09` berisi field versi terbaru, dengan password didekripsi saat form dibuka. |
| REQ-13.3 | WHILE Judul kosong atau hanya spasi, atau Password kosong, THE SYSTEM SHALL menonaktifkan tombol "Simpan". |
| REQ-13.4 | THE SYSTEM SHALL menyembunyikan password secara default, dan menampilkannya hanya selama pengguna menyalakan ikon mata ("Tampilkan password"). |
| REQ-13.5 | THE SYSTEM SHALL memakai `KeyboardType.Password`, autocorrect mati, dan tanpa personalized learning keyboard pada field Password. |
| REQ-13.6 | THE SYSTEM SHALL menyediakan tombol "Salin username" dan "Salin URL" di form, yang menyalin field tersebut lewat jalur clipboard REQ-19. |
| REQ-13.7 | WHEN pengguna menekan "Simpan" pada entri baru, THE SYSTEM SHALL membuat entri dan versi 1 dalam satu transaksi, lalu kembali ke daftar. |
| REQ-13.8 | WHEN pengguna menekan "Simpan" pada entri yang ada AND minimal satu field berbeda dari versi terbaru, THE SYSTEM SHALL menulis versi baru dengan nomor versi berikutnya dan memindahkan `current_version_id` ke versi itu dalam satu transaksi, tanpa mengubah versi lama. |
| REQ-13.9 | IF tidak ada field yang berubah saat "Simpan", THEN THE SYSTEM SHALL kembali ke daftar tanpa menulis versi baru. |
| REQ-13.10 | THE SYSTEM SHALL menyimpan judul, URL, dan username setelah spasi di awal dan akhir dibuang, dan URL serta username kosong sebagai null. Password disimpan persis seperti diketik. |
| REQ-13.11 | WHILE form edit terbuka, THE SYSTEM SHALL menampilkan catatan "Password lama tetap tersimpan di riwayat." dan baris "Versi N · diubah <tanggal, jam>" dari versi terbaru. |
| REQ-13.12 | WHEN pengguna menekan Kembali AND ada perubahan yang belum disimpan, THE SYSTEM SHALL meminta konfirmasi "Buang perubahan?" sebelum menutup form. |
| REQ-13.13 | WHEN form ditutup (simpan, kembali, atau vault terkunci), THE SYSTEM SHALL mengisi buffer password form dengan nol. |
| REQ-13.14 | WHEN entri baru disimpan, THE SYSTEM SHALL memberinya `sort_index` sehingga dalam mode Manual entri baru tampil paling atas. |

### REQ-14 Ketuk untuk salin

**User story:** Sebagai pengguna, saya ingin mengambil password dengan satu ketukan tanpa dialog.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-14.1 | WHEN pengguna mengetuk baris entri, THE SYSTEM SHALL mendekripsi password versi terbaru dan menyalinnya ke clipboard (REQ-19) pada ketukan itu juga, tanpa menunggu kemungkinan ketukan kedua. |
| REQ-14.2 | WHEN password tersalin, THE SYSTEM SHALL menampilkan tanda "Disalin" di baris tersebut selama sekitar 1,5 detik, dan mengumumkan "Password <judul> disalin" ke TalkBack. |
| REQ-14.3 | THE SYSTEM SHALL menyelesaikan salin dalam waktu kurang dari 100 ms sejak ketukan di perangkat kelas menengah. |
| REQ-14.4 | IF dekripsi password gagal (autentikasi GCM gagal), THEN THE SYSTEM SHALL tidak menyalin apa pun dan menampilkan pesan umum "Password tidak bisa dibaca" tanpa detail. |
| REQ-14.5 | WHILE mode pilih aktif, THE SYSTEM SHALL memperlakukan ketukan baris sebagai pilih/batal pilih, bukan salin. |

### REQ-15 Popup Lihat password (ketuk dua kali)

**User story:** Sebagai pengguna, saya ingin melihat password dengan jelas untuk diketik ulang di perangkat lain.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-15.1 | WHEN ketukan kedua pada baris yang sama terjadi dalam batas waktu double-tap sistem (`ViewConfiguration.getDoubleTapTimeout`), THE SYSTEM SHALL membuka popup "Lihat password" sesuai `ui-15`, tanpa menyalin untuk kedua kalinya. |
| REQ-15.2 | THE SYSTEM SHALL menampilkan di popup: avatar dan judul, username dan panjang password ("12 karakter"), dan password penuh dalam font monospace besar yang dikelompokkan per 4 karakter dengan nomor posisi (1–4, 5–8, ...). |
| REQ-15.3 | THE SYSTEM SHALL mewarnai karakter berbeda untuk huruf besar, huruf kecil, angka, dan simbol, dengan legenda, dan perbedaannya juga terbaca dari kecerahan, bukan warna saja. |
| REQ-15.4 | THE SYSTEM SHALL menyediakan tombol "Salin" (menyalin lewat REQ-19) dan "Tutup". |
| REQ-15.5 | THE SYSTEM SHALL menutup popup otomatis setelah 60 detik dengan hitung mundur terlihat ("Tertutup otomatis dalam 0:54"), saat aplikasi ke background, saat layar mati, dan saat vault terkunci. |
| REQ-15.6 | WHILE popup terbuka, THE SYSTEM SHALL memasang `FLAG_KEEP_SCREEN_ON`, dan melepasnya saat popup tertutup. |
| REQ-15.7 | THE SYSTEM SHALL menampilkan popup di window dengan `SecureFlagPolicy.SecureOn` (REQ-7.2). |
| REQ-15.8 | THE SYSTEM SHALL memegang password popup sebagai `CharArray` di state popup (bukan state daftar), dan mengisinya dengan nol saat popup tertutup karena sebab apa pun. |
| REQ-15.9 | THE SYSTEM SHALL tidak mengumumkan isi password secara otomatis ke aksesibilitas (tanpa live region); TalkBack membacanya per karakter hanya jika pengguna memfokuskan elemen password. |

### REQ-16 Geser untuk edit dan hapus

**User story:** Sebagai pengguna, saya ingin mengedit atau menghapus entri dengan satu gerakan.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-16.1 | WHEN pengguna menggeser baris ke kiri melewati ambang, THE SYSTEM SHALL membuka form edit entri itu (REQ-13.2); latar baris menampilkan label "Edit" selama geser (`ui-07`). |
| REQ-16.2 | WHEN pengguna menggeser baris ke kanan melewati ambang, THE SYSTEM SHALL menghapus sementara entri itu dan menampilkan snackbar "<judul> dihapus" dengan aksi "Urungkan" selama 5 detik; latar baris menampilkan label "Hapus" selama geser. |
| REQ-16.3 | IF geser dilepas sebelum ambang, THEN THE SYSTEM SHALL mengembalikan baris ke posisi semula tanpa aksi. |
| REQ-16.4 | WHEN pengguna menekan "Urungkan" dalam jendela Urungkan, THE SYSTEM SHALL mengosongkan `deleted_at` sehingga entri kembali di posisi semula, tanpa membuat versi baru. |
| REQ-16.5 | WHEN jendela Urungkan berakhir tanpa Urungkan, THE SYSTEM SHALL menghapus permanen entri itu. |
| REQ-16.6 | WHEN entri lain dihapus selagi snackbar sebelumnya masih tampil, THE SYSTEM SHALL menghapus permanen entri sebelumnya dan menampilkan snackbar baru untuk entri terakhir. |
| REQ-16.7 | WHEN vault dikunci atau proses dimulai, THE SYSTEM SHALL menghapus permanen semua entri yang masih berstatus hapus sementara. |
| REQ-16.8 | WHILE mode pilih aktif atau sebuah baris sedang diseret, THE SYSTEM SHALL menonaktifkan geser. |
| REQ-16.9 | THE SYSTEM SHALL menyediakan aksi kustom TalkBack "Edit" dan "Hapus" pada setiap baris sebagai pengganti geser. |

### REQ-17 Mode pilih dan hapus banyak

**User story:** Sebagai pengguna, saya ingin menghapus beberapa entri sekaligus.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-17.1 | WHEN pengguna menekan lama sebuah baris lalu melepasnya tanpa menyeret, THE SYSTEM SHALL masuk mode pilih dengan baris itu terpilih (`ui-08`). |
| REQ-17.2 | WHILE mode pilih aktif, THE SYSTEM SHALL menampilkan bar atas berisi "Batal pilih", jumlah terpilih ("3 dipilih"), dan "Pilih semua", kotak centang di setiap baris, dan tombol "Hapus N entri". |
| REQ-17.3 | WHEN jumlah terpilih menjadi 0 atau pengguna menekan "Batal pilih" atau Kembali, THE SYSTEM SHALL keluar dari mode pilih. |
| REQ-17.4 | WHEN pengguna menekan "Hapus N entri", THE SYSTEM SHALL meminta konfirmasi dalam `SecureAlertDialog` yang menyebut jumlah entri, dengan `filterTouchesWhenObscured` pada tombol konfirmasi. |
| REQ-17.5 | WHEN hapus banyak dikonfirmasi, THE SYSTEM SHALL menghapus sementara semua entri terpilih dalam satu transaksi, keluar dari mode pilih, dan menampilkan snackbar "N entri dihapus" dengan "Urungkan" yang berlaku sama seperti REQ-16.4 sampai REQ-16.7 untuk semua entri itu sekaligus. |
| REQ-17.6 | WHILE pencarian aktif, "Pilih semua" SHALL memilih hanya entri yang tampil di hasil pencarian. |

### REQ-18 Urutan daftar

**User story:** Sebagai pengguna, saya ingin mengatur urutan daftar, termasuk menaruh entri yang sering dipakai di atas.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-18.1 | THE SYSTEM SHALL menampilkan chip "Urutan: <mode>" di bawah kolom cari; mengetuknya membuka bottom sheet "Urutkan daftar" (`ui-17`) dalam `SecureBottomSheet`. |
| REQ-18.2 | THE SYSTEM SHALL menyediakan mode A-Z (default, judul), Z-A (judul, terbalik), Terakhir diubah (waktu versi terbaru, terbaru di atas), dan Manual (`sort_index`). |
| REQ-18.3 | THE SYSTEM SHALL mengurutkan A-Z dan Z-A tanpa membedakan huruf besar dan kecil, sesuai aturan bahasa perangkat, dengan id entri sebagai penentu urutan bila judul sama. |
| REQ-18.4 | WHEN pengguna memilih mode, THE SYSTEM SHALL menerapkannya langsung, menyimpannya sebagai preferensi aplikasi non-rahasia, dan memakainya lagi setelah unlock berikutnya. |
| REQ-18.5 | WHEN pengguna menekan lama sebuah baris lalu menyeretnya, THE SYSTEM SHALL mengangkat baris itu (garis dan bayangan), menggeser baris lain untuk memberi tempat, dan menggulir daftar otomatis saat baris mendekati tepi atas atau bawah (`ui-16`). |
| REQ-18.6 | WHEN baris yang diseret dilepas, THE SYSTEM SHALL menyimpan `sort_index` yang berubah dalam satu transaksi, bukan per frame selama seret. |
| REQ-18.7 | WHEN seret pertama terjadi AND mode bukan Manual, THE SYSTEM SHALL mengubah mode ke Manual mulai dari urutan yang sedang tampil, dan menampilkan snackbar "Urutan diubah ke Manual" dengan "Urungkan" yang mengembalikan mode dan `sort_index` sebelumnya. |
| REQ-18.8 | WHILE pencarian aktif, THE SYSTEM SHALL menonaktifkan seret; tekan lama tetap masuk mode pilih. |
| REQ-18.9 | THE SYSTEM SHALL menyediakan aksi kustom TalkBack "Pindah ke atas" dan "Pindah ke bawah" pada setiap baris, yang berlaku seperti seret satu posisi (termasuk REQ-18.6 dan REQ-18.7), dan mengumumkan posisi baru. |
| REQ-18.10 | THE SYSTEM SHALL tidak membuat versi baru saat urutan berubah. |

### REQ-19 Clipboard

**User story:** Sebagai pengguna, saya ingin password yang saya salin tidak tertinggal di clipboard dan tidak terbaca aplikasi lain lebih lama dari perlu.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-19.1 | WHEN Stored menyalin password, THE SYSTEM SHALL menandai `ClipData` sebagai sensitif: `ClipDescription.EXTRA_IS_SENSITIVE` di API 33+, atau extra `"android.content.extra.IS_SENSITIVE"` di bawah API 33. |
| REQ-19.2 | THE SYSTEM SHALL menghapus clip milik Stored setelah batas waktu "Hapus clipboard" (15, 30, atau 60 detik; default 30 detik), termasuk saat aplikasi di background atau vault terkunci. |
| REQ-19.3 | THE SYSTEM SHALL tidak menghapus isi clipboard yang ditulis aplikasi lain setelah salinan Stored; batasan platform yang mencegah jaminan ini dicatat di design.md. |
| REQ-19.4 | WHEN Stored menyalin lagi sebelum batas waktu, THE SYSTEM SHALL memulai ulang hitungan untuk salinan terbaru. |
| REQ-19.5 | WHILE API 33+, THE SYSTEM SHALL mengandalkan konfirmasi salin dari sistem dan tidak menampilkan toast tambahan; tanda "Disalin" di baris (REQ-14.2) tetap tampil karena bagian dari daftar. |
| REQ-19.6 | THE SYSTEM SHALL menyediakan baris "Hapus clipboard · Setelah password disalin" di bagian Keamanan Pengaturan (`ui-11`) dengan pilihan 15, 30, dan 60 detik yang langsung berlaku. |
| REQ-19.7 | THE SYSTEM SHALL tidak menampilkan password di toast, notifikasi, atau log. |
| REQ-19.8 | WHEN vault dikunci, THE SYSTEM SHALL langsung menghapus clip milik Stored tanpa menunggu batas waktu, dengan aturan yang sama seperti REQ-19.3. |

### REQ-20 Penyimpanan entri

**User story:** Sebagai pengguna, saya ingin entri saya tersimpan terenkripsi dan setiap perubahan tercatat.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-20.1 | THE SYSTEM SHALL mengenkripsi password setiap versi dengan AES-256-GCM memakai fieldKey, nonce 96-bit acak per nilai, dan AAD = `entry_id` + `version_id`. |
| REQ-20.2 | IF ciphertext password dipindah ke baris lain atau diubah, THEN THE SYSTEM SHALL menolak dekripsinya (REQ-5.9). |
| REQ-20.3 | THE SYSTEM SHALL tidak pernah meng-update atau menghapus baris `entry_versions`, kecuali lewat hapus permanen entrinya. |
| REQ-20.4 | THE SYSTEM SHALL menulis nomor versi berurutan mulai 1 per entri, unik per entri. |
| REQ-20.5 | THE SYSTEM SHALL menyimpan id entri dan id versi sebagai UUID acak. |
| REQ-20.6 | THE SYSTEM SHALL menjalankan semua operasi database dan dekripsi di luar main thread. |
| REQ-20.7 | IF perubahan skema diperlukan, THEN THE SYSTEM SHALL menaikkan versi skema dengan migrasi eksplisit dan `MigrationTest` (REQ-5.8). |
| REQ-20.8 | THE SYSTEM SHALL menyimpan password di memori sebagai `CharArray`/`ByteArray` dan mengisinya dengan nol setelah dipakai, kecuali di mana API platform (clipboard, `TextField`) mengharuskan `String`; pengecualian itu dicatat di design.md. |

### REQ-21 Tampilan dan aksesibilitas

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-21.1 | THE SYSTEM SHALL menampilkan layar sesuai artboard `ui-05`, `ui-06`, `ui-07`, `ui-08`, `ui-09`, `ui-15`, `ui-16`, `ui-17`, dan baris "Hapus clipboard" dari `ui-11`, memakai design system spec 1. |
| REQ-21.2 | THE SYSTEM SHALL memberi label TalkBack pada baris ("Salin password <judul>"), kotak pilih ("Pilih <judul>"), chip urutan ("Ubah urutan, saat ini <mode>"), dan semua tombol ikon. |
| REQ-21.3 | THE SYSTEM SHALL memakai target sentuh minimal 48 dp. |
| REQ-21.4 | THE SYSTEM SHALL menampilkan judul entri di snackbar hanya di dalam aplikasi, tidak di notifikasi atau log. |

### REQ-NF Non-fungsional

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-NF.6 | WHEN daftar berisi 1.000 entri, THE SYSTEM SHALL menggulir tanpa dekripsi per baris dan tanpa kerja berat di komposisi baris; pengukuran frame drop dilakukan di spec 5. |
| REQ-NF.7 | THE SYSTEM SHALL menyalin password dari ketukan dalam waktu kurang dari 100 ms (REQ-14.3). |
| REQ-NF.8 | THE SYSTEM SHALL lulus ktlint, detekt, Android Lint, unit test, dan instrumented test untuk setiap REQ di spec ini, termasuk Compose UI test: ketuk = salin, ketuk dua kali = popup (salin tetap di ketukan pertama), geser kiri = edit, geser kanan = hapus + urungkan, tekan lama = mode pilih, tekan lama + seret = pindah dan simpan sekali saat dilepas, seret nonaktif saat mencari, aksi TalkBack pindah atas/bawah. |
| REQ-NF.9 | THE SYSTEM SHALL lulus uji keamanan: ciphertext password yang diubah 1 byte atau dipindah ke versi lain ditolak; popup Lihat password memakai `FLAG_SECURE`, tertutup setelah 60 detik dan saat background, dan state password berisi nol setelah ditutup. |

## Keputusan review

Requirements disetujui pengguna pada 21 Des 2026; semua asumsi dan usulan diterima.

1. **Nomor REQ melanjutkan spec 1** (REQ-11 dst., REQ-NF.6 dst.).
2. **Form tambah memakai `ui-09`** dengan judul "Tambah entri", tanpa baris riwayat dan tanpa "Hapus entri".
3. **"Hapus entri" di form edit** meminta konfirmasi `SecureAlertDialog`, lalu kembali ke daftar dengan snackbar Urungkan seperti geser kanan.
4. **Simpan tanpa perubahan tidak membuat versi** (REQ-13.9). `change_note` null di spec ini; field yang berubah dihitung spec 3 dengan membandingkan versi.
5. **Hapus permanen** saat jendela Urungkan habis, saat snackbar diganti hapus berikutnya, saat vault dikunci, dan saat proses dimulai (REQ-16.5 sampai REQ-16.7). Entri yang dihapus tepat sebelum vault terkunci tidak bisa diurungkan.
6. **Hapus banyak punya konfirmasi jumlah dan Urungkan** (REQ-17.5).
7. **Entri baru di mode Manual tampil paling atas** (REQ-13.14).
8. **"Terakhir diubah"** memakai `created_at` versi terbaru; ubah urutan dan urungkan hapus tidak mengubahnya.
9. **Salin username dan URL** memakai jalur clipboard yang sama (tanda sensitif, hapus otomatis).
10. **Baris "Versi N · diubah ..."** di form edit hanya informasi; navigasi ke riwayat ditambahkan spec 3.
11. **Pesan pencarian kosong** "Tidak ada entri yang cocok" dan dialog "Buang perubahan?" memakai komponen yang ada.
12. **Tidak ada batas panjang field** khusus; popup bisa digulir untuk password panjang.
13. **Branch spec dari `develop`**, karena `main` belum berisi spec 1 maupun kodenya (sama dengan STR-12, STR-13).
14. **Hapus clipboard saat vault dikunci: ya** (REQ-19.8).
15. **Snackbar seret pertama:** "Urutan diubah ke Manual" + "Urungkan" (REQ-18.7).
16. **Tanda "Disalin": 1,5 detik** (REQ-14.2).
17. **Menghapus clipboard dari background (REQ-19.2, REQ-19.3):** pertanyaan ini tidak punya usulan di draft, jadi
    keputusannya ditulis sebagai ADR-14 di design.md dan ikut direview di tahap design.
