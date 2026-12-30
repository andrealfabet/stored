package io.github.andrealfabet.stored.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.nio.CharBuffer

/** Argon2id cost parameters, stored next to the PIN blob in keys.json (design.md ADR-1). */
data class Argon2Params(
    val memoryKiB: Int,
    val iterations: Int,
    val parallelism: Int = 1,
) {
    init {
        require(parallelism in 1..MAX_PARALLELISM) { "parallelism must be 1..$MAX_PARALLELISM" }
        require(memoryKiB >= MIN_MEMORY_KIB_PER_LANE * parallelism) {
            "memory must be at least $MIN_MEMORY_KIB_PER_LANE KiB per lane"
        }
        require(iterations >= 1) { "iterations must be at least 1" }
    }

    companion object {
        private const val MAX_PARALLELISM = 0xFFFFFF
        private const val MIN_MEMORY_KIB_PER_LANE = 8
    }
}

/** Optional RFC 9106 inputs K (secret) and X (associated data). Stored does not use them; the KAT does. */
internal class Argon2Extras(
    val secret: ByteArray,
    val additional: ByteArray,
)

/**
 * Argon2id (RFC 9106) via Bouncy Castle's [Argon2BytesGenerator] (REQ-5.5).
 * The PIN input is wiped after use; the caller owns and wipes the returned key.
 */
class Argon2idKdf {
    /** Derives [outputBytes] from a PIN. [pin] and its UTF-8 encoding are zeroed before returning. */
    fun derive(
        pin: CharArray,
        salt: ByteArray,
        params: Argon2Params,
        outputBytes: Int = KEY_BYTES,
    ): ByteArray {
        val encoded = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(pin))
        val bytes = ByteArray(encoded.remaining())
        encoded.get(bytes)
        if (encoded.hasArray()) encoded.array().fill(0)
        pin.fill('\u0000')
        return derive(bytes, salt, params, outputBytes)
    }

    /** Derives [outputBytes] from [password]. [password] is zeroed before returning. */
    fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: Argon2Params,
        outputBytes: Int = KEY_BYTES,
    ): ByteArray = derive(password, salt, params, outputBytes, extras = null)

    /** Full RFC 9106 input set; [extras] exists for the known-answer test. */
    internal fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: Argon2Params,
        outputBytes: Int,
        extras: Argon2Extras?,
    ): ByteArray {
        try {
            require(salt.size >= MIN_SALT_BYTES) { "salt must be at least $MIN_SALT_BYTES bytes" }
            require(outputBytes >= MIN_OUTPUT_BYTES) { "output must be at least $MIN_OUTPUT_BYTES bytes" }
            val builder =
                Argon2Parameters
                    .Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withSalt(salt)
                    .withMemoryAsKB(params.memoryKiB)
                    .withIterations(params.iterations)
                    .withParallelism(params.parallelism)
            extras?.let { builder.withSecret(it.secret).withAdditional(it.additional) }
            val parameters = builder.build()
            val out = ByteArray(outputBytes)
            try {
                Argon2BytesGenerator().apply { init(parameters) }.generateBytes(password, out)
            } finally {
                parameters.clear()
            }
            return out
        } finally {
            password.fill(0)
        }
    }

    companion object {
        const val KEY_BYTES = 32
        const val SALT_BYTES = 16
        private const val MIN_SALT_BYTES = 8
        private const val MIN_OUTPUT_BYTES = 4
    }
}
