import java.io.File

/**
 * The release key (ADR-45, REQ-36.1), from environment variables or the user's own `~/.gradle/gradle.properties`.
 * Not a data class, so that no log can print the passwords through `toString`.
 */
class ReleaseSigning private constructor(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
) {
    companion object {
        private const val FILE = "STORED_KEYSTORE_FILE"
        private const val STORE_PASSWORD = "STORED_KEYSTORE_PASSWORD"
        private const val ALIAS = "STORED_KEY_ALIAS"
        private const val KEY_PASSWORD = "STORED_KEY_PASSWORD"
        private val NAMES = listOf(FILE, STORE_PASSWORD, ALIAS, KEY_PASSWORD)

        /**
         * Null when a value is missing: the release build is then unsigned. [warn] gets the names of the missing
         * ones when only some are set, which is a mistake and not a build without a key.
         */
        fun read(
            repository: File,
            warn: (String) -> Unit = {},
            valueOf: (String) -> String?,
        ): ReleaseSigning? {
            val values = NAMES.associateWith { valueOf(it).orEmpty() }
            val missing = values.filterValues { it.isBlank() }.keys
            if (missing.isNotEmpty()) {
                if (missing.size < NAMES.size) warn("The release APK will not be signed, not set: ${missing.joinToString()}")
                return null
            }
            val file = File(values.getValue(FILE))
            require(file.isAbsolute) { "$FILE must be an absolute path" }
            require(!file.canonicalFile.startsWith(repository.canonicalFile)) { "$FILE must be outside the repository" }
            require(file.isFile) { "$FILE does not exist" }
            return ReleaseSigning(
                file,
                values.getValue(STORE_PASSWORD),
                values.getValue(ALIAS),
                values.getValue(KEY_PASSWORD),
            )
        }
    }
}
