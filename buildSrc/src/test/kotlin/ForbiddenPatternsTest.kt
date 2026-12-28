import org.junit.Assert.assertEquals
import org.junit.Test

class ForbiddenPatternsTest {
    @Test
    fun destructiveMigrationIsFound() {
        val lines = listOf("Room.databaseBuilder()", "    .fallbackToDestructiveMigration(true)")
        assertEquals(listOf("A.kt:2: fallbackToDestructiveMigration is forbidden"), ForbiddenPatterns.inSource("A.kt", lines))
    }

    @Test
    fun fullyQualifiedToastIsFound() {
        val lines = listOf("android.widget.Toast.makeText(context, text, 0).show()")
        assertEquals(listOf("A.kt:1: android.widget.Toast is forbidden"), ForbiddenPatterns.inSource("A.kt", lines))
    }

    @Test
    fun fullModeTurnedOffIsFound() {
        for (line in listOf("android.enableR8.fullMode=false", "  android.enableR8.fullMode = False ", "android.enableR8.fullMode: false")) {
            assertEquals(listOf("g:1: R8 full mode must stay on"), ForbiddenPatterns.inGradleProperties("g", listOf(line)))
        }
    }

    @Test
    fun otherPropertiesPass() {
        val lines = listOf("android.enableR8.fullMode=true", "# android.enableR8.fullMode=false", "android.useAndroidX=true")
        assertEquals(emptyList<String>(), ForbiddenPatterns.inGradleProperties("g", lines))
    }
}
