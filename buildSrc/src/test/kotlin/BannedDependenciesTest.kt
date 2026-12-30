import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BannedDependenciesTest {
    private fun module(
        group: String,
        name: String,
        vararg parents: String,
    ) = ResolvedModule(group, name, "1.0", parents.toList() + "$group:$name:1.0")

    private fun isBanned(
        pattern: String,
        group: String,
        name: String,
    ) = BannedDependencies.parse(listOf(pattern)).problems(listOf(module(group, name))).isNotEmpty()

    @Test
    fun groupBansEveryModuleAndSubgroup() {
        assertTrue(isBanned("com.facebook", "com.facebook", "anything"))
        assertTrue(isBanned("com.facebook", "com.facebook.android", "facebook-core"))
    }

    @Test
    fun groupDoesNotBanALookalikeGroup() {
        assertTrue(!isBanned("io.branch", "io.branchless", "core"))
        assertTrue(!isBanned("com.google.android.gms", "com.google.android", "gms"))
    }

    @Test
    fun groupAndNameBanOnlyThatModule() {
        val pattern = "net.zetetic:android-database-sqlcipher"
        assertTrue(isBanned(pattern, "net.zetetic", "android-database-sqlcipher"))
        assertTrue(!isBanned(pattern, "net.zetetic", "sqlcipher-android"))
        assertTrue(!isBanned(pattern, "net.zetetic", "android-database-sqlcipher-extra"))
        assertTrue(!isBanned(pattern, "org.other", "android-database-sqlcipher"))
    }

    @Test
    fun prefixBansEveryNameThatStartsWithIt() {
        val pattern = "com.google.android.gms:play-services-ads*"
        assertTrue(isBanned(pattern, "com.google.android.gms", "play-services-ads"))
        assertTrue(isBanned(pattern, "com.google.android.gms", "play-services-ads-lite"))
        assertTrue(!isBanned(pattern, "com.google.android.gms", "play-services-base"))
    }

    @Test
    fun transitiveModuleIsReportedWithWhatPullsItIn() {
        val modules =
            listOf(
                module("com.example", "images"),
                module("com.squareup.okhttp3", "okhttp", "com.example:images:1.0"),
            )
        assertEquals(
            listOf(
                "com.squareup.okhttp3:okhttp:1.0 is banned by \"com.squareup.okhttp3\"" +
                    " (pulled in by: com.example:images:1.0 > com.squareup.okhttp3:okhttp:1.0)",
            ),
            BannedDependencies.parse(listOf("com.squareup.okhttp3")).problems(modules),
        )
    }

    @Test
    fun commentsAndBlankLinesAreIgnored() {
        val list = BannedDependencies.parse(listOf("# com.example", "", "  io.sentry  # crash reports"))
        assertEquals(emptyList<String>(), list.problems(listOf(module("com.example", "a"))))
        assertEquals(1, list.problems(listOf(module("io.sentry", "sentry"))).size)
    }

    @Test
    fun malformedOrEmptyListIsRejected() {
        for (line in listOf("com.example:", "com.*", "a:b:1.0", "com.example lib")) {
            assertThrows(line, IllegalArgumentException::class.java) { BannedDependencies.parse(listOf(line)) }
        }
        assertThrows(IllegalArgumentException::class.java) { BannedDependencies.parse(listOf("# nothing")) }
    }

    /** design.md 4.3: removing a line from the list must be a visible decision, not an accident. */
    @Test
    fun projectListBansEverythingTheDesignNames() {
        val list = BannedDependencies.parse(File("../config/security/banned-dependencies.txt").readLines())
        val modules =
            listOf(
                module("androidx.security", "security-crypto"),
                module("net.zetetic", "android-database-sqlcipher"),
                module("com.google.firebase", "firebase-analytics"),
                module("com.google.android.gms", "play-services-base"),
                module("com.google.android.gms", "play-services-ads-lite"),
                module("com.crashlytics.sdk.android", "crashlytics"),
                module("io.sentry", "sentry-android"),
                module("com.bugsnag", "bugsnag-android"),
                module("com.datadoghq", "dd-sdk-android-core"),
                module("com.squareup.okhttp3", "okhttp"),
                module("com.squareup.retrofit2", "retrofit"),
                module("io.ktor", "ktor-client-core"),
                module("com.android.volley", "volley"),
                module("com.facebook.android", "facebook-core"),
                module("com.appsflyer", "af-android-sdk"),
                module("com.adjust.sdk", "adjust-android"),
                module("com.mixpanel.android", "mixpanel-android"),
                module("com.amplitude", "android-sdk"),
                module("io.branch.sdk.android", "library"),
            )
        assertEquals(modules.size, list.problems(modules).size)
        assertEquals(emptyList<String>(), list.problems(listOf(module("net.zetetic", "sqlcipher-android"))))
    }
}
