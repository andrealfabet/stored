package io.github.andrealfabet.stored.ui.editor

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CHANGED_AT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))

/** "16 Des 2026, 14:02" in the device time zone, as in ui-09 (REQ-13.11). UI text is Indonesian. */
fun formatChangedAt(
    epochMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String = CHANGED_AT.format(Instant.ofEpochMilli(epochMillis).atZone(zone))
