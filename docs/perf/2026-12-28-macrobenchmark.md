# Macrobenchmark 2026-12-28

Dibuat oleh `./gradlew :benchmark:summarizeBenchmarks` dari JSON Macrobenchmark, commit `a890780`.
Status dinilai dari median; p90 dihitung dari nilai per iterasi. Baris gulir memakai persentil frame per
iterasi. "Di luar Argon2id" adalah section luar dikurangi section Argon2id di iterasi yang sama.

## sdk_gphone16k_x86_64, API 37

**Emulator, bukan HP acuan (ADR-48).** Angka ini perkiraan dan tidak membuktikan target di HP.

Build `google/sdk_gphone16k_x86_64/emu64xa16k:17/CP31.260618.005/15731206:user/dev-keys`, 4 core, RAM 3,8 GB.

| Pengukuran | n | Median | p90 | Min-maks | Target | Status |
| --- | --- | --- | --- | --- | --- | --- |
| Cold start tanpa Baseline Profile | 10 | 744,4 ms | 1858,6 ms | 683,0 sampai 3351,2 ms | < 500 ms | **Tidak tercapai** |
| Cold start dengan Baseline Profile | 10 | 677,6 ms | 748,1 ms | 577,7 sampai 1055,7 ms | < 500 ms | **Tidak tercapai** |
| Unlock: KDF PIN | 10 | 197,0 ms | 353,7 ms | 158,5 sampai 685,3 ms | 300-500 ms | **Tidak tercapai** |
| Unlock: buka sesi | 10 | 11,8 ms | 21,5 ms | 5,0 sampai 40,9 ms | - | - |
| Unlock: akhir KDF sampai frame berikutnya | 10 | 35,2 ms | 68,9 ms | 15,3 sampai 70,0 ms | < 300 ms | Lulus |
| Gulir: p95 `frameOverrunMs` | 10 | 33,6 ms | 35,8 ms | 26,0 sampai 40,8 ms | ≤ 0 ms | **Tidak tercapai** |
| Gulir: p99 `frameDurationCpuMs` | 10 | 60,3 ms | 63,1 ms | 39,8 sampai 65,4 ms | < 16 ms | **Tidak tercapai** |
| Salin password | 10 | 5,3 ms | 9,5 ms | 3,2 sampai 10,2 ms | < 100 ms | Lulus |
| Buka riwayat 50 versi | 10 | 9,0 ms | 17,3 ms | 7,8 sampai 48,0 ms | < 300 ms | Lulus |
| Backup: total | 10 | 2411,2 ms | 2837,0 ms | 1822,0 sampai 2881,7 ms | - | - |
| Backup: kalibrasi Argon2id | 10 | 468,4 ms | 987,1 ms | 378,7 sampai 1024,6 ms | - | - |
| Backup: kunci Argon2id | 10 | 1105,4 ms | 1343,1 ms | 762,0 sampai 1501,2 ms | - | - |
| Backup di luar Argon2id | 10 | 687,9 ms | 774,8 ms | 571,4 sampai 812,2 ms | < 3000 ms | Lulus |
| Buka file: total | 10 | 508,1 ms | 590,8 ms | 428,7 sampai 611,9 ms | - | - |
| Buka file: kunci Argon2id | 10 | 416,2 ms | 498,0 ms | 341,9 sampai 518,4 ms | - | - |
| Buka file di luar Argon2id | 10 | 92,7 ms | 95,9 ms | 86,7 sampai 99,0 ms | < 3000 ms | Lulus |
| Import (tanpa Argon2id) | 10 | 642,3 ms | 791,0 ms | 633,0 sampai 845,0 ms | < 3000 ms | Lulus |

### Temuan

