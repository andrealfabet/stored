/** A library shown in "Tentang Stored" and its licence. */
data class LicenseNotice(
    val licenseId: String,
    val library: String,
    val version: String,
)

/** REQ-36.6, ADR-47: matches resolved modules, transitive ones included, against config/licenses/licenses.txt. */
class LicenseNotices private constructor(
    /** Titles by licence id, in the order of the file. */
    val titles: Map<String, String>,
    /** Licence id by `group` or `group:name`. */
    private val rules: Map<String, String>,
) {
    /** Modules that no line covers. The build fails on them, so a new library cannot be forgotten. */
    fun problems(modules: List<ResolvedModule>): List<String> =
        modules
            .filter { licenseOf(it) == null }
            .map { "${it.group}:${it.name} has no licence in licenses.txt (${it.path.joinToString(" > ")})" }
            .sorted()

    /**
     * One notice per library. A `-android` or `-jvm` module is the same library as the module it is a variant of, and
     * a `-bom` holds no code, so neither gets a line of its own.
     */
    fun notices(modules: List<ResolvedModule>): List<LicenseNotice> {
        val names = modules.map { it.group to it.name }.toSet()
        return modules
            .filterNot { module ->
                val base = VARIANTS.firstOrNull { module.name.endsWith(it) }?.let { module.name.removeSuffix(it) }
                module.name.endsWith("-bom") || (base != null && (module.group to base) in names)
            }.map { LicenseNotice(checkNotNull(licenseOf(it)), "${it.group}:${it.name}", it.version) }
            .distinct()
            .sortedBy { it.library }
    }

    /** The asset the app reads: `[id] Title`, then one `library version` per line. */
    fun format(notices: List<LicenseNotice>): String {
        val byLicense = notices.groupBy { it.licenseId }
        return titles
            .filterKeys { it in byLicense }
            .map { (id, title) ->
                "[$id] $title\n" + byLicense.getValue(id).joinToString("") { "${it.library} ${it.version}\n" }
            }.joinToString("\n")
    }

    private fun licenseOf(module: ResolvedModule): String? {
        val groups = generateSequence(module.group) { group -> group.substringBeforeLast('.', "").ifEmpty { null } }
        return (sequenceOf("${module.group}:${module.name}") + groups).firstNotNullOfOrNull { rules[it] }
    }

    companion object {
        private val VARIANTS = listOf("-android", "-jvm")
        private val HEADER = Regex("""\[([a-z0-9.-]+)] (\S.*)""")
        private val RULE = Regex("""[A-Za-z0-9_.-]+(:[A-Za-z0-9_.-]+)?""")

        fun parse(lines: List<String>): LicenseNotices {
            val titles = linkedMapOf<String, String>()
            val rules = mutableMapOf<String, String>()
            var current: String? = null
            for (line in lines.map { it.trim() }.filterNot { it.isEmpty() || it.startsWith("#") }) {
                val header = HEADER.matchEntire(line)
                if (header != null) {
                    val (id, title) = header.destructured
                    require(titles.put(id, title) == null) { "Licence '$id' is listed twice" }
                    current = id
                    continue
                }
                require(RULE.matches(line)) { "'$line' is no [id] Title, group or group:name" }
                val id = requireNotNull(current) { "'$line' comes before the first licence" }
                require(rules.put(line, id) == null) { "'$line' is listed twice" }
            }
            return LicenseNotices(titles, rules)
        }
    }
}
