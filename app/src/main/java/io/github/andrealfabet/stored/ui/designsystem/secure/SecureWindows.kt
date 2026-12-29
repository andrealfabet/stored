package io.github.andrealfabet.stored.ui.designsystem.secure

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.scrollIfTaller

/*
 * Every Dialog, Popup and bottom sheet opens a window of its own, so the Activity's FLAG_SECURE does not
 * cover it (ADR-5, REQ-7.2). These wrappers are the only place the raw APIs may be imported (detekt
 * ForbiddenImport); each always sets SecureFlagPolicy.SecureOn and offers no way to turn it off.
 */

@Composable
fun SecureDialog(
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    usePlatformDefaultWidth: Boolean = true,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnBackPress = dismissOnBackPress,
                dismissOnClickOutside = dismissOnClickOutside,
                securePolicy = SecureFlagPolicy.SecureOn,
                usePlatformDefaultWidth = usePlatformDefaultWidth,
            ),
        content = content,
    )
}

@Composable
fun SecureAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        // A long message at a large font size scrolls; the buttons stay on screen (REQ-35.2).
        text = text?.let { { Box(Modifier.scrollIfTaller(rememberScrollState())) { it() } } },
        shape = StoredTheme.shapes.large,
        containerColor = StoredTheme.colors.surface,
        titleContentColor = StoredTheme.colors.ink,
        textContentColor = StoredTheme.colors.ink2,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}

@Composable
fun SecurePopup(
    onDismissRequest: (() -> Unit)? = null,
    alignment: Alignment = Alignment.TopStart,
    offset: IntOffset = IntOffset.Zero,
    focusable: Boolean = false,
    content: @Composable () -> Unit,
) {
    Popup(
        alignment = alignment,
        offset = offset,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = focusable, securePolicy = SecureFlagPolicy.SecureOn),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecureBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        containerColor = StoredTheme.colors.surface,
        contentColor = StoredTheme.colors.ink,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) { Box(Modifier.scrollIfTaller(rememberScrollState())) { content() } }
}
