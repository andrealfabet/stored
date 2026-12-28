import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** REQ-34.3, ADR-39: fails when a banned library is anywhere in the resolved release classpath. */
abstract class CheckBannedDependenciesTask : DefaultTask() {
    @get:Input
    abstract val rootComponent: Property<ResolvedComponentResult>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val bannedList: RegularFileProperty

    @TaskAction
    fun check() {
        val list = bannedList.get().asFile
        val banned =
            try {
                BannedDependencies.parse(list.readLines())
            } catch (e: IllegalArgumentException) {
                throw GradleException("${list.name}: ${e.message}", e)
            }
        val unresolved = mutableListOf<String>()
        val modules = resolvedModules(rootComponent.get(), unresolved)
        val problems = banned.problems(modules) + unresolved.sorted()
        if (problems.isNotEmpty()) {
            throw GradleException("Banned dependency check failed (${list.name}):\n- " + problems.joinToString("\n- "))
        }
        logger.lifecycle("No banned library among ${modules.size} modules on the release classpath.")
    }

    /** Breadth first, so each module is reported with the shortest path that pulls it in. */
    private fun resolvedModules(
        root: ResolvedComponentResult,
        unresolved: MutableList<String>,
    ): List<ResolvedModule> {
        val modules = mutableListOf<ResolvedModule>()
        val seen = mutableSetOf(root.id)
        val queue = ArrayDeque(listOf(root to emptyList<String>()))
        while (queue.isNotEmpty()) {
            val (component, path) = queue.removeFirst()
            for (dependency in component.dependencies) {
                if (dependency is UnresolvedDependencyResult) {
                    unresolved += "${dependency.requested.displayName} could not be resolved, so it was not checked"
                }
                if (dependency !is ResolvedDependencyResult || dependency.isConstraint) continue
                val selected = dependency.selected
                if (!seen.add(selected.id)) continue
                val selectedPath = path + selected.id.displayName
                (selected.id as? ModuleComponentIdentifier)?.let {
                    modules += ResolvedModule(it.group, it.module, it.version, selectedPath)
                }
                queue += selected to selectedPath
            }
        }
        return modules
    }
}
