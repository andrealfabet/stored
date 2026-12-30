package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.domain.SortMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** Task 28.2: payload v1 encode/decode and the rules of REQ-28.6 (REQ-26.9, REQ-27.6). */
class PayloadCodecTest {
    private fun version(
        no: Int,
        id: String = "v$no",
        fields: EntryFields = FIELDS,
        password: String = "k7#Qm2vX!pL9-$no",
        note: String? = null,
    ) = BackupVersion(id, no, 1_000L + no, fields, password.toByteArray(), note)

    private fun entry(
        id: String,
        versions: List<BackupVersion> = listOf(version(1, id = "$id-v1")),
        sortIndex: Long = 0,
    ) = BackupEntry(id, 500L, sortIndex, versions)

    private fun payload(
        entries: List<BackupEntry> = listOf(entry("e1")),
        sortMode: SortMode = SortMode.MANUAL,
    ) = BackupPayload(1_734_000_000_000L, "0.4.0", sortMode, entries)

    private fun roundTrip(p: BackupPayload) = PayloadCodec.decode(PayloadCodec.encode(p))

    private fun assertInvalid(bytes: ByteArray) {
        assertThrows(InvalidPayloadException::class.java) { PayloadCodec.decode(bytes) }
    }

    private fun assertInvalid(p: BackupPayload) = assertInvalid(PayloadCodec.encode(p))

    @Test
    fun roundTripKeepsEverything() {
        val first =
            entry(
                "e1",
                listOf(
                    version(1, id = "a1", fields = EntryFields("GitHub", null, null)),
                    version(2, id = "a2", fields = FIELDS.copy(title = "GitHub Pro"), note = "restored:1"),
                    version(3, id = "a3", password = "pässwörd 🔑 kata-sandi"),
                ),
                sortIndex = -3,
            )
        val bank = version(1, id = "b1", fields = FIELDS.copy(title = "Bank Jago ✓"))
        val second = entry("e2", listOf(bank), sortIndex = 7)
        val original = payload(listOf(first, second), SortMode.RECENT)

        val back = roundTrip(original)
        assertEquals(original.createdAt, back.createdAt)
        assertEquals("0.4.0", back.appVersion)
        assertEquals(SortMode.RECENT, back.sortMode)
        assertEquals(listOf("e1", "e2"), back.entries.map { it.id })
        assertEquals(listOf(-3L, 7L), back.entries.map { it.sortIndex })
        assertEquals(4, back.versionCount)
        val versions = back.entries.flatMap { it.versions }
        val originals = original.entries.flatMap { it.versions }
        for ((b, o) in versions.zip(originals)) {
            assertEquals(o.id, b.id)
            assertEquals(o.versionNo, b.versionNo)
            assertEquals(o.createdAt, b.createdAt)
            assertEquals(o.fields, b.fields)
            assertArrayEquals(o.password, b.password)
            assertEquals(o.changeNote, b.changeNote)
        }
        assertNull(versions[0].fields.url)
        assertEquals("restored:1", versions[1].changeNote)
    }

    @Test
    fun emptyVaultRoundTrips() {
        assertTrue(roundTrip(payload(emptyList())).entries.isEmpty())
    }

    @Test
    fun sortCodesAreFixed() {
        assertEquals(
            mapOf(SortMode.AZ to 0, SortMode.ZA to 1, SortMode.RECENT to 2, SortMode.MANUAL to 3),
            PayloadCodec.SORT_CODES,
        )
        for (mode in SortMode.entries) assertEquals(mode, roundTrip(payload(sortMode = mode)).sortMode)
        // The byte after version (2), created_at (8) and app version (4 + 5) is the sort code.
        assertEquals(3, PayloadCodec.encode(payload(sortMode = SortMode.MANUAL))[2 + 8 + 4 + 5].toInt())
    }

    @Test
    fun wipeZeroesEveryPassword() {
        val p = roundTrip(payload(listOf(entry("e1", listOf(version(1), version(2))), entry("e2"))))
        p.wipe()
        assertTrue(p.entries.flatMap { it.versions }.all { v -> v.password.all { it == 0.toByte() } })
    }

