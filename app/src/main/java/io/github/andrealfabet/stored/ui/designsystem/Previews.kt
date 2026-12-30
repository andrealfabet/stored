package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Every colour token as a named swatch, in sheet order. Also used by the instrumented palette test. */
fun StoredColors.swatches(): List<Pair<String, Color>> =
    listOf(
        "background" to background,
        "surface" to surface,
        "ink" to ink,
        "ink-2" to ink2,
        "ink-3" to ink3,
        "line" to line,
        "field" to field,
        "amber" to amber,
        "amber-tint" to amberTint,
        "amber-ink" to amberInk,
        "danger" to danger,
        "danger-tint" to dangerTint,
        "success" to success,
        "success-tint" to successTint,
    )

/** Every type style with its sheet name. */
fun StoredTypography.scale(): List<Pair<String, TextStyle>> =
    listOf(
        "display" to display,
        "title" to title,
        "pin-digit" to pinDigit,
        "body-strong" to bodyStrong,
        "body" to body,
        "secondary" to secondary,
        "label" to label,
    )

@Composable
fun PaletteSheet(modifier: Modifier = Modifier) {
    val c = StoredTheme.colors
    FlowRow(
        modifier.background(c.background).padding(StoredSpacing.m),
        horizontalArrangement = Arrangement.spacedBy(StoredSpacing.m),
        verticalArrangement = Arrangement.spacedBy(StoredSpacing.m),
    ) {
        for ((name, color) in c.swatches()) {
            Column(Modifier.width(96.dp), verticalArrangement = Arrangement.spacedBy(StoredSpacing.xxs)) {
                Box(
                    Modifier
                        .size(96.dp, 48.dp)
                        .clip(StoredTheme.shapes.field)
                        .background(color)
                        .border(1.dp, c.line, StoredTheme.shapes.field)
                        .testTag("swatch_$name"),
                )
                Text(name, style = StoredTheme.typography.fieldLabel, color = c.ink)
            }
        }
    }
}

@Composable
fun TypeScaleSheet(modifier: Modifier = Modifier) {
    val c = StoredTheme.colors
    Column(
        modifier.background(c.surface).padding(StoredSpacing.m),
        verticalArrangement = Arrangement.spacedBy(StoredSpacing.s),
    ) {
        for ((name, style) in StoredTheme.typography.scale()) {
            Row(horizontalArrangement = Arrangement.spacedBy(StoredSpacing.m)) {
                Text(name, style = StoredTheme.typography.caption, color = c.ink3, modifier = Modifier.width(96.dp))
                Text(
                    if (name == "pin-digit") "1 2 3" else "Buat PIN",
                    style = style,
                    color = c.ink,
                    modifier = Modifier.testTag("type_$name"),
                )
            }
        }
    }
}

@Composable
fun ComponentsSheet(modifier: Modifier = Modifier) {
    Column(
        modifier.background(StoredTheme.colors.background).padding(StoredSpacing.m),
        verticalArrangement = Arrangement.spacedBy(StoredSpacing.s),
    ) {
        StoredButton("Simpan", {})
        StoredButton("Ganti vault", {}, variant = ButtonVariant.Dark)
        StoredButton("Hapus 3 entri", {}, variant = ButtonVariant.Danger, icon = StoredIcons.Trash)
        StoredButton("Pulihkan", {}, variant = ButtonVariant.Secondary)
        StoredButton("Nanti saja", {}, variant = ButtonVariant.Text)
        StoredButton("Lanjut", {}, enabled = false)
        StoredTextField("dev.budi", {}, "Field normal", trailing = { StoredIconButton(StoredIcons.Copy, "Salin", {}) })
        StoredTextField("salah", {}, "Field error", password = true, errorText = "Password salah atau file rusak.")
        StoredFormTextField(rememberTextFieldState("Spotify"), "Judul")
        StoredSecureTextField(rememberTextFieldState("rahasia"), "Password")
        Row(horizontalArrangement = Arrangement.spacedBy(StoredSpacing.m)) {
            StoredSwitch(true, {}, "Aktif")
            StoredSwitch(false, {}, "Mati")
        }
        StoredSnackbar("Spotify dihapus", actionLabel = "Urungkan")
        WarningNote("Password backup tidak bisa dipulihkan.")
    }
}

@Preview(name = "Palette", widthDp = 360)
@Composable
private fun PalettePreview() = StoredTheme { PaletteSheet() }

@Preview(name = "Type scale", widthDp = 360)
@Composable
private fun TypeScalePreview() = StoredTheme { TypeScaleSheet() }

@Preview(name = "Components", widthDp = 360, heightDp = 900)
@Composable
private fun ComponentsPreview() = StoredTheme { ComponentsSheet() }

@Preview(name = "PIN keypad", widthDp = 360)
@Composable
private fun PinKeypadPreview() =
    StoredTheme {
        Column(
            Modifier.background(StoredTheme.colors.background).padding(StoredSpacing.l),
            verticalArrangement = Arrangement.spacedBy(StoredSpacing.xl),
        ) {
            PinDots(3)
            PinKeypad(onDigit = {}, onDelete = {}, onBiometric = {})
        }
    }
