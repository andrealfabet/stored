# Ukur waktu buka riwayat (task 25.4)

Diukur 22 Des 2026 di branch `feature/STR-25-history-screen` untuk REQ-NF.10: layar "Riwayat versi" entri dengan 50
versi menampilkan daftar versi dalam waktu kurang dari 300 ms di perangkat kelas menengah.

## Perangkat dan build

| | |
| --- | --- |
| Perangkat | Infinix Note 50 (X6855), MediaTek MT6789 (kelas Helio G100), RAM 8 GB |
| Android | 16 (API 36) |
| Build | `benchmark`: kode release (R8, tidak debuggable), ditandatangani kunci debug, `profileable` dari shell (diganti `benchmarkRelease` di task 33.1) |
| Status kompilasi | Bawaan setelah `adb install` (profil dari library di APK), tanpa kompilasi ulang |
| Vault | Vault baru, PIN 6 digit, 1 entri dengan 50 versi, sidik jari tidak aktif |
| Isi riwayat | Password berubah di setiap versi; username berubah di setiap versi genap |

Dengan isi ini setiap buka riwayat mendekripsi 50 password (ADR-20), kasus terberat untuk 50 versi.

## Hasil

Riwayat dibuka 11 kali dari form edit (ketuk baris "Versi 50 · diubah ..."), lalu kembali ke form.

| Pengukuran | Median | p90 | Min-maks | Target | Status |
| --- | --- | --- | --- | --- | --- |
| Section `stored.history` (layar dibuka sampai daftar versi pertama siap) | 24,1 ms | 26,9 ms | 20,9-36,3 ms | < 300 ms (REQ-NF.10) | Lulus |
| Jari diangkat sampai daftar versi siap (akhir `stored.history`) | 71,1 ms | 78,6 ms | 60,5-85,6 ms | - | - |
| Jari diangkat sampai frame berikut setelah daftar siap (`DrawFrames`) | 115,8 ms | 124,0 ms | 100,0-133,0 ms | - | - |
| Jari diangkat sampai awal `stored.history` (navigasi sampai ViewModel dibuat) | 46,9 ms | 51,7 ms | 37,4-51,9 ms | - | - |

Bahkan diukur dari jari diangkat sampai frame pertama yang memuat daftar, waktunya di bawah target. Pengukuran pertama
(36,3 ms) paling lambat: kode riwayat baru dimuat saat itu.

## Cara mengukur

- `atrace --async_start -b 32768 -a io.github.andrealfabet.stored gfx view input`, lalu ketuk baris versi lewat
  `adb shell input tap` dan Kembali, 11 kali, lalu `atrace --async_stop`.
- Section async `stored.history` berasal dari `PerfTrace` di `HistoryViewModel`: dimulai saat ViewModel dibuat (layar
  dibuka) dan selesai saat riwayat pertama (proyeksi versi + perbandingan password) tiba.
- "Jari diangkat" adalah slice `dispatchInputEvent MotionEvent ACTION_UP` terakhir di main thread sebelum section
  dimulai. "Frame berikut" adalah slice `DrawFrames` pertama di RenderThread setelah section selesai.
- Entri 50 versi dibuat lewat UI (`adb shell input`), bukan lewat kode khusus tes. Skrip ukur ada di luar repo
  (scratchpad sesi). Spec 5 menggantinya dengan Macrobenchmark (`TraceSectionMetric` untuk `stored.history`).
