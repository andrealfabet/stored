package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Task 18.5: REQ-12.1 to REQ-12.3, REQ-18.2, REQ-18.3. */
class ListOrderTest {
    private val indonesian = Locale.forLanguageTag("id-ID")

    private fun row(
        id: String,
        title: String,
        url: String? = null,
        username: String? = null,
    ) = EntryRowProjection(id, sortIndex = 0, title, url, username, changedAt = 0)

    private fun List<EntryRowProjection>.titles() = map { it.title }

    private fun List<EntryRowProjection>.ids() = map { it.id }

    private val mixed =
        listOf(
            row("1", "zeta"),
            row("2", "Alpha"),
            row("3", "édith"),
            row("4", "alpha2"),
            row("5", "Bank"),
            row("6", "edith"),
        )

    @Test
    fun aToZIgnoresCaseAndUsesLanguageRules() {
        // "édith" sorts with the e's, not after z as a raw code-point compare would put it.
        assertEquals(
            listOf("Alpha", "alpha2", "Bank", "edith", "édith", "zeta"),
            ListOrder.sort(mixed, SortMode.AZ, indonesian).titles(),
        )
    }

    @Test
    fun zToAIsTheReverseTitleOrder() {
        assertEquals(
            listOf("zeta", "édith", "edith", "Bank", "alpha2", "Alpha"),
            ListOrder.sort(mixed, SortMode.ZA, indonesian).titles(),
        )
    }

    @Test
    fun equalTitlesFallBackToId() {
        val rows = listOf(row("b", "GitHub"), row("c", "github"), row("a", "GITHUB"))
        assertEquals(listOf("a", "b", "c"), ListOrder.sort(rows, SortMode.AZ, indonesian).ids())
        assertEquals(listOf("a", "b", "c"), ListOrder.sort(rows, SortMode.ZA, indonesian).ids())
    }

    @Test
    fun recentIsNewestFirst() {
        val rows =
            listOf(
                row("a", "A").copy(changedAt = 10),
                row("b", "B").copy(changedAt = 30),
                row("c", "C").copy(changedAt = 20),
            )
        assertEquals(listOf("b", "c", "a"), ListOrder.sort(rows, SortMode.RECENT, indonesian).ids())
    }

    @Test
    fun manualFollowsSortIndexIncludingNegatives() {
        val rows = listOf(row("a", "A").copy(sortIndex = 1), row("b", "B").copy(sortIndex = -2), row("c", "C"))
        assertEquals(listOf("b", "c", "a"), ListOrder.sort(rows, SortMode.MANUAL, indonesian).ids())
    }

    private val searchable =
        listOf(
            row("1", "Bank Utama", url = "bankutama.co.id", username = "budi.santoso"),
            row("2", "GitHub", url = "github.com", username = "dev.budi"),
            row("3", "Wi-Fi kantor"),
            row("4", "Netflix", url = "netflix.com", username = "keluarga@surel.id"),
        )

    @Test
    fun searchMatchesTitleUrlAndUsernameIgnoringCase() {
        assertEquals(listOf("2"), ListOrder.filter(searchable, "GITHUB").ids())
        assertEquals(listOf("1"), ListOrder.filter(searchable, "co.id").ids())
        assertEquals(listOf("1", "2"), ListOrder.filter(searchable, "Budi").ids())
        assertEquals(listOf("3"), ListOrder.filter(searchable, "wi-fi").ids())
    }

    @Test
    fun blankSearchKeepsEverythingAndQueryIsTrimmed() {
        assertEquals(searchable, ListOrder.filter(searchable, ""))
        assertEquals(searchable, ListOrder.filter(searchable, "   "))
        assertEquals(listOf("4"), ListOrder.filter(searchable, "  netflix ").ids())
    }

    @Test
    fun noMatchGivesAnEmptyList() {
        assertTrue(ListOrder.filter(searchable, "k7#Qm2vX").isEmpty())
    }

    @Test
    fun searchResultsKeepTheChosenOrder() {
        assertEquals(
            listOf("Bank Utama", "GitHub"),
            ListOrder.apply(searchable, "budi", SortMode.AZ, indonesian).titles(),
        )
        assertEquals(
            listOf("GitHub", "Bank Utama"),
            ListOrder.apply(searchable, "budi", SortMode.ZA, indonesian).titles(),
        )
    }

    @Test
    fun rowsCarryNoPasswordToMatch() {
        // The projection has no password field, so a search cannot reach one (REQ-12.2).
        val names = EntryRowProjection::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue(names.none { "password" in it })
    }
}
