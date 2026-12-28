import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The passing samples are aapt2 output of a real release APK; each test breaks one thing in them. */
class ApkManifestCheckTest {
    private val manifest = read("/manifest-xmltree.txt")
    private val fullBackup = read("/full-backup-xmltree.txt")
    private val dataExtraction = read("/data-extraction-xmltree.txt")

    @Test
    fun releaseManifestPasses() = assertEquals(emptyList<String>(), problems(manifest))

    @Test
    fun attributesAndNestingAreRead() {
        val tree = Aapt2Output.parseXmlTree(manifest)
        assertEquals("io.github.andrealfabet.stored", tree.attributes["package"])
        assertEquals("29", tree.all("uses-sdk").single().android("minSdkVersion"))
        val activity = tree.all("activity").single()
        assertEquals("io.github.andrealfabet.stored.MainActivity", activity.android("name"))
        assertEquals(listOf("action", "category"), activity.children.single().children.map { it.name })
    }

    @Test
    fun debuggableFails() = assertProblem("The APK is debuggable", inApplication("debuggable(0x0101000f)=true"))

    @Test
    fun debuggableFalsePasses() = assertEquals(emptyList<String>(), problems(inApplication("debuggable(0x0101000f)=false")))

    @Test
    fun profileableFromShellFails() =
        assertProblem("The APK is profileable from the shell", withComponent("profileable", "shell(0x01010594)=true"))

    @Test
    fun profileableOnlyBySystemPasses() =
        assertEquals(emptyList<String>(), problems(withComponent("profileable", "shell(0x01010594)=false")))

    @Test
    fun everyNetworkPermissionFails() {
        assertEquals(5, ApkManifestCheck.networkPermissions.size)
        for (permission in ApkManifestCheck.networkPermissions) {
            for (tag in listOf("uses-permission", "uses-permission-sdk-23")) {
                val broken =
                    manifest.replaceFirst(
                        "      E: uses-permission (line=11)",
                        "      E: $tag (line=9)\n        A: ${NS}name(0x01010003)=\"$permission\" (Raw: \"$permission\")\n" +
                            "      E: uses-permission (line=11)",
                    )
                assertProblem("Network permission $permission is declared", broken)
            }
        }
    }

    @Test
    fun allowBackupFails() {
        val line = "${NS}allowBackup(0x01010280)=false"
        assertProblem("android:allowBackup must be false", changed(line, line.replace("false", "true")))
        // Without the attribute Android backs the app up.
        assertProblem("android:allowBackup must be false", without("allowBackup"))
    }

    @Test
    fun missingBackupRulesFail() {
        assertProblem("android:dataExtractionRules must point to an XML file", without("dataExtractionRules"))
        assertProblem("android:fullBackupContent must point to an XML file", without("fullBackupContent"))
        val on = changed("${NS}fullBackupContent(0x010104eb)=@0x7f130000", "${NS}fullBackupContent(0x010104eb)=true")
        assertProblem("android:fullBackupContent must point to an XML file", on)
    }

    @Test
    fun exportedComponentsFail() {
        for (tag in listOf("activity", "activity-alias", "service", "receiver", "provider")) {
            assertProblem("$tag null is exported", withComponent(tag, "exported(0x01010010)=true"))
        }
    }

    @Test
    fun componentGuardedByAnotherPermissionThanDumpFails() {
        val broken = manifest.replace("android.permission.DUMP", "android.permission.VIBRATE")
        assertProblem("receiver androidx.profileinstaller.ProfileInstallReceiver is exported", broken)
    }

    @Test
    fun intentFilterWithoutExportedAttributeFails() {
        val broken = changed("            A: ${NS}exported(0x01010010)=true\n              E: intent-filter (line=35)", "              E: intent-filter (line=35)")
            .replace("android.intent.category.LAUNCHER", "android.intent.category.DEFAULT")
        assertProblem("activity io.github.andrealfabet.stored.MainActivity is exported", broken)
    }

