package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.VaultLockedException
import io.github.andrealfabet.stored.data.backup.BackupContainer
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.InvalidPayloadException
import io.github.andrealfabet.stored.data.backup.PayloadCodec
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import java.security.GeneralSecurityException

/** The snapshot is missing, or does not decrypt or decode (REQ-30.6). */
class SnapshotUnreadableException(
    cause: Throwable? = null,
) : Exception("Snapshot cannot be opened", cause)

/**
 * The pre-import snapshot as a payload (spec 4 ADR-27): sealed with the snapshot key derived from VK, stored by
 * [SnapshotStore]. [key] is [io.github.andrealfabet.stored.security.SessionManager.snapshotKeyCopy]; every copy of
 * the key and every plaintext buffer is zero-filled.
 */
class Snapshots(
    private val store: SnapshotStore,
    private val key: () -> ByteArray?,
    private val container: BackupContainer = BackupContainer(),
) {
    /** Writes [payload] as the one snapshot; [payload] is not changed. Throws [VaultLockedException] when locked. */
    fun save(payload: BackupPayload) {
        val k = key() ?: throw VaultLockedException()
        val plain = PayloadCodec.encode(payload)
        try {
            store.write(container.seal(plain, container.newHeader(null), k))
        } finally {
            plain.fill(0)
            k.fill(0)
        }
    }

    /** The snapshot's payload; the caller wipes it. Throws [SnapshotUnreadableException] or [VaultLockedException]. */
    fun open(): BackupPayload {
        val sealed = store.read() ?: unreadable(null)
        val k = key() ?: throw VaultLockedException()
        var plain: ByteArray? = null
        try {
            plain = container.open(sealed, k)
            return PayloadCodec.decode(plain)
        } catch (e: GeneralSecurityException) {
            unreadable(e)
        } catch (e: InvalidPayloadException) {
            unreadable(e)
        } finally {
            plain?.fill(0)
            k.fill(0)
        }
    }

    fun createdAt(): Long? = store.createdAt()

    private fun unreadable(cause: Throwable?): Nothing = throw SnapshotUnreadableException(cause)

    fun delete() = store.delete()
}
