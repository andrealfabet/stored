package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.crypto.AesGcm
import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.Argon2idKdf
import java.nio.ByteBuffer

/** How the key of a `.stored` file is made (spec 4 design.md section 4). */
enum class BackupKdf(
    val id: Int,
) {
    /** Argon2id over the backup password; the parameters are in the header. Files the user saves. */
    Argon2id(1),

    /** HKDF from the vault key; only the internal pre-import snapshot (ADR-27). */
    VaultKey(2),
}

/**
 * The 52-byte plaintext header of a `.stored` file, version 1 (security.md "Format file backup", spec 4 design.md
 * section 4). The whole header is the AAD of the body, so changing any byte, the reserved ones included, makes
 * the file fail to open. It holds nothing about the vault's content (REQ-27.5).
 *
 * [params] is set for [BackupKdf.Argon2id] and null for [BackupKdf.VaultKey], whose cost fields are written as 0.
 */
class BackupHeader(
    val kdf: BackupKdf,
    val params: Argon2Params?,
    val salt: ByteArray,
    val nonce: ByteArray,
) {
    init {
        require((kdf == BackupKdf.Argon2id) == (params != null)) { "Argon2id needs parameters, VaultKey none" }
        require(salt.size == Argon2idKdf.SALT_BYTES) { "salt must be ${Argon2idKdf.SALT_BYTES} bytes" }
        require(nonce.size == AesGcm.NONCE_BYTES) { "nonce must be ${AesGcm.NONCE_BYTES} bytes" }
    }

    fun encode(): ByteArray =
        ByteBuffer
            .allocate(SIZE)
            .put(MAGIC)
            .putShort(FORMAT_VERSION.toShort())
            .put(kdf.id.toByte())
            .putInt(params?.memoryKiB ?: 0)
            .putInt(params?.iterations ?: 0)
            .put((params?.parallelism ?: 0).toByte())
            .put(salt)
            .put(nonce)
            .put(ByteArray(RESERVED_BYTES))
            .array()

    companion object {
        const val SIZE = 52
        const val FORMAT_VERSION = 1
        const val RESERVED_BYTES = 8
        val MAGIC = byteArrayOf('S'.code.toByte(), 'T'.code.toByte(), 'R'.code.toByte(), 'D'.code.toByte())

        /** Largest file Stored opens (REQ-NF.13). */
        const val MAX_FILE_BYTES = 64L * 1024 * 1024

        /** Argon2id bounds for a file from outside, checked before any key is derived (REQ-NF.13). */
        const val MIN_MEMORY_KIB = 8L * 1024
        const val MAX_MEMORY_KIB = 1024L * 1024
        const val MAX_ITERATIONS = 32L
        const val MAX_PARALLELISM = 8

        private const val TAG_BYTES = AesGcm.TAG_BITS / Byte.SIZE_BITS

        /**
         * Reads the header at the start of a file of [fileSize] bytes, of which [bytes] holds at least the first
         * [SIZE] when the file is that long. Never derives a key.
         */
        fun read(
            bytes: ByteArray,
            fileSize: Long,
        ): HeaderRead =
            when {
                !startsWithMagic(bytes) -> HeaderRead.NotStored
                bytes.size < SIZE || fileSize < SIZE + TAG_BYTES || fileSize > MAX_FILE_BYTES -> HeaderRead.Unsafe
                else -> decode(ByteBuffer.wrap(bytes, 0, SIZE))
            }

        private fun startsWithMagic(bytes: ByteArray): Boolean =
            bytes.size >= MAGIC.size && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

        private fun decode(buffer: ByteBuffer): HeaderRead {
            buffer.position(MAGIC.size)
            val version = buffer.short.toUShort().toInt()
            val kdfId = buffer.get().toUByte().toInt()
            val memory = buffer.int.toUInt().toLong()
            val iterations = buffer.int.toUInt().toLong()
            val parallelism = buffer.get().toUByte().toInt()
            val salt = ByteArray(Argon2idKdf.SALT_BYTES).also { buffer.get(it) }
            val nonce = ByteArray(AesGcm.NONCE_BYTES).also { buffer.get(it) }
            val reserved = ByteArray(RESERVED_BYTES).also { buffer.get(it) }
            val kdf = BackupKdf.entries.firstOrNull { it.id == kdfId }
            val noCosts = memory == 0L && iterations == 0L && parallelism == 0
            return when {
                version != FORMAT_VERSION || kdf == null || reserved.any { it != 0.toByte() } -> {
                    HeaderRead.Unsupported
                }

                kdf == BackupKdf.VaultKey -> {
                    if (noCosts) HeaderRead.Ok(BackupHeader(kdf, null, salt, nonce)) else HeaderRead.Unsupported
                }

                else -> {
                    safeParams(memory, iterations, parallelism)
                        ?.let { HeaderRead.Ok(BackupHeader(kdf, it, salt, nonce)) }
                        ?: HeaderRead.Unsafe
                }
            }
        }

        private fun safeParams(
            memory: Long,
            iterations: Long,
            parallelism: Int,
        ): Argon2Params? {
            val ok =
                memory in MIN_MEMORY_KIB..MAX_MEMORY_KIB &&
                    iterations in 1..MAX_ITERATIONS &&
                    parallelism in 1..MAX_PARALLELISM
            return if (ok) Argon2Params(memory.toInt(), iterations.toInt(), parallelism) else null
        }
    }
}

/** What the first bytes of a chosen file say, before any password is asked for (REQ-28.2). */
sealed interface HeaderRead {
    data class Ok(
        val header: BackupHeader,
    ) : HeaderRead

    /** "File ini bukan backup Stored." */
    data object NotStored : HeaderRead

    /** "Versi file backup ini tidak didukung." */
    data object Unsupported : HeaderRead

    /** "File backup tidak bisa dibuka.": too large, cut short, or Argon2id costs out of bounds (REQ-NF.13). */
    data object Unsafe : HeaderRead
}
