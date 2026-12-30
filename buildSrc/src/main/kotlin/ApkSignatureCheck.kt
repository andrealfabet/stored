import java.io.File
import java.io.RandomAccessFile

/** What `apksigner verify --verbose --print-certs` says about an APK. */
class ApkSignature(
    val verified: Boolean,
    val modernScheme: Boolean,
    val certificates: List<Certificate>,
) {
    class Certificate(
        val name: String,
        val sha256: String,
    )
}

/** REQ-34.2, REQ-36.1: a release APK is signed with the release key, never with the debug key. */
object ApkSignatureCheck {
    private val scheme = Regex("""^Verified using v(?:2|3|3\.1) scheme .*: true$""")
    private val certificateName = Regex("""^.*certificate DN: (.*)$""")
    private val certificateHash = Regex("""^.*certificate SHA-256 digest: ([0-9a-f]{64})$""")
    private val v1SignatureFile = Regex("""META-INF/[^/]+\.(RSA|DSA|EC)""")
    private const val BLOCK_MAGIC = "APK Sig Block 42"
    private const val END_RECORD_SIZE = 22
    private const val END_RECORD_MAGIC = 0x06054b50
    private const val MAX_COMMENT = 65_535
    private const val DIRECTORY_OFFSET = 16

    fun parse(
        output: String,
        exitCode: Int,
    ): ApkSignature {
        val lines = output.lines().map { it.trim() }
        val names = lines.mapNotNull { certificateName.find(it)?.groupValues?.get(1) }
        val hashes = lines.mapNotNull { certificateHash.find(it)?.groupValues?.get(1) }
        return ApkSignature(
            verified = exitCode == 0,
            modernScheme = lines.any { scheme.matches(it) },
            certificates = names.zip(hashes).distinct().map { (name, hash) -> ApkSignature.Certificate(name, hash) },
        )
    }

    /** [expectedSha256] is the content of `config/release/release-cert.sha256`, whose `#` lines are comments. */
    fun problems(
        signature: ApkSignature,
        expectedSha256: String?,
    ): List<String> {
        val expected =
            expectedSha256
                ?.lines()
                ?.filterNot { it.startsWith("#") }
                ?.joinToString("")
                ?.filterNot { it == ':' || it.isWhitespace() }
                ?.lowercase()
        return buildList {
            if (!signature.verified) add("The signature does not verify")
            if (!signature.modernScheme) add("The APK has no valid v2 or v3 signature")
            if (signature.certificates.size != 1) add("Expected one signer, found ${signature.certificates.size}")
            for (certificate in signature.certificates) {
                when {
                    "CN=Android Debug" in certificate.name -> add("The APK is signed with a debug key")
                    expected.isNullOrEmpty() -> add("config/release/release-cert.sha256 has no fingerprint, so the signer is unknown")
                    certificate.sha256 != expected -> add("The signer ${certificate.sha256} is not the release key")
                }
            }
        }
    }

    /** Whether the APK carries any signature at all, valid or not, so a broken one does not pass as "unsigned". */
    fun isSigned(
        apk: File,
        entryNames: List<String>,
    ): Boolean = entryNames.any { v1SignatureFile.matches(it) } || hasSigningBlock(apk)

    /** The v2 and later signatures sit right before the central directory of the zip and end with a fixed text. */
    private fun hasSigningBlock(apk: File): Boolean =
        RandomAccessFile(apk, "r").use { zip ->
            val tail = ByteArray(minOf(zip.length(), (END_RECORD_SIZE + MAX_COMMENT).toLong()).toInt())
            zip.seek(zip.length() - tail.size)
            zip.readFully(tail)
            val end = (tail.size - END_RECORD_SIZE downTo 0).first { littleEndian(tail, it) == END_RECORD_MAGIC }
            val directory = littleEndian(tail, end + DIRECTORY_OFFSET).toLong() and 0xffffffffL
            if (directory < BLOCK_MAGIC.length) return false
            val magic = ByteArray(BLOCK_MAGIC.length)
            zip.seek(directory - magic.size)
            zip.readFully(magic)
            String(magic, Charsets.US_ASCII) == BLOCK_MAGIC
        }

    private fun littleEndian(
        bytes: ByteArray,
        at: Int,
    ) = (0 until Int.SIZE_BYTES).fold(0) { value, i -> value or ((bytes[at + i].toInt() and 0xff) shl (Byte.SIZE_BITS * i)) }
}
