import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Task 36.2 (REQ-36.1, ADR-45). */
class ReleaseSigningTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var repository: File
    private lateinit var values: MutableMap<String, String>
    private val warnings = mutableListOf<String>()

    @Before
    fun setUp() {
        repository = folder.newFolder("repo")
        values =
            mutableMapOf(
                "STORED_KEYSTORE_FILE" to folder.newFile("test.p12").path,
                "STORED_KEYSTORE_PASSWORD" to "store-palsu",
                "STORED_KEY_ALIAS" to "stored",
                "STORED_KEY_PASSWORD" to "key-palsu",
            )
    }

    private fun read() = ReleaseSigning.read(repository, warnings::add) { values[it] }

    @Test
    fun allValuesGiveTheKey() {
        val signing = checkNotNull(read())
        assertEquals(values["STORED_KEYSTORE_FILE"], signing.storeFile.path)
        assertEquals("store-palsu", signing.storePassword)
        assertEquals("stored", signing.keyAlias)
        assertEquals("key-palsu", signing.keyPassword)
        assertFalse("palsu" in signing.toString())
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun noValuesMeanAnUnsignedBuild() {
        values.clear()
        assertNull(read())
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun aMissingValueIsNamedWithoutShowingTheOthers() {
        for (name in values.keys.toList()) {
            warnings.clear()
            val value = values.put(name, " ")
            assertNull(read())
            values[name] = value.orEmpty()
            assertTrue(warnings.single(), name in warnings.single())
            assertFalse(warnings.single(), "palsu" in warnings.single())
        }
    }

    @Test
    fun aKeyInsideTheRepositoryIsRejected() {
        values["STORED_KEYSTORE_FILE"] = File(repository, "release.p12").apply { createNewFile() }.path
        assertThrows(IllegalArgumentException::class.java) { read() }
    }

    @Test
    fun aRelativeOrMissingFileIsRejected() {
        for (path in listOf("release.p12", File(folder.root, "none.p12").path)) {
            values["STORED_KEYSTORE_FILE"] = path
            assertThrows(path, IllegalArgumentException::class.java) { read() }
        }
    }
}
