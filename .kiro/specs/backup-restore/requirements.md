# Requirements: backup-restore (spec 4 dari 5)

Status: **disetujui** (review 22 Des 2026)
Tiket: STR-27 · Branch: `feature/STR-27-spec-backup-restore`
Sumber kebenaran: `.kiro/steering/` (product.md, tech.md, security.md, git-workflow.md)
Spec sebelumnya: [vault-foundation](../vault-foundation/requirements.md) (REQ-1 sampai REQ-10),
[vault-entries](../vault-entries/requirements.md) (REQ-11 sampai REQ-21),
[entry-history](../entry-history/requirements.md) (REQ-22 sampai REQ-25), semuanya disetujui dan selesai.
Desain yang disetujui: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (artboard `ui-11` bagian "Data", `ui-12`
"Backup vault", `ui-13` "Import backup" password, `ui-14` "Import backup" ringkasan)

## Pengantar

Vault hanya ada di satu perangkat. Spec ini memberi pengguna cara menyimpan seluruh vault, termasuk riwayat versi, ke
satu file `.stored` terenkripsi di lokasi pilihan sendiri, dan memulihkannya di perangkat yang sama atau perangkat
baru. Import mengganti vault seluruhnya dalam satu transaksi, dan snapshot terenkripsi dari vault sebelumnya dibuat
lebih dulu supaya import bisa dibatalkan (product.md "Backup dan import", security.md "Format file backup" dan
"Import").

Nomor REQ melanjutkan spec 3 (REQ-26 dan seterusnya, REQ-NF.12 dan seterusnya).

**Di dalam scope**
- Bagian "Data" di Pengaturan (`ui-11`): "Backup vault" dan "Import backup".
- Layar "Backup vault" (`ui-12`): password backup dua kali, peringatan, konfirmasi, pilih lokasi lewat pemilih file
  sistem, tulis lalu verifikasi.
- Format file `.stored` versi 1 sesuai security.md.
- Import (`ui-13`, `ui-14`): pilih file, cek header, password, ringkasan, konfirmasi, snapshot, terapkan dalam satu
  transaksi.
- Membatalkan import terakhir dari snapshot.

**Di luar scope**
- Ekspor plaintext (CSV) dan import dari aplikasi lain (product.md "Di luar scope v1").
- Menggabungkan backup dengan vault saat ini: import selalu mengganti seluruh vault.
- Backup otomatis atau terjadwal, dan backup ke cloud atau lewat jaringan (tidak ada permission INTERNET).
- Memindahkan PIN, sidik jari, atau pengaturan keamanan lewat backup.
- Macrobenchmark dan audit menyeluruh: spec 5 `hardening-release`.

## Glosarium

| Istilah | Arti |
| --- | --- |
| Backup | Salinan terenkripsi seluruh vault dalam satu file `.stored`. |
| Password backup | Password yang mengunci file backup. Terpisah dari PIN dan tidak bisa dipulihkan. |
| Import | Mengganti seluruh vault dengan isi file backup. |
| Snapshot | Salinan terenkripsi vault sebelum import, di penyimpanan internal aplikasi, hanya satu yang terakhir. |
| Batalkan import | Mengembalikan vault dari snapshot. |
| Pemilih file | Layar sistem Android untuk memilih lokasi simpan atau file (Storage Access Framework). |

## Requirements

### REQ-26 Membuat backup

