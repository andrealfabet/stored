package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

/** Known-answer tests from RFC 5869 appendix A (SHA-256 cases 1-3). */
class HkdfTest {
    @Test
    fun rfc5869Case1() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = hex("000102030405060708090a0b0c")
        val info = hex("f0f1f2f3f4f5f6f7f8f9")
        assertArrayEquals(
            hex("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5"),
            Hkdf.extract(salt, ikm),
        )
        assertArrayEquals(
            hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"),
            Hkdf.derive(ikm, salt, info, 42),
        )
    }

    @Test
    fun rfc5869Case2() {
        val ikm = range(0x00, 80)
        val salt = range(0x60, 80)
        val info = range(0xb0, 80)
        assertArrayEquals(
            hex("06a6b88c5853361a06104c9ceb35b45cef760014904671014a193f40c15fc244"),
            Hkdf.extract(salt, ikm),
        )
        assertArrayEquals(
            hex(
                "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c" +
                    "59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71" +
                    "cc30c58179ec3e87c14c01d5c1f3434f1d87",
            ),
            Hkdf.derive(ikm, salt, info, 82),
        )
    }

    @Test
    fun rfc5869Case3EmptySaltAndInfo() {
        val ikm = ByteArray(22) { 0x0b }
        assertArrayEquals(
            hex("19ef24a32c717b167f33a91d6f648bdf96596776afdb6377ac434c1c293ccb04"),
            Hkdf.extract(ByteArray(0), ikm),
        )
        assertArrayEquals(
            hex("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8"),
            Hkdf.derive(ikm, ByteArray(0), ByteArray(0), 42),
        )
    }

    @Test
    fun dbAndFieldLabelsGiveDistinct32ByteKeys() {
        val vk = ByteArray(32) { (it * 7).toByte() }
        val dbKey = Hkdf.deriveKey(vk, Hkdf.INFO_DB_KEY)
        val fieldKey = Hkdf.deriveKey(vk, Hkdf.INFO_FIELD_KEY)
        assertEquals(32, dbKey.size)
        assertEquals(32, fieldKey.size)
        assertFalse(dbKey.contentEquals(fieldKey))
        assertArrayEquals(dbKey, Hkdf.deriveKey(vk, Hkdf.INFO_DB_KEY))
    }

    @Test
    fun snapshotLabelGivesAThirdDistinctKey() {
        val vk = ByteArray(32) { (it * 7).toByte() }
        val snapshot = Hkdf.deriveKey(vk, Hkdf.INFO_SNAPSHOT_KEY)
        assertEquals(32, snapshot.size)
        assertFalse(snapshot.contentEquals(Hkdf.deriveKey(vk, Hkdf.INFO_DB_KEY)))
        assertFalse(snapshot.contentEquals(Hkdf.deriveKey(vk, Hkdf.INFO_FIELD_KEY)))
    }

    @Test
    fun differentVaultKeysGiveDifferentDbKeys() {
        val a = Hkdf.deriveKey(ByteArray(32) { 1 }, Hkdf.INFO_DB_KEY)
        val b = Hkdf.deriveKey(ByteArray(32) { 2 }, Hkdf.INFO_DB_KEY)
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun rejectsOutOfRangeLength() {
        val prk = ByteArray(32)
        assertThrows(IllegalArgumentException::class.java) { Hkdf.expand(prk, ByteArray(0), 0) }
        assertThrows(IllegalArgumentException::class.java) {
            Hkdf.expand(prk, ByteArray(0), Hkdf.MAX_OUTPUT_BYTES + 1)
        }
        assertEquals(Hkdf.MAX_OUTPUT_BYTES, Hkdf.expand(prk, ByteArray(0), Hkdf.MAX_OUTPUT_BYTES).size)
    }

    @Test
    fun rejectsShortPrk() {
        assertThrows(IllegalArgumentException::class.java) { Hkdf.expand(ByteArray(16), ByteArray(0), 32) }
    }

    private fun range(
        start: Int,
        count: Int,
    ) = ByteArray(count) { (start + it).toByte() }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
