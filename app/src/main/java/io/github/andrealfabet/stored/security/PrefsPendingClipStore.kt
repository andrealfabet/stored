package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.data.SecurityPrefs

/** [PendingClipStore] in [SecurityPrefs], so it is erased with the vault like every other setting. */
class PrefsPendingClipStore(
    private val prefs: SecurityPrefs,
) : PendingClipStore {
    override suspend fun read(): PendingClip? {
        val s = prefs.current()
        return s.pendingClipToken?.let { PendingClip(it, s.pendingClipDeadline) }
    }

    override suspend fun write(pending: PendingClip?) {
        prefs.update { it.copy(pendingClipToken = pending?.token, pendingClipDeadline = pending?.deadline ?: 0) }
    }
}