**User story:** Sebagai pengguna, saya ingin menyimpan seluruh vault ke satu file terenkripsi, agar data saya tidak hilang jika perangkat rusak atau hilang.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-26.1 | WHILE vault terbuka, THE SYSTEM SHALL menampilkan bagian "Data" di Pengaturan sesuai `ui-11`, berisi "Backup vault" ("Ekspor terenkripsi ke file .stored") dan "Import backup" ("Pulihkan vault dari file .stored"). |
| REQ-26.2 | WHEN pengguna mengetuk "Backup vault", THE SYSTEM SHALL menampilkan layar sesuai `ui-12`: penjelasan, field "Password backup" dengan teks "Minimal 12 karakter, berbeda dari PIN.", field "Ulangi password backup" dengan penanda "Cocok" saat keduanya sama, peringatan "Password backup tidak bisa dipulihkan. Tanpa password ini, file backup tidak bisa dibuka oleh siapa pun, termasuk Stored.", kotak centang "Saya sudah menyimpan password backup ini di tempat aman", dan tombol "Pilih lokasi dan simpan". |
| REQ-26.3 | THE SYSTEM SHALL mengaktifkan "Pilih lokasi dan simpan" hanya jika password backup minimal 12 karakter, kedua field sama persis, dan kotak centang dicentang. |
| REQ-26.4 | IF password backup sama dengan PIN, THEN THE SYSTEM SHALL tidak membuat backup dan menampilkan "Password backup harus berbeda dari PIN." di bawah field. |
| REQ-26.5 | WHEN pengguna mengetuk "Pilih lokasi dan simpan", THE SYSTEM SHALL membuka pemilih file sistem untuk menyimpan dokumen baru dengan nama awal `stored-backup-<YYYY-MM-DD>.stored`. |
| REQ-26.6 | IF pengguna menutup pemilih file tanpa memilih lokasi, THEN THE SYSTEM SHALL tetap di layar backup tanpa menulis apa pun, dengan isi field tetap ada. |
| REQ-26.7 | WHEN lokasi dipilih, THE SYSTEM SHALL menampilkan "Membuat backup…", membuat file sesuai REQ-27, memverifikasinya (REQ-27.7), lalu menampilkan pesan "Backup tersimpan" dan kembali ke Pengaturan. |
| REQ-26.8 | IF menulis atau verifikasi gagal (penyimpanan penuh, izin dicabut, isi tidak cocok), THEN THE SYSTEM SHALL menghapus file yang sudah dibuat sejauh bisa, menampilkan "Backup gagal dibuat. Coba lagi." tanpa detail, dan tetap di layar backup. |
| REQ-26.9 | THE SYSTEM SHALL memasukkan ke backup: setiap entri yang tidak sedang dihapus (id, waktu dibuat, `sort_index`) beserta seluruh versinya (nomor, judul, URL, username, password, waktu, `change_note`), mode urutan daftar, waktu backup dibuat, dan versi aplikasi. |
| REQ-26.10 | THE SYSTEM SHALL tidak memasukkan ke backup: PIN, kunci apa pun, data sidik jari, pengaturan keamanan dan clipboard, entri yang sedang dihapus (masih bisa di-Urungkan), dan snapshot. |
| REQ-26.11 | IF password salah satu versi gagal didekripsi saat membuat backup, THEN THE SYSTEM SHALL membatalkan backup tanpa menyisakan file dan menampilkan "Backup gagal: ada data yang tidak bisa dibaca." |

### REQ-27 Format dan enkripsi file

**User story:** Sebagai pengguna, saya ingin file backup tetap aman walaupun jatuh ke tangan orang lain.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-27.1 | THE SYSTEM SHALL menulis file `.stored` versi 1 sesuai security.md: header polos (magic "STRD", `format_version` u16, `kdf_id` u8 = 1, Argon2id `memory_kib` u32, `iterations` u32, `parallelism` u8, salt 16 byte, nonce 12 byte) lalu body. |
| REQ-27.2 | THE SYSTEM SHALL mengenkripsi body dengan AES-256-GCM, kunci = Argon2id(password backup, salt), AAD = seluruh byte header, atas payload terkompresi yang memuat isi REQ-26.9. |
| REQ-27.3 | THE SYSTEM SHALL memakai Argon2id minimal m = 64 MiB, t = 3, p = 1, dikalibrasi di perangkat agar sekitar 1 detik (tidak pernah di bawah minimum), dan menyimpan parameternya di header. |
| REQ-27.4 | THE SYSTEM SHALL memakai salt dan nonce acak baru (SecureRandom) untuk setiap file. |
| REQ-27.5 | THE SYSTEM SHALL tidak menulis metadata sensitif (jumlah entri, judul, username, nama perangkat) di header atau di nama file. |
| REQ-27.6 | THE SYSTEM SHALL memegang password backup, kunci turunan, dan payload plaintext sebagai `CharArray`/`ByteArray`, dan mengisinya dengan nol segera setelah dipakai, termasuk saat gagal. |
| REQ-27.7 | THE SYSTEM SHALL menulis file terenkripsi lebih dulu ke file sementara di penyimpanan internal aplikasi, memverifikasinya dengan mendekripsi ulang dan membandingkan isinya, lalu menyalinnya ke lokasi pilihan dan membaca balik untuk memastikan byte-nya sama; file sementara dihapus dalam semua kasus. |
| REQ-27.8 | IF satu byte header atau body diubah, THEN THE SYSTEM SHALL menolak file saat import (autentikasi GCM gagal). |

