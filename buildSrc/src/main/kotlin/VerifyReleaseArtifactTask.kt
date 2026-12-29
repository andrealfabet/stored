import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.util.zip.ZipFile

/**
 * REQ-34.2, REQ-32.2, REQ-36.1, REQ-36.3 (spec 5 ADR-38): checks the finished release APK with the SDK's own tools.
 * An unsigned APK passes with a warning unless [requireSignature] is set, as it is no release artifact yet.
 */
@DisableCachingByDefault(because = "Only checks, writes nothing worth caching")
abstract class VerifyReleaseArtifactTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkDir: DirectoryProperty

    /** `config/release/release-cert.sha256`; the file may be missing. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val releaseCertificate: ConfigurableFileCollection

    @get:Input
    abstract val requireSignature: Property<Boolean>

    @get:Internal
    abstract val buildTools: DirectoryProperty

    @get:Internal
    abstract val workDir: DirectoryProperty

    @TaskAction
    fun verify() {
        val apk = apkDir.get().asFile.walk().filter { it.extension == "apk" }.toList().singleOrNull()
            ?: throw GradleException("Expected exactly one APK in ${apkDir.get()}")
        val entries = ZipFile(apk).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
        val problems = manifestProblems(apk) + contentProblems(entries) + logProblems(apk) + signatureProblems(apk, entries)
        if (problems.isNotEmpty()) {
            throw GradleException("Release artifact check failed for ${apk.name}:\n- " + problems.joinToString("\n- "))
        }
        logger.lifecycle("Release artifact check passed for ${apk.name}")
    }

    private fun manifestProblems(apk: File): List<String> {
        val manifest = xmlTree(apk, "AndroidManifest.xml")
        val application = manifest.all("application").first()
        val resources = aapt2("dump", "resources", apk.path)
        fun rules(
            attribute: String,
            check: (XmlNode) -> List<String>,
        ): List<String> {
            val reference = application.android(attribute) ?: return emptyList()
            val files = Aapt2Output.resourceFiles(resources, reference)
            if (files.isEmpty()) return listOf("android:$attribute points to no file in the APK")
            return files.flatMap { check(xmlTree(apk, it)) }
        }
        return ApkManifestCheck.manifestProblems(manifest) +
            rules("fullBackupContent", ApkManifestCheck::fullBackupProblems) +
            rules("dataExtractionRules", ApkManifestCheck::dataExtractionProblems)
    }

    private fun contentProblems(entries: List<String>): List<String> =
        REQUIRED.filterNot { it in entries }.map { "$it is missing" } +
            UNWANTED.filter { it in entries }.map { "$it must not be in the APK" }

    /** REQ-8.4: no call to android.util.Log is left in any dex file. */
    private fun logProblems(apk: File): List<String> {
        val out = workDir.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }
        val calls = ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { DEX.matches(it.name) }.toList().flatMapIndexed { index, entry ->
                // Never a path taken from the archive.
                val dex = File(out, "$index.dex")
                zip.getInputStream(entry).use { input -> dex.outputStream().use { input.copyTo(it) } }
                run(tool("dexdump"), "-d", dex.path) { lines -> lines.filter { LOG_CALL.containsMatchIn(it) }.toList() }
            }
        }
        if (calls.isEmpty()) return emptyList()
        return listOf("android.util.Log is still called ${calls.size} times, e.g. ${calls.first().trim()}")
    }

    private fun signatureProblems(
        apk: File,
        entries: List<String>,
    ): List<String> {
        if (!ApkSignatureCheck.isSigned(apk, entries)) {
            if (requireSignature.get()) return listOf("The APK is not signed")
            logger.warn("w: ${apk.name} is not signed: bukan artefak rilis")
            return emptyList()
        }
        val java = File(System.getProperty("java.home"), "bin/java").path
        val jar = buildTools.get().file("lib/apksigner.jar").asFile.path
        val process = ProcessBuilder(java, "-jar", jar, "verify", "--verbose", "--print-certs", apk.path)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        val expected = releaseCertificate.files.singleOrNull { it.exists() }?.readText()
        return ApkSignatureCheck.problems(ApkSignatureCheck.parse(output, process.waitFor()), expected)
    }

    private fun xmlTree(
        apk: File,
        path: String,
    ) = Aapt2Output.parseXmlTree(aapt2("dump", "xmltree", "--file", path, apk.path))

    private fun aapt2(vararg args: String): String = run(tool("aapt2"), *args) { it.joinToString("\n") }

    private fun tool(name: String): String {
        val suffix = if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""
        return buildTools.get().file(name + suffix).asFile.path
    }

    /** A tool that fails must fail the check too: no output would read as "nothing wrong". */
    private fun <T> run(
        vararg command: String,
        read: (Sequence<String>) -> T,
    ): T {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val result = process.inputStream.bufferedReader().useLines(read)
        val exit = process.waitFor()
        if (exit != 0) throw GradleException("${File(command.first()).name} failed with exit code $exit")
        return result
    }

    private companion object {
        val REQUIRED =
            listOf("assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm", "assets/licenses/notices.txt")
        val UNWANTED = listOf("META-INF/version-control-info.textproto")
        val DEX = Regex("""classes\d*\.dex""")
        val LOG_CALL = Regex("""invoke-static.*Landroid/util/Log;\.(v|d|i|w|e|wtf|println):""")
    }
}
