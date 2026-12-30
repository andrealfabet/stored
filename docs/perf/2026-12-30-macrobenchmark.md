# Macrobenchmark 2026-12-30

Dibuat oleh `./gradlew :benchmark:summarizeBenchmarks` dari JSON Macrobenchmark, commit `01a382e`.
Status dinilai dari median; p90 dihitung dari nilai per iterasi. Baris gulir memakai persentil frame per
iterasi. "Di luar Argon2id" adalah section luar dikurangi section Argon2id di iterasi yang sama.

## sdk_gphone16k_x86_64, API 37

**Emulator, bukan HP acuan (ADR-48).** Angka ini perkiraan dan tidak membuktikan target di HP.

Build `google/sdk_gphone16k_x86_64/emu64xa16k:17/CP31.260618.005/15731206:user/dev-keys`, 4 core, RAM 3,8 GB.

| Pengukuran | n | Median | p90 | Min-maks | Target | Status |
| --- | --- | --- | --- | --- | --- | --- |
| Cold start tanpa Baseline Profile | 10 | 1581,1 ms | 3108,4 ms | 1036,9 sampai 3415,6 ms | < 500 ms | **Tidak tercapai** |
| Cold start dengan Baseline Profile | 10 | 1236,5 ms | 1863,3 ms | 958,5 sampai 1903,8 ms | < 500 ms | **Tidak tercapai** |
| Unlock: KDF PIN | 10 | 1494,4 ms | 1807,4 ms | 1403,1 sampai 2195,6 ms | 300-500 ms | **Tidak tercapai** |
| Unlock: buka sesi | 10 | 28,7 ms | 63,7 ms | 18,4 sampai 325,1 ms | - | - |
| Unlock: akhir KDF sampai frame berikutnya | 10 | 63,1 ms | 105,5 ms | 48,6 sampai 408,7 ms | < 300 ms | Lulus |
| Gulir: p95 `frameOverrunMs` | 10 | 39,0 ms | 42,1 ms | 20,9 sampai 42,2 ms | ≤ 0 ms | **Tidak tercapai** |
| Gulir: p99 `frameDurationCpuMs` | 10 | 60,7 ms | 63,7 ms | 40,4 sampai 63,7 ms | < 16 ms | **Tidak tercapai** |
| Salin password | 10 | 8,6 ms | 13,8 ms | 6,7 sampai 20,3 ms | < 100 ms | Lulus |
| Buka riwayat 50 versi | 10 | 22,9 ms | 40,9 ms | 9,1 sampai 46,5 ms | < 300 ms | Lulus |
| Backup: total | 10 | 5853,9 ms | 7142,9 ms | 3497,9 sampai 9051,9 ms | - | - |
| Backup: kalibrasi Argon2id | 10 | 2837,9 ms | 3429,5 ms | 883,4 sampai 4039,9 ms | - | - |
| Backup: kunci Argon2id | 10 | 1508,5 ms | 2151,4 ms | 1334,0 sampai 3345,6 ms | - | - |
| Backup di luar Argon2id | 10 | 1308,0 ms | 2281,3 ms | 961,6 sampai 3678,0 ms | < 3000 ms | Lulus |
| Buka file: total | 10 | 1637,6 ms | 2619,6 ms | 1290,7 sampai 4859,8 ms | - | - |
| Buka file: kunci Argon2id | 10 | 1092,6 ms | 1653,6 ms | 834,6 sampai 3726,1 ms | - | - |
| Buka file di luar Argon2id | 10 | 529,7 ms | 1140,1 ms | 267,3 sampai 1197,0 ms | < 3000 ms | Lulus |
| Import (tanpa Argon2id) | 10 | 1553,1 ms | 1886,8 ms | 1243,6 sampai 2051,8 ms | < 3000 ms | Lulus |

### Temuan

- Cold start tanpa Baseline Profile: median di luar target < 500 ms, terburuk 3415,6 ms. Trace iterasi terburuk: `StartupBenchmark_startupWithoutProfile_iter002_2026-12-30-09-39-53.perfetto-trace`.
- Cold start dengan Baseline Profile: median di luar target < 500 ms, terburuk 1903,8 ms. Trace iterasi terburuk: `StartupBenchmark_startupWithBaselineProfile_iter005_2026-12-30-09-41-08.perfetto-trace`.
- Unlock: KDF PIN: median di luar target 300-500 ms, terburuk 2195,6 ms. Trace iterasi terburuk: `UnlockBenchmark_unlockWithPin_iter001_2026-12-30-09-42-04.perfetto-trace`.
- Gulir: p95 `frameOverrunMs`: median di luar target ≤ 0 ms, terburuk 42,2 ms. Trace iterasi terburuk: `ScrollBenchmark_scrollWholeListAndBack_iter006_2026-12-30-09-29-47.perfetto-trace`.
- Gulir: p99 `frameDurationCpuMs`: median di luar target < 16 ms, terburuk 63,7 ms. Trace iterasi terburuk: `ScrollBenchmark_scrollWholeListAndBack_iter002_2026-12-30-09-18-14.perfetto-trace`.