### REQ-28 Membuka file backup

**User story:** Sebagai pengguna, saya ingin membuka file backup dengan password-nya dan melihat isinya sebelum vault saya diganti.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-28.1 | WHEN pengguna mengetuk "Import backup", THE SYSTEM SHALL membuka pemilih file sistem untuk memilih satu dokumen; IF pengguna menutupnya tanpa memilih, THEN THE SYSTEM SHALL tetap di Pengaturan. |
| REQ-28.2 | WHEN file dipilih, THE SYSTEM SHALL membaca header saja dan: IF magic bukan "STRD", THEN menampilkan "File ini bukan backup Stored."; IF `format_version` atau `kdf_id` tidak dikenal, THEN menampilkan "Versi file backup ini tidak didukung."; IF parameter Argon2id atau ukuran file di luar batas aman (REQ-NF.13), THEN menampilkan "File backup tidak bisa dibuka." Dalam ketiga kasus tidak ada field password. |
| REQ-28.3 | WHEN header valid, THE SYSTEM SHALL menampilkan layar sesuai `ui-13`: kartu file (nama, ukuran, tombol "Ganti" untuk memilih file lain), field "Password backup", catatan "Isi file baru dibaca setelah password benar. Belum ada yang berubah di vault Anda.", dan tombol "Buka file" yang aktif saat field tidak kosong. |
| REQ-28.4 | WHEN pengguna mengetuk "Buka file", THE SYSTEM SHALL menampilkan "Membuka file…", menurunkan kunci dan mendekripsi seluruh body di memori di luar main thread. |
| REQ-28.5 | IF autentikasi GCM gagal, THEN THE SYSTEM SHALL menampilkan "Password salah atau file rusak." di bawah field (`ui-13`) tanpa detail lain, dan pengguna boleh mencoba lagi tanpa batas jumlah percobaan. |
| REQ-28.6 | IF payload terbuka tetapi isinya tidak valid (skema tidak dikenal, field wajib kosong, nomor versi tidak berurutan dari 1, id ganda), THEN THE SYSTEM SHALL menampilkan "File backup rusak dan tidak bisa diimport." dan tidak mengubah apa pun. |
| REQ-28.7 | THE SYSTEM SHALL tidak mengubah vault, preferensi, atau snapshot selama langkah REQ-28. |

### REQ-29 Ringkasan dan menerapkan import

