package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.VaultLockedException

/**
 * Where a copied secret goes. The real one (ClipboardGuard, task 19.2) marks the clip sensitive and clears it
 * later. It must not keep [chars]: they are zero-filled as soon as [copySecret] returns.
 */
fun interface SecretClipboard {
    fun copySecret(chars: CharArray)
}

sealed interface CopyResult {
    data object Copied : CopyResult

    /** The entry is gone (deleted meanwhile) or the vault locked meanwhile: nothing was copied. */
    data object NotCopied : CopyResult

    /** The stored value failed authentication; the list shows "Password tidak bisa dibaca" (REQ-14.4). */
    data object ReadFailed : CopyResult
}

/** Tap to copy (REQ-14.1): decrypt the current password, hand it to the clipboard, wipe it. */
class CopyPassword(
    private val store: EntryVersions,
    private val clipboard: SecretClipboard,
) {
    @Suppress("SwallowedException") // Each failure is a result for the UI; none may log the entry (REQ-8.5).
    suspend operator fun invoke(entryId: String): CopyResult =
        try {
            store.decryptCurrent(entryId)?.let(::copyAndWipe) ?: CopyResult.NotCopied
        } catch (e: AuthenticationFailedException) {
            CopyResult.ReadFailed
        } catch (e: VaultLockedException) {
            CopyResult.NotCopied
        }

    private fun copyAndWipe(chars: CharArray): CopyResult =
        try {
            clipboard.copySecret(chars)
            CopyResult.Copied
        } finally {
            chars.fill('\u0000')
        }
}
