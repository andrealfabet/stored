import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkSummaryTest {
    private val sample = BenchmarkSummary.parse(read("/sample-benchmarkData.json"))
    private val note = BenchmarkSummary.markdown(listOf(sample), "2026-12-28", "abc1234")

    @Test
    fun percentileInterpolatesBetweenRuns() {
        val runs = listOf(10.0, 1.0, 9.0, 2.0, 8.0, 3.0, 7.0, 4.0, 6.0, 5.0)
        assertEquals(5.5, BenchmarkSummary.percentile(runs, 0.5), 1e-9)
        assertEquals(9.1, BenchmarkSummary.percentile(runs, 0.9), 1e-9)
        assertEquals(7.0, BenchmarkSummary.percentile(listOf(7.0), 0.9), 1e-9)
    }

    @Test
    fun statusFollowsMedianThenP90() {
        val target = 300.0..500.0
        assertEquals(TargetStatus.Met, BenchmarkSummary.status(listOf(400.0, 410.0, 420.0), target))
        assertEquals(TargetStatus.MedianOnly, BenchmarkSummary.status(listOf(400.0, 410.0, 900.0), target))
        assertEquals(TargetStatus.Missed, BenchmarkSummary.status(listOf(100.0, 110.0, 400.0), target))
        assertEquals(TargetStatus.NoTarget, BenchmarkSummary.status(listOf(1.0), null))
    }

    @Test
    fun limitItselfIsNotUnderTheLimit() {
        val copy = BenchmarkSummary.measurements.single { it.benchmark == "CopyBenchmark" }
        assertEquals(TargetStatus.Missed, BenchmarkSummary.status(listOf(100.0), copy.target))
        assertEquals(TargetStatus.Met, BenchmarkSummary.status(listOf(99.9), copy.target))
    }

    @Test
    fun rowHoldsMedianP90AndRange() {
        assertHasLine("| Unlock: KDF PIN | 10 | 445,0 ms | 481,0 ms | 400,0 sampai 490,0 ms | 300-500 ms | Lulus |")
    }

    @Test
    fun argon2idIsSubtractedPerIteration() {
        assertHasLine(
            "| Backup di luar Argon2id | 10 | 2000,0 ms | 2050,0 ms | 2000,0 sampai 2500,0 ms | < 3000 ms | Lulus |",
        )
    }

    @Test
    fun scrollUsesFramePercentilePerIteration() {
        assertHasLine(
            "| Gulir: p95 `frameOverrunMs` | 2 | 13,1 ms | 16,7 ms | 8,6 sampai 17,6 ms | ≤ 0 ms | **Tidak tercapai** |",
        )
    }

    @Test
    fun findingNamesTheTraceOfTheWorstIteration() {
        assertHasLine(
            "- Unlock: akhir KDF sampai frame berikutnya: p90 di luar target < 300 ms, terburuk 480,0 ms." +
                " Trace iterasi terburuk: `unlock_iter009.perfetto-trace`.",
        )
        assertTrue(note, "Trace iterasi terburuk: `scroll_iter001.perfetto-trace`" in note)
    }

    @Test
    fun tooFewIterationsAreReported() {
        assertTrue(note, "p99 `frameDurationCpuMs`: hanya 2 iterasi" in note)
    }

    @Test
    fun deviceCommitAndEmulatorLabelAreInTheNote() {
        assertHasLine("## sdk_gphone16k_x86_64, API 37")
        assertTrue(note, "commit `abc1234`" in note)
        assertTrue(note, "**Emulator, bukan HP acuan (ADR-48).**" in note)
        assertFalse(BenchmarkResults("X6855", 36, "Infinix/X6855/X6855:16/1:user/release-keys", 8, 1, emptyList()).isEmulator)
    }

    @Test
    fun benchmarksThatDidNotRunHaveNoRow() {
        assertFalse(note, "Salin password" in note)
    }

    @Test
    fun filesOfOneDeviceShareOneTable() {
        fun only(benchmark: String) =
            BenchmarkResults(
                sample.device,
                sample.sdk,
                sample.fingerprint,
                sample.cores,
                sample.memoryBytes,
                sample.benchmarks.filter { it.benchmark == benchmark },
            )
        val files = listOf(only("UnlockBenchmark"), only("ScrollBenchmark"), only("BackupBenchmark"))
        assertEquals(note, BenchmarkSummary.markdown(files, "2026-12-28", "abc1234"))
    }

    @Test
    fun sameBenchmarkTwiceOnOneDeviceIsAnError() {
        assertThrows(IllegalArgumentException::class.java) {
            BenchmarkSummary.markdown(listOf(sample, sample), "2026-12-28", "abc1234")
        }
    }

    @Test
    fun noResultsIsAnError() {
        assertThrows(IllegalArgumentException::class.java) { BenchmarkSummary.markdown(emptyList(), "2026-12-28", "abc") }
    }

    private fun assertHasLine(line: String) = assertTrue("Missing: $line\nin:\n$note", line in note.lines())

    private fun read(resource: String) = checkNotNull(javaClass.getResource(resource)).readText()
}
