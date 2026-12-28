/** A library in the resolved graph. [path] lists what pulls it in, from the direct dependency to the library itself. */
data class ResolvedModule(
    val group: String,
    val name: String,
    val version: String,
    val path: List<String>,
)

/** REQ-34.3: matches resolved modules, transitive ones included, against config/security/banned-dependencies.txt. */
class BannedDependencies private constructor(
    private val patterns: List<Pattern>,
) {
    private data class Pattern(
        val text: String,
        val group: String,
        val name: String?,
    ) {
        fun matches(module: ResolvedModule): Boolean =
            when {
                name == null -> module.group == group || module.group.startsWith("$group.")
                module.group != group -> false
                name.endsWith("*") -> module.name.startsWith(name.dropLast(1))
                else -> module.name == name
            }
    }

    fun problems(modules: Collection<ResolvedModule>): List<String> =
        modules
            .mapNotNull { module ->
                patterns.firstOrNull { it.matches(module) }?.let { pattern ->
                    "${module.group}:${module.name}:${module.version} is banned by \"${pattern.text}\"" +
                        " (pulled in by: ${module.path.joinToString(" > ")})"
                }
            }.sorted()

    companion object {
        private val valid = Regex("""[\w.-]+(:[\w.-]+\*?)?""")

        /** A malformed line fails the build: a typo must not silently allow a library. */
        fun parse(lines: List<String>): BannedDependencies {
            val patterns =
                lines.mapIndexedNotNull { i, line ->
                    val text = line.substringBefore('#').trim()
                    if (text.isEmpty()) return@mapIndexedNotNull null
                    require(valid.matches(text)) { "Line ${i + 1}: \"$text\" is not group, group:name or group:prefix*" }
                    Pattern(text, text.substringBefore(':'), text.substringAfter(':', "").ifEmpty { null })
                }
            require(patterns.isNotEmpty()) { "The list of banned dependencies is empty" }
            return BannedDependencies(patterns)
        }
    }
}
