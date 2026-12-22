package io.github.andrealfabet.stored.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HKDF-SHA256 (RFC 5869) on javax HMAC, so it runs in JVM unit tests.
 * Derives dbKey and fieldKey from the vault key with distinct [info] labels (design.md section 3, REQ-5.6).
 */
object Hkdf {
    const val HASH_BYTES = 32
    const val MAX_OUTPUT_BYTES = 255 * HASH_BYTES

    /** Label for the SQLCipher raw key. */
    const val INFO_DB_KEY = "stored/db/v1"

    /** Label for the password-column key (spec 2). */
    const val INFO_FIELD_KEY = "stored/field/v1"

    /** Label for the key of the pre-import snapshot (spec 4 ADR-27). */
    const val INFO_SNAPSHOT_KEY = "stored/snapshot/v1"

    private const val ALGORITHM = "HmacSHA256"

    /** Extract-then-expand. The intermediate PRK is wiped before returning. */
    fun derive(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray {
        val prk = extract(salt, ikm)
        try {
            return expand(prk, info, length)
        } finally {
            prk.fill(0)
        }
    }

    /** Derives a 32-byte key from [ikm] with an empty salt and a UTF-8 [label]. */
    fun deriveKey(
        ikm: ByteArray,
        label: String,
    ): ByteArray = derive(ikm, ByteArray(0), label.toByteArray(Charsets.UTF_8), HASH_BYTES)

    /** RFC 5869 section 2.2. An empty salt means HashLen zero bytes. */
    fun extract(
        salt: ByteArray,
        ikm: ByteArray,
    ): ByteArray {
        val key = if (salt.isEmpty()) ByteArray(HASH_BYTES) else salt
        return mac(key).doFinal(ikm)
    }

    /** RFC 5869 section 2.3. */
    fun expand(
        prk: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray {
        require(prk.size >= HASH_BYTES) { "PRK must be at least $HASH_BYTES bytes" }
        require(length in 1..MAX_OUTPUT_BYTES) { "Output length must be 1..$MAX_OUTPUT_BYTES" }
        val mac = mac(prk)
        val okm = ByteArray(length)
        var block = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.update(block)
            mac.update(info)
            mac.update(counter.toByte())
            val next = mac.doFinal()
            block.fill(0)
            block = next
            val n = minOf(block.size, length - offset)
            System.arraycopy(block, 0, okm, offset, n)
            offset += n
            counter++
        }
        block.fill(0)
        return okm
    }

    private fun mac(key: ByteArray): Mac = Mac.getInstance(ALGORITHM).apply { init(SecretKeySpec(key, ALGORITHM)) }
}
