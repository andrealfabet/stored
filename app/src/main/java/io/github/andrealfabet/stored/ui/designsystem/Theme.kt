package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * The Stored theme (REQ-10.1). Components read [StoredTheme]; the Material scheme is mapped from the same
 * tokens only so stray Material defaults (ripples, text selection) match, never the default purple theme.
 */
@Composable
fun StoredTheme(content: @Composable () -> Unit) {
    val colors = StoredColors()
    val type = StoredTypography()
    CompositionLocalProvider(
        LocalStoredColors provides colors,
        LocalStoredTypography provides type,
        LocalStoredShapes provides StoredShapes(),
    ) {
        MaterialTheme(
            colorScheme = materialColors(colors),
            typography = materialTypography(type),
            content = content,
        )
    }
}

object StoredTheme {
    val colors: StoredColors
        @Composable @ReadOnlyComposable
        get() = LocalStoredColors.current

    val typography: StoredTypography
        @Composable @ReadOnlyComposable
        get() = LocalStoredTypography.current

    val shapes: StoredShapes
        @Composable @ReadOnlyComposable
        get() = LocalStoredShapes.current
}

internal fun materialColors(c: StoredColors) =
    lightColorScheme(
        primary = c.amber,
        onPrimary = c.ink,
        primaryContainer = c.amberTint,
        onPrimaryContainer = c.ink,
        secondary = c.ink,
        onSecondary = c.surface,
        background = c.background,
        onBackground = c.ink,
        surface = c.surface,
        onSurface = c.ink,
        surfaceVariant = c.field,
        onSurfaceVariant = c.ink2,
        outline = c.outline,
        outlineVariant = c.line,
        error = c.danger,
        onError = c.surface,
        errorContainer = c.dangerTint,
        onErrorContainer = c.ink,
    )

internal fun materialTypography(t: StoredTypography) =
    Typography(
        displaySmall = t.display,
        headlineSmall = t.heading,
        titleLarge = t.title,
        titleMedium = t.bodyStrong,
        bodyLarge = t.input,
        bodyMedium = t.body,
        bodySmall = t.secondary,
        labelLarge = t.button,
        labelMedium = t.label,
    )
