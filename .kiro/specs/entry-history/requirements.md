# Requirements: entry-history (spec 3 dari 5)

Status: **disetujui** (review 22 Des 2026)
Tiket: STR-23 · Branch: `feature/STR-23-spec-entry-history`
Sumber kebenaran: `.kiro/steering/` (product.md, tech.md, security.md, git-workflow.md)
Spec sebelumnya: [vault-foundation](../vault-foundation/requirements.md) (REQ-1 sampai REQ-10),
[vault-entries](../vault-entries/requirements.md) (REQ-11 sampai REQ-21), keduanya disetujui dan selesai.
Desain yang disetujui: https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU (artboard `ui-10` "Riwayat versi")

## Pengantar

Spec 2 sudah menulis setiap simpan sebagai versi baru yang append-only (REQ-20). Spec ini menampilkan riwayat itu
per entri dan memungkinkan pengguna memulihkan versi lama. Memulihkan tidak pernah menimpa apa pun: data versi lama
ditulis ulang sebagai versi baru (product.md, "Riwayat versi").

Nomor REQ melanjutkan spec 2 (REQ-22 dan seterusnya, REQ-NF.10 dan seterusnya).

**Di dalam scope**
- Layar "Riwayat versi" (`ui-10`) per entri, dibuka dari baris "Versi N · diubah ..." di form edit.
- Untuk setiap versi: nomor, waktu, penanda "Saat ini", dan field yang berubah dibanding versi sebelumnya.
- Nilai lama dan baru untuk judul, URL, dan username. Password tidak pernah ditampilkan, hanya ditandai "Password diubah".
- Tombol "Pulihkan" untuk versi selain versi terbaru: menulis versi baru berisi data versi itu.

**Di luar scope**
- Menghapus atau mengedit satu versi: riwayat append-only (REQ-20.3).
- Menampilkan password versi lama, atau membandingkan dua versi sembarang.
- Riwayat entri yang sudah dihapus (sementara atau permanen).
- Catatan perubahan yang diketik pengguna: `change_note` hanya diisi sistem.
- Riwayat di file backup: spec 4 `backup-restore` (security.md sudah mewajibkan seluruh versi ikut).
- Audit aksesibilitas menyeluruh dan benchmark: spec 5 `hardening-release`.

## Glosarium

| Istilah | Arti |
| --- | --- |
| Riwayat | Semua versi satu entri, terbaru di atas. |
| Versi saat ini | Versi yang ditunjuk `entries.current_version_id` (spec 2: "versi terbaru"). |
| Versi sebelumnya | Untuk versi N, versi dengan `version_no` N-1 pada entri yang sama. |
| Perubahan | Field (judul, URL, username, password) yang nilainya berbeda dari versi sebelumnya. |
| Pulihkan | Menulis versi baru dengan judul, URL, username, dan password dari versi lama yang dipilih. |

## Requirements

### REQ-22 Membuka riwayat

**User story:** Sebagai pengguna, saya ingin melihat riwayat perubahan sebuah entri dari form edit, agar tahu kapan dan apa yang berubah.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-22.1 | WHILE form edit terbuka, THE SYSTEM SHALL menampilkan baris "Versi N · diubah <tanggal, jam>" (REQ-13.11) sebagai tombol dengan chevron, berlabel TalkBack "Riwayat versi"; mengetuknya membuka layar "Riwayat versi" entri itu. |
| REQ-22.2 | IF form edit punya perubahan yang belum disimpan WHEN pengguna mengetuk baris versi, THEN THE SYSTEM SHALL menampilkan dialog "Buang perubahan?" (REQ-13.12) lebih dulu, dan membuka riwayat hanya setelah pengguna memilih "Buang". |
| REQ-22.3 | THE SYSTEM SHALL menampilkan layar riwayat sesuai `ui-10`: tombol Kembali, judul "Riwayat versi", judul entri di bawahnya, daftar versi dari terbaru ke terlama, dan catatan penutup. |
| REQ-22.4 | WHEN pengguna menekan Kembali di layar riwayat, THE SYSTEM SHALL kembali ke form edit yang berisi versi saat ini, termasuk versi hasil pulihkan bila ada. |
| REQ-22.5 | WHILE riwayat dimuat, THE SYSTEM SHALL menampilkan layar tanpa daftar versi; IF entri tidak lagi ada (dihapus), THEN THE SYSTEM SHALL kembali ke daftar entri. |

### REQ-23 Isi riwayat

