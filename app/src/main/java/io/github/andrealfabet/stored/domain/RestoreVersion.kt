package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.crypto.constantTimeEquals
import io.github.andrealfabet.stored.data.EntryVersions
import kotlinx.coroutines.CancellationException

sealed interface RestoreResult {
    /** Version [from] was written again as version [newVersionNo] (REQ-24.2, REQ-24.5). */
    data class Restored(
        val from: Int,
        val newVersionNo: Int,
    ) : RestoreResult

    /** Version [versionNo] holds the same as the current one, so nothing was written (REQ-24.4). */
    data class Unchanged(
        val versionNo: Int,
    ) : RestoreResult

    /** Nothing was written: the password could not be read, the vault locked, or the entry is gone (REQ-24.6). */
    data object Failed : RestoreResult
}

/**
 * "Pulihkan" (REQ-24, ADR-21): writes version N's title, URL, username and password again as a new version, with
 * `change_note = restored:N`. The password is decrypted from version N and encrypted again for the new version
 * (new nonce, AAD of the new version id), so no ciphertext is copied (REQ-24.3). Older versions are never touched
 * (REQ-24.7). Every decrypted password is zero-filled before returning.
 */
class RestoreVersion(
    private val store: EntryVersions,
) {
    suspend operator fun invoke(
        entryId: String,
        versionNo: Int,
    ): RestoreResult =
        attemptRestore {
            val target = store.version(entryId, versionNo)
            val current = store.currentInfo(entryId)
            val password = target?.let { store.decryptVersion(entryId, versionNo) }
            when {
                target == null || current == null || password == null -> {
                    RestoreResult.Failed
                }

                else -> {
                    try {
                        if (current.fields == target.fields && sameAsCurrent(entryId, password)) {
                            RestoreResult.Unchanged(versionNo)
                        } else {
                            val written = store.newVersion(entryId, target.fields, password, restoredNote(versionNo))
                            RestoreResult.Restored(versionNo, written)
                        }
                    } finally {
                        password.fill('\u0000')
                    }
                }
            }
        }

    /** True if [password] equals the current version's. An unreadable current password counts as different. */
    @Suppress("SwallowedException") // A tampered current value only means "restore it"; never logged.
    private suspend fun sameAsCurrent(
        entryId: String,
        password: CharArray,
    ): Boolean {
        val current =
            try {
                store.decryptCurrent(entryId)
            } catch (e: AuthenticationFailedException) {
                null
            } ?: return false
        return try {
            constantTimeEquals(current, password)
        } finally {
            current.fill('\u0000')
        }
    }
}

/** Runs [block]; any failure but cancellation is [RestoreResult.Failed], with nothing written (REQ-24.6). */
private suspend fun attemptRestore(block: suspend () -> RestoreResult): RestoreResult =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
    ) {
        RestoreResult.Failed
    }
