/** Bans that detekt cannot express without type resolution, or that are not in Kotlin files. */
object ForbiddenPatterns {
    private val sourceBans = listOf("fallbackToDestructiveMigration")
    private val r8FullModeOff = Regex("""^\s*android\.enableR8\.fullMode\s*[=:\s]\s*false\s*$""", RegexOption.IGNORE_CASE)

    fun inSource(
        path: String,
        lines: List<String>,
    ): List<String> =
        lines.mapIndexedNotNull { i, line ->
            sourceBans.firstOrNull { it in line }?.let { "$path:${i + 1}: $it is forbidden" }
        }

    /** REQ-36.3: R8 full mode is the default; this property is the only way to turn it off. */
    fun inGradleProperties(
        path: String,
        lines: List<String>,
    ): List<String> =
        lines.mapIndexedNotNull { i, line ->
            if (r8FullModeOff.matches(line)) "$path:${i + 1}: R8 full mode must stay on" else null
        }
}
