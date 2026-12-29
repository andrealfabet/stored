import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkSignatureCheckTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val hash = "ab".repeat(32)

    private fun output(
        name: String = "CN=Stored",
        v2: Boolean = true,
    ) = """
        Verifies
        Verified using v1 scheme (JAR signing): false
        Verified using v2 scheme (APK Signature Scheme v2): $v2
        Verified using v3 scheme (APK Signature Scheme v3): false
        Number of signers: 1
        Signer #1 certificate DN: $name
        Signer #1 certificate SHA-256 digest: $hash
        Signer #1 certificate SHA-1 digest: ${"cd".repeat(20)}
        """.trimIndent()

    @Test
    fun releaseKeyPassesWithOrWithoutColons() {
        assertEquals(emptyList<String>(), problems(output(), expected = "$hash\n"))
        assertEquals(emptyList<String>(), problems(output(), expected = hash.uppercase().chunked(2).joinToString(":")))
    }

    @Test
    fun debugKeyAlwaysFails() {
        val debug = output(name = "C=US, O=Android, CN=Android Debug")
        assertEquals(listOf("The APK is signed with a debug key"), problems(debug, expected = hash))
    }

    @Test
    fun otherKeyFails() {
        assertEquals(listOf("The signer $hash is not the release key"), problems(output(), expected = "ef".repeat(32)))
    }

    @Test
    fun signedApkNeedsAKnownFingerprint() {
        val missing = listOf("config/release/release-cert.sha256 has no fingerprint, so the signer is unknown")
        assertEquals(missing, problems(output(), expected = null))
        assertEquals(missing, problems(output(), expected = "\n"))
        assertEquals(missing, problems(output(), expected = "# $hash\n"))
        assertEquals(emptyList<String>(), problems(output(), expected = "# comment\n$hash\n"))
    }

    @Test
    fun oldSchemeAloneFails() {
        assertEquals(listOf("The APK has no valid v2 or v3 signature"), problems(output(v2 = false), expected = hash))
    }

    @Test
    fun brokenSignatureFails() {
        val result = ApkSignatureCheck.problems(ApkSignatureCheck.parse("DOES NOT VERIFY\nERROR: digest", 1), hash)
        assertTrue(result.toString(), "The signature does not verify" in result)
    }

    @Test
    fun signingBlockIsFoundBeforeTheCentralDirectory() {
        val plain = folder.newFile("plain.apk")
        ZipOutputStream(plain.outputStream()).use {
            it.putNextEntry(ZipEntry("a.txt"))
            it.write(1)
        }
        assertFalse(ApkSignatureCheck.isSigned(plain, listOf("a.txt")))
        assertTrue(ApkSignatureCheck.isSigned(plain, listOf("META-INF/CERT.RSA")))
        assertTrue(ApkSignatureCheck.isSigned(withSigningBlock(plain), listOf("a.txt")))
    }

    /** Puts the magic text right before the central directory and moves the directory's offset along. */
    private fun withSigningBlock(apk: File): File {
        val bytes = apk.readBytes()
        val magic = "APK Sig Block 42".toByteArray()
        val end = bytes.size - 22
        val directory = (0 until 4).fold(0) { value, i -> value or ((bytes[end + 16 + i].toInt() and 0xff) shl (8 * i)) }
        val result = bytes.copyOfRange(0, directory) + magic + bytes.copyOfRange(directory, bytes.size)
        val moved = directory + magic.size
        for (i in 0 until 4) result[end + magic.size + 16 + i] = (moved shr (8 * i)).toByte()
        return folder.newFile("signed.apk").apply { writeBytes(result) }
    }

    private fun problems(
        output: String,
        expected: String?,
    ) = ApkSignatureCheck.problems(ApkSignatureCheck.parse(output, 0), expected)
}
