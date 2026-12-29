package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The stroke icons drawn on the Fondasi sheet (24 grid, 2 px round stroke). Kept here instead of the
 * Material icon library so the APK carries only what Stored draws. Tint them with Icon's tint.
 */
object StoredIcons {
    val Fingerprint =
        icon(
            "Fingerprint",
            "M6.5 7.5A7 7 0 0 1 19 12v1.5",
            "M4.6 10.5A7.6 7.6 0 0 0 4.5 12c0 2 .4 3.6 1 5",
            "M8.5 19.5c-.7-1.6-1-3.4-1-5.5V12a4.5 4.5 0 0 1 9 0v2c0 1.8-.3 3.6-.8 5",
            "M12 12v2.5c0 2.3.5 4.4 1.3 6",
            "M18.8 16.5c-.2 1-.5 2-.9 3",
        )
    val Backspace = icon("Backspace", "M21 5H9l-6 7 6 7h12a1 1 0 0 0 1-1V6a1 1 0 0 0-1-1z", "M17 9l-6 6M11 9l6 6")
    val Warning = icon("Warning", "M12 3.5l9.5 16.5h-19z", "M12 10v4.5M12 17.2v.1")
    val Copy =
        icon(
            "Copy",
            "M11 9h7a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2h-7a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z",
            "M5 15V6a2 2 0 0 1 2-2h8",
        )
    val Eye =
        icon(
            "Eye",
            "M2.5 12S6 5 12 5s9.5 7 9.5 7-3.5 7-9.5 7S2.5 12 2.5 12z",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        )
    val EyeOff =
        icon(
            "EyeOff",
            "M2.5 12S6 5 12 5s9.5 7 9.5 7-3.5 7-9.5 7S2.5 12 2.5 12z",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
            "M4 20L20 4",
        )
    val Trash = icon("Trash", "M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3")
    val Check = icon("Check", "M5 12.5l4.5 4.5L19 7.5")
    val Clock = icon("Clock", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M12 7v5l3 2")
    val Info = icon("Info", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M12 11v5.5M12 7.5v.1")
    val Back = icon("Back", "M15 5l-7 7 7 7")
    val ChevronRight = icon("ChevronRight", "M9 5l7 7-7 7")
    val Lock =
        icon(
            "Lock",
            "M7 11h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z",
            "M8 11V7a4 4 0 0 1 8 0v4",
        )
    val Plus = icon("Plus", "M12 5v14M5 12h14")
    val Search = icon("Search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0", "M20 20l-3.5-3.5")
    val Close = icon("Close", "M6 6l12 12M18 6L6 18")
    val Sort = icon("Sort", "M7 4v16M3 8l4-4 4 4M17 20V4M13 16l4 4 4-4")
    val SortAz = icon("SortAz", "M4 18l4-12 4 12M5.3 14h5.4", "M15 6h5l-5 12h5")
    val SortZa = icon("SortZa", "M4 6h5l-5 12h5", "M13 18l4-12 4 12M14.3 14h5.4")
    val DragHandle = icon("DragHandle", "M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01")
    val ChevronDown = icon("ChevronDown", "M6 9l6 6 6-6")
    val Edit = icon("Edit", "M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16v4z", "M13.5 6.5l4 4")
    val Settings =
        icon(
            "Settings",
            "M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
            "M12 2.5v3M12 18.5v3M2.5 12h3M18.5 12h3",
            "M5.3 5.3l2.1 2.1M16.6 16.6l2.1 2.1M5.3 18.7l2.1-2.1M16.6 7.4l2.1-2.1",
        )
    val Key = icon("Key", "M4 15a4 4 0 1 0 8 0a4 4 0 1 0-8 0", "M11 12l9-9M16 7l3 3")
    val Shield = icon("Shield", "M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z")

    /** Arrow out of a tray: "Backup vault" (ui-11, ui-12). */
    val Upload = icon("Upload", "M12 15V3M7 8l5-5 5 5", "M5 15v4a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-4")

    /** Arrow into a tray: "Import backup" (ui-11). */
    val Download = icon("Download", "M12 3v12M7 10l5 5 5-5", "M5 15v4a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-4")

    /** Arrow turning back: "Batalkan import terakhir" (REQ-30.1). */
    val Undo = icon("Undo", "M9 14L4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11")

    /** A sheet with a folded corner: the chosen backup file (ui-13). */
    val File = icon("File", "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z", "M14 3v5h5")

    private fun icon(
        name: String,
        vararg paths: String,
    ): ImageVector {
        val builder =
            ImageVector.Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
        for (d in paths) {
            builder.addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }
}
