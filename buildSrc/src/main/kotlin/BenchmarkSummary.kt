import groovy.json.JsonSlurper
import java.util.Locale

/** The results of one device, as Macrobenchmark writes them to `*-benchmarkData.json`. */
class BenchmarkResults(
    val device: String,
    val sdk: Int,
    val fingerprint: String,
    val cores: Int,
    val memoryBytes: Long,
    val benchmarks: List<BenchmarkRun>,
) {
    /** Emulator numbers do not prove a target on a phone (ADR-48). */
    val isEmulator: Boolean
        get() = listOf("sdk_gphone", "emu64", "generic_x86").any { it in fingerprint }
}

/** One test of a benchmark class: every metric with its value per iteration, and the trace of each iteration. */
class BenchmarkRun(
    val benchmark: String,
    val test: String,
    val metrics: Map<String, List<Double>>,
    val sampled: Map<String, List<List<Double>>>,
    val traces: List<String>,
)

/** A row of the summary: how its value per iteration comes out of a [BenchmarkRun], and its target. */
class Measurement(
    val title: String,
    val benchmark: String,
    val test: String,
    val target: ClosedFloatingPointRange<Double>? = null,
    val targetText: String = "-",
    val values: (BenchmarkRun) -> List<Double>?,
)

enum class TargetStatus(
    val text: String,
) {
    Met("Lulus"),
    MedianOnly("Median lulus, p90 tidak"),
    Missed("**Tidak tercapai**"),
    NoTarget("-"),
}

/** Median, p90 and range of a benchmark run as a Markdown note for `docs/perf` (REQ-33.6, REQ-33.7, ADR-37). */
object BenchmarkSummary {
    private const val KDF = "stored.unlock.pinKdfSumMs"
    private const val EXPORT = "stored.backup.export"
    private const val OPEN = "stored.backup.open"
    private const val P90 = 0.90
    private const val P95 = 0.95
    private const val P99 = 0.99
    private const val BYTES_PER_GB = 1024.0 * 1024 * 1024
    private const val MIN_ITERATIONS = 10

    /** Targets of spec 5 design.md 3.3, in its order. */
    val measurements: List<Measurement> =
        listOf(
            below("Cold start tanpa Baseline Profile", "StartupBenchmark", "startupWithoutProfile", 500.0) {
                it.metrics["timeToInitialDisplayMs"]
            },
            below("Cold start dengan Baseline Profile", "StartupBenchmark", "startupWithBaselineProfile", 500.0) {
                it.metrics["timeToInitialDisplayMs"]
            },
            Measurement("Unlock: KDF PIN", "UnlockBenchmark", "unlockWithPin", 300.0..500.0, "300-500 ms") {
                it.metrics[KDF]
            },
            plain("Unlock: buka sesi", "UnlockBenchmark", "unlockWithPin", "stored.unlock.openSumMs"),
            below("Unlock: akhir KDF sampai frame berikutnya", "UnlockBenchmark", "unlockWithPin", 300.0) {
                it.metrics["unlockToFrameMs"]
            },
            Measurement(
                "Gulir: p95 `frameOverrunMs`",
                "ScrollBenchmark",
                "scrollWholeListAndBack",
                Double.NEGATIVE_INFINITY..0.0,
                "≤ 0 ms",
            ) { run -> run.sampled["frameOverrunMs"]?.map { percentile(it, P95) } },
            below("Gulir: p99 `frameDurationCpuMs`", "ScrollBenchmark", "scrollWholeListAndBack", 16.0) { run ->
                run.sampled["frameDurationCpuMs"]?.map { percentile(it, P99) }
            },
            below("Salin password", "CopyBenchmark", "tapToCopy", 100.0) { it.metrics["stored.copySumMs"] },
            below("Buka riwayat 50 versi", "HistoryBenchmark", "openHistoryOfFiftyVersions", 300.0) {
                it.metrics["stored.historySumMs"]
            },
            plain("Backup: total", "BackupBenchmark", "exportVault", "${EXPORT}SumMs"),
            plain("Backup: kalibrasi Argon2id", "BackupBenchmark", "exportVault", "$EXPORT.calibrateSumMs"),
            plain("Backup: kunci Argon2id", "BackupBenchmark", "exportVault", "$EXPORT.argon2SumMs"),
            below("Backup di luar Argon2id", "BackupBenchmark", "exportVault", 3_000.0) {
                it.outside("${EXPORT}SumMs", "$EXPORT.calibrateSumMs", "$EXPORT.argon2SumMs")
            },
            plain("Buka file: total", "BackupBenchmark", "openAndImportBackup", "${OPEN}SumMs"),
            plain("Buka file: kunci Argon2id", "BackupBenchmark", "openAndImportBackup", "$OPEN.argon2SumMs"),
            below("Buka file di luar Argon2id", "BackupBenchmark", "openAndImportBackup", 3_000.0) {
                it.outside("${OPEN}SumMs", "$OPEN.argon2SumMs")
            },
            below("Import (tanpa Argon2id)", "BackupBenchmark", "openAndImportBackup", 3_000.0) {
                it.metrics["stored.backup.importSumMs"]
            },
        )

