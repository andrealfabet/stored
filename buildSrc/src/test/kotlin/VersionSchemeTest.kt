import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 36.1 (REQ-36.2, ADR-44). */
class VersionSchemeTest {
    @Test
    fun tagVersionGivesNameAndCode() {
        assertEquals(AppVersion("1.0.0", 10_000), VersionScheme.of("1.0.0"))
        assertEquals(AppVersion("1.2.3", 10_203), VersionScheme.of("1.2.3"))
        assertEquals(AppVersion("12.99.99", 129_999), VersionScheme.of("12.99.99"))
    }

    @Test
    fun releaseBranchIsItsFirstVersion() {
        assertEquals(AppVersion("1.0.0", 10_000), VersionScheme.of("release/1.0"))
        assertEquals(AppVersion("2.13.0", 21_300), VersionScheme.of("release/2.13"))
    }

    @Test
    fun withoutAVersionItIsADevelopmentBuild() {
        for (none in listOf(null, "", " ")) assertEquals(AppVersion("0.0.0-dev", 1), VersionScheme.of(none))
    }

    @Test
    fun aLaterVersionHasAHigherCode() {
        val codes = listOf("0.1.1", "0.99.99", "1.0.0", "1.0.99", "1.1.0", "1.99.99", "2.0.0").map { VersionScheme.of(it).code }
        assertEquals(codes.sorted().distinct(), codes)
        assertTrue("above v0.1.0, which was released with code 1", codes.first() > 1)
    }

    @Test
    fun minorAndPatchStayBelowOneHundred() {
        for (tooLarge in listOf("1.100.0", "1.0.100", "release/1.100")) {
            assertThrows(tooLarge, IllegalArgumentException::class.java) { VersionScheme.of(tooLarge) }
        }
    }

    @Test
    fun anythingElseIsRejected() {
        val wrong =
            listOf("1.0", "v1.0.0", "1.0.0-rc1", "1.0.0.0", "01.0.0", "1.0.0 ", "-1.0.0", "0.0.0", "999999.0.0", "main", "release/1", "release/1.0.0")
        for (text in wrong) assertThrows(text, IllegalArgumentException::class.java) { VersionScheme.of(text) }
    }
}
