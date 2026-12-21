package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/**
 * Search and order for the entry list, in memory (spec 2 ADR-17). Pure: no database, no password (the rows have
 * no password field, so a search can never match one, REQ-12.2).
 */
object ListOrder {
    private val NEWEST_FIRST = compareByDescending<EntryRowProjection> { it.changedAt }.thenBy { it.id }
    private val MANUAL = compareBy<EntryRowProjection> { it.sortIndex }.thenBy { it.id }

    /** Rows whose title, URL or username contains [query] ignoring case, in [mode] order (REQ-12.1, REQ-12.3). */
    fun apply(
        rows: List<EntryRowProjection>,
        query: String,
        mode: SortMode,
        locale: Locale = Locale.getDefault(),
    ): List<EntryRowProjection> = sort(filter(rows, query), mode, locale)

    /** A blank [query] keeps every row (REQ-12.5). */
    fun filter(
        rows: List<EntryRowProjection>,
        query: String,
    ): List<EntryRowProjection> {
        val q = query.trim()
        if (q.isEmpty()) return rows
        return rows.filter { row ->
            row.title.contains(q, ignoreCase = true) ||
                row.url?.contains(q, ignoreCase = true) == true ||
                row.username?.contains(q, ignoreCase = true) == true
        }
    }

    /**
     * Orders [rows] (REQ-18.2, REQ-18.3). Titles compare by the device language's rules, ignoring case but not
     * accents (Collator strength SECONDARY). Equal keys fall back to the entry id, so the order is stable.
     */
    fun sort(
        rows: List<EntryRowProjection>,
        mode: SortMode,
        locale: Locale = Locale.getDefault(),
    ): List<EntryRowProjection> =
        when (mode) {
            SortMode.AZ -> byTitle(rows, locale, descending = false)
            SortMode.ZA -> byTitle(rows, locale, descending = true)
            SortMode.RECENT -> rows.sortedWith(NEWEST_FIRST)
            SortMode.MANUAL -> rows.sortedWith(MANUAL)
        }

    private fun byTitle(
        rows: List<EntryRowProjection>,
        locale: Locale,
        descending: Boolean,
    ): List<EntryRowProjection> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        // One CollationKey per row instead of a full collation per comparison.
        val keyed = rows.map { collator.getCollationKey(it.title) to it }
        val byTitle = compareBy<Pair<CollationKey, EntryRowProjection>> { it.first }
        val order = if (descending) byTitle.reversed() else byTitle
        return keyed.sortedWith(order.thenBy { it.second.id }).map { it.second }
    }
}
