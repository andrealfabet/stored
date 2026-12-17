package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colour tokens from the "Fondasi desain UI" sheet (ui-00, REQ-10.1). Text contrast on [background]:
 * ink 15.7:1, ink2 7.7:1, ink3 5.0:1; ink on amber 10.2:1. Amber is never a text colour.
 */
@Immutable
data class StoredColors(
    val background: Color = Color(0xFFF5F5F2),
    val surface: Color = Color(0xFFFFFFFF),
    val ink: Color = Color(0xFF1B1B1F),
    val ink2: Color = Color(0xFF4A4D55),
    val ink3: Color = Color(0xFF666A73),
    val line: Color = Color(0xFFE3E3DE),
    val field: Color = Color(0xFFEBEBE6),
    val amber: Color = Color(0xFFF2C14E),
    val amberTint: Color = Color(0xFFFCEFC7),
    val amberInk: Color = Color(0xFF7A5600),
    val danger: Color = Color(0xFFB3261E),
    val dangerTint: Color = Color(0xFFFBE7E5),
    val success: Color = Color(0xFF1E6B45),
    val successTint: Color = Color(0xFFE3F2E9),
    /** Secondary button border and switch track when off (component values on the sheet). */
    val outline: Color = Color(0xFFC9C9C2),
    /** Text on a disabled button. */
    val disabledInk: Color = Color(0xFF5E626A),
    /** Empty PIN dot ring. */
    val dotEmpty: Color = Color(0xFFA9ACB2),
)

val LocalStoredColors = staticCompositionLocalOf { StoredColors() }
