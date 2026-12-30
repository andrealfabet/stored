import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** Writes `docs/perf/<date>-macrobenchmark.md` from the Macrobenchmark JSON files (REQ-33.6, ADR-37). */
@DisableCachingByDefault(because = "Reads the results of the last run on a device")
abstract class SummarizeBenchmarksTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val results: ConfigurableFileCollection

    @get:Input
    abstract val date: Property<String>

    @get:Input
    abstract val commit: Property<String>

    @get:Internal
    abstract val notes: DirectoryProperty

    init {
        // The note may have been edited or deleted by hand since.
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun write() {
        val files = results.files.sorted()
        check(files.isNotEmpty()) { "No *-benchmarkData.json found. Run the benchmarks first." }
        val note = notes.get().file("${date.get()}-macrobenchmark.md").asFile
        val text = BenchmarkSummary.markdown(files.map { BenchmarkSummary.parse(it.readText()) }, date.get(), commit.get())
        note.writeText(text)
        logger.lifecycle("Wrote $note from ${files.size} result file(s)")
    }
}