**User story:** Sebagai pengguna, saya ingin tahu persis apa yang akan terjadi sebelum vault saya diganti, dan yakin tidak ada yang setengah jadi.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-29.1 | WHEN file terbuka dan valid, THE SYSTEM SHALL menampilkan ringkasan sesuai `ui-14`: "File berhasil dibuka", "Backup dibuat" (format tanggal form edit), "Entri" (jumlah), "Versi di riwayat" (jumlah), peringatan "Vault saat ini (N entri) akan diganti seluruhnya dengan isi backup ini.", catatan snapshot, tombol "Ganti vault dengan backup" dan "Batal". |
| REQ-29.2 | WHEN pengguna mengetuk "Batal" atau Kembali di ringkasan, THE SYSTEM SHALL membuang payload (diisi nol), kembali ke Pengaturan, dan tidak mengubah apa pun. |
| REQ-29.3 | WHEN pengguna mengetuk "Ganti vault dengan backup", THE SYSTEM SHALL lebih dulu membuat snapshot vault saat ini (REQ-30.4); IF snapshot gagal, THEN THE SYSTEM SHALL berhenti, menampilkan "Import dibatalkan: snapshot vault gagal dibuat.", dan tidak mengubah vault. |
| REQ-29.4 | WHEN snapshot berhasil, THE SYSTEM SHALL dalam satu transaksi menghapus semua entri dan versi (termasuk yang sedang dihapus), menulis entri dan versi dari backup dengan id, nomor versi, waktu, `change_note`, dan `sort_index` yang sama, dan mengenkripsi ulang setiap password dengan fieldKey perangkat ini (nonce baru, AAD entri + versi). |
| REQ-29.5 | IF langkah mana pun di REQ-29.4 gagal, THEN THE SYSTEM SHALL membatalkan seluruh transaksi sehingga vault sama persis dengan sebelum import, dan menampilkan "Import gagal. Vault tidak berubah." |
| REQ-29.6 | WHEN transaksi berhasil, THE SYSTEM SHALL menerapkan mode urutan dari backup, membuang payload, kembali ke daftar entri, dan menampilkan "Vault dipulihkan dari backup". |
| REQ-29.7 | THE SYSTEM SHALL membuat tombol "Ganti vault dengan backup" mengabaikan sentuhan yang lewat overlay aplikasi lain (REQ-7.3). |
| REQ-29.8 | WHEN import berhasil, THE SYSTEM SHALL membuang tawaran Urungkan hapus dan urutan yang masih tampil di daftar, karena entrinya sudah tidak ada. |

### REQ-30 Snapshot dan membatalkan import

**User story:** Sebagai pengguna, saya ingin bisa kembali ke vault sebelum import kalau ternyata saya memilih file yang salah.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-30.1 | WHILE snapshot ada, THE SYSTEM SHALL menampilkan "Batalkan import terakhir" dengan teks "Kembalikan vault ke kondisi sebelum import <tanggal, jam>" di bagian "Data" Pengaturan. |
| REQ-30.2 | WHEN pengguna mengetuknya, THE SYSTEM SHALL menampilkan dialog "Batalkan import?" dengan isi "Vault dikembalikan ke kondisi sebelum import <tanggal, jam>. Semua perubahan sejak import itu akan hilang." dan tombol "Batal" serta "Kembalikan" (mengabaikan sentuhan lewat overlay). |
| REQ-30.3 | WHEN pengguna memilih "Kembalikan", THE SYSTEM SHALL mengganti vault dengan isi snapshot dalam satu transaksi dengan aturan yang sama seperti REQ-29.4 sampai REQ-29.6; berhasil = snapshot dihapus dan pesan "Import dibatalkan"; gagal = vault tidak berubah, snapshot tetap ada, pesan "Vault belum dikembalikan. Coba lagi." |
| REQ-30.4 | THE SYSTEM SHALL menyimpan snapshot terenkripsi (kunci turunan VK, bukan password pengguna) di penyimpanan internal yang dikecualikan dari backup Android, berisi seperti REQ-26.9, dan hanya menyimpan satu: snapshot baru menggantikan yang lama setelah berhasil ditulis. |
| REQ-30.5 | WHEN vault dihapus (opsi hapus setelah 10 kali gagal, atau reset), THE SYSTEM SHALL menghapus snapshot juga. |
| REQ-30.6 | IF snapshot tidak bisa didekripsi atau tidak valid, THEN THE SYSTEM SHALL menampilkan "Snapshot tidak bisa dibuka." dan tidak mengubah vault. |