**User story:** Sebagai pengguna, saya ingin melihat apa yang berubah di setiap versi tanpa membuka password lama.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-23.1 | THE SYSTEM SHALL menampilkan setiap versi sebagai kartu berisi "Versi N" dan waktu simpannya dengan format form edit ("16 Des 2026, 14:02"); versi saat ini diberi penanda "Saat ini". |
| REQ-23.2 | THE SYSTEM SHALL menampilkan penanda perubahan per kartu: "Dibuat" untuk versi 1, dan untuk versi lain "Judul diubah", "URL diubah", "Username diubah", "Password diubah" sesuai field yang berbeda dari versi sebelumnya. |
| REQ-23.3 | IF versi ditulis oleh Pulihkan, THEN THE SYSTEM SHALL menambahkan penanda "Dipulihkan dari versi M". |
| REQ-23.4 | WHEN judul, URL, atau username berubah, THE SYSTEM SHALL menampilkan baris "<Field>: <nilai lama> → <nilai baru>" untuk field itu; nilai kosong ditulis "(kosong)". |
| REQ-23.5 | THE SYSTEM SHALL tidak pernah menampilkan password versi mana pun di layar riwayat, di label aksesibilitas, atau di log; password hanya diwakili penanda "Password diubah". |
| REQ-23.6 | THE SYSTEM SHALL menentukan "Password diubah" dengan mendekripsi password dua versi berurutan di luar main thread dan membandingkannya, menyimpan hanya hasil ya/tidak di state UI, dan mengisi `CharArray` dengan nol segera setelah dibandingkan. |
| REQ-23.7 | IF password suatu versi gagal didekripsi (autentikasi GCM gagal), THEN THE SYSTEM SHALL menampilkan penanda "Password tidak bisa dibaca" pada kartu itu, tetap menampilkan kartu lain, dan menonaktifkan "Pulihkan" untuk versi itu. |
| REQ-23.8 | THE SYSTEM SHALL menampilkan catatan "Memulihkan versi lama membuat versi baru. Riwayat tidak pernah ditimpa, dan password lama tidak pernah ditampilkan di sini." di bawah daftar versi. |

### REQ-24 Pulihkan versi

**User story:** Sebagai pengguna, saya ingin mengembalikan entri ke isi versi lama tanpa kehilangan versi yang lebih baru.

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-24.1 | THE SYSTEM SHALL menampilkan tombol "Pulihkan" (label TalkBack "Pulihkan versi N") pada setiap kartu kecuali versi saat ini. |
| REQ-24.2 | WHEN pengguna menekan "Pulihkan" pada versi N, THE SYSTEM SHALL menulis satu versi baru dengan judul, URL, username, dan password dari versi N, nomor versi berikutnya, waktu sekarang, dan `change_note` yang menandai asal versi N, lalu menjadikannya versi saat ini, dalam satu transaksi. |
| REQ-24.3 | THE SYSTEM SHALL mengenkripsi ulang password versi N untuk versi baru dengan nonce baru dan AAD versi baru (REQ-20.1), tanpa menyalin ciphertext lama, dan mengisi `CharArray` password dengan nol setelah dipakai. |
| REQ-24.4 | IF isi versi N sama dengan versi saat ini, THEN THE SYSTEM SHALL tidak menulis versi baru dan menampilkan pesan "Versi N sama dengan versi saat ini" (selaras dengan REQ-13.9). |
| REQ-24.5 | WHEN pulihkan berhasil, THE SYSTEM SHALL memperbarui riwayat sehingga versi baru tampil paling atas sebagai "Saat ini" dengan penanda "Dipulihkan dari versi N", dan menampilkan pesan "Versi N dipulihkan". |
| REQ-24.6 | IF pulihkan gagal (password tidak bisa dibaca atau vault terkunci di tengah jalan), THEN THE SYSTEM SHALL tidak menulis apa pun dan menampilkan pesan umum tanpa detail. |
| REQ-24.7 | THE SYSTEM SHALL tidak pernah meng-update atau menghapus versi yang sudah ada saat memulihkan (REQ-20.3). |
| REQ-24.8 | WHEN pulihkan berhasil, THE SYSTEM SHALL memperlakukan versi baru seperti simpan edit biasa: urutan "Terakhir diubah" memakai waktunya, dan daftar entri ikut berubah (REQ-11.6). |

