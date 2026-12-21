package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.EntryVersions

/**
 * What the form holds when "Simpan" is pressed. [password] belongs to the caller, which wipes it when the form
 * closes (REQ-13.13); this use case reads it and never keeps it.
 */
class EntryDraft(
    val title: String,
    val url: String,
    val username: String,
    val password: CharArray,
)

sealed interface SaveResult {
    data class Created(
        val entryId: String,
    ) : SaveResult

    data class Updated(
        val versionNo: Int,
    ) : SaveResult

    /** Nothing differs from the current version, so nothing was written (REQ-13.9). */
    data object Unchanged : SaveResult
}

/**
 * Saves a draft as a new entry or as the next version of an existing one (REQ-13.7 to REQ-13.10).
 *
 * Title, URL and username are trimmed, and an empty URL or username is stored as null; the password is stored
 * exactly as typed. For an existing entry the draft is compared with the current version, password included
 * (decrypted for the comparison and wiped right after); an identical draft writes nothing.
 */
class SaveEntryVersion(
    private val store: EntryVersions,
) {
    suspend operator fun invoke(
        entryId: String?,
        draft: EntryDraft,
    ): SaveResult {
        val fields = normalise(draft)
        require(draft.password.isNotEmpty()) { "Password is required" }
        if (entryId == null) return SaveResult.Created(store.create(fields, draft.password))

        val current = checkNotNull(store.currentInfo(entryId)) { "No such entry" }
        return if (current.fields == fields && samePassword(entryId, draft.password)) {
            SaveResult.Unchanged
        } else {
            SaveResult.Updated(store.newVersion(entryId, fields, draft.password))
        }
    }

    private suspend fun samePassword(
        entryId: String,
        typed: CharArray,
    ): Boolean {
        val stored = store.decryptCurrent(entryId) ?: return false
        return try {
            constantTimeEquals(stored, typed)
        } finally {
            stored.fill('\u0000')
        }
    }

    companion object {
        /** REQ-13.10. Throws if the title is blank; the form keeps "Simpan" disabled then (REQ-13.3). */
        fun normalise(draft: EntryDraft): EntryFields {
            val title = draft.title.trim()
            require(title.isNotEmpty()) { "Title is required" }
            return EntryFields(
                title = title,
                url = draft.url.trim().ifEmpty { null },
                username = draft.username.trim().ifEmpty { null },
            )
        }

        /** Compares without stopping at the first difference, so timing says nothing about the content. */
        internal fun constantTimeEquals(
            a: CharArray,
            b: CharArray,
        ): Boolean {
            var diff = a.size xor b.size
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = if (i < a.size) a[i].code else 0
                val y = if (i < b.size) b[i].code else 0
                diff = diff or (x xor y)
            }
            return diff == 0
        }
    }
}
