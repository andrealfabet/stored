package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Task 21.1: what a list row shows (REQ-11.3). */
class EntryListRowTest {
    private fun row(
        title: String = "GitHub",
        url: String? = null,
        username: String? = null,
        id: String = "id-1",
    ) = EntryRowProjection(id, sortIndex = 0, title = title, url = url, username = username, changedAt = 0)
        .toListRow(Locale.ROOT)

    @Test
    fun usernameAndHost() {
        assertEquals("dev.budi · github.com", row(url = "https://github.com/login", username = "dev.budi").subtitle)
    }

    @Test
    fun hostOnlyWithoutUsername() {
        assertEquals("bankutama.co.id", row(url = "bankutama.co.id").subtitle)
    }

    @Test
    fun usernameOnlyWithoutUrl() {
        assertEquals("admin", row(username = "admin").subtitle)
    }

    @Test
    fun nothingMeansTanpaUsername() {
        assertNull(row().subtitle)
        assertNull(row(url = "", username = "  ").subtitle)
    }

    @Test
    fun hostIgnoresSchemeUserinfoPortPathQueryAndFragment() {
        assertEquals("github.com", hostOf("github.com"))
        assertEquals("mail.kantor.co.id", hostOf("https://user:pw@mail.kantor.co.id:8443/a/b?c=d#e"))
        assertEquals("192.168.1.1", hostOf("192.168.1.1"))
        assertEquals("192.168.1.1", hostOf("http://192.168.1.1:8080"))
        assertEquals("staging.kantor.co.id", hostOf("  staging.kantor.co.id/deploy "))
        assertEquals("[::1]", hostOf("http://[::1]:80/"))
    }

    @Test
    fun initialIsTheFirstCharacterUpperCased() {
        assertEquals("G", row(title = "github").initial)
        assertEquals("É", row(title = " édith").initial)
        assertEquals("1", row(title = "1Password").initial)
        assertEquals("🔑", row(title = "🔑 kunci").initial)
    }

    @Test
    fun tintIsStableAndInRange() {
        for (i in 0 until 200) {
            val tint = row(id = "entry-$i").tint
            assertTrue(tint in 0 until AVATAR_TINTS)
            assertEquals(tint, row(id = "entry-$i", title = "renamed").tint)
        }
    }
}