    fun parse(json: String): BenchmarkResults {
        val root = JsonSlurper().parseText(json).asObject()
        val context = root.getValue("context").asObject()
        val build = context.getValue("build").asObject()
        return BenchmarkResults(
            device = build.getValue("model").toString(),
            sdk = build.getValue("version").asObject().getValue("sdk").asNumber().toInt(),
            fingerprint = build.getValue("fingerprint").toString(),
            cores = context.getValue("cpuCoreCount").asNumber().toInt(),
            memoryBytes = context.getValue("memTotalBytes").asNumber().toLong(),
            benchmarks = root.getValue("benchmarks").asList().map { parseRun(it.asObject()) },
        )
    }

    private fun parseRun(run: Map<String, Any?>) =
        BenchmarkRun(
            benchmark = run.getValue("className").toString().substringAfterLast('.'),
            test = run.getValue("name").toString(),
            metrics =
                run.getValue("metrics").asObject().mapValues { (_, metric) ->
                    metric.asObject().getValue("runs").asNumbers()
                },
            sampled =
                run["sampledMetrics"]?.asObject().orEmpty().mapValues { (_, metric) ->
                    metric.asObject().getValue("runs").asList().map { it.asNumbers() }
                },
            traces =
                run["profilerOutputs"]?.asList().orEmpty()
                    .map { it.asObject() }
                    .filter { it["type"] == "PerfettoTrace" }
                    .map { it.getValue("filename").toString() },
        )

    /** Linear interpolation between the two nearest values, as Macrobenchmark does for its own percentiles. */
    fun percentile(
        values: List<Double>,
        fraction: Double,
    ): Double {
        require(values.isNotEmpty()) { "No values" }
        val sorted = values.sorted()
        val rank = fraction * (sorted.size - 1)
        val low = rank.toInt()
        val high = minOf(low + 1, sorted.lastIndex)
        return sorted[low] + (sorted[high] - sorted[low]) * (rank - low)
    }

    /** The target applies to the median; a p90 outside it is shown too, so a slow tail does not read as "Lulus". */
    fun status(
        values: List<Double>,
        target: ClosedFloatingPointRange<Double>?,
    ): TargetStatus =
        when {
            target == null -> TargetStatus.NoTarget
            percentile(values, 0.5) !in target -> TargetStatus.Missed
            percentile(values, P90) !in target -> TargetStatus.MedianOnly
            else -> TargetStatus.Met
        }

    fun markdown(
        results: List<BenchmarkResults>,
        date: String,
        commit: String,
    ): String {
        require(results.any { it.benchmarks.isNotEmpty() }) { "No benchmark results" }
        return buildString {
            appendLine("# Macrobenchmark $date")
            appendLine()
            appendLine("Dibuat oleh `./gradlew :benchmark:summarizeBenchmarks` dari JSON Macrobenchmark, commit `$commit`.")
            appendLine("Status dinilai dari median; p90 dihitung dari nilai per iterasi. Baris gulir memakai persentil frame per")
            appendLine("iterasi. \"Di luar Argon2id\" adalah section luar dikurangi section Argon2id di iterasi yang sama.")
            // One device can have several files, as every Gradle run writes its own.
            results
                .groupBy { it.fingerprint }
                .values
                .map(::merge)
                .sortedByDescending { it.sdk }
                .forEach { appendDevice(it) }
        }
    }

    private fun merge(files: List<BenchmarkResults>): BenchmarkResults {
        val runs = files.flatMap { it.benchmarks }
        val twice = runs.groupBy { "${it.benchmark}.${it.test}" }.filterValues { it.size > 1 }.keys
        require(twice.isEmpty()) { "More than one result on the same device for $twice" }
        val first = files.first()
        return BenchmarkResults(first.device, first.sdk, first.fingerprint, first.cores, first.memoryBytes, runs)
    }

