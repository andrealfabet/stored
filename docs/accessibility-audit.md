# Audit aksesibilitas Stored

Diperiksa 29 Desember 2026 pada branch `feature/STR-35-accessibility` (REQ-35.3, REQ-35.5), build debug `0.1.0`.
Perangkat acuan: Infinix X6855, Android 16 (API 36).

**Status:** pemeriksaan otomatis lulus. Pemeriksaan TalkBack manual dilakukan pengguna di perangkat acuan memakai daftar
langkah per layar; semua langkah dilaporkan sesuai. Bahasa sistem perangkat saat itu Inggris, jadi jenis elemen
dibacakan dalam bahasa Inggris. Layar "Tentang Stored" (task 36.4) dicek menyusul pada hari yang sama, dengan
build debug dari `develop` (`ce368ac`).

**Cara membaca tabel**

- **Fokus dan label:** yang seharusnya dibacakan, dari atas ke bawah, menurut kode. TalkBack menambahkan jenis elemen
  ("tombol", "judul", "tombol akses") dengan kata-katanya sendiri.
- **Pesan:** yang seharusnya diumumkan tanpa memindahkan fokus.
- **200%:** `Lulus` berarti `LargeFontTest` lulus di perangkat acuan: tombol terjangkau dan utuh, teks tidak terpotong.
- **Hasil TalkBack:** `Lulus`, nomor temuan, atau `Belum dicek`.

Pemeriksaan otomatis di setiap UI test (target sentuh 48 dp, label, kontras, peran) dijelaskan di design.md bagian 6;
pengecualiannya ada di `A11yExceptions.kt`.

## Temuan

| No. | Temuan | Keputusan |
| --- | --- | --- |
| A1 | Pesan gagal di form (password backup salah atau sama dengan PIN, gagal simpan, hapus, backup, atau import) hanya terlihat, tidak diumumkan TalkBack | Diperbaiki tanpa mengubah tampilan, dijaga `FailureMessagesTest`; pengumuman password backup salah dicek dengan TalkBack |
| A2 | Di ukuran huruf 200%, sebagian tombol dan teks terpotong atau tidak terjangkau | Diperbaiki, dijaga `LargeFontTest` |
| A3 | Di popup "Lihat password", huruf lebar seperti W menimpa huruf di sebelahnya bila font monospace perangkat tidak seragam | Diperbaiki dengan persetujuan pengguna |
| A4 | Label field dibacakan dua kali | Diperbaiki di 35.1 |

## Pemeriksaan per layar

