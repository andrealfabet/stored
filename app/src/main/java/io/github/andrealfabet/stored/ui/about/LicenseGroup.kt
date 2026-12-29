package io.github.andrealfabet.stored.ui.about

import android.content.res.AssetManager

/** One licence, the libraries under it ("group:name version") and its full text. */
data class LicenseGroup(
    val id: String,
    val title: String,
    val libraries: List<String>,
    val text: String,
)

/** Reads the notices that `:app:generateLicenseNotices` writes into the assets (ADR-47). Blocking. */
internal fun readLicenses(assets: AssetManager): List<LicenseGroup> {
    fun read(name: String) = assets.open("licenses/$name").bufferedReader().use { it.readText() }
    return parseNotices(read("notices.txt")) { id -> read("texts/$id.txt") }
}

/** `[id] Title` starts a licence; every other non-empty line is one library of it. */
internal fun parseNotices(
    notices: String,
    textOf: (String) -> String,
): List<LicenseGroup> =
    notices
        .replace("\r\n", "\n")
        .split("\n\n")
        .map { block -> block.lines().filter(String::isNotBlank) }
        .filter { it.isNotEmpty() }
        .map { lines ->
            val header = lines.first()
            require(header.startsWith("[") && "] " in header) { "Not a licence header: $header" }
            val id = header.substring(1, header.indexOf("] "))
            LicenseGroup(id, header.substringAfter("] "), lines.drop(1), textOf(id).replace("\r\n", "\n").trim('\n'))
        }
