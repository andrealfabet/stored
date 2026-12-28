# Biaya Argon2id PIN di HP acuan, 29 Desember 2026

Pertanyaan (temuan T1 di `docs/security-audit.md`): apakah kalibrasi bisa memilih biaya di bawah target 300-500 ms di
perangkat sungguhan (REQ-5.5, REQ-34.6)?

**Jawaban: ya, bila perangkat sedang sibuk saat vault dibuat.** Vault itu lalu memakai biaya rendah terus, sampai PIN
diganti.

| Vault | Keadaan HP saat vault dibuat | Unlock setelah pasang | Setelah kompilasi AOT |
| --- | --- | --- | --- |
| 1 | Biasa | 440, 406, 407 ms (median 407) | 402, 409, 422 ms (median 409) |
| 2 | Biasa | 455, 469, 508 ms (median 469) | 413, 417, 422 ms (median 417) |
| 3 | Sibuk | 231, 230, 189 ms (median 230) | 215, 188, 190 ms (median 190) |
| 4 | Sibuk | 189, 191, 192 ms (median 191) | 195, 187, 191 ms (median 191) |

## Cara ukur

- Infinix X6855 (API 36), APK `benchmarkRelease` dari 28 Desember 2026 (R8 aktif, Baseline Profile ada).
- Setiap vault: pasang bersih, buat PIN lewat layar, lalu tiga unlock dengan proses baru. Setelah itu
  `cmd package compile -m speed-profile`, lalu tiga unlock lagi. Durasi adalah section `stored.unlock.pinKdf` dari `atrace`.
- "Sibuk": delapan proses shell yang memutar loop kosong selama 12 detik, dimulai 1 detik sebelum "Lanjut" terakhir.
  Unlock diukur setelah beban berhenti.

## Batas pengukuran

- Hanya dua vault per keadaan. Putaran lain terhenti karena HP dipakai atau pemasangan APK macet, dan tidak dihitung.
- Bebannya buatan dan berat. Seberapa sering beban serupa terjadi saat pengguna membuat PIN tidak diukur.
- Kompilasi JIT/AOT bukan penyebabnya: pada vault yang dibuat dalam keadaan biasa, biaya tetap di dalam target sebelum
  dan sesudah kompilasi.