    @Test
    fun releaseBackupRulesPass() {
        assertEquals(emptyList<String>(), ApkManifestCheck.fullBackupProblems(Aapt2Output.parseXmlTree(fullBackup)))
        assertEquals(emptyList<String>(), ApkManifestCheck.dataExtractionProblems(Aapt2Output.parseXmlTree(dataExtraction)))
    }

    @Test
    fun everyBackupDomainMustBeExcluded() {
        val storage = listOf("root", "file", "database", "sharedpref")
        for (domain in storage + storage.map { "device_$it" } + "external") {
            fun String.dropDomain() = replace("\"$domain\"", "\"other\"")
            assertEquals(
                listOf("<full-backup-content> does not exclude the domain $domain"),
                ApkManifestCheck.fullBackupProblems(Aapt2Output.parseXmlTree(fullBackup.dropDomain())),
            )
            assertEquals(
                listOf("cloud-backup", "device-transfer").map { "<$it> does not exclude the domain $domain" },
                ApkManifestCheck.dataExtractionProblems(Aapt2Output.parseXmlTree(dataExtraction.dropDomain())),
            )
        }
    }

    @Test
    fun excludingOnlyPartOfADomainFails() {
        val part = fullBackup.replaceFirst("path=\".\" (Raw: \".\")", "path=\"cache\" (Raw: \"cache\")")
        assertEquals(1, ApkManifestCheck.fullBackupProblems(Aapt2Output.parseXmlTree(part)).size)
    }

    @Test
    fun includedDataFails() {
        val broken = fullBackup.trimEnd() + "\n    E: include (line=9)\n      A: domain=\"file\" (Raw: \"file\")\n"
        assertEquals(
            listOf("<full-backup-content> includes data in a backup"),
            ApkManifestCheck.fullBackupProblems(Aapt2Output.parseXmlTree(broken)),
        )
    }

    @Test
    fun missingDeviceTransferSectionFails() {
        val broken = dataExtraction.replace("E: device-transfer", "E: something-else")
        assertEquals(
            listOf("data-extraction-rules has no <device-transfer>"),
            ApkManifestCheck.dataExtractionProblems(Aapt2Output.parseXmlTree(broken)),
        )
    }

    @Test
    fun resourceFilesOfEveryConfigurationAreFound() {
        val output =
            """
            |    resource 0x7f130000 xml/backup_rules
            |      () (file) res/Qq.xml type=XML
            |      (v31) (file) res/Zz.xml type=XML
            |    resource 0x7f130001 xml/data_extraction_rules
            |      () (file) res/4j.xml type=XML
            """.trimMargin()
        assertEquals(listOf("res/Qq.xml", "res/Zz.xml"), Aapt2Output.resourceFiles(output, "@0x7f130000"))
        assertEquals(emptyList<String>(), Aapt2Output.resourceFiles(output, "@0x7f130009"))
    }

    private fun problems(tree: String) = ApkManifestCheck.manifestProblems(Aapt2Output.parseXmlTree(tree))

    private fun assertProblem(
        problem: String,
        tree: String,
    ) = assertEquals(listOf(problem), problems(tree))

    private fun changed(
        old: String,
        new: String,
    ): String {
        assertTrue("Not in the sample: $old", old in manifest)
        return manifest.replaceFirst(old, new)
    }

    private fun without(attribute: String): String {
        val lines = manifest.lines()
        val kept = lines.filterNot { "$NS$attribute(" in it }
        assertEquals(lines.size - 1, kept.size)
        return kept.joinToString("\n")
    }

    private fun inApplication(attribute: String) =
        changed("      E: application (line=20)", "      E: application (line=20)\n        A: $NS$attribute")

    private fun withComponent(
        tag: String,
        attribute: String,
    ) = manifest.trimEnd() + "\n          E: $tag (line=90)\n            A: $NS$attribute\n"

    private fun read(resource: String) = checkNotNull(javaClass.getResource(resource)).readText().replace("\r\n", "\n")

    private companion object {
        const val NS = "http://schemas.android.com/apk/res/android:"
    }
}
