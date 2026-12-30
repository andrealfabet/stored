/** A Kotlin source file: [path] for messages, [text] as read from disk. */
data class KotlinSource(
    val path: String,
    val text: String,
) {
    val name: String get() = path.substringAfterLast('/').substringAfterLast('\\')
}

/**
 * REQ-34.4, ADR-40: which functions open a secure window, read from the code. SecureWindowCoverageTest must show every
 * one of them. The scan is textual and relies on ktlint's formatting: any use of a wrapper that is not a plain call
 * inside a named function (an import alias, a function reference) is a problem, not something to skip.
 */
class SecureWindowInventory private constructor(
    /** "File.kt functionName", sorted. */
    val windows: List<String>,
    val problems: List<String>,
) {
    companion object {
        private val publicFunction = Regex("""^(?:internal )?fun (\w+)\(""", RegexOption.MULTILINE)
        private val function = Regex("""^\s*(?:@\w+ )*(?:\w+ )*fun (?:<[^>]*> )?(?:[\w<>?]+\.)?(\w+)\(""")

        /** Comments and string contents become spaces, so line numbers and indentation stay the same. */
        private val commentOrString =
            Regex("\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])+'|//[^\n]*|/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)

        /** [wrappers] are the files of ui/designsystem/secure, [sources] every other file of src/main. */
        fun of(
            wrappers: List<KotlinSource>,
            sources: List<KotlinSource>,
        ): SecureWindowInventory {
            val names = wrappers.flatMap { file -> publicFunction.findAll(code(file.text)).map { it.groupValues[1] } }
            if (names.isEmpty()) return SecureWindowInventory(emptyList(), listOf("No secure window wrapper was found"))

            val wrapper = Regex("""\b(?:${names.joinToString("|")})\b""")
            val call = Regex("""(?<!::)\b(?:${names.joinToString("|")})\s*[({]""")
            val plainImport = Regex("""^import [\w.]+$""")
            val windows = sortedSetOf<String>()
            val problems = mutableListOf<String>()
            for (file in sources) {
                val lines = code(file.text).lines().map { it.trimEnd() }
                lines.forEachIndexed { i, line ->
                    val uses = wrapper.findAll(line).count()
                    if (uses == 0 || plainImport.matches(line)) return@forEachIndexed
                    val caller = enclosingFunction(lines, i)
                    if (call.findAll(line).count() != uses) {
                        problems += "${file.path}:${i + 1}: call a secure window wrapper directly, by its own name"
                    } else if (caller == null) {
                        problems += "${file.path}:${i + 1}: call a secure window wrapper inside a named function"
                    } else {
                        windows += "${file.name} $caller"
                    }
                }
            }
            return SecureWindowInventory(windows.toList(), problems)
        }

        private fun code(text: String): String =
            commentOrString.replace(text) { match -> match.value.map { if (it == '\n') '\n' else ' ' }.joinToString("") }

        /** Walks up through ever smaller indentation, so a sibling function above the call is never taken for its owner. */
        private fun enclosingFunction(
            lines: List<String>,
            call: Int,
        ): String? {
            function.find(lines[call])?.let { return it.groupValues[1] }
            var indent = indentOf(lines[call])
            for (i in call - 1 downTo 0) {
                val line = lines[i]
                if (line.isBlank() || indentOf(line) >= indent) continue
                function.find(line)?.let { return it.groupValues[1] }
                // ") {" ends a multi-line signature or call that starts further up at the same indentation.
                indent = if (line.trimStart().startsWith(")")) indentOf(line) + 1 else indentOf(line)
                if (indent == 0) return null
            }
            return null
        }

        private fun indentOf(line: String) = line.length - line.trimStart().length
    }
}
