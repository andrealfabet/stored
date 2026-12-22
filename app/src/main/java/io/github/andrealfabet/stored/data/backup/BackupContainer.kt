package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.crypto.AesGcm
import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.Argon2idKdf
import io.github.andrealfabet.stored.crypto.SealedBox
import java.security.SecureRandom
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * A `.stored` file: [BackupHeader] followed by AES-256-GCM over the Deflate-compressed payload, with the whole
 * header as AAD (REQ-27.2, spec 4 design.md section 4). Works on bytes only; reading and writing files and the
 * payload codec live elsewhere.
 *
 * Every intermediate buffer that holds payload bytes, compressed or not, is filled with zeros once used. The
 * caller owns and wipes the payload, the key and what [open] returns.
 */
class BackupContainer(
    private val random: SecureRandom = SecureRandom(),
    private val gcm: AesGcm = AesGcm(random),
    private val kdf: Argon2idKdf = Argon2idKdf(),
    private val maxPayloadBytes: Int = MAX_PAYLOAD_BYTES,
) {
    /** A header with a fresh salt and nonce (REQ-27.4); [params] null makes a snapshot header. */
    fun newHeader(params: Argon2Params?): BackupHeader =
        BackupHeader(
            kdf = if (params == null) BackupKdf.VaultKey else BackupKdf.Argon2id,
            params = params,
            salt = ByteArray(Argon2idKdf.SALT_BYTES).also(random::nextBytes),
            nonce = ByteArray(AesGcm.NONCE_BYTES).also(random::nextBytes),
        )

    /** Argon2id(password, salt) with the header's costs. [password] is wiped. */
    fun passwordKey(
        password: CharArray,
        header: BackupHeader,
    ): ByteArray {
        val params = requireNotNull(header.params) { "not a password-protected header" }
        return kdf.derive(password, header.salt, params)
    }

    /** The whole file: header bytes then the sealed, compressed [payload]. [payload] is not changed. */
    fun seal(
        payload: ByteArray,
        header: BackupHeader,
        key: ByteArray,
    ): ByteArray {
        val headerBytes = header.encode()
        val compressed = deflate(payload)
        try {
            val box = gcm.seal(key, compressed, headerBytes, header.nonce)
            return headerBytes + box.ciphertext
        } finally {
            compressed.fill(0)
        }
    }

    /**
     * Opens a whole file and returns the payload bytes. Throws [io.github.andrealfabet.stored.crypto.AuthenticationFailedException]
     * for a wrong key or any changed byte (REQ-27.8, REQ-28.5), and [InvalidPayloadException] when the header is
     * not a readable v1 header or the payload does not inflate within the limit.
     */
    fun open(
        file: ByteArray,
        key: ByteArray,
    ): ByteArray {
        val header = (BackupHeader.read(file, file.size.toLong()) as? HeaderRead.Ok)?.header
        header ?: throw InvalidPayloadException("header")
        val aad = file.copyOfRange(0, BackupHeader.SIZE)
        val body = file.copyOfRange(BackupHeader.SIZE, file.size)
        val compressed = gcm.open(key, SealedBox(header.nonce, body), aad)
        try {
            return inflate(compressed)
        } finally {
            compressed.fill(0)
        }
    }

    private fun deflate(payload: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        val out = WipingBuffer(payload.size / 2 + CHUNK)
        val chunk = ByteArray(CHUNK)
        try {
            deflater.setInput(payload)
            deflater.finish()
            while (!deflater.finished()) out.write(chunk, deflater.deflate(chunk))
            return out.toByteArray()
        } finally {
            deflater.end()
            chunk.fill(0)
            out.wipe()
        }
    }

    private fun inflate(compressed: ByteArray): ByteArray {
        val inflater = Inflater()
        val out = WipingBuffer(compressed.size * 2 + CHUNK)
        val chunk = ByteArray(CHUNK)
        try {
            inflater.setInput(compressed)
            while (!inflater.finished()) {
                val n = inflater.inflate(chunk)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    corrupt("truncated compressed data")
                }
                if (out.size + n > maxPayloadBytes) corrupt("payload too large")
                out.write(chunk, n)
            }
            if (inflater.remaining > 0) corrupt("bytes after compressed data")
            return out.toByteArray()
        } catch (e: DataFormatException) {
            corrupt("bad compressed data: $e")
        } finally {
            inflater.end()
            chunk.fill(0)
            out.wipe()
        }
    }

    private fun corrupt(reason: String): Nothing = throw InvalidPayloadException(reason)

    companion object {
        /** Largest payload an inflated file may have (spec 4 design.md section 4). */
        const val MAX_PAYLOAD_BYTES = 256 * 1024 * 1024
        private const val CHUNK = 16 * 1024
    }
}

/** A growing byte buffer that zero-fills every array it leaves behind. */
private class WipingBuffer(
    initial: Int,
) {
    private var data = ByteArray(initial.coerceAtLeast(1))
    var size = 0
        private set

    fun write(
        bytes: ByteArray,
        length: Int,
    ) {
        if (size + length > data.size) {
            val bigger = data.copyOf(maxOf(data.size * 2, size + length))
            data.fill(0)
            data = bigger
        }
        System.arraycopy(bytes, 0, data, size, length)
        size += length
    }

    fun toByteArray(): ByteArray = data.copyOf(size)

    fun wipe() = data.fill(0)
}