- Cold start tanpa Baseline Profile: median di luar target < 500 ms, terburuk 3351,2 ms. Trace iterasi terburuk: `StartupBenchmark_startupWithoutProfile_iter000_2026-12-28-11-26-40.perfetto-trace`.
- Cold start dengan Baseline Profile: median di luar target < 500 ms, terburuk 1055,7 ms. Trace iterasi terburuk: `StartupBenchmark_startupWithBaselineProfile_iter001_2026-12-28-11-27-29.perfetto-trace`.
- Unlock: KDF PIN: median di luar target 300-500 ms, terburuk 685,3 ms. Trace iterasi terburuk: `UnlockBenchmark_unlockWithPin_iter005_2026-12-28-10-21-40.perfetto-trace`.
- Gulir: p95 `frameOverrunMs`: median di luar target ≤ 0 ms, terburuk 40,8 ms. Trace iterasi terburuk: `ScrollBenchmark_scrollWholeListAndBack_iter006_2026-12-28-11-19-15.perfetto-trace`.
- Gulir: p99 `frameDurationCpuMs`: median di luar target < 16 ms, terburuk 65,4 ms. Trace iterasi terburuk: `ScrollBenchmark_scrollWholeListAndBack_iter006_2026-12-28-11-19-15.perfetto-trace`.

## Android SDK built for x86_64, API 29

**Emulator, bukan HP acuan (ADR-48).** Angka ini perkiraan dan tidak membuktikan target di HP.

Build `google/sdk_gphone_x86_64/generic_x86_64:10/QSR1.211112.011/13135432:userdebug/dev-keys`, 4 core, RAM 1,9 GB.

| Pengukuran | n | Median | p90 | Min-maks | Target | Status |
| --- | --- | --- | --- | --- | --- | --- |
| Unlock: KDF PIN | 10 | 465,8 ms | 637,6 ms | 335,5 sampai 981,0 ms | 300-500 ms | Median lulus, p90 tidak |
| Unlock: buka sesi | 10 | 93,6 ms | 118,9 ms | 58,8 sampai 120,7 ms | - | - |
| Unlock: akhir KDF sampai frame berikutnya | 10 | 124,4 ms | 153,4 ms | 97,9 sampai 179,4 ms | < 300 ms | Lulus |

### Temuan

- Unlock: KDF PIN: p90 di luar target 300-500 ms, terburuk 981,0 ms. Trace iterasi terburuk: `UnlockBenchmark_unlockWithPin_iter000_2026-12-28-09-54-40.perfetto-trace`.

## Catatan pengukuran (ditulis tangan)

- Commit di atas adalah kode aplikasi yang diukur. Kode benchmark dari task 33.5 di-commit bersama catatan ini.
- Angka API 37 berasal dari dua putaran di emulator yang sama: unlock, salin, riwayat, dan backup dulu, lalu gulir dan
  startup. Putaran pertama dihentikan saat gulir karena `UiObject2.fling` menunggu 5 detik per ayunan untuk event yang
  tidak dikirim Compose. Sejak itu gulir memakai swipe 10.000 px/detik, jadi angkanya tidak sebanding dengan putaran
  sebelumnya.
- Unlock di API 29 diukur sebelum aturan layar tegak (`UprightScreen`) dan gerakan gulir baru ditambahkan. Kode aplikasi
  dan langkah unlock sama.
- JSON Macrobenchmark tidak memuat nama SoC; untuk emulator dicatat jumlah core dan RAM.
- File trace berukuran besar dan tidak di-commit.

### Temuan tambahan

- **KDF PIN di API 37 (median 197 ms) di bawah batas bawah 300 ms.** Pada vault lain di emulator yang sama, hari yang
  sama, mediannya 428 ms. Biaya Argon2id dipilih sekali saat vault dibuat, jadi dugaannya kalibrasi berjalan saat
  emulator sibuk dan memilih biaya yang terlalu rendah. Belum dibuktikan dari trace. Bila bisa terjadi di HP, vault
  tersebut memakai KDF yang lebih lemah dari rancangan (REQ-5.5) sampai PIN diganti (kalibrasi ulang).
- **Layar PIN di posisi mendatar.** Saat emulator mendatar, angka 8 tidak ada di layar "Buat PIN", karena layar itu
  tidak bisa digulir. Benchmark mengunci layar tegak; perilaku di HP belum diuji.
