import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** REQ-34.4, ADR-40: writes the functions that open a secure window to the androidTest asset secure-windows.txt. */
@CacheableTask
abstract class GenerateSecureWindowInventoryTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val (wrappers, screens) =
            sources.files
                .sorted()
                .map { KotlinSource(it.invariantSeparatorsPath, it.readText()) }
                .partition { "/ui/designsystem/secure/" in it.path }
        val inventory = SecureWindowInventory.of(wrappers, screens)
        if (inventory.problems.isNotEmpty()) {
            throw GradleException("Secure window inventory failed:\n- " + inventory.problems.joinToString("\n- "))
        }
        outputDir.get().file("secure-windows.txt").asFile.writeText(inventory.windows.joinToString("\n", postfix = "\n"))
    }
}
