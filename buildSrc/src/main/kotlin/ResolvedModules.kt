import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

/**
 * Every library below [root]. Breadth first, so each is reported with the shortest path that pulls it in. What could
 * not be resolved goes to [unresolved].
 */
fun resolvedModules(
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
