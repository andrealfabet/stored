# Ukur awal performa: vault-foundation (task 12.5)

Catatan untuk spec 5 (hardening-release). Diukur 21 Des 2026 di branch `feature/STR-12-lock-screen`,
sebelum Macrobenchmark dan Baseline Profile buatan sendiri ada. Angka ini adalah titik awal, bukan hasil akhir.

## Perangkat dan build

| | |
| --- | --- |
| Perangkat | Infinix Note 50 (X6855), MediaTek MT6789 (kelas Helio G100), RAM 8 GB |
| Android | 16 (API 36) |
| Build | `benchmark`: kode release (R8, tidak debuggable), ditandatangani kunci debug, `profileable` dari shell |
| Status kompilasi | `speed-profile` sejak dipasang (profil dari library di APK); diulang setelah `cmd package compile -m speed-profile -f`, hasil sama |
| Vault | Vault baru, PIN 6 digit, tanpa entri, sidik jari tidak aktif |

## Hasil

10 kali per pengukuran, setelah 1 putaran pemanasan untuk cold start.

| Pengukuran | Median | p90 | Min-maks | Target | Status |
| --- | --- | --- | --- | --- | --- |
| Cold start sampai layar kunci (`TotalTime`) | 311 ms | 388 ms | 295-408 ms | < 500 ms (REQ-NF.1) | Lulus |
| Cold start setelah kompilasi ulang `speed-profile` | 312 ms | 402 ms | 280-442 ms | < 500 ms | Lulus |
| Unlock PIN di luar KDF: akhir KDF sampai frame layar berikut selesai digambar | 61 ms | 75 ms | 28-87 ms | < 300 ms (REQ-NF.2) | Lulus |
| Bagian KDF (`stored.unlock.pinKdf`: Keystore, Argon2id, GCM) | 467 ms | 485 ms | 445-495 ms | 300-500 ms (REQ-5.5) | Dalam rentang |
| Buka sesi (`stored.unlock.open`: database, reset hitungan, publish) | 12 ms | 21 ms | 8-22 ms | bagian dari 300 ms | - |
| Total dari ketukan digit terakhir sampai frame layar berikut | 540 ms | 563 ms | 484-590 ms | - | - |

## Cara mengukur

- **Cold start:** `am force-stop`, jeda 2 detik, lalu `am start -W -n io.github.andrealfabet.stored/.MainActivity`.
  `TotalTime` adalah waktu sampai frame pertama, yaitu layar kunci, karena setiap proses mulai `Locked` (REQ-6.4).
- **Unlock:** `atrace --async_start -a io.github.andrealfabet.stored gfx view input`, ketik PIN lewat `adb shell input tap`,
  lalu `atrace --async_stop`. Section async `stored.unlock.pinKdf` dan `stored.unlock.open` berasal dari `PerfTrace`
  di `SessionManager`. "Frame layar berikut" adalah slice `DrawFrames <vsync>` di RenderThread untuk
  `Choreographer#doFrame` pertama yang mulai setelah `stored.unlock.open` selesai. Frame itu berisi recompose
  graf vault (sekitar 20 ms).
- Skrip ukur ada di luar repo (scratchpad sesi). Spec 5 menggantinya dengan Macrobenchmark (`StartupTimingMetric`
  dan `TraceSectionMetric` untuk section di atas).

## Belum diukur

- **Unlock dengan sidik jari** (`stored.unlock.bioUnwrap`): butuh sentuhan jari sungguhan di sensor; belum dilakukan.
- **Parameter Argon2id hasil kalibrasi** di perangkat ini: `keys.json` tidak bisa dibaca dari build yang tidak debuggable.
  Durasi KDF 445-495 ms menunjukkan kalibrasi berada di rentang ADR-1.
- Perangkat kelas bawah. Durasi KDF yang dekat batas atas 500 ms di perangkat ini perlu dicek ulang di spec 5,
  karena kalibrasi berjalan sekali saat setup dan bisa meleset jika perangkat sedang panas atau sibuk.

## Untuk spec 5

- Pindahkan kedua pengukuran ke Macrobenchmark dengan build type `benchmark` yang sudah ada.
  (Spec 5 task 33.1: build type `benchmark` diganti `benchmarkRelease` buatan plugin Baseline Profile, dengan isi
  yang sama: kode release, kunci debug, `profileable` dari shell.)
- Pertahankan nama section `stored.unlock.*` agar angka bisa dibandingkan dengan catatan ini.
- Ukur juga waktu salin password dan scroll 1.000 entri (tech.md) setelah spec 2.
