# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Stored is a local-only, encrypted password vault for Android (single `:app` module, Kotlin, Compose, Hilt,
Room on SQLCipher). No account, no cloud, no `INTERNET` permission.

## Sources of truth

The rules live in `.kiro/steering/` (written in Indonesian, auto-included by Kiro but **not** by Claude Code, so
read the relevant file before working):

- `product.md`: v1 features and UX rules. UI text is Indonesian; code, identifiers, commits and branch names are English.
- `tech.md`: stack, banned libraries, package layout, data model, performance targets, required tests.
- `security.md`: threat model, key hierarchy, encryption, anti-capture, clipboard, backup file format.
- `git-workflow.md`: branches, PR flow, commit format, ticket rules.

Specs follow Kiro's Spec-Driven Development layout in `.kiro/specs/<spec>/` (`requirements.md` with stable
`REQ-x.y` IDs in EARS notation, `design.md` with ADRs, `tasks.md` with checkboxes). Specs run in order:
vault-foundation, vault-entries, entry-history, backup-restore, hardening-release. `docs/kiro-prompts.md` holds
the process prompts (Prompt A/B/C); treat them as instructions when writing a new spec.

SDD process rules:
- Write a spec in stages (requirements, design, tasks) and stop for the user's review after each stage. No
  production code before `tasks.md` is approved.
- Implement one task at a time, in order, unless the `parallel-tasks` skill (`.claude/skills/parallel-tasks/`)
  is used: it runs independent tasks of one ticket group in parallel (max 3 Opus subagents) with the same gates.
  Each task brings its own tests. Run tests, report, then wait for approval
  before commit, push or PR. Tick the task in `tasks.md` when done.
- Never guess library versions: check the latest stable release, record it in `gradle/libs.versions.toml` and cite
  the source in `design.md` section 11.
- If steering cannot be satisfied on Android, say so and propose an alternative rather than silently deviating.

## Commands

Windows (Git Bash or PowerShell; `JAVA_HOME` must point to JDK 17+, e.g. `C:\Program Files\Java\jdk-21.0.10`):

```bash
./gradlew assembleDebug                       # debug APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest                   # JVM unit tests
./gradlew testDebugUnitTest --tests "io.github.andrealfabet.stored.crypto.AesGcmTest"   # one class
./gradlew testDebugUnitTest --tests "*.AttemptLimiterTest.someMethodName"              # one method
./gradlew connectedDebugAndroidTest           # instrumented tests (needs emulator/device)
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.andrealfabet.stored.ui.StoredRootTest
./gradlew ktlintFormat                        # auto-fix formatting
./gradlew check assembleDebug                 # what CI runs: ktlint, detekt, Android Lint, unit tests, manifest + forbidden-pattern checks
./gradlew verifyReleaseNoLog                  # builds release and fails if dex calls android.util.Log
```

`local.properties` (not committed) sets `sdk.dir`. If `aapt2.exe` is blocked by IT policy, see README for the
machine-local `android.aapt2FromMavenOverride` workaround (never commit it).

CI (`.github/workflows/ci.yml`): every PR runs `check assembleDebug` and `verifyReleaseNoLog`. Instrumented tests
(emulator API 29 and 36) run only on PRs into `main` / `release/*` and on `workflow_dispatch`.

## Build-enforced rules

`app/build.gradle.kts` and `config/detekt/detekt.yml` fail the build on:
- Android Lint warnings (`warningsAsErrors`).
- Importing `android.util.Log`, Compose `Dialog`/`Popup`, Material3 `AlertDialog`/`BasicAlertDialog`/`ModalBottomSheet`
  outside `ui/designsystem/secure/`. Use `SecureDialog`, `SecureAlertDialog`, `SecurePopup`, `SecureBottomSheet`
  (each sets `SecureFlagPolicy.SecureOn`, since every dialog is its own window).
- `fallbackToDestructiveMigration` anywhere. Room schemas are exported to `app/schemas/` and committed; every
  schema change needs an explicit migration and a `MigrationTest`.