    private fun StringBuilder.appendDevice(results: BenchmarkResults) {
        appendLine()
        appendLine("## ${results.device}, API ${results.sdk}")
        appendLine()
        if (results.isEmulator) {
            appendLine("**Emulator, bukan HP acuan (ADR-48).** Angka ini perkiraan dan tidak membuktikan target di HP.")
            appendLine()
        }
        appendLine("Build `${results.fingerprint}`, ${results.cores} core, RAM ${gigabytes(results.memoryBytes)} GB.")
        appendLine()
        appendLine("| Pengukuran | n | Median | p90 | Min-maks | Target | Status |")
        appendLine("| --- | --- | --- | --- | --- | --- | --- |")
        val findings = mutableListOf<String>()
        for (measurement in measurements) {
            val run =
                results.benchmarks.firstOrNull {
                    it.benchmark == measurement.benchmark && it.test == measurement.test
                } ?: continue
            val values = measurement.values(run)
            if (values.isNullOrEmpty()) {
                findings += "${measurement.title}: metrik tidak ada di hasil."
                continue
            }
            val status = status(values, measurement.target)
            appendLine(row(measurement, values, status))
            findings += findingsOf(measurement, run, values, status)
        }
        appendLine()
        appendLine("### Temuan")
        appendLine()
        if (findings.isEmpty()) appendLine("Tidak ada: semua target tercapai.")
        findings.forEach { appendLine("- $it") }
    }

    private fun row(
        measurement: Measurement,
        values: List<Double>,
        status: TargetStatus,
    ) = listOf(
        measurement.title,
        values.size.toString(),
        millis(percentile(values, 0.5)),
        millis(percentile(values, P90)),
        "${number(values.min())} sampai ${millis(values.max())}",
        measurement.targetText,
        status.text,
    ).joinToString(" | ", "| ", " |")

    private fun findingsOf(
        measurement: Measurement,
        run: BenchmarkRun,
        values: List<Double>,
        status: TargetStatus,
    ): List<String> =
        buildList {
            if (values.size < MIN_ITERATIONS) {
                add("${measurement.title}: hanya ${values.size} iterasi, kurang dari $MIN_ITERATIONS (REQ-33.6).")
            }
            val target = measurement.target
            if (target != null && (status == TargetStatus.Missed || status == TargetStatus.MedianOnly)) {
                // The iteration furthest outside the target, on either side of a range.
                val worst = values.indices.maxBy { maxOf(values[it] - target.endInclusive, target.start - values[it]) }
                val trace = run.traces.getOrNull(worst)?.let { " Trace iterasi terburuk: `$it`." }.orEmpty()
                val reason = if (status == TargetStatus.Missed) "median di luar target" else "p90 di luar target"
                add("${measurement.title}: $reason ${measurement.targetText}, terburuk ${millis(values[worst])}.$trace")
            }
        }

    private fun BenchmarkRun.outside(
        outer: String,
        vararg inner: String,
    ): List<Double>? {
        val total = metrics[outer] ?: return null
        val parts = inner.map { metrics[it] ?: return null }
        require(parts.all { it.size == total.size }) { "$outer: sections with a different number of iterations" }
        return total.indices.map { i -> total[i] - parts.sumOf { it[i] } }
    }

    private fun below(
        title: String,
        benchmark: String,
        test: String,
        limit: Double,
        values: (BenchmarkRun) -> List<Double>?,
    ) = Measurement(title, benchmark, test, Double.NEGATIVE_INFINITY..limit.nextDownExclusive(), limitText(limit), values)

    private fun plain(
        title: String,
        benchmark: String,
        test: String,
        metric: String,
    ) = Measurement(title, benchmark, test) { it.metrics[metric] }

    /** "Under" a limit leaves the limit itself out. */
    private fun Double.nextDownExclusive() = Math.nextDown(this)

    private fun limitText(limit: Double) = "< ${limit.toInt()} ms"

    private fun number(value: Double) = String.format(Locale.ROOT, "%.1f", value).replace('.', ',')

    private fun millis(value: Double) = "${number(value)} ms"

    private fun gigabytes(bytes: Long) = number(bytes / BYTES_PER_GB)

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asObject() = this as Map<String, Any?>

    private fun Any?.asList() = this as List<*>

    private fun Any?.asNumber() = this as Number

    private fun Any?.asNumbers() = asList().map { it.asNumber().toDouble() }
}
