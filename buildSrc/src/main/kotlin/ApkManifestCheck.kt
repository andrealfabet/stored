/** One element of a compiled XML file, as `aapt2 dump xmltree` prints it. */
class XmlNode(
    val name: String,
    val attributes: Map<String, String>,
    val children: List<XmlNode>,
) {
    /** This element and everything below it. */
    fun all(): Sequence<XmlNode> = sequenceOf(this) + children.asSequence().flatMap { it.all() }

    fun all(name: String): List<XmlNode> = all().filter { it.name == name }.toList()

    fun android(attribute: String): String? = attributes["android:$attribute"]
}

/** Reads the text output of aapt2, so the finished APK is checked and not a source file (spec 5 ADR-38). */
object Aapt2Output {
    private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android:"
    private val element = Regex("""^(\s*)E: (\S+)""")
    private val attribute = Regex("""^\s*A: ([^=(]+)(?:\(0x[0-9a-f]+\))?=(.*)$""")
    private val resource = Regex("""^\s*resource (0x[0-9a-f]+) """)
    private val file = Regex("""\(file\) (\S+)""")

    fun parseXmlTree(output: String): XmlNode {
        class Open(
            val indent: Int,
            val name: String,
        ) {
            val attributes = mutableMapOf<String, String>()
            val children = mutableListOf<Open>()

            fun toNode(): XmlNode = XmlNode(name, attributes, children.map { it.toNode() })
        }

        var root: Open? = null
        val path = ArrayDeque<Open>()
        for (line in output.lineSequence()) {
            val start = element.find(line)
            if (start != null) {
                val node = Open(start.groupValues[1].length, start.groupValues[2])
                while (path.isNotEmpty() && path.last().indent >= node.indent) path.removeLast()
                val parent = path.lastOrNull()
                if (parent != null) parent.children += node else root = root ?: node
                path.addLast(node)
                continue
            }
            val found = attribute.find(line) ?: continue
            val name = found.groupValues[1].replace(ANDROID_NAMESPACE, "android:")
            path.last().attributes[name] = valueOf(found.groupValues[2])
        }
        return requireNotNull(root) { "No XML element in the aapt2 output" }.toNode()
    }

    /** `"text" (Raw: "text")` is a string; anything else, such as `true` or `@0x7f130000`, stands as it is. */
    private fun valueOf(printed: String) =
        if (printed.startsWith('"')) printed.substringBefore("\" (Raw: ").removePrefix("\"").removeSuffix("\"") else printed.trim()

    /** Every file of the resource [reference] (`@0x7f130000`), for all configurations, in `aapt2 dump resources`. */
    fun resourceFiles(
        output: String,
        reference: String,
    ): List<String> {
        val id = reference.removePrefix("@")
        var current = ""
        return output
            .lineSequence()
            .mapNotNull { line ->
                resource.find(line)?.let { current = it.groupValues[1] }
                if (current == id) file.find(line)?.groupValues?.get(1) else null
            }.toList()
    }
}

/** REQ-34.2: what the manifest of a release APK and the backup rules it points to must look like. */
object ApkManifestCheck {
    val networkPermissions =
        listOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE", "CHANGE_NETWORK_STATE", "CHANGE_WIFI_STATE")
            .map { "android.permission.$it" }

    private val permissionTags = listOf("uses-permission", "uses-permission-sdk-23")
    private val componentTags = listOf("activity", "activity-alias", "service", "receiver", "provider")
    private val storageDomains = listOf("root", "file", "database", "sharedpref")

    /** Stored uses no device-protected storage; excluding it too means a later use cannot leak into a backup. */
    private val backupDomains = storageDomains + storageDomains.map { "device_$it" } + "external"

    fun manifestProblems(manifest: XmlNode): List<String> {
        val application = manifest.children.single { it.name == "application" }
        return buildList {
            if (application.android("debuggable") !in listOf(null, "false")) add("The APK is debuggable")
            if (application.all("profileable").any { it.android("shell") !in listOf(null, "false") }) {
                add("The APK is profileable from the shell")
            }
            permissionTags
                .flatMap { manifest.all(it) }
                .mapNotNull { it.android("name") }
                .filter { it in networkPermissions }
                .forEach { add("Network permission $it is declared") }
            if (application.android("allowBackup") != "false") add("android:allowBackup must be false")
            for (rules in listOf("dataExtractionRules", "fullBackupContent")) {
                if (application.android(rules)?.startsWith("@0x") != true) add("android:$rules must point to an XML file")
            }
            addAll(exportedProblems(application))
        }
    }

    private fun exportedProblems(application: XmlNode): List<String> =
        componentTags.flatMap { application.all(it) }.mapNotNull { component ->
            val label = "${component.name} ${component.android("name")}"
            when {
                component.android("exported") == "false" -> null
                // Without the attribute, an intent filter is what makes a component exported.
                component.android("exported") == null && component.all("intent-filter").isEmpty() -> null
                // Only the system and the shell hold DUMP, so components guarded by it are not reachable by apps.
                component.android("permission") == "android.permission.DUMP" -> null
                isLauncher(component) -> null
                else -> "$label is exported"
            }
        }

    private fun isLauncher(component: XmlNode) =
        component.name == "activity" &&
            component.all("category").any { it.android("name") == "android.intent.category.LAUNCHER" }

    /** `fullBackupContent`, for Android 11 and lower. */
    fun fullBackupProblems(rules: XmlNode): List<String> = exclusionProblems("full-backup-content", rules)

    /** `dataExtractionRules`, for Android 12 and higher; a missing section would mean "back up everything". */
    fun dataExtractionProblems(rules: XmlNode): List<String> =
        listOf("cloud-backup", "device-transfer").flatMap { name ->
            val section = rules.children.firstOrNull { it.name == name }
            if (section == null) listOf("data-extraction-rules has no <$name>") else exclusionProblems(name, section)
        }

    private fun exclusionProblems(
        name: String,
        section: XmlNode,
    ): List<String> {
        val excluded = section.all("exclude").filter { it.attributes["path"] == "." }.map { it.attributes["domain"] }
        return buildList {
            if (section.all("include").isNotEmpty()) add("<$name> includes data in a backup")
            (backupDomains - excluded.filterNotNull().toSet()).forEach { add("<$name> does not exclude the domain $it") }
        }
    }
}
