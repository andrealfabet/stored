---
inclusion: always
---
# Git workflow: Stored

## Branch dan lingkungan
| Branch          | Lingkungan | Dibuat dari | Menerima PR dari        | Diteruskan ke |
|-----------------|------------|-------------|-------------------------|---------------|
| main            | Production | -           | release/x.y             | -             |
| release/x.y     | QA         | main        | feature/* yang siap     | main          |
| develop         | Dev        | main        | feature/*               | tidak pernah  |
| feature/<KEY>-* | -          | main        | -                       | develop, release/x.y |

## Alur
1. Buat feature branch dari main terbaru: feature/<TICKET>-<slug>, contoh feature/STR-12-pin-unlock.
2. PR feature ke develop untuk diuji di Dev. develop boleh berisi pekerjaan yang belum siap.
3. Jika feature sudah siap rilis, PR feature yang sama ke release/x.y (bukan dari develop).
4. Feature yang belum siap tetap di luar release, walaupun sudah ada di develop.
5. release/x.y dibuat dari main saat siklus rilis dimulai.
6. Setelah QA lulus, PR release/x.y ke main, lalu tag vX.Y.0 di main (contoh: release/1.1 -> v1.1.0).
7. Perbaikan temuan QA dikerjakan di feature branch yang sama, lalu PR ulang ke release/x.y (dan ke develop).

## Larangan
- Tidak pernah merge develop ke release/* atau main.
- Tidak pernah commit langsung ke main, release/*, atau develop.
- Tidak pernah force push ke branch bersama.
- Agent tidak melakukan push, membuka PR, atau merge tanpa persetujuan pengguna.

## PR dan checks
- Semua perpindahan antar branch lewat PR dengan checks: build, unit test, lint (ktlint, detekt, Android Lint).
- PR ke release/x.y dan main juga menjalankan instrumented test.
- Satu PR = satu tiket. Deskripsi PR menyebut ID requirement dan task dari spec Kiro.

## Commit dan versi
- Conventional Commits dengan kunci tiket: feat(STR-12): add PIN unlock screen.
- Semantic Versioning: vMAJOR.MINOR.PATCH, tag hanya di main.
- versionName mengikuti tag; versionCode naik setiap rilis.

## Tiket
- Kunci tiket: STR. Nomor tiket diberikan pengguna; jika belum ada, tanyakan; jangan mengarang nomor tiket.
- Setiap kelompok task di tasks.md dipetakan ke satu tiket dan satu feature branch.
