package io.github.andrealfabet.stored.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureBottomSheet

/** A single-choice list in a secure sheet (REQ-7.2): "Kunci otomatis" (REQ-9.4) and "Hapus clipboard" (REQ-19.6). */
@OptIn(ExperimentalMaterial3Api::class) // SecureBottomSheet's default sheet state.
@Composable
internal fun <T> ChoiceSheet(
    title: String,
    options: List<T>,
    current: T,
    label: (T) -> Int,
    tag: (T) -> String,
    onChosen: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    SecureBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                title,
                style = t.heading,
                color = c.ink,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp).semantics { heading() },
            )
            for (option in options) {
                val selected = option == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(selected = selected, role = Role.RadioButton) { onChosen(option) }
                        .padding(horizontal = 24.dp)
                        .testTag(tag(option)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(label(option)),
                        style = t.body,
                        color = c.ink,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            StoredIcons.Check,
                            contentDescription = null,
                            tint = c.ink,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}
