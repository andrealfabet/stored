---
inclusion: always
---
# Product: Stored

## Ringkasan
Stored adalah password vault lokal untuk Android. Semua data tinggal di perangkat dan terenkripsi.
Tidak ada akun, cloud, sinkronisasi, atau koneksi internet. Tujuannya: menyimpan dan mengambil
password secepat mungkin tanpa mengorbankan keamanan.

## Prinsip produk
1. Lokal saja. Aplikasi tidak mendeklarasikan permission INTERNET.
2. Satu ketukan untuk mengambil password.
3. Tidak ada data yang hilang diam-diam: setiap edit membuat versi baru, setiap hapus bisa di-undo sesaat.
4. Tenang dan cepat: tanpa ornamen, tanpa animasi yang menunda aksi, nyaman dipakai satu tangan.

## Pengguna
Pengguna Android perorangan yang ingin menyimpan kredensial tanpa menitipkannya ke layanan cloud.

## Fitur v1

### Kunci aplikasi
- Saat pertama dibuka: buat PIN (minimal 6 digit, wajib), lalu tawarkan biometrik sidik jari (opsional).
- Setiap membuka aplikasi: biometrik jika aktif, dengan PIN sebagai cadangan.
- Auto-lock saat aplikasi di background lebih lama dari batas waktu (default 30 detik; pilihan: langsung, 30 dtk, 1 mnt, 5 mnt) dan saat layar mati.

### Entri
- Field: title (wajib), url (opsional), username (opsional), password (wajib).
- Password tersembunyi secara default; ikon mata untuk menampilkan sementara.
- Di form edit, username dan url punya tombol salin sendiri.

### Daftar (layar utama)
- Tampil sebagai list dengan kolom cari (title, url, username). Urutan default abjad title; bisa diganti ke urutan manual.
- Ketuk baris = salin password ke clipboard. Satu ketukan, tanpa dialog. Baris memberi tanda "Disalin" singkat.
- Ketuk dua kali baris = buka popup "Lihat password". Tujuannya melihat password dengan cepat, terutama untuk diketik di perangkat lain.
  - Ketukan pertama tetap langsung menyalin (tidak ditunda menunggu ketukan kedua); ketukan kedua dalam jendela double-tap membuka popup.
  - Popup menampilkan judul, username, panjang password, dan password penuh dalam font monospace besar, dikelompokkan per 4 karakter
    dengan nomor posisi, dan warna berbeda untuk huruf besar, huruf kecil, angka, dan simbol agar mudah diketik ulang.
  - Tombol: Salin dan Tutup. Popup tertutup otomatis setelah 60 detik (hitung mundur terlihat), saat aplikasi ke background,
    atau saat vault terkunci. Layar tetap menyala selama popup terbuka.
- Swipe ke kiri (gesture kanan ke kiri) = buka edit.
- Swipe ke kanan (gesture kiri ke kanan) = hapus, dengan snackbar Undo selama 5 detik.
- Tekan lama = masuk mode multi-select; baris bisa ditandai lalu dihapus sekaligus (dengan konfirmasi jumlah).
- Urutkan dengan seret: tekan lama lalu seret baris ke atas atau ke bawah untuk memindahkannya.
  Tekan lama lalu lepas tanpa menyeret tetap masuk mode multi-select.
  - Baris yang diseret terangkat (garis dan bayangan), baris lain bergeser memberi tempat, dan daftar menggulir
    otomatis saat baris mendekati tepi atas atau bawah.
  - Chip "Urutan" di bawah kolom cari membuka bottom sheet "Urutkan daftar" dengan pilihan: A-Z (default),
    Z-A, Terakhir diubah (waktu versi terbaru), dan Manual. Pilihan diingat sebagai preferensi aplikasi.
  - Seret pertama saat urutan bukan Manual mengubah urutan ke Manual (mulai dari urutan yang sedang tampil)
    dengan snackbar Urungkan.
  - Selama pencarian aktif, seret dinonaktifkan.
  - Mengubah urutan tidak membuat versi baru entri. Urutan manual ikut tersimpan di backup dan dipulihkan saat import.
  - Aksesibilitas: aksi kustom TalkBack "Pindah ke atas" dan "Pindah ke bawah" sebagai pengganti seret.
- Empty state yang menjelaskan cara menambah entri pertama.

### Riwayat versi
- Setiap simpan edit membuat versi baru secara otomatis; versi lama tidak pernah ditimpa.
- Layar riwayat per entri: daftar versi dengan waktu dan field yang berubah.
- Pulihkan versi lama = membuat versi baru berisi data lama (riwayat tetap append-only).

### Backup dan import
- Backup: ekspor seluruh vault (termasuk riwayat) ke satu file terenkripsi `.stored` di lokasi pilihan pengguna.
- Backup dilindungi password backup terpisah dari PIN, wajib diketik dua kali, dengan peringatan bahwa password ini tidak bisa dipulihkan.
- Import sekali jalan: pilih file, masukkan password backup, lihat ringkasan (jumlah entri, tanggal backup), konfirmasi, selesai.
- Import memulihkan vault ke kondisi saat backup dibuat, dalam satu transaksi (semua atau tidak sama sekali).
- Sebelum import, aplikasi otomatis membuat snapshot terenkripsi dari vault saat ini agar bisa dibatalkan.

### Privasi layar
- Screenshot, rekaman layar, dan pratinjau di Recents diblokir di seluruh aplikasi, termasuk dialog dan bottom sheet.

## Di luar scope v1
iOS, web, sinkronisasi cloud, Autofill service, berbagi entri, ekspor plaintext (CSV), password generator.

## Bahasa
UI dalam Bahasa Indonesia. Kode, identifier, commit, dan nama branch dalam bahasa Inggris.
