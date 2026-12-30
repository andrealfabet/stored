# Ukur ketuk untuk salin (task 21.3)

Diukur 22 Des 2026 di branch `feature/STR-21-entry-list` untuk REQ-14.3 / REQ-NF.7: salin password dari ketukan
dalam waktu kurang dari 100 ms di perangkat kelas menengah.

## Perangkat dan build

| | |
| --- | --- |
| Perangkat | Infinix Note 50 (X6855), MediaTek MT6789 (kelas Helio G100), RAM 8 GB |
| Android | 16 (API 36) |
| Build | `benchmark`: kode release (R8, tidak debuggable), ditandatangani kunci debug, `profileable` dari shell (diganti `benchmarkRelease` di task 33.1) |
| Status kompilasi | Bawaan setelah `adb install` (profil dari library di APK), tanpa kompilasi ulang |
| Vault | Vault baru, PIN 6 digit, 1 entri (judul, username, password 16 karakter), sidik jari tidak aktif |

## Hasil

11 ketukan pada baris yang sama, jeda 2,2 detik (di luar jendela ketuk dua kali), layar tidak dikunci di antaranya.

| Pengukuran | Median | p90 | Min-maks | Target | Status |
| --- | --- | --- | --- | --- | --- |
| Jari diangkat sampai clipboard terisi (akhir `stored.copy`) | 11,0 ms | 12,7 ms | 8,6-13,5 ms | < 100 ms (REQ-14.3, REQ-NF.7) | Lulus |
| Section `stored.copy` saja (baca versi terbaru, dekripsi GCM, `ClipboardGuard`) | 10,1 ms | 11,3 ms | 7,4-11,7 ms | - | - |
| Jari diangkat sampai awal `stored.copy` (gestur sampai ViewModel) | 1,0 ms | 1,6 ms | 0,8-1,7 ms | - | - |
| Jari diangkat sampai frame berikut dengan tanda "Disalin" (`DrawFrames`) | 32,4 ms | 36,9 ms | 23,8-46,0 ms | - | - |

Salin tidak menunggu jendela ketuk dua kali (ADR-12): section dimulai sekitar 1 ms setelah event UP diterima.

## Cara mengukur

- `atrace --async_start -b 16384 -a io.github.andrealfabet.stored gfx view input`, lalu ketuk baris lewat
  `adb shell input tap` 11 kali, lalu `atrace --async_stop`.
- "Jari diangkat" adalah slice `receiveMessage(... type=MOTION)` terakhir di main thread sebelum section async
  `stored.copy` dimulai (event UP; salin dipicu di UP). Section `stored.copy` berasal dari `PerfTrace` di
  `EntryListViewModel.onTap` dan selesai setelah `ClipboardGuard.copySecret` kembali.
- "Frame berikut" adalah slice `DrawFrames` pertama di RenderThread setelah `stored.copy` selesai.
- Skrip ukur ada di luar repo (scratchpad sesi). Spec 5 menggantinya dengan Macrobenchmark (`TraceSectionMetric`
  untuk `stored.copy`).
