package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.PasswordState
import io.github.andrealfabet.stored.data.VersionInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** A field the history marks as changed (REQ-23.2). */
enum class HistoryField { Title, Url, Username, Password }

/** Old and new value of a non-secret field (REQ-23.4); null means empty, shown as "(kosong)". */
data class FieldDiff(
    val field: HistoryField,
    val old: String?,
    val new: String?,
)

/**
 * One card of the history (spec 3 design.md section 6). Holds no password: only whether it changed.
 * [diffs] never contains [HistoryField.Password] (REQ-23.5).
 */
data class HistoryItem(
    val versionNo: Int,
    val at: Long,
    val current: Boolean,
    /** Version 1: "Dibuat". */
    val created: Boolean,
    val changes: Set<HistoryField>,
    val diffs: List<FieldDiff>,
    /** Written by Pulihkan from this version number (REQ-23.3). */
    val restoredFrom: Int?,
    /** Its password failed authentication (REQ-23.7). */
    val unreadable: Boolean,
) {
    /** "Pulihkan" is offered on every version but the current one, unless it cannot be read (REQ-24.1, REQ-23.7). */
    val canRestore: Boolean get() = !current && !unreadable
}

/** What the history screen shows: the entry's current title and its cards, newest first. */
data class EntryHistory(
    val title: String,
    val items: List<HistoryItem>,
)

/** `change_note` written by Pulihkan (ADR-21): `restored:<version number>`. */
const val RESTORED_NOTE_PREFIX = "restored:"

fun restoredNote(versionNo: Int) = "$RESTORED_NOTE_PREFIX$versionNo"

/**
 * The history of one entry, newest first (REQ-23), recomputed whenever a version is written. The password
 * comparison runs on [compute], off the main thread (REQ-25.2); no password leaves the repository.
 * Emits null when the entry has no versions to show: it never existed, or it was deleted (REQ-22.5).
 */
class ReadHistory(
    private val store: EntryVersions,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) {
    operator fun invoke(entryId: String): Flow<EntryHistory?> =
        store.observeVersions(entryId).map { versions ->
            val newest = versions.firstOrNull() ?: return@map null
            withContext(compute) {
                EntryHistory(newest.fields.title, historyItems(versions, store.passwordChanges(entryId)))
            }
        }
}

/**
 * Builds the cards from [versions] (newest first) and [passwords] (by version number). Each version is compared
 * with the one just older than it; version 1 is "Dibuat".
 */
fun historyItems(
    versions: List<VersionInfo>,
    passwords: Map<Int, PasswordState>,
): List<HistoryItem> =
    versions.mapIndexed { index, version ->
        val older = versions.getOrNull(index + 1)
        val created = version.versionNo == 1
        val diffs = if (created || older == null) emptyList() else fieldDiffs(older, version)
        val changes = diffs.map { it.field }.toMutableSet()
        if (!created && passwords[version.versionNo] == PasswordState.Changed) changes += HistoryField.Password
        HistoryItem(
            versionNo = version.versionNo,
            at = version.createdAt,
            current = index == 0,
            created = created,
            changes = changes,
            diffs = diffs,
            restoredFrom = restoredFrom(version.changeNote),
            unreadable = passwords[version.versionNo] == PasswordState.Unreadable,
        )
    }

private fun fieldDiffs(
    older: VersionInfo,
    newer: VersionInfo,
): List<FieldDiff> =
    listOfNotNull(
        diff(HistoryField.Title, older.fields.title, newer.fields.title),
        diff(HistoryField.Url, older.fields.url, newer.fields.url),
        diff(HistoryField.Username, older.fields.username, newer.fields.username),
    )

private fun diff(
    field: HistoryField,
    old: String?,
    new: String?,
): FieldDiff? = if (old == new) null else FieldDiff(field, old, new)

/** The version number in `restored:N`; any other note, or a malformed one, is ignored (ADR-21). */
fun restoredFrom(changeNote: String?): Int? =
    changeNote
        ?.takeIf { it.startsWith(RESTORED_NOTE_PREFIX) }
        ?.removePrefix(RESTORED_NOTE_PREFIX)
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
