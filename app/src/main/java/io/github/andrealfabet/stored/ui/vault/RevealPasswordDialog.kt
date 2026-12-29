package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.scrollIfTaller
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureDialog
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Test tag of the popup's content. */
const val REVEAL_TAG = "reveal_password"

private const val MILLIS_PER_SECOND = 1_000L
private const val SECONDS_PER_MINUTE = 60
private const val STACK_BUTTONS_ABOVE = 1.3f

/** A 22 dp cell for a 28 sp character. */
private const val CELL_WIDTH_RATIO = 22f / 28f

/**
 * "Lihat password" popup (ui-15, REQ-15) in a [SecureDialog] (FLAG_SECURE, REQ-15.7).
 *
 * The password is read with [read] when the popup opens and lives only here, as a [CharArray] (REQ-15.8): it is
 * zero-filled when the popup leaves composition for any reason, whether "Tutup", 60 seconds, the app going to the
 * background ([appLifecycle] ON_STOP), or a lock that drops the vault branch. The screen is kept on while it is
 * open (REQ-15.6). Nothing here is a live region, so TalkBack only reads the password when the user focuses it
 * (REQ-15.9).
 */
@Composable
fun RevealPasswordDialog(
    row: EntryListRow,
    read: suspend () -> CharArray?,
    onCopy: () -> Unit,
    onClose: () -> Unit,
    appLifecycle: Lifecycle = ProcessLifecycleOwner.get().lifecycle,
) {
    val close by rememberUpdatedState(onClose)
    var chars by remember { mutableStateOf<CharArray?>(null) }
    var secondsLeft by remember { mutableIntStateOf(REVEAL_SECONDS) }

    LaunchedEffect(row.id) {
        // Not cancellable, so a result that arrives after the popup closed is still wiped below.
        val loaded = withContext(NonCancellable) { read() }
        if (isActive) chars = loaded else loaded?.fill('\u0000')
    }
    DisposableEffect(Unit) {
        onDispose {
            chars?.fill('\u0000')
            chars = null
        }
    }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(MILLIS_PER_SECOND)
            secondsLeft--
        }
        close()
    }
    DisposableEffect(appLifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) close() }
        appLifecycle.addObserver(observer)
        onDispose { appLifecycle.removeObserver(observer) }
    }
    KeepScreenOn()

    SecureDialog(onDismissRequest = onClose, usePlatformDefaultWidth = false) {
        val password = chars
        if (password != null) {
            RevealCard(row, password, secondsLeft, onCopy, onClose)
        }
    }
}

@Composable
private fun RevealCard(
    row: EntryListRow,
    password: CharArray,
    secondsLeft: Int,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    val c = StoredTheme.colors
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(c.surface)
            .scrollIfTaller(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 20.dp)
            .testTag(REVEAL_TAG),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        RevealHeader(row, password.size)
        PasswordGroups(password)
        Legend()
        Countdown(secondsLeft)
        RevealButtons(onCopy, onClose)
    }
}

/** Side by side, or one under the other when a large font size leaves no room for the words (REQ-35.2). */
@Composable
private fun RevealButtons(
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    val copy: @Composable (Modifier) -> Unit = {
        StoredButton(stringResource(R.string.reveal_copy), onCopy, it, ButtonVariant.Secondary, icon = StoredIcons.Copy)
    }
    val close: @Composable (Modifier) -> Unit = {
        StoredButton(stringResource(R.string.reveal_close), onClose, it, ButtonVariant.Dark)
    }
    if (LocalDensity.current.fontScale > STACK_BUTTONS_ABOVE) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            copy(Modifier.fillMaxWidth())
            close(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            copy(Modifier.weight(1f))
            close(Modifier.weight(1f))
        }
    }
}

@Composable
private fun RevealHeader(
    row: EntryListRow,
    length: Int,
) {
    val c = StoredTheme.colors
    val meta =
        row.username?.let { pluralStringResource(R.plurals.reveal_meta, length, it, length) }
            ?: pluralStringResource(R.plurals.reveal_length, length, length)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(row)
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                style = StoredTheme.typography.title.copy(fontSize = 20.sp, lineHeight = 26.sp),
                color = c.ink,
            )
            Text(meta, style = StoredTheme.typography.secondary, color = c.ink3)
        }
    }
}

/** The password in groups of 4 with their positions (REQ-15.2), each group one TalkBack stop. */
@Composable
private fun PasswordGroups(password: CharArray) {
    val c = StoredTheme.colors
    val label = stringResource(R.string.reveal_password)
    FlowRow(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(c.background)
            .padding(start = 8.dp, end = 8.dp, top = 20.dp, bottom = 16.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        revealGroups(password.size).forEach { range ->
            Column(
                Modifier.semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row { range.forEach { CharCell(password[it]) } }
                Text(
                    stringResource(R.string.reveal_group, range.first + 1, range.last + 1),
                    style = StoredTheme.typography.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = c.ink3,
                )
            }
        }
    }
}

@Composable
private fun CharCell(char: Char) {
    val charClass = charClassOf(char)
    val color = colorOf(charClass)
    // 22 dp at the normal font size, growing with it. Some phones have a monospace font with a wider W and m.
    val style = StoredTheme.typography.passwordChar
    val width = with(LocalDensity.current) { style.fontSize.toDp() } * CELL_WIDTH_RATIO
    Column(Modifier.width(IntrinsicSize.Max).widthIn(min = width), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(char.toString(), style = style, color = color)
        // Upper case is underlined, so the classes differ by more than colour (REQ-15.3).
        val underline = if (charClass == CharClass.Upper) color else Color.Transparent
        Box(
            Modifier
                .padding(top = 2.dp)
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(underline),
        )
    }
}

@Composable
private fun colorOf(charClass: CharClass): Color {
    val c = StoredTheme.colors
    return when (charClass) {
        CharClass.Upper -> c.ink
        CharClass.Lower -> c.ink2
        CharClass.Digit -> c.charDigit
        CharClass.Symbol -> c.charSymbol
    }
}

@Composable
private fun Legend() {
    val entries =
        listOf(
            CharClass.Upper to R.string.reveal_legend_upper,
            CharClass.Lower to R.string.reveal_legend_lower,
            CharClass.Digit to R.string.reveal_legend_digit,
            CharClass.Symbol to R.string.reveal_legend_symbol,
        )
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { (charClass, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val swatch =
                    if (charClass == CharClass.Upper) {
                        Modifier.size(width = 12.dp, height = 3.dp).clip(RoundedCornerShape(2.dp))
                    } else {
                        Modifier.size(10.dp).clip(RoundedCornerShape(5.dp))
                    }
                Box(swatch.background(colorOf(charClass)))
                Text(
                    stringResource(text),
                    style = StoredTheme.typography.caption.copy(fontSize = 12.sp),
                    color = StoredTheme.colors.ink2,
                )
            }
        }
    }
}

/** Bar and "Tertutup otomatis dalam 0:54 · layar tetap menyala" (REQ-15.5, REQ-15.6). */
@Composable
private fun Countdown(secondsLeft: Int) {
    val c = StoredTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(c.field),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(secondsLeft / REVEAL_SECONDS.toFloat())
                    .height(4.dp)
                    .background(c.ink),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(StoredIcons.Clock, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
            val minutes = secondsLeft / SECONDS_PER_MINUTE
            Text(
                stringResource(R.string.reveal_countdown, minutes, secondsLeft % SECONDS_PER_MINUTE),
                style = StoredTheme.typography.caption,
                color = c.ink3,
            )
        }
    }
}
