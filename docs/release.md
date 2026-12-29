# Rilis Stored

Panduan untuk pemilik repo (REQ-36.5). Aturan branch ada di `.kiro/steering/git-workflow.md`; keputusan teknis di
`.kiro/specs/hardening-release/design.md` bagian 7 (ADR-44 sampai ADR-46).

Bagian 1 dikerjakan sekali. Bagian 2 diulang setiap rilis.

## 1. Persiapan sekali

### 1.1 Membuat keystore

Kunci ini menentukan identitas aplikasi. Bila hilang, pembaruan tidak bisa lagi dipasang di atas versi lama, dan
pengguna harus menghapus aplikasi beserta vault-nya.

Jalankan di folder di luar repo. `keytool` meminta password; jangan menuliskannya di baris perintah.

```bash
keytool -genkeypair -v -storetype PKCS12 -keystore stored-release.p12 -alias stored \
  -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Stored"
```

- Keystore PKCS12 memakai satu password: `STORED_KEYSTORE_PASSWORD` dan `STORED_KEY_PASSWORD` berisi nilai yang sama.
- Isi `CN` ikut terbaca di setiap APK, jadi jangan menulis data pribadi yang tidak ingin dipublikasikan.
- Simpan dua salinan keystore secara offline di tempat berbeda, dan password-nya terpisah dari keystore.

### 1.2 Mencatat sidik jari sertifikat

```bash
keytool -list -v -keystore stored-release.p12 -alias stored
```

Salin nilai `SHA256:` ke satu baris tersendiri di `config/release/release-cert.sha256`, lalu commit lewat PR biasa.
Sidik jari ini bukan rahasia. Selama belum diisi, APK yang ditandatangani selalu ditolak `verifyReleaseArtifact`.

### 1.3 Environment dan secret di GitHub

1. **Settings > Environments > New environment**, beri nama `release`.
2. Aktifkan **Required reviewers** dan pilih pemilik repo. Tanpa ini, setiap tag `v*` langsung bisa memakai kunci.
3. Di **Deployment branches and tags**, pilih **Selected branches and tags** dan tambahkan aturan tag `v*`.
4. Isi **Environment secrets** (bukan repository secrets, supaya workflow lain tidak bisa membacanya):

| Secret | Isi |
| --- | --- |
| `STORED_KEYSTORE_B64` | isi keystore dalam base64 |
| `STORED_KEYSTORE_PASSWORD` | password keystore |
| `STORED_KEY_ALIAS` | `stored` |
| `STORED_KEY_PASSWORD` | sama dengan password keystore |

