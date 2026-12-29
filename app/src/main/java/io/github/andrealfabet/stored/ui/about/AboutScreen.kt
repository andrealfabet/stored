package io.github.andrealfabet.stored.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredMark
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.settings.SectionHeading
import io.github.andrealfabet.stored.ui.settings.SettingsCard
import io.github.andrealfabet.stored.ui.settings.SettingsTopBar

/** Test tag of a licence's "Lihat teks lisensi" row. */
fun licenseToggleTag(id: String) = "license_toggle_$id"

/** Test tag of a licence's full text, present only while it is expanded. */
fun licenseTextTag(id: String) = "license_text_$id"

/** "Tentang Stored": the installed version and the licence of every library in the app (REQ-36.6, ADR-47). */
@Composable
fun AboutScreen(
    state: AboutUiState,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(StoredTheme.colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsTopBar(stringResource(R.string.about_title), onBack)
        if (state is AboutUiState.Ready) {
            IdentityCard(state.version)
            SectionHeading(stringResource(R.string.about_licenses))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.groups.forEach { LicenseCard(it) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun IdentityCard(version: AppVersion) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    SettingsCard {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StoredMark(48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.app_name), style = t.heading, color = c.ink)
                Text(
                    stringResource(R.string.about_version, version.name, version.code),
                    style = t.secondary,
                    color = c.ink2,
                )
            }
        }
    }
}

@Composable
private fun LicenseCard(group: LicenseGroup) {
    val c = StoredTheme.colors
    val t = StoredTheme.typography
    var expanded by rememberSaveable(group.id) { mutableStateOf(false) }
    SettingsCard {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                group.title,
                style = t.body,
                fontWeight = FontWeight.Medium,
                color = c.ink,
                modifier = Modifier.semantics { heading() },
            )
            group.libraries.forEach { Text(it, style = t.caption, color = c.ink2) }
        }
        LicenseToggle(group.id, expanded) { expanded = !expanded }
        if (expanded) {
            // One node per paragraph, so TalkBack does not read a whole licence in one go.
            Column(
                Modifier.testTag(licenseTextTag(group.id)).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                group.text.split(PARAGRAPH_BREAK).filter(String::isNotBlank).forEach {
                    Text(it.trimIndent(), style = t.caption, color = c.ink2)
                }
            }
        }
    }
}

@Composable
private fun LicenseToggle(
    id: String,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val c = StoredTheme.colors
    val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = state }
            .testTag(licenseToggleTag(id))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(if (expanded) R.string.about_license_hide else R.string.about_license_show),
            style = StoredTheme.typography.secondary,
            fontWeight = FontWeight.Medium,
            color = c.ink,
            modifier = Modifier.weight(1f),
        )
        Icon(
            StoredIcons.ChevronDown,
            contentDescription = null,
            tint = c.ink3,
            modifier = Modifier.size(18.dp).rotate(if (expanded) HALF_TURN else 0f),
        )
    }
}

private val PARAGRAPH_BREAK = Regex("\n\\s*\n")
private const val HALF_TURN = 180f
