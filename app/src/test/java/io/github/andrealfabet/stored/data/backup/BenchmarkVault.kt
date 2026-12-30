package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.domain.SortMode
import java.io.File
import java.security.SecureRandom
import java.util.Random
import java.util.UUID

/**
 * The sample vault of the benchmarks (REQ-33.8, spec 5 ADR-35): 1,000 entries of 5 versions and one of 50. Every
 * value is fake and comes from a fixed seed, so running `./gradlew :app:writeBenchmarkFixture` again gives the same
 * vault. The password is public on purpose; `:benchmark` types it into the import screen.
 */
object BenchmarkVault {
    /** Same value as `VaultFixture.BACKUP_PASSWORD` in `:benchmark`. */
    const val PASSWORD = "benchmark-vault-palsu"

    /** Same value as `VaultFixture.HISTORY_TITLE` in `:benchmark`; sorts before every other title. */
    const val HISTORY_TITLE = "AA Riwayat panjang"
    const val ENTRIES = 1_000
    const val VERSIONS = 5
    const val HISTORY_VERSIONS = 50

    /** The lowest cost Stored's own backups use, so preparing a benchmark stays short. */
    val PARAMS = Argon2Params(memoryKiB = 64 * 1024, iterations = 3, parallelism = 1)

    private const val SEED = 332L
    private const val CREATED_AT = 1_766_400_000_000L
    private const val HOUR = 3_600_000L
    private const val PASSWORD_LENGTH = 16
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!#%*?"

    fun payload(): BackupPayload {
        val random = Random(SEED)
        val history = entry(random, 0, HISTORY_TITLE, HISTORY_VERSIONS)
        val others = (1..ENTRIES).map { entry(random, it, "Contoh ${it.toString().padStart(4, '0')}", VERSIONS) }
        return BackupPayload(CREATED_AT, "0.0.0-benchmark", SortMode.AZ, listOf(history) + others)
    }

    /** The whole `.stored` file, written with the production codec and container. */
    fun file(): ByteArray {
        // Seeded before first use, so SHA1PRNG repeats itself: salt and nonce are part of the reproducible file.
        val random = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(SEED) }
        val container = BackupContainer(random)
        val header = container.newHeader(PARAMS)
        val key = container.passwordKey(PASSWORD.toCharArray(), header)
        return container.seal(PayloadCodec.encode(payload()), header, key)
    }

    private fun entry(
        random: Random,
        index: Int,
        title: String,
        versions: Int,
    ): BackupEntry {
        // One entry per hour, its versions a minute apart, all before the backup itself.
        val createdAt = CREATED_AT - (ENTRIES + 1 - index) * HOUR
        val list =
            (1..versions).map { no ->
                BackupVersion(
                    id = id(random),
                    versionNo = no,
                    createdAt = createdAt + (no - 1) * MINUTE,
                    fields = EntryFields(title, "layanan$index.example", "pengguna$index.v$no"),
                    password = password(random),
                    changeNote = null,
                )
            }
        return BackupEntry(id(random), createdAt, index.toLong(), list)
    }

    private fun id(random: Random) = UUID(random.nextLong(), random.nextLong()).toString()

    private fun password(random: Random): ByteArray {
        val chars = CharArray(PASSWORD_LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }
        return String(chars).toByteArray()
    }

    private const val MINUTE = 60_000L
}

/** Entry point of `:app:writeBenchmarkFixture`; the argument is the file to write. */
fun main(args: Array<String>) {
    val target = File(args.single())
    target.absoluteFile.parentFile?.mkdirs()
    target.writeBytes(BenchmarkVault.file())
    println("Wrote ${target.length()} bytes to $target")
}