### REQ-31 Keamanan dan tampilan

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-31.1 | THE SYSTEM SHALL menempatkan layar backup dan import di cabang vault, sehingga layar, password yang diketik, dan payload terbuka dibuang dan diisi nol saat vault terkunci (REQ-6.5). |
| REQ-31.2 | WHILE pemilih file yang dibuka Stored sedang tampil, THE SYSTEM SHALL menunda kunci otomatis karena aplikasi di background (termasuk pilihan "Langsung") paling lama 2 menit; layar mati tetap langsung mengunci. |
| REQ-31.3 | IF vault terkunci saat backup atau import berjalan, THEN THE SYSTEM SHALL membatalkan operasi: backup menghapus file yang sudah dibuat sejauh bisa, import yang belum commit tidak mengubah apa pun. |
| REQ-31.4 | THE SYSTEM SHALL menjalankan Argon2id, enkripsi, dekripsi, kompresi, dan transaksi di luar main thread, menampilkan status proses, dan menonaktifkan tombol aksi serta Kembali selama proses berjalan. |
| REQ-31.5 | THE SYSTEM SHALL memakai field password design system (`StoredSecureTextField`: tersembunyi, tanpa personalized learning, tidak terbaca aksesibilitas selama tersembunyi) untuk semua field password backup. |
| REQ-31.6 | THE SYSTEM SHALL tidak menulis password, kunci, judul entri, atau isi payload ke log, toast, atau notifikasi; nama file dan jumlah entri hanya tampil di layar. |
| REQ-31.7 | THE SYSTEM SHALL menampilkan layar sesuai `ui-11` sampai `ui-14` memakai design system spec 1, dengan target sentuh minimal 48 dp, label TalkBack pada semua tombol ikon dan kotak centang, dan dialog lewat wrapper aman (REQ-7.2). |

### REQ-NF Non-fungsional

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-NF.12 | WHEN vault berisi 1.000 entri dengan rata-rata 5 versi, THE SYSTEM SHALL membuat backup, membuka file, dan menerapkan import masing-masing dalam waktu kurang dari 3 detik di luar waktu Argon2id, di perangkat kelas menengah, diukur manual dan dicatat di `docs/perf`. |
| REQ-NF.13 | THE SYSTEM SHALL menolak file lebih besar dari 64 MiB dan header dengan Argon2id `memory_kib` di atas 1 GiB, `iterations` di atas 32, atau `parallelism` di atas 8, sebelum menurunkan kunci, agar file buatan orang lain tidak bisa menghabiskan memori atau waktu. |
| REQ-NF.14 | THE SYSTEM SHALL lulus ktlint, detekt, Android Lint, unit test, dan instrumented test untuk setiap REQ di spec ini, termasuk: backup lalu import bolak-balik menghasilkan vault yang sama (id, versi, waktu, password, urutan); satu byte header atau body yang diubah ditolak; password salah ditolak dengan pesan umum; kegagalan di tengah import membatalkan seluruh transaksi; snapshot dibuat sebelum import dan bisa dikembalikan; file versi 1 contoh yang di-commit tetap bisa dibuka (test vector). |

## Asumsi

1. **Import selalu mengganti seluruh vault**, tidak menggabungkan (product.md: "memulihkan vault ke kondisi saat backup dibuat").
2. **Import dilakukan dari vault yang sudah terbuka.** Di perangkat baru pengguna membuat PIN dulu (spec 1), lalu import dari Pengaturan. Tidak ada pintu import di onboarding.
3. **PIN dan sidik jari tidak ikut berubah** karena import; entri dienkripsi ulang dengan VK perangkat ini (security.md "Import").
4. **Tidak ada batas percobaan password backup.** File ada di tangan siapa pun yang memegangnya, jadi batas di aplikasi tidak menambah keamanan; Argon2id yang memperlambat tebakan.
5. **Format payload di dalam body** (mis. JSON lalu kompresi) ditentukan di design.md, termasuk cara membaca file versi 1 di versi aplikasi berikutnya.
6. **Pengaturan di Pengaturan "Keamanan" tidak berubah** oleh spec ini selain bagian "Data" baru.
7. **Tidak ada perubahan skema Room** untuk backup dan import; snapshot berupa file, bukan tabel.

