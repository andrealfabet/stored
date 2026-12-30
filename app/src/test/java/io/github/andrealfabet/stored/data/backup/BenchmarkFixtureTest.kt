package io.github.andrealfabet.stored.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Task 33.2: the vault file committed in `:benchmark` still opens with the production code and is what
 * [BenchmarkVault] describes (REQ-33.8). If this fails, run `./gradlew :app:writeBenchmarkFixture`.
 */
class BenchmarkFixtureTest {
    @Test
    fun committedFixtureOpensAndHoldsTheWholeVault() {
        val file = File("../benchmark/src/main/assets/bench-vault.stored").readBytes()
        val header = (BackupHeader.read(file, file.size.toLong()) as HeaderRead.Ok).header
        assertEquals(BenchmarkVault.PARAMS, header.params)

        val container = BackupContainer()
        val plain = container.open(file, container.passwordKey(BenchmarkVault.PASSWORD.toCharArray(), header))
        val payload = PayloadCodec.decode(plain)
        assertEquals(1_001, payload.entries.size)
        assertEquals(5_050, payload.versionCount)
        val history =
            payload.entries.single {
                it.versions
                    .last()
                    .fields.title == BenchmarkVault.HISTORY_TITLE
            }
        assertEquals(50, history.versions.size)
        // The payload, not the file: Deflate output may differ between JDKs.
        assertArrayEquals(PayloadCodec.encode(BenchmarkVault.payload()), plain)
    }
}
