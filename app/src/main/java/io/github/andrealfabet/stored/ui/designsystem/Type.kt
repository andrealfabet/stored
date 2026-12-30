package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R

/** Bundled, Latin-subset fonts (ADR-7): no Downloadable Fonts provider, no network. */
object StoredFonts {
    val spaceGrotesk =
        FontFamily(
            Font(R.font.space_grotesk_medium, FontWeight.Medium),
            Font(R.font.space_grotesk_semibold, FontWeight.SemiBold),
        )
    val inter =
        FontFamily(
            Font(R.font.inter_regular, FontWeight.Normal),
            Font(R.font.inter_medium, FontWeight.Medium),
            Font(R.font.inter_semibold, FontWeight.SemiBold),
        )
}

/** Type scale from the Fondasi sheet: Space Grotesk for headings and PIN digits, Inter for the rest. */
@Immutable
data class StoredTypography(
    val display: TextStyle =
        TextStyle(
            fontFamily = StoredFonts.spaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.01).em,
        ),
    val title: TextStyle =
        TextStyle(
            fontFamily = StoredFonts.spaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.01).em,
        ),
    /** Lock screen heading in ui-03 ("Stored terkunci"). */
    val heading: TextStyle =
        TextStyle(
            fontFamily = StoredFonts.spaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
        ),
    val pinDigit: TextStyle =
        TextStyle(
            fontFamily = StoredFonts.spaceGrotesk,
            fontWeight = FontWeight.Medium,
            fontSize = 28.sp,
            lineHeight = 28.sp,
        ),
    val bodyStrong: TextStyle =
        inter(FontWeight.SemiBold, 16, 22),
    val body: TextStyle =
        inter(FontWeight.Normal, 15, 22),
    val secondary: TextStyle =
        inter(FontWeight.Normal, 14, 20),
    val label: TextStyle =
        TextStyle(
            fontFamily = StoredFonts.inter,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.06.em,
        ),
    /** Field label above a field: Inter 600 13/18, no tracking. */
    val fieldLabel: TextStyle =
        inter(FontWeight.SemiBold, 13, 18),
    /** Error line under a field, swatch notes: Inter 400 13/18. */
    val caption: TextStyle =
        inter(FontWeight.Normal, 13, 18),
    /** Warning note text: Inter 400 14/21. */
    val note: TextStyle =
        inter(FontWeight.Normal, 14, 21),
    /** Snackbar action: Inter 600 15. */
    val snackbarAction: TextStyle =
        inter(FontWeight.SemiBold, 15, 21),
    /** Button text: Inter 600 16. */
    val button: TextStyle =
        inter(FontWeight.SemiBold, 16, 22),
    /** Text typed into a field: Inter 400 16/24. */
    val input: TextStyle =
        inter(FontWeight.Normal, 16, 24),
    /**
     * Password in the "Lihat password" popup (ui-15): monospace 600 28/36. The system monospace face, because no
     * monospace font is bundled (ADR-7 forbids downloading one).
     */
    val passwordChar: TextStyle =
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp,
            lineHeight = 36.sp,
        ),
)

private fun inter(
    weight: FontWeight,
    size: Int,
    line: Int,
) = TextStyle(fontFamily = StoredFonts.inter, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

val LocalStoredTypography = staticCompositionLocalOf { StoredTypography() }
