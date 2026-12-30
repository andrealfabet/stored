package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import java.util.Locale

/** Number of avatar tints in [EntryListScreen]'s palette. */
internal const val AVATAR_TINTS = 5

/**
 * One row of the entry list (REQ-11.3): never a password, only what the row shows (REQ-11.4).
 * [subtitle] is null when there is neither username nor URL; the screen then shows "Tanpa username".
 * [username] is kept apart for the "Lihat password" popup (ui-15).
 */
data class EntryListRow(
    val id: String,
    val title: String,
    val subtitle: String?,
    val username: String?,
    val initial: String,
    val tint: Int,
)

/** Maps a list projection to a row. Pure and cheap: no decryption, no database (REQ-NF.6). */
fun EntryRowProjection.toListRow(locale: Locale = Locale.getDefault()): EntryListRow {
    val host = url?.let(::hostOf)?.takeIf { it.isNotEmpty() }
    val user = username?.takeIf { it.isNotBlank() }
    val subtitle =
        when {
            user != null && host != null -> "$user · $host"
            else -> user ?: host
        }
    return EntryListRow(
        id = id,
        title = title,
        subtitle = subtitle,
        username = user,
        initial = initialOf(title, locale),
        tint = Math.floorMod(id.hashCode(), AVATAR_TINTS),
    )
}

/** The first character of the title, upper-cased; surrogate pairs (emoji) stay whole. */
internal fun initialOf(
    title: String,
    locale: Locale,
): String {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return "?"
    val end = trimmed.offsetByCodePoints(0, 1)
    return trimmed.substring(0, end).uppercase(locale)
}

/**
 * The host part of a URL as typed by the user, with or without a scheme: "https://user@mail.kantor.co.id:443/x"
 * gives "mail.kantor.co.id", "github.com" stays "github.com". No network, no validation.
 */
internal fun hostOf(url: String): String {
    var rest = url.trim()
    val scheme = rest.indexOf("://")
    if (scheme >= 0) rest = rest.substring(scheme + SCHEME_SEPARATOR.length)
    rest = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    rest = rest.substringAfterLast('@')
    // Keep IPv6 literals in brackets whole; drop a port otherwise.
    return if (rest.startsWith("[")) rest.substringBefore(']') + "]" else rest.substringBefore(':')
}

private const val SCHEME_SEPARATOR = "://"