Base64 disalin langsung ke clipboard tanpa membuat file (PowerShell). Kosongkan clipboard sesudahnya.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\stored-release.p12")) | Set-Clipboard
```

### 1.4 Keamanan repo

Ketersediaan sebagian pengaturan bergantung pada jenis repo dan paket GitHub.

- **Settings > Rules > Rulesets**: lindungi `main`, `develop`, dan `release/*` (wajib PR, wajib checks lulus, tolak
  force push dan penghapusan), serta tag `v*` (hanya pemilik repo yang boleh membuat, mengubah, atau menghapus).
- **Settings > Advanced Security**: aktifkan Dependency graph, Dependabot alerts, Secret scanning, dan Push protection.
- **Settings > Actions > General**: `Workflow permissions` = **Read repository contents**.

## 2. Setiap rilis

Contoh di bawah memakai versi 1.0.0.

### 2.1 Branch rilis

1. Buat `release/1.0` dari `main` terbaru.
2. Buka PR dari setiap feature branch yang siap ke `release/1.0`. Jangan pernah merge `develop` ke `release/*`.
3. CI pada PR itu membangun versi `1.0.0` dan menjalankan semua checks, termasuk instrumented test di API 29 dan 36.

### 2.2 QA

- [ ] CI lulus di `release/1.0`.
- [ ] Baseline Profile dibuat ulang di AVD `Pixel_10` dan di-commit tanpa suntingan (perintah di `CLAUDE.md`).
- [ ] Macrobenchmark dijalankan dan hasilnya dicatat di `docs/perf/`. Angka emulator tidak membuktikan target di HP;
      cold start dan scroll diukur manual di perangkat acuan.
- [ ] Daftar periksa TalkBack di `docs/accessibility-audit.md` diulang untuk layar yang berubah.
- [ ] Di perangkat acuan, daftarkan sidik jari **baru**: Stored menolak sidik jari, meminta PIN, dan PIN tetap bekerja
      (`docs/security-audit.md`, T4).
- [ ] Temuan terbuka di `docs/security-audit.md` ditinjau.
- [ ] Versi SQLite di dalam SQLCipher dicocokkan dengan daftar CVE SQLite (bagian 6).
- [ ] Advisory diperiksa manual untuk [Gradle](https://github.com/gradle/gradle/security/advisories) dan Android Gradle
      Plugin ([catatan rilis](https://developer.android.com/build/releases/gradle-plugin)).
- [ ] Bila ada dependensi yang berubah, metadata verifikasi diperbarui (bagian 5) dan perubahannya ditinjau.

Perbaikan temuan QA dikerjakan di feature branch asalnya, lalu PR ulang ke `release/1.0` dan ke `develop`.

### 2.3 Merge dan tag

1. Buka PR `release/1.0` ke `main`, tunggu checks lulus, lalu merge.
2. Beri tag pada commit di `main`:

```bash
git fetch origin
git tag -a v1.0.0 origin/main -m "Stored 1.0.0"
git push origin v1.0.0
```

Bentuk tag harus `vX.Y.Z` dengan `Y` dan `Z` di bawah 100. `versionCode` = `X*10000 + Y*100 + Z`, jadi `1.0.0`
menjadi `10000`.

### 2.4 Workflow rilis

Tag memicu `.github/workflows/release.yml`:

1. `verify-tag` menolak tag yang bentuknya salah atau commit-nya tidak ada di `main`.
2. Job `release` menunggu persetujuan. Periksa tag dan commit-nya, lalu **Review deployments > Approve**.
3. Job itu menjalankan checks, membangun APK yang ditandatangani, memeriksanya, lalu membuat GitHub Release **draf**
   berisi `stored-1.0.0.apk`, `stored-1.0.0.apk.sha256`, dan `mapping-1.0.0.txt`.

### 2.5 Memeriksa lalu menerbitkan

Unduh ketiga file dari draf, lalu:

```bash
sha256sum -c stored-1.0.0.apk.sha256
apksigner verify --verbose --print-certs stored-1.0.0.apk
```

- [ ] Checksum cocok.
- [ ] `certificate SHA-256 digest` sama dengan `config/release/release-cert.sha256`.
- [ ] APK terpasang di perangkat acuan, dan bila ada versi rilis sebelumnya, terpasang di atasnya tanpa kehilangan vault.
- [ ] Pengaturan > Tentang Stored menampilkan `Versi 1.0.0 (10000)`.

Bila semua sesuai, tekan **Publish release**. Simpan `mapping-1.0.0.txt`: file itu diperlukan untuk membaca stack trace
versi ini. Salinan di artifact workflow terhapus setelah 90 hari.

## 3. Bila gagal

| Gejala | Penyebab dan tindakan |
| --- | --- |
| `Tag ... is not vX.Y.Z` | Bentuk tag salah. Hapus tag itu, lalu buat yang benar. |
| `The commit of tag ... is not on main` | Tag dibuat sebelum merge atau di branch lain. Hapus tag, merge ke `main`, buat ulang. |
| `Missing secrets in environment 'release'` | Secret yang disebut belum diisi (bagian 1.3). |
| `release-cert.sha256 has no fingerprint` | Bagian 1.2 belum dikerjakan di `main`. |
| `The signer ... is not the release key` | Secret berisi keystore yang salah. Jangan mengganti sidik jari untuk meloloskannya. |

Jangan memindahkan tag versi yang sudah diterbitkan. Perbaikan setelah terbit memakai versi patch baru.

## 4. Membangun rilis di mesin sendiri

Isi `STORED_KEYSTORE_FILE` (path absolut di luar repo), `STORED_KEYSTORE_PASSWORD`, `STORED_KEY_ALIAS`, dan
`STORED_KEY_PASSWORD` di `~/.gradle/gradle.properties`, lalu:

```bash
./gradlew verifyReleaseArtifact -Pstored.version=1.0.0 -Pstored.requireReleaseSignature=true
```

Tanpa keempat nilai itu, APK release tetap bisa dibangun tanpa tanda tangan untuk diperiksa, tetapi bukan artefak rilis.

## 5. Memperbarui verifikasi dependensi

Setiap artefak yang diunduh Gradle dicocokkan dengan SHA-256 dan, bila ditandatangani, dengan kunci penerbitnya di
`gradle/verification-metadata.xml` dan `gradle/verification-keyring.keys` (REQ-34.9). Setelah menaikkan versi library,
plugin, atau Gradle, jalankan dua perintah ini berurutan. Perintah pertama mencatat SHA-256 semua artefak; tanpa itu,
artefak bertanda tangan hanya dicatat tanda tangannya.

```bash
T="check assembleDebug assembleDebugAndroidTest :buildSrc:check assembleRelease verifyReleaseArtifact :benchmark:assemble dependencyCheckAggregate --no-parallel"
./gradlew --write-verification-metadata sha256 $T --no-configuration-cache
./gradlew --write-verification-metadata pgp,sha256 --export-keys $T --no-configuration-cache
```

- Bila ada penerbit baru, hapus dulu baris `<key-servers enabled="false"/>` supaya kuncinya bisa diunduh. Sesudahnya
  tambahkan lagi baris itu tepat di bawah `<keyring-format>`, agar build hanya memakai kunci yang ada di repo.
- Bila versi Android Gradle Plugin berubah, `aapt2` untuk Linux ditambahkan manual karena Windows hanya mengunduh versi
  Windows. Ambil checksum-nya dari
  `https://dl.google.com/dl/android/maven2/com/android/tools/build/aapt2/<versi>/aapt2-<versi>-linux.jar.sha256`.
- Job CodeQL memakai Kotlin lain (`CODEQL_KOTLIN` di `security.yml`), dan artefaknya juga harus terdaftar. Ubah sementara
  `kotlin` di `gradle/libs.versions.toml` ke versi itu, jalankan kedua perintah dengan `assembleDebug` saja, lalu
  kembalikan.
- Tinjau diff-nya: hanya library yang memang dinaikkan yang boleh berubah. Checksum yang berubah pada versi yang sama
  berarti artefaknya diganti; jangan diterima sebelum penyebabnya jelas. Hapus entri versi lama.
- Bila versi Gradle berubah, perbarui juga `distributionSha256Sum` dari https://gradle.org/release-checksums/.

## 6. Pemindaian kerentanan

`.github/workflows/security.yml` memindai library dan plugin Gradle di setiap PR, push ke branch utama, dan setiap Senin
(REQ-34.8). Repository secret `NVD_API_KEY` wajib ada (gratis, https://nvd.nist.gov/developers/request-an-api-key).

Menjalankan sendiri, dengan `NVD_API_KEY` sebagai variabel lingkungan; tanpa kunci, unduhan pertama sekitar setengah jam:

```bash
./gradlew dependencyCheckAggregate --no-parallel --no-configuration-cache
```

Laporannya di `build/reports/dependency-check/`. Bila ada temuan:

1. Naikkan versi library atau plugin yang membawanya, lalu ikuti bagian 5.
2. Bila belum ada versi perbaikan, atau alat ini salah mengenali library, tambahkan entri di
   `config/security/dependency-check-suppressions.xml` dengan alasan dan tanggal `until`. Setiap entri
   perlu persetujuan pemilik repo.
3. Entri yang temuannya sudah hilang membuat pemindaian gagal, jadi hapus entri itu.

Pemindai tidak bisa melihat mesin SQLite di dalam SQLCipher. Karena itu, sebelum setiap rilis dan setiap kali SQLCipher naik
versi, cari versi SQLite-nya di catatan rilis SQLCipher, lalu cocokkan dengan https://www.sqlite.org/cves.html. SQLCipher
4.22.0 memuat SQLite 3.55.0.
