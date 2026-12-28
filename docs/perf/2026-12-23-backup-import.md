# Ukur waktu backup dan import (task 30.4)

Diukur 23 Des 2026 di branch `feature/STR-30-backup-import` untuk REQ-NF.12: dengan vault 1.000 entri dan rata-rata 5
versi, membuat backup, membuka file, dan menerapkan import masing-masing selesai dalam waktu kurang dari 3 detik di luar
waktu Argon2id, di perangkat kelas menengah.

## Perangkat dan build

| | |
| --- | --- |
| Perangkat | Infinix Note 50 (X6855), MediaTek MT6789 (kelas Helio G100), RAM 8 GB |
| Android | 16 (API 36) |
| Build | `benchmark`: kode release (R8, tidak debuggable), ditandatangani kunci debug, `profileable` dari shell (diganti `benchmarkRelease` di task 33.1) |
| Status kompilasi | Bawaan setelah `adb install`, tanpa kompilasi ulang |
| Vault | Vault baru, PIN 6 digit, sidik jari tidak aktif |
| File backup | 1.000 entri × 5 versi (5.000 versi), payload 714 KB sebelum kompresi, file 142 KB; Argon2id 64 MiB, 3 iterasi, 1 jalur |
| Isi | Judul, URL, dan username per versi; password acak 16 karakter per versi; catatan perubahan di versi 2 sampai 5 |

File dibuat di PC dengan `BackupContainer` dan `PayloadCodec` (kode aplikasi yang sama), lalu disalin ke folder Download
ponsel. Import pertama mengisi vault; vault itu dipakai untuk ukur import berikutnya dan backup.

## Hasil

| Langkah | Section | n | Total (median, rentang) | Argon2id (median) | Di luar Argon2id (median, rentang) | Target | Status |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Buka file ("Buka file") | `stored.backup.open` | 6 | 799 ms (759-857) | 584 ms | 210 ms (199-226) | < 3 s | Lulus |
| Import ke vault 1.000 entri | `stored.backup.import` | 5 | 821 ms (791-902) | tidak ada | 821 ms (791-902) | < 3 s | Lulus |
| Import ke vault kosong | `stored.backup.import` | 1 | 501 ms | tidak ada | 501 ms | < 3 s | Lulus |
| Backup pertama di proses | `stored.backup.export` | 1 | 2.335 ms | 838 ms kalibrasi + 683 ms kunci | 814 ms | < 3 s | Lulus |
| Backup berikutnya | `stored.backup.export` | 4 | 1.580 ms (1.553-1.581) | 840 ms | 740 ms (710-756) | < 3 s | Lulus |

Semua langkah di bawah target, bahkan jika Argon2id ikut dihitung. Catatan:

- Import ke vault yang sudah berisi 1.000 entri adalah kasus terberat: sebelum transaksi, seluruh vault saat ini
  diekspor menjadi snapshot (5.000 password didekripsi, payload dienkripsi dan ditulis), lalu `replaceAll` menghapus
  dan menulis 1.000 entri dan 5.000 versi dengan enkripsi ulang setiap password.
- Backup di luar Argon2id mencakup ekspor dan dekripsi 5.000 password, kompresi, enkripsi, tulis dan verifikasi file
  sementara, tulis ke dokumen lewat SAF, dan baca balik seluruh dokumen.
- Kalibrasi (ADR-25) hanya berjalan pada backup pertama di setiap proses; sesudahnya `stored.backup.export.calibrate`
  bernilai 0 ms. Iterasi hasil kalibrasi membuat Argon2id kunci file sekitar 0,7 sampai 0,85 detik di ponsel ini.

## Cara mengukur

- `atrace --async_start -b 32768 -a io.github.andrealfabet.stored`, jalankan langkahnya lewat UI, lalu
  `atrace --async_stop`. Durasi diambil dari pasangan `S|...` dan `F|...` setiap section async.
- Section dari `PerfTrace` (`BackupTraces`): `stored.backup.export` dengan `stored.backup.export.calibrate` dan
  `stored.backup.export.argon2` di dalamnya; `stored.backup.open` dengan `stored.backup.open.argon2`;
  `stored.backup.import` (tanpa Argon2id). Waktu di luar Argon2id = section luar dikurangi section Argon2id-nya.
- Section luar mulai saat langkah dimulai di ViewModel (sesudah pemilih file ditutup) dan selesai saat hasilnya kembali,
  jadi waktu pemilih file sistem dan animasi tidak ikut.
- UI dijalankan lewat `adb shell input`, dengan cek jendela aktif (Stored atau pemilih file sistem) sebelum setiap
  ketukan. Skrip ukur ada di luar repo (scratchpad sesi). Spec 5 menggantinya dengan Macrobenchmark
  (`TraceSectionMetric`). File contoh dan hasil backup dihapus dari ponsel sesudah pengukuran.