| No. | Layar | Fokus dan label | Aksi kustom | Pesan | 200% | Hasil TalkBack |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Buat PIN | Langkah, judul "Buat PIN", penjelasan, jumlah digit, tombol angka, "Hapus digit", "Lanjut" | Tidak ada | Jumlah digit saja, angka PIN tidak pernah | Lulus | Lulus |
| 2 | Ulangi PIN | Seperti nomor 1, judul "Ulangi PIN" | Tidak ada | "PIN tidak sama, coba lagi" | Lulus | Lulus |
| 3 | Tawaran sidik jari | Judul "Buka dengan sidik jari?", penjelasan, catatan, "Aktifkan sidik jari", "Nanti saja" | Tidak ada | Tidak ada | Lulus | Lulus |
| 4 | Kunci | Judul "Stored terkunci", petunjuk, jumlah digit, tombol angka, "Buka dengan sidik jari", "Hapus digit" | Tidak ada | "PIN salah. N percobaan lagi sebelum jeda.", lalu waktu jeda | Lulus | Lulus |
| 5 | Daftar kosong | Judul layar, "Pengaturan", judul "Vault masih kosong", penjelasan, "Tambah entri" | Tidak ada | Tidak ada | Lulus | Lulus |
| 6 | Daftar entri | Judul layar, "Pengaturan", "Cari", "Ubah urutan, saat ini ...", tiap baris satu fokus (judul dan username), "Tambah" | Ketuk dua kali: "Salin password ...". Menu aksi: "Lihat password", "Edit", "Hapus", "Pindah ke atas", "Pindah ke bawah" | "Password ... disalin", "... dihapus" dengan tombol "Urungkan", "... di posisi N" | Lulus | Lulus |
| 7 | Mode pilih | "Batal pilih", jumlah dipilih, "Pilih semua", tiap baris "Pilih ..." dengan status, tombol "Hapus N entri" dan dialognya | Tidak ada | Status berubah saat baris diketuk | Lulus | Lulus |
| 8 | Urutkan (sheet) | Judul "Urutkan daftar", empat pilihan dengan status terpilih, catatan | Tidak ada | "Urutan diubah ke Manual" setelah memindah baris | Lulus | Lulus |
| 9 | Popup "Lihat password" | Judul entri, username dan jumlah karakter, kelompok huruf dengan nomor posisi, keterangan warna, sisa waktu, "Salin", "Tutup" | Tidak ada | Tidak ada: password hanya dibaca saat difokuskan (REQ-15.9) | Lulus | Lulus |
| 10 | Tambah dan edit entri | "Kembali", judul, "Simpan", field "Judul", "URL", "Username", "Password", "Tampilkan password", tombol salin (edit), "Riwayat versi", "Hapus entri" | Tidak ada | Gagal simpan atau hapus (A1). Password tersembunyi dibaca sebagai titik | Lulus | Lulus |
| 11 | Riwayat versi | "Kembali", judul, tiap versi satu fokus (nomor, waktu, perubahan), "Pulihkan versi N", catatan | Tidak ada | "Versi N dipulihkan" | Lulus | Lulus |
| 12 | Pengaturan | "Kembali", judul, bagian "Keamanan", "Data", dan "Tentang" sebagai judul, baris dengan nilainya, sakelar dengan status | Tidak ada | Status sakelar berubah | Lulus | Lulus |
| 13 | Dialog hapus vault setelah 10 kali gagal | Judul, penjelasan, "Aktifkan", "Batal" | Tidak ada | Dialog dibaca saat terbuka | Lulus | Lulus |
| 14 | Pilihan waktu (sheet) | Judul, pilihan waktu dengan status terpilih | Tidak ada | Tidak ada | Lulus | Lulus |
| 15 | Ganti PIN | "Kembali", judul langkah, penjelasan, jumlah digit, tombol angka, "Lanjut" | Tidak ada | PIN lama salah, jeda, PIN tidak sama | Lulus | Lulus |
| 16 | Backup | "Kembali", judul, penjelasan, dua field password, peringatan, kotak centang dengan teksnya, "Pilih lokasi dan simpan" | Tidak ada | "Password backup harus berbeda dari PIN." (A1), "Backup tersimpan" | Lulus | Lulus |
| 17 | Import | Kartu file, "Ganti", "Password backup", "Buka file"; lalu ringkasan, peringatan, "Ganti vault dengan backup" | Tidak ada | "Password salah atau file rusak." (A1), "Vault dipulihkan dari backup" | Lulus | Lulus |
| 18 | Dialog batalkan import | Judul "Batalkan import?", penjelasan, "Kembalikan", "Batal" | Tidak ada | "Import dibatalkan" | Lulus | Lulus |
| 19 | Tentang Stored | "Kembali", judul, versi, bagian "Lisensi pihak ketiga" sebagai judul, nama tiap lisensi sebagai judul, tiap library, "Lihat teks lisensi" dengan status diperluas atau diciutkan, teks per paragraf | Tidak ada | Status baris berubah saat dibuka atau ditutup | Lulus | Lulus |

## Aturan yang harus tetap berlaku (REQ-35.4)

| Aturan | Dijaga oleh |
| --- | --- |
| Field password tidak terbaca selama tersembunyi | `FormFieldsTest.hiddenPasswordIsNotGivenToAccessibility` |
| Popup password tidak dibacakan otomatis | `RevealPasswordDialogTest.opensInASecureWindowWithoutLiveRegions` |
| "Pindah ke atas" dan "Pindah ke bawah" tersedia | `EntryListReorderTest.talkBackMovesByOnePlaceAndSaysWhere` |