    @Test
    fun ruleViolationsAreInvalid() {
        assertInvalid(payload(listOf(entry(""))))
        assertInvalid(payload(listOf(entry("e1"), entry("e1"))))
        assertInvalid(payload(listOf(entry("e1", emptyList()))))
        assertInvalid(payload(listOf(entry("e1", listOf(version(2))))))
        assertInvalid(payload(listOf(entry("e1", listOf(version(1), version(3))))))
        assertInvalid(payload(listOf(entry("e1", listOf(version(1, id = ""))))))
        val sameVersionId = listOf(entry("e1", listOf(version(1, id = "x"))), entry("e2", listOf(version(1, id = "x"))))
        assertInvalid(payload(sameVersionId))
        assertInvalid(payload(listOf(entry("e1", listOf(version(1, fields = FIELDS.copy(title = "  ")))))))
        assertInvalid(payload(listOf(entry("e1", listOf(version(1, password = ""))))))
    }

    @Test
    fun unknownVersionOrSortCodeIsInvalid() {
        val bytes = PayloadCodec.encode(payload())
        assertInvalid(bytes.copyOf().also { ByteBuffer.wrap(it).putShort(0, 2) })
        assertInvalid(bytes.copyOf().also { it[2 + 8 + 4 + 5] = 4 })
    }

    @Test
    fun trailingOrMissingBytesAreInvalid() {
        val bytes = PayloadCodec.encode(payload())
        assertInvalid(bytes + 0)
        for (cut in listOf(0, 1, 10, bytes.size / 2, bytes.size - 1)) assertInvalid(bytes.copyOf(cut))
    }

    @Test
    fun hugeLengthsAreRejectedWithoutAllocating() {
        val bytes = PayloadCodec.encode(payload())
        // The app version length field: claims ~4 GB.
        assertInvalid(bytes.copyOf().also { ByteBuffer.wrap(it).putInt(10, -1) })
        // Claims 2 GB, more than what is left.
        assertInvalid(bytes.copyOf().also { ByteBuffer.wrap(it).putInt(10, Int.MAX_VALUE) })
    }

    @Test
    fun optionalFlagMustBeZeroOrOne() {
        val p = payload(listOf(entry("e1", listOf(version(1, id = "v", fields = FIELDS.copy(url = null))))))
        val bytes = PayloadCodec.encode(p)
        val at = indexOfUrlFlag(bytes)
        assertEquals(0, bytes[at].toInt())
        assertInvalid(bytes.copyOf().also { it[at] = 2 })
    }

    @Test
    fun malformedUtf8IsInvalid() {
        val p = payload(listOf(entry("e1", listOf(version(1, id = "v", fields = FIELDS.copy(title = "Ab"))))))
        val bytes = PayloadCodec.encode(p)
        val title = indexOf(bytes, "Ab".toByteArray())
        assertInvalid(bytes.copyOf().also { it[title] = 0xC3.toByte() })
        val password = indexOf(bytes, "k7#Qm2vX".toByteArray())
        assertInvalid(bytes.copyOf().also { it[password] = 0xFF.toByte() })
    }

    @Test
    fun encodeIsExactlySized() {
        val bytes = PayloadCodec.encode(payload())
        // version 2, created 8, app "0.4.0" 4+5, sort 1, count 4,
        // entry: id "e1" 4+2, created 8, sort 8, count 4,
        // version: id "e1-v1" 4+5, no 4, created 8, title 4+6, url 1+4+10, user 1+4+8, password "k7#Qm2vX!pL9-1" 4+14,
        // note 1
        val expected = 2 + 8 + 9 + 1 + 4 + (6 + 8 + 8 + 4) + (9 + 4 + 8 + 10 + 15 + 13 + 18 + 1)
        assertEquals(expected, bytes.size)
    }

    private fun indexOf(
        haystack: ByteArray,
        needle: ByteArray,
    ): Int = (0..haystack.size - needle.size).first { i -> needle.indices.all { haystack[i + it] == needle[it] } }

    /** The url flag sits right after the title bytes "GitHub". */
    private fun indexOfUrlFlag(bytes: ByteArray): Int = indexOf(bytes, "GitHub".toByteArray()) + "GitHub".length

    private companion object {
        val FIELDS = EntryFields("GitHub", "github.com", "budi-dev")
    }
}
