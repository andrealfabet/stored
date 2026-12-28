# Biaya Argon2id PIN di HP acuan, 29 Desember 2026

Pertanyaan (temuan T1 di `docs/security-audit.md`): apakah kalibrasi bisa memilih biaya di bawah target 300-500 ms di
perangkat sungguhan (REQ-5.5, REQ-34.6)?

**Jawaban: ya, bila perangkat sedang sibuk saat vault dibuat.** Vault itu lalu memakai biaya rendah terus, sampai PIN
diganti. Sejak ADR-49 (spec hardening-release), biayanya naik sendiri setelah unlock dengan PIN; lihat "Setelah
perbaikan".

## Sebelum perbaikan

| Vault | Keadaan HP saat vault dibuat | Unlock setelah pasang | Setelah kompilasi AOT |
| --- | --- | --- | --- |
| 1 | Biasa | 440, 406, 407 ms (median 407) | 402, 409, 422 ms (median 409) |
| 2 | Biasa | 455, 469, 508 ms (median 469) | 413, 417, 422 ms (median 417) |
| 3 | Sibuk | 231, 230, 189 ms (median 230) | 215, 188, 190 ms (median 190) |
| 4 | Sibuk | 189, 191, 192 ms (median 191) | 195, 187, 191 ms (median 191) |

## Setelah perbaikan

Setiap angka adalah satu unlock dengan proses baru. Setelah setiap unlock, vault dibiarkan terbuka 12 detik.

| Vault | Keadaan HP saat vault dibuat | Unlock 1, 2, 3, 4 |
| --- | --- | --- |
| 5 | Sibuk | 405, 398, 398, 409 ms |
| 6 | Sibuk | 255, 474, 472, 477 ms |
| 7 | Biasa | 496, 484, 470 ms |

Vault 6 mendapat biaya terlalu rendah dan diperbaiki oleh unlock pertama. Vault 5 kebetulan mendapat biaya yang benar
walaupun HP sibuk, jadi tidak membuktikan apa pun tentang perbaikan. Pembuktian di HP karena itu hanya satu vault;
perilaku lainnya diuji `PinRecalibrationTest`.

## Cara ukur

- Infinix X6855 (API 36), APK `benchmarkRelease` dari 28 Desember 2026 (R8 aktif, Baseline Profile ada).
- Vault 5 sampai 7 memakai APK `benchmarkRelease` dengan perbaikan, tanpa langkah kompilasi AOT.
- Vault 1 sampai 4: pasang bersih, buat PIN lewat layar, lalu tiga unlock dengan proses baru. Setelah itu
  `cmd package compile -m speed-profile`, lalu tiga unlock lagi. Durasi adalah section `stored.unlock.pinKdf` dari `atrace`.
- "Sibuk": delapan proses shell yang memutar loop kosong selama 12 detik, dimulai 1 detik sebelum "Lanjut" terakhir.
  Unlock diukur setelah beban berhenti.

## Batas pengukuran

- Sebelum perbaikan hanya dua vault per keadaan. Putaran lain terhenti karena HP dipakai atau pemasangan APK macet, dan tidak dihitung.
- Bebannya buatan dan berat. Seberapa sering beban serupa terjadi saat pengguna membuat PIN tidak diukur.
- Kompilasi JIT/AOT bukan penyebabnya: pada vault yang dibuat dalam keadaan biasa, biaya tetap di dalam target sebelum
  dan sesudah kompilasi.
