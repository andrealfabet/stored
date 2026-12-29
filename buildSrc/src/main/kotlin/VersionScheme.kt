/** The version Android and the user see (ADR-44, REQ-36.2). */
data class AppVersion(
    val name: String,
    val code: Int,
)

/**
 * versionName and versionCode from the `stored.version` Gradle property. It holds the version of a release tag
 * (`1.2.3`) or, for a pull request into a release branch, that branch (`release/1.2`, built as `1.2.0`). Without it,
 * as on develop and on a developer's machine, the build is [DEVELOPMENT].
 */
object VersionScheme {
    val DEVELOPMENT = AppVersion("0.0.0-dev", 1)

    private const val PART = "(0|[1-9][0-9]{0,4})"
    private val VERSION = Regex("$PART\\.$PART\\.$PART")
    private val RELEASE_BRANCH = Regex("release/$PART\\.$PART")

    private const val MAJOR_STEP = 10_000
    private const val MINOR_STEP = 100

    fun of(property: String?): AppVersion {
        if (property.isNullOrBlank()) return DEVELOPMENT
        val name = RELEASE_BRANCH.matchEntire(property)?.let { "${it.groupValues[1]}.${it.groupValues[2]}.0" } ?: property
        val parts = requireNotNull(VERSION.matchEntire(name)) { "stored.version must be X.Y.Z or release/X.Y, not '$property'" }
        val (major, minor, patch) = parts.groupValues.drop(1).map { it.toInt() }
        // A larger part would give the same versionCode as another version, or a lower one than an older version.
        require(minor < MINOR_STEP && patch < MINOR_STEP) { "Minor and patch must be below $MINOR_STEP in '$property'" }
        val code = major * MAJOR_STEP + minor * MINOR_STEP + patch
        require(code > 0) { "'$property' has no valid versionCode" }
        return AppVersion(name, code)
    }
}