- Merged manifest (including dependencies) declaring `INTERNET`, missing backup exclusions, or exporting anything
  other than the launcher activity (`verify<Variant>MergedManifest`).

Banned dependencies (tech.md): `androidx.security:security-crypto`, `net.zetetic:android-database-sqlcipher`
(use `sqlcipher-android`), anything analytics/crash-reporting/ads/network.

## Architecture

Packages under `app/src/main/java/io/github/andrealfabet/stored/`:

- `crypto/`: pure Kotlin, JVM-testable. `KeyHierarchy` creates the 32-byte Vault Key (VK), wraps it two layers deep
  for the PIN path (AES-GCM with Argon2id(PIN) key, then an AndroidKeyStore key) and separately for the biometric
  path (auth-bound Keystore key, used via `BiometricPrompt` + `CryptoObject`), and derives `dbKey` / `fieldKey`
  with HKDF. Keystore access is behind the `KeystoreKeys` interface so JVM tests use `FakeKeystoreKeys`.
- `data/`: `KeyBlobStore` (`keys.json` in `noBackupFilesDir/vault`, atomic writes, `setupComplete` marker written
  last), `StoredDatabase` (Room + SQLCipher opened with `dbKey`, open/close controlled by the caller),
  `SecurityPrefs` (DataStore, non-secret values only), `VaultStorage` (groups the on-disk pieces for setup/wipe).
- `security/`: `SessionManager` is the only owner of VK in memory and publishes `StateFlow<SessionState>`
  (`NoVault` / `Locked` / `Unlocked`); `lock()` zero-fills key bytes and closes the DB. `AttemptLimiter`
  (persistent failure count, escalating delay on a monotonic clock, optional wipe), `AutoLockObserver`
  (process lifecycle + screen off), `BiometricGate`.
- `di/VaultModule.kt`: the whole security object graph as Hilt singletons.
- `ui/`: `MainActivity` (`FragmentActivity`, `FLAG_SECURE` before `setContent`) hosts `StoredRoot`, which picks
  onboarding / lock / vault from `SessionState`. Each branch is wrapped in `ScopedViewModels`, so when the state
  becomes `Locked` the vault branch, its back stack and its ViewModels are discarded: no vault data survives a lock.
  Consequence: a configuration change also restarts the branch. Feature screens go in `ui/<feature>/`;
  `ui/designsystem/` holds the custom theme (not the Material default), components and `PinKeypad`.
- `domain/`: use cases, filled by later specs.

Secrets handling conventions: keep PINs/passwords as `CharArray`/`ByteArray` and wipe them with `fill(0)` after use;
never put passwords in list `UiState`; decrypt the password column only when copying or showing it; no secrets or
entry titles in logs, toasts or notifications. PIN pad and destructive confirmations use `filterTouchesWhenObscured`.

## Tests

- `src/test`: JVM unit tests (crypto known-answer vectors, tamper rejection, limiter/session logic with fake clocks).
- `src/androidTest`: Room + SQLCipher, migrations, Keystore, `FLAG_SECURE` on windows, Compose UI tests.
- `src/sharedTest`: fakes and interface contracts compiled into both test source sets (`FakeKeystoreKeys`,
  `KeystoreKeysContract`, `InMemorySecurityPrefs`, `FakeBiometricGate`, `FakeMonotonicClock`, `TestVault`).
  Put new fakes here when both test kinds need them.

## Git workflow

- Branch `feature/STR-<n>-<slug>` from latest `main`; one ticket = one task group in `tasks.md` = one branch = one PR.
  Ticket numbers come from the user; never invent one.
- PR a feature into `develop` (Dev) and, when release-ready, the same feature branch into `release/x.y` (QA). Never
  merge `develop` into `release/*` or `main`. Never commit directly to `main`, `release/*` or `develop`; never
  force-push shared branches.
- Conventional Commits with ticket key: `feat(STR-12): add PIN unlock screen`. PR descriptions cite the REQ and task IDs.
- Do not push, open a PR or merge without the user's approval.
