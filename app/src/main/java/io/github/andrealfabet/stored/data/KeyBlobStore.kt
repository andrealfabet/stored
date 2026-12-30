package io.github.andrealfabet.stored.data

import android.content.Context
import io.github.andrealfabet.stored.crypto.AesGcm
import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.SealedBox
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/**
 * PIN path on disk. [outer] is the Keystore (`stored.pin.wrap`) seal of `innerNonce || inner`, where
 * `inner` is VK sealed with pinKey. The inner layer is never written on its own (design.md section 3).
 *
 * [length] is the number of PIN digits, the only fact about the PIN that is stored; the lock screen
 * verifies as soon as that many digits are typed (REQ-3.12, REQ-5.11, ADR-11).
 */
class PinBlob(
    val params: Argon2Params,
    val salt: ByteArray,
    val outer: SealedBox,
    val length: Int,
) {
    init {
        if (length !in MIN_LENGTH..MAX_LENGTH) {
            throw InvalidKeyBlobException("PIN length must be $MIN_LENGTH-$MAX_LENGTH")
        }
    }

    companion object {
        /** REQ-1.2. */
        const val MIN_LENGTH = 6
        const val MAX_LENGTH = 16
    }
}

/** Everything in keys.json. No vault metadata (entry count, titles) lives here (REQ-5.1). */
class KeyBlob(
    val setupComplete: Boolean,
    val pin: PinBlob,
    /** VK sealed with `stored.bio.wrap`; null when fingerprint unlock is off. */
    val bio: SealedBox? = null,
) {
    fun copy(
        setupComplete: Boolean = this.setupComplete,
        pin: PinBlob = this.pin,
        bio: SealedBox? = this.bio,
    ) = KeyBlob(setupComplete, pin, bio)
}

sealed interface KeyBlobRead {
    data object Missing : KeyBlobRead

    /** The file exists but is not a valid v1 blob. Callers treat it as an error, never as an empty vault. */
    class Corrupt(
        val cause: Throwable,
    ) : KeyBlobRead

    class Present(
        val blob: KeyBlob,
    ) : KeyBlobRead
}

/** Thrown inside parsing when the JSON is well formed but not a valid v1 blob. */
class InvalidKeyBlobException(
    message: String,
) : IllegalArgumentException(message)

/**
 * Stores [KeyBlob] as keys.json v1 in `noBackupFilesDir/vault` (design.md section 3, REQ-1.8, REQ-5.1).
 *
 * Writes are atomic: the new content goes to `keys.json.new`, is synced to disk, then renamed over
 * `keys.json` with an atomic move. A crash leaves either the old file or the new one, never a mix.
 * This is what `android.util.AtomicFile` does, written on java.nio so it also runs in JVM tests.
 */
class KeyBlobStore(
    private val directory: File,
) {
    private val file = File(directory, FILE_NAME)
    private val pending = File(directory, "$FILE_NAME.new")

    fun read(): KeyBlobRead {
        // A leftover .new file is an interrupted write; the committed file (if any) is still the truth.
        pending.delete()
        if (!file.exists()) return KeyBlobRead.Missing
        return try {
            KeyBlobRead.Present(KeyBlobJson.decode(file.readText(Charsets.UTF_8)))
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            // Bad JSON, wrong version, bad base64, wrong sizes or an IO error: report, never crash.
            KeyBlobRead.Corrupt(e)
        }
    }

    fun write(blob: KeyBlob) {
        directory.mkdirs()
        val bytes = KeyBlobJson.encode(blob).encodeToByteArray()
        try {
            FileOutputStream(pending).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            Files.move(
                pending.toPath(),
                file.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            pending.delete()
        }
    }

    /** Marks setup finished; the last step of setup (REQ-1.8). */
    fun markSetupComplete() {
        val current = read() as? KeyBlobRead.Present ?: error("No key blob to complete")
        write(current.blob.copy(setupComplete = true))
    }

    /** Deletes keys.json and any half-written copy. */
    fun wipe() {
        pending.delete()
        file.delete()
    }

    companion object {
        const val FILE_NAME = "keys.json"
        const val DIRECTORY_NAME = "vault"

        fun forContext(context: Context) = KeyBlobStore(File(context.noBackupFilesDir, DIRECTORY_NAME))
    }
}

/** keys.json v1 wire format. Field names are the ones in design.md section 3. */
internal object KeyBlobJson {
    private const val VERSION = 1
    private const val KDF = "argon2id"
    private val json =
        Json {
            ignoreUnknownKeys = false
            explicitNulls = false
            encodeDefaults = true
        }

    fun encode(blob: KeyBlob): String =
        json.encodeToString(
            FileV1.serializer(),
            FileV1(
                v = VERSION,
                setupComplete = blob.setupComplete,
                pin =
                    PinV1(
                        kdf = KDF,
                        m = blob.pin.params.memoryKiB,
                        t = blob.pin.params.iterations,
                        p = blob.pin.params.parallelism,
                        salt = b64(blob.pin.salt),
                        len = blob.pin.length,
                        outerIv = b64(blob.pin.outer.nonce),
                        outer = b64(blob.pin.outer.ciphertext),
                    ),
                bio = blob.bio?.let { BioV1(iv = b64(it.nonce), ct = b64(it.ciphertext)) },
            ),
        )

    fun decode(text: String): KeyBlob {
        val f = json.decodeFromString(FileV1.serializer(), text)
        check(f.v == VERSION) { "Unsupported keys.json version ${f.v}" }
        check(f.pin.kdf == KDF) { "Unsupported KDF ${f.pin.kdf}" }
        val pin =
            PinBlob(
                params = Argon2Params(f.pin.m, f.pin.t, f.pin.p),
                salt = unb64(f.pin.salt),
                outer = box(f.pin.outerIv, f.pin.outer),
                length = f.pin.len,
            )
        return KeyBlob(f.setupComplete, pin, f.bio?.let { box(it.iv, it.ct) })
    }

    private fun box(
        nonce: String,
        ciphertext: String,
    ): SealedBox {
        val n = unb64(nonce)
        val c = unb64(ciphertext)
        if (n.size != AesGcm.NONCE_BYTES) throw InvalidKeyBlobException("nonce must be ${AesGcm.NONCE_BYTES} bytes")
        if (c.size < AesGcm.TAG_BITS / Byte.SIZE_BITS) throw InvalidKeyBlobException("ciphertext shorter than tag")
        return SealedBox(n, c)
    }

    private fun check(
        ok: Boolean,
        message: () -> String,
    ) {
        if (!ok) throw InvalidKeyBlobException(message())
    }

    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private fun unb64(text: String) = Base64.getDecoder().decode(text)

    @Serializable
    private class FileV1(
        val v: Int,
        val setupComplete: Boolean,
        val pin: PinV1,
        val bio: BioV1? = null,
    )

    @Serializable
    private class PinV1(
        val kdf: String,
        val m: Int,
        val t: Int,
        val p: Int,
        val salt: String,
        val len: Int,
        val outerIv: String,
        val outer: String,
    )

    @Serializable
    private class BioV1(
        val iv: String,
        val ct: String,
    )
}
