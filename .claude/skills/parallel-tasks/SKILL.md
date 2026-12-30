---
name: parallel-tasks
description: Run the unchecked tasks of an approved Stored spec (.kiro/specs/<spec>/tasks.md) faster by splitting them into waves, running independent tasks in parallel (at most 3 Opus subagents, each medium or high effort, each in its own git worktree) and dependent tasks in order, while keeping the Kiro SDD rules (tests per task, report, approval before commit, tick in the task's own commit). Use when the user asks to implement the remaining tasks of a ticket/spec, says "kerjakan task paralel", or invokes /parallel-tasks [spec] [ticket].
---

# parallel-tasks

Stored follows Kiro's Spec-Driven Development (SDD), run by Claude Code. This skill keeps every SDD rule and
changes only one thing: tasks that do not depend on each other may be implemented at the same time by subagents
instead of strictly one after another. The user approved this exception to "Kerjakan berurutan" in tasks.md and
CLAUDE.md. Everything else in `.kiro/steering/` and CLAUDE.md still applies.

Arguments: `[spec] [ticket]`, e.g. `/parallel-tasks backup-restore STR-29`. If missing, take the spec and ticket
from the current branch name (`feature/STR-<n>-*`) and the tasks.md group with that ticket.

## 0. Preconditions (stop and tell the user if one fails)

- The spec's `tasks.md` says `Status: **disetujui**`. No production code for unapproved tasks.
- The current branch is the group's feature branch. Never work on `main`, `develop` or `release/*`.
- The working tree is clean. Worktrees start from `HEAD`, so uncommitted work would be invisible to subagents and
  could clash. If it is dirty, finish, report and get approval to commit that work first (normal SDD flow).
- Read before planning: the whole `tasks.md` (its "Aturan" section is binding for every task), the related
  sections of `design.md` and `requirements.md`, and all four steering files (`product.md`, `tech.md`,
  `security.md`, `git-workflow.md`, all `inclusion: always`). Subagents get the same reading list (step 4).

## 1. Build the dependency graph

Scope: unchecked `[ ]` tasks of the current ticket group only. Never mix ticket groups (one ticket = one branch
= one PR). For each task write down, from the task text and design.md:

- **creates**: new types, functions, files, routes, DB columns.
- **uses**: things from other tasks it calls or extends.
- **edits**: existing files it will change.

Task B **depends on** task A when any of these is true:

1. B uses something A creates (e.g. a screen that calls a use case from an earlier task).
2. Both change the same existing class or function body.
3. Both touch a hotspot file in a non-additive way (see list). Pure additions (a new string, a new Hilt
   `@Provides`, a new route) do not count; the merge step handles those.
4. Either changes the Room schema / DB version, or `gradle/libs.versions.toml` / `app/build.gradle.kts` /
   `config/detekt/detekt.yml`. Such a task runs alone in its wave.
5. The task text says it needs another task's result, or you are unsure. When in doubt, make it sequential.

Hotspot files in this repo: `di/VaultModule.kt`, `security/SessionManager.kt`, `security/AutoLockObserver.kt`,
navigation/`StoredRoot`, `res/values/strings.xml`, `data/StoredDatabase.kt` and DAOs, fakes in `src/sharedTest`,
`gradle/libs.versions.toml`, `app/build.gradle.kts`.

Then cut the tasks into **waves** (topological levels): a wave holds tasks whose dependencies are all in earlier
waves, at most 3 per wave. If a level has more than 3, split it, keeping tasks.md order.

Example (backup-restore, STR-29): 29.1 `ExportBackup` and 29.2 `matchesPin` + auto-lock pause share no files and
neither uses the other, so wave 1 = {29.1, 29.2}. 29.3 (backup screen) uses `ExportBackup`, `matchesPin` and
`allowExternalActivity`, so wave 2 = {29.3}.

## 2. Pick effort per task (model is always Opus)

Every subagent runs with `model: "opus"`. Choose `effort` per task:

- **high**: anything in `crypto/` or `security/`, key or secret handling and wiping, Keystore/biometric, Room
  schema or migration, SQLCipher, transactions, coroutine cancellation or concurrency, backup file format, a task
  whose design.md section has open choices, or any task you are not sure about.
- **medium**: UI screens and ViewModels that follow an existing pattern, DAO queries without schema change,
  small pure functions, test-only or docs/perf-measurement tasks.

## 3. Show the plan, then wait

Show the user one short table: wave, task ID, title, effort, depends on, and one line why it is parallel or
sequential. Ask once whether to run it. Do not spawn agents before the user says yes. A wave with a single task
is done by you in the main thread (normal SDD flow, no subagent).

## 4. Run a wave

Spawn all agents of the wave in **one message** (so they run concurrently), each with:

- `subagent_type: "general-purpose"`, `model: "opus"`, `effort: "medium"` or `"high"` from step 2,
- `isolation: "worktree"`,
- a prompt built from the template below.

While agents run, do not edit the same files yourself. Wait for every agent of the wave before step 5.

### Subagent prompt template

```
You are implementing ONE task of the Stored Android app (Kotlin, Compose, Hilt, Room + SQLCipher), following the
project's Kiro SDD rules. You are in your own git worktree; other agents work on other tasks in parallel.

Task <ID> from .kiro/specs/<spec>/tasks.md:
<paste the full task text, including REQ IDs>

RULES ARE BINDING. Before writing any code, read in full and follow:
- CLAUDE.md
- ALL steering files (each is `inclusion: always`, written in Indonesian): .kiro/steering/product.md,
  .kiro/steering/tech.md, .kiro/steering/security.md, .kiro/steering/git-workflow.md
- .kiro/specs/<spec>/tasks.md: the "Aturan" section (rules and the definition of done for every task)
- .kiro/specs/<spec>/requirements.md: <REQ IDs> (every EARS acceptance criterion must be covered by a test)
- .kiro/specs/<spec>/design.md: sections <list> and the ADRs <ADR IDs>
Where these sources and this prompt disagree, the steering and spec win: stop and report the conflict instead
of choosing. Never deviate silently. If a rule cannot be met on Android, stop and propose an alternative.

Rules most often broken, check them yourself:
- UI text in Indonesian, exactly as written in the spec/design; code, identifiers and comments in English.
- No banned libraries or imports (android.util.Log, raw Dialog/Popup/AlertDialog/ModalBottomSheet outside
  ui/designsystem/secure/, security-crypto, old SQLCipher, anything networked); no INTERNET permission.
- PINs/passwords/keys as CharArray/ByteArray, wiped with fill(0); no passwords in list UiState; no secrets or
  entry titles in logs, toasts or notifications; password fields not readable by accessibility.
- New screens: TalkBack labels, 48 dp targets, secure dialog wrappers, filterTouchesWhenObscured where the spec
  asks for it.
- No fallbackToDestructiveMigration; any schema change needs a migration and a MigrationTest.
- No new library or version without checking the latest stable release (stop and report instead).

Setup: copy local.properties from <main repo absolute path>/local.properties into the worktree root (it is not
committed). JAVA_HOME must point to JDK 17+ (e.g. C:\Program Files\Java\jdk-21.0.10).

Scope: implement only this task and the tests it lists. Other tasks run in parallel; do NOT touch:
<files other agents of this wave own>. Do NOT edit tasks.md (the main session ticks it).
Follow the secrets conventions (CharArray/ByteArray wiped with fill(0), no secrets or titles in logs, secure dialog
wrappers only). If the steering cannot be satisfied, stop and explain instead of deviating.

Verify: ./gradlew ktlintFormat, then ./gradlew testDebugUnitTest --tests "<the task's test classes>" ktlintCheck detekt
Do NOT run connected/instrumented tests (one shared phone; the main session runs them).

Do NOT commit, push or create branches. When done: run `git add -A` then
`git diff --cached --binary > "<scratchpad>/task-<ID>.patch"`.

Final report: files changed, tests added and their result (quote failures exactly), anything left undone, any
design decision you had to make, and the patch path. Add a compliance checklist: one line per item of the
tasks.md definition of done and per REQ acceptance criterion, each marked met / not met / not applicable with
the test or file that proves it, plus every steering rule you could not meet and why.
```

The prompt must name the spec, REQ IDs, design sections and ADRs of that task (from tasks.md and the
traceability table). Never shorten the RULES block to save tokens.

## 5. Integrate and verify (main thread)

1. Read each agent's report. A failed or incomplete task does not get merged; report it and handle it
   sequentially later.
2. Apply the patches to the feature branch in tasks.md order: `git apply --3way "<patch>"`. Resolve additive
   conflicts (strings, DI bindings, routes) yourself. A real logic conflict means the graph was wrong: stop, tell
   the user, and redo the later task sequentially.
3. Rule compliance gate. The subagent's checklist is a claim, not proof: check the combined diff yourself
   against all four steering files, the tasks.md "Aturan" definition of done, and each REQ acceptance criterion
   of the task. At minimum grep the diff for banned imports, `Log.`, `fallbackToDestructiveMigration`,
   `String` used for passwords/PINs, English UI text, and new dependencies. Any violation is fixed before
   integration finishes (by you, or sent back to the same agent with SendMessage). Never report a task as done
   with a known rule violation; if a rule cannot be met, tell the user and wait.
4. Run `./gradlew check assembleDebug`. Run instrumented tests the tasks require on the phone, one run at a time,
   detached with the freeze watchdog (see memory "phone freezes tests").
5. Clean up the worktrees the agents left behind once their patches are applied.

## 6. Report and commit (SDD rules unchanged)

Report per task: what was done, tests and results, REQ IDs covered. Then ask for approval to commit. One commit
per task, Conventional Commits with the ticket key (`feat(STR-29): ... (task 29.2)`), and the task's `[ ]` ->
`[x]` tick in tasks.md inside that same commit. To split the combined working tree into per-task commits, stage
each task's own changes (`git apply --cached "<patch>"` on a clean index, or `git add` its files) plus its
tasks.md tick, commit, then the next task. Never push or open a PR without separate approval.

Then continue with the next wave (back to step 4) only after the user approves the commits of this wave.