### REQ-25 Keamanan dan tampilan

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-25.1 | THE SYSTEM SHALL menempatkan layar riwayat di cabang vault, sehingga layar dan state-nya dibuang saat vault terkunci (REQ-6.5), dan memakai `FLAG_SECURE` window aktivitas; dialog memakai wrapper aman (REQ-7.2). |
| REQ-25.2 | THE SYSTEM SHALL menjalankan pembacaan riwayat, dekripsi, dan pulihkan di luar main thread (REQ-20.6). |
| REQ-25.3 | THE SYSTEM SHALL menampilkan layar sesuai `ui-10` memakai design system spec 1, dengan target sentuh minimal 48 dp, dan garis serta titik timeline sebagai hiasan yang tidak dibaca TalkBack. |
| REQ-25.4 | THE SYSTEM SHALL membuat setiap kartu satu fokus TalkBack yang membaca nomor versi, waktu, penanda "Saat ini", dan perubahan, dengan tombol "Pulihkan" sebagai fokus terpisah. |

### REQ-NF Non-fungsional

| ID | Acceptance criteria (EARS) |
| --- | --- |
| REQ-NF.10 | WHEN entri punya 50 versi, THE SYSTEM SHALL menampilkan riwayat lengkap dalam waktu kurang dari 300 ms sejak layar dibuka di perangkat kelas menengah, diukur manual dan dicatat di `docs/perf`. |
| REQ-NF.11 | THE SYSTEM SHALL lulus ktlint, detekt, Android Lint, unit test, dan instrumented test untuk setiap REQ di spec ini, termasuk: penanda perubahan untuk setiap field, password tidak pernah muncul di semantics tree, pulihkan menulis tepat satu versi dengan ciphertext baru yang lolos dekripsi dengan AAD versi baru, pulihkan isi yang sama tidak menulis apa pun, dan versi lama tidak berubah setelah pulihkan. |

## Asumsi

1. **Riwayat hanya dibuka dari form edit** lewat baris versi (spec 2 keputusan 10 menyebut navigasinya ditambahkan di spec ini). Tidak ada pintu dari daftar.
2. **Urutan kartu terbaru di atas**, seperti `ui-10`.
3. **Format waktu sama dengan form edit** (`formatChangedAt`, locale id-ID).
4. **`change_note` tidak rahasia** dan hanya diisi sistem. Spec ini memakainya untuk menandai versi hasil pulihkan (isi persisnya ditentukan di design.md); versi tulisan spec 2 tetap null.
5. **Tidak ada batas jumlah versi** per entri. Daftar versi memakai daftar lazy.
6. **Riwayat hanya untuk entri hidup.** Entri yang dihapus dari daftar tidak punya pintu ke riwayat.
7. **Tidak ada perubahan skema**: tabel `entry_versions` dari spec 2 sudah memuat semua yang dibutuhkan.

## Keputusan review

Requirements disetujui pengguna pada 22 Des 2026; semua asumsi dan usulan di bawah diterima apa adanya.

## Usulan untuk diputuskan (diterima)

1. **Konfirmasi sebelum Pulihkan.** Usulan: tanpa dialog. Pulihkan tidak menghapus apa pun dan bisa dibalik dengan
   memulihkan versi yang tadinya terbaru, jadi cukup pesan "Versi N dipulihkan" (REQ-24.5). Alternatif: dialog
   "Pulihkan versi N?".
2. **Baris nilai lama → baru.** `ui-10` hanya menampilkannya untuk username di satu kartu. Usulan: tampilkan untuk judul,
   URL, dan username setiap kali berubah (REQ-23.4); tidak pernah untuk password.
3. **Cara menentukan "Password diubah".** Ciphertext tidak bisa dibandingkan karena nonce dan AAD selalu berbeda.
   Usulan: dekripsi dua versi berurutan, bandingkan, lalu wipe (REQ-23.6). Paling banyak dua password ada di memori
   sekaligus, sebentar, di luar main thread. Alternatif: menyimpan penanda perubahan saat menulis versi (butuh
   migrasi skema dan tidak berlaku untuk versi yang sudah ada).
4. **Perubahan belum disimpan saat membuka riwayat.** Usulan: tanya "Buang perubahan?" dulu (REQ-22.2), karena form
   dimuat ulang dari versi saat ini sesudah kembali.
5. **Pulihkan isi yang sama.** Usulan: tidak menulis versi (REQ-24.4), sesuai aturan simpan tanpa perubahan di spec 2.
6. **Sesudah pulihkan tetap di layar riwayat** (REQ-24.5) dengan versi baru di atas. Alternatif: langsung kembali ke form.
7. **Teks pesan baru** yang belum ada di desain: "Versi N dipulihkan", "Versi N sama dengan versi saat ini",
   "Password tidak bisa dibaca" (penanda), "Dipulihkan dari versi M", dan pesan gagal pulihkan
   "Versi belum dipulihkan. Coba lagi.".

## Pertanyaan terbuka

- Tidak ada selain usulan di atas.