## Keputusan review

Requirements disetujui pengguna pada 22 Des 2026; semua asumsi dan usulan di bawah diterima apa adanya.

## Usulan untuk diputuskan (diterima)

1. **Kunci otomatis saat pemilih file terbuka** (REQ-31.2). Membuka pemilih file sistem membuat Stored masuk
   background. Dengan pilihan "Langsung", vault terkunci seketika, layar backup dibuang, dan backup tidak pernah
   tertulis. Usulan: tunda kunci otomatis selama pemilih file yang dibuka Stored tampil, paling lama 2 menit; layar
   mati tetap mengunci. Alternatif: tetap kunci, dan pengguna dengan "Langsung" tidak bisa backup.
2. **Password backup berbeda dari PIN** (REQ-26.4). Steering hanya bilang "terpisah dari PIN". Usulan: jika password
   backup hanya berisi angka, coba buka VK dengan jalur PIN; jika berhasil, tolak. Percobaan ini tidak dihitung sebagai
   PIN salah. Alternatif: cukup teks petunjuk, tanpa pengecekan.
3. **Membatalkan import** (REQ-30). `ui-14` menjanjikan "import bisa dibatalkan dari Pengaturan" tetapi `ui-11` belum
   punya barisnya. Usulan: baris "Batalkan import terakhir" di bagian "Data" yang hanya tampil saat snapshot ada, dan
   dialog konfirmasi REQ-30.2. Snapshot disimpan sampai import berikutnya atau sampai dipakai; tidak kedaluwarsa.
4. **Entri yang sedang dihapus** (masih bisa di-Urungkan) tidak ikut backup (REQ-26.10), dan dihapus saat import
   (REQ-29.4).
5. **Password versi yang tidak bisa dibaca saat backup** (REQ-26.11): backup dibatalkan seluruhnya, karena backup
   yang diam-diam melewati data tidak sesuai prinsip "tidak ada data yang hilang diam-diam". Alternatif: lewati versi
   itu dan beri tahu jumlahnya.
6. **Sesudah import berhasil** kembali ke daftar entri dengan pesan (REQ-29.6). Alternatif: tetap di Pengaturan.
7. **Pesan file tidak valid dibedakan** (REQ-28.2, REQ-28.6): bukan file Stored, versi tidak didukung, rusak sesudah
   password benar. Kegagalan GCM tetap satu pesan umum "Password salah atau file rusak." sesuai security.md.
8. **Batas aman file** (REQ-NF.13): 64 MiB, Argon2id paling besar 1 GiB / 32 iterasi / 8 jalur. Vault 1.000 entri
   dengan 5 versi kira-kira 1 MB, jadi batas ini longgar untuk pemakaian wajar.
9. **Teks baru** yang belum ada di desain: "Password backup harus berbeda dari PIN.", "Membuat backup…", "Backup
   tersimpan", "Backup gagal dibuat. Coba lagi.", "Backup gagal: ada data yang tidak bisa dibaca.", "File ini bukan
   backup Stored.", "Versi file backup ini tidak didukung.", "File backup tidak bisa dibuka.", "Membuka file…",
   "File backup rusak dan tidak bisa diimport.", "Import dibatalkan: snapshot vault gagal dibuat.", "Import gagal.
   Vault tidak berubah.", "Vault dipulihkan dari backup", "Batalkan import terakhir", dialog REQ-30.2, "Import
   dibatalkan", "Vault belum dikembalikan. Coba lagi.", "Snapshot tidak bisa dibuka.".
10. **Nama file awal** `stored-backup-<YYYY-MM-DD>.stored` (REQ-26.5), tanpa judul atau jumlah entri.

## Pertanyaan terbuka

- Tidak ada selain usulan di atas.
