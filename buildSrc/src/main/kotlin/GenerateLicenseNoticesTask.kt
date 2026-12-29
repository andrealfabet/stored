import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** REQ-36.6, ADR-47: writes the assets of "Tentang Stored": `licenses/notices.txt` and `licenses/texts/<id>.txt`. */
@CacheableTask
abstract class GenerateLicenseNoticesTask : DefaultTask() {
    @get:Input
    abstract val rootComponent: Property<ResolvedComponentResult>

    /** `config/licenses`: licenses.txt and texts/. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val licenses: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val source = licenses.get().asFile
        val list =
            try {
                LicenseNotices.parse(File(source, "licenses.txt").readLines())
            } catch (e: IllegalArgumentException) {
                throw GradleException("licenses.txt: ${e.message}", e)
            }
        val unresolved = mutableListOf<String>()
        val modules = resolvedModules(rootComponent.get(), unresolved)
        val texts = list.titles.keys.associateWith { File(source, "texts/$it.txt") }
        val missing = texts.values.filterNot { it.isFile && it.length() > 0 }.map { "texts/${it.name} is missing" }
        val problems = list.problems(modules) + unresolved.sorted() + missing
        if (problems.isNotEmpty()) {
            throw GradleException("Licence check failed:\n- " + problems.joinToString("\n- "))
        }
        val notices = list.notices(modules)
        val target = File(outputDir.get().asFile, "licenses").apply {
            deleteRecursively()
            mkdirs()
        }
        File(target, "notices.txt").writeText(list.format(notices))
        for (id in notices.map { it.licenseId }.distinct()) texts.getValue(id).copyTo(File(target, "texts/$id.txt"))
    }
}
