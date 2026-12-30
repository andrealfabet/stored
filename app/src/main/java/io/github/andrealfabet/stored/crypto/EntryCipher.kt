package io.github.andrealfabet.stored.crypto

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Encrypts the password of one entry version under fieldKey (spec 2 design.md section 3, REQ-20.1).
 *
 * AES-256-GCM with a fresh 96-bit nonce per value. The AAD binds the ciphertext to its row:
 * `"stored/entry/v1" | 0x00 | entryId | 0x00 | versionId`, so a ciphertext copied to another entry or version
 * fails authentication (REQ-20.2). Passwords go in and come out as [CharArray]; every intermediate byte or char
 * buffer is zero-filled before it is released (REQ-20.8). The caller owns and wipes the key and the returned chars.
 */
class EntryCipher(
    private val gcm: AesGcm = AesGcm(),
) {
    fun seal(
        fieldKey: ByteArray,
        entryId: String,
        versionId: String,
        password: CharArray,
    ): SealedBox {
        val aad = aad(entryId, versionId)
        return withUtf8(password) { bytes -> gcm.seal(fieldKey, bytes, aad) }
    }

    /** Returns the password, or throws [AuthenticationFailedException] for a tampered or moved ciphertext. */
    fun open(
        fieldKey: ByteArray,
        entryId: String,
        versionId: String,
        box: SealedBox,
    ): CharArray = decodeAndWipe(gcm.open(fieldKey, box, aad(entryId, versionId)))

    companion object {
        const val AAD_LABEL = "stored/entry/v1"
        private const val SEPARATOR: Byte = 0

        internal fun aad(
            entryId: String,
            versionId: String,
        ): ByteArray {
            require(entryId.isNotEmpty() && versionId.isNotEmpty()) { "Ids must not be empty" }
            require('\u0000' !in entryId && '\u0000' !in versionId) { "Ids must not contain NUL" }
            val parts = listOf(AAD_LABEL, entryId, versionId).map { it.toByteArray(StandardCharsets.UTF_8) }
            val out = ByteBuffer.allocate(parts.sumOf { it.size } + parts.size - 1)
            parts.forEachIndexed { i, part ->
                if (i > 0) out.put(SEPARATOR)
                out.put(part)
            }
            return out.array()
        }

        /**
         * Encodes [chars] as UTF-8 without a String, hands the exact bytes to [block], then zero-fills them.
         * Malformed input (a lone surrogate) is rejected rather than silently replaced.
         */
        internal fun <T> withUtf8(
            chars: CharArray,
            block: (ByteArray) -> T,
        ): T {
            val encoder =
                StandardCharsets.UTF_8
                    .newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
            val buffer =
                try {
                    encoder.encode(CharBuffer.wrap(chars))
                } catch (e: CharacterCodingException) {
                    throw IllegalArgumentException("Password is not valid UTF-16", e)
                }
            val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
            buffer.array().fill(0)
            return try {
                block(bytes)
            } finally {
                bytes.fill(0)
            }
        }

        /** Decodes UTF-8 [bytes] into an exact-size [CharArray] and zero-fills [bytes] and the decode buffer. */
        internal fun decodeAndWipe(bytes: ByteArray): CharArray {
            val decoder =
                StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
            try {
                val buffer = decoder.decode(ByteBuffer.wrap(bytes))
                val chars = CharArray(buffer.remaining()).also { buffer.get(it) }
                buffer.array().fill('\u0000')
                return chars
            } catch (e: CharacterCodingException) {
                // Authenticated bytes that are not UTF-8 mean a broken writer; report it like any unreadable value.
                throw AuthenticationFailedException(e)
            } finally {
                bytes.fill(0)
            }
        }
    }
}
