# Kiro prompts: Stored

Tempel ke chat Kiro (mode Spec, Requirements-first). Jangan taruh file ini di .kiro/steering/.

## Prompt A: kickoff (spec pertama)

Peranmu: engineer Android senior yang bekerja dengan Spec-Driven Development di Kiro.

Konteks
- Baca semua file di .kiro/steering/ (product.md, tech.md, security.md, git-workflow.md).
  Itu sumber kebenaran. Jika permintaan di chat bertentangan dengan steering, tanyakan dulu.
- Logo dan desain UI final disediakan terpisah dari artifact desain yang sudah disetujui.
  Jangan membuat desain visual sendiri. Jika desain belum tersedia, tulis UI di design.md
  sebagai struktur dan perilaku saja, tanpa warna atau gaya.
- Repo belum tersedia. Sampai pengguna memberi repo, kerjakan dokumen spec saja:
  jangan membuat proyek atau menulis kode.

Pecah proyek menjadi spec berikut, dikerjakan berurutan:
1. vault-foundation: hierarki kunci, Room + SQLCipher, setup PIN, biometrik, layar kunci,
   auto-lock, FLAG_SECURE.
2. vault-entries: daftar, cari, tambah/edit, ketuk untuk salin + clipboard, ketuk dua kali untuk popup
   lihat password, swipe kiri edit, swipe kanan hapus + undo, tekan lama multi-select hapus. Data ditulis sebagai versi sejak awal.
3. entry-history: layar riwayat versi dan pulihkan versi.
4. backup-restore: ekspor .stored terenkripsi, import sekali jalan, snapshot sebelum import.
5. hardening-release: Baseline Profile, Macrobenchmark, uji keamanan, aksesibilitas, konfigurasi rilis.

Mulai dengan spec 1 (vault-foundation), alur Requirements-first.

Tahap 1: requirements.md
- User story + acceptance criteria dalam notasi EARS (WHEN/IF/WHILE ... THE SYSTEM SHALL ...).
- ID stabil (REQ-1.1, REQ-1.2, ...) agar bisa dirujuk dari design dan tasks.
- Sertakan requirement non-fungsional dari steering yang relevan (keamanan, performa).
- Bagian "Asumsi" dan "Pertanyaan terbuka". Jangan mengisi celah dengan tebakan diam-diam.
- Berhenti dan minta review.

Tahap 2: design.md (setelah requirements disetujui)
- Arsitektur dan komponen; diagram Mermaid untuk hierarki kunci dan sequence
  (setup, unlock PIN, unlock biometrik, lock).
- Model data, skema Room, strategi migrasi.
- Keputusan teknis sebagai ADR singkat (konteks, pilihan, alasan, konsekuensi),
  termasuk parameter Argon2id dan cara kalibrasinya.
- State UI: loading, gagal, terkunci sementara, biometrik batal.
- Strategi testing yang memetakan setiap REQ ke test.
- Batasan keamanan yang tidak bisa dijamin.
- Berhenti dan minta review.

Tahap 3: tasks.md (setelah design disetujui)
- Task kecil (maksimal sekitar setengah hari kerja), berurutan, masing-masing menyebut REQ yang dipenuhi.
- Setiap task membawa test-nya sendiri; tidak ada task "tulis semua test di akhir".
- Kelompokkan task per tiket dan feature branch sesuai git-workflow.md, dengan placeholder
  kunci tiket sampai pengguna memberikannya.
- Berhenti dan minta review.

Aturan kerja
- Jangan menebak versi library atau API. Cek dokumentasi resmi terbaru dan sebutkan sumbernya di design.md.
- Jika sesuatu di steering tidak bisa dipenuhi di Android, katakan terus terang dan usulkan alternatif.
- Jangan menulis kode produksi sebelum tasks.md disetujui dan repo tersedia.
- Saat coding: satu task per langkah, jalankan test, laporkan hasil, tunggu persetujuan
  sebelum commit, push, atau PR.

## Prompt B: spec berikutnya

Spec <nomor> sebelumnya sudah disetujui. Lanjutkan ke spec <nomor>: <nama-spec> dengan alur yang sama
(requirements.md, lalu design.md, lalu tasks.md, berhenti untuk review di setiap tahap).
Rujuk keputusan dan REQ dari spec sebelumnya. Jangan mengubah keputusan yang sudah disetujui
tanpa bertanya dan menjelaskan alasannya.

## Prompt C: saat repo tersedia

Repo: https://github.com/andrealfabet/stored. Kunci tiket: STR.
1. Siapkan proyek sesuai tech.md: struktur paket, version catalog, lint, test, dan CI checks sesuai host repo.
   Commit bootstrap ini ke main adalah satu-satunya pengecualian aturan "tidak commit langsung",
   dan hanya setelah saya setujui.
2. Buat develop dari main (lewati jika sudah ada).
3. Mulai task pertama spec 1 di feature/<TICKET>-<slug> yang dibuat dari main.
4. Tunjukkan diff dan hasil test, lalu tunggu persetujuan sebelum push dan membuka PR ke develop.
