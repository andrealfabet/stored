import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Task 36.3 (REQ-36.6, ADR-47). */
class LicenseNoticesTest {
    private val list =
        LicenseNotices.parse(
            """
            # comment
            [apache-2.0] Apache License 2.0
            androidx
            org.example:one

            [bsd] BSD
            androidx.store:proto
            """.trimIndent().lines(),
        )

    private fun module(
        notation: String,
        version: String = "1.0",
    ) = notation.split(":").let { (group, name) -> ResolvedModule(group, name, version, listOf("app", notation)) }

    private fun licenses(vararg notations: String) = list.notices(notations.map { module(it) }).associate { it.library to it.licenseId }

    @Test
    fun aGroupCoversItsSubgroupsAndTheMostPreciseLineCounts() {
        assertEquals(
            mapOf("androidx.core:core" to "apache-2.0", "androidx.store:other" to "apache-2.0", "androidx.store:proto" to "bsd"),
            licenses("androidx.core:core", "androidx.store:proto", "androidx.store:other"),
        )
    }

    @Test
    fun aLibraryWithoutALicenceIsReportedWithItsPath() {
        val problems = list.problems(listOf(module("androidx.core:core"), module("org.example:two"), module("androidxy:core")))
        assertEquals(
            listOf(
                "androidxy:core has no licence in licenses.txt (app > androidxy:core)",
                "org.example:two has no licence in licenses.txt (app > org.example:two)",
            ),
            problems,
        )
    }

    @Test
    fun variantsAndBomsGetNoLineOfTheirOwn() {
        val shown = licenses("androidx.a:a", "androidx.a:a-android", "androidx.b:b-jvm", "androidx.c:c-bom")
        assertEquals(setOf("androidx.a:a", "androidx.b:b-jvm"), shown.keys)
    }

    @Test
    fun theAssetListsLibrariesUnderTheirLicence() {
        val modules = listOf(module("org.example:one", "2.0"), module("androidx.store:proto"), module("androidx.core:core"))
        assertEquals(
            "[apache-2.0] Apache License 2.0\nandroidx.core:core 1.0\norg.example:one 2.0\n\n[bsd] BSD\nandroidx.store:proto 1.0\n",
            list.format(list.notices(modules)),
        )
        assertTrue("an unused licence is left out", "[bsd]" !in list.format(list.notices(modules.take(1))))
    }

    @Test
    fun mistakesInTheListAreRejected() {
        val mistakes = listOf("androidx", "[a] A\n[a] B", "[a] A\nx\n[b] B\nx", "[a] A\nnot a rule", "[a]")
        for (text in mistakes) {
            assertThrows(text, IllegalArgumentException::class.java) { LicenseNotices.parse(text.lines()) }
        }
    }

    @Test
    fun theProjectsListIsValidAndHasEveryText() {
        val config = File("../config/licenses")
        val ids = LicenseNotices.parse(File(config, "licenses.txt").readLines()).titles.keys
        assertEquals(ids.map { "$it.txt" }.sorted(), File(config, "texts").list().orEmpty().sorted())
        assertTrue("The Legion of the Bouncy Castle" in File(config, "texts/bouncy-castle.txt").readText())
        assertTrue("ZETETIC LLC" in File(config, "texts/sqlcipher.txt").readText())
    }
}
