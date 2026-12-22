package io.github.andrealfabet.stored.ui.vault

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

/** Localised labels of a row's TalkBack actions. */
internal class RowLabels(
    val copy: String,
    val reveal: String,
    val edit: String,
    val delete: String,
    val select: String,
    /** "Pindah ke atas" and "Pindah ke bawah". */
    val moves: Pair<String, String>,
)

/**
 * One TalkBack stop per row: click = "Salin password <judul>"; "Lihat password", "Edit", "Hapus" and the moves are
 * custom actions, because TalkBack's own double tap only activates and swiping is not available (ADR-12, REQ-16.9,
 * REQ-21.2).
 */
internal fun Modifier.rowActions(
    labels: RowLabels,
    actions: RowCallbacks,
): Modifier =
    semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(label = labels.copy) {
            actions.onTap(null)
            true
        }
        customActions =
            listOf(
                CustomAccessibilityAction(labels.reveal) {
                    actions.onReveal()
                    true
                },
                CustomAccessibilityAction(labels.edit) {
                    actions.onEdit()
                    true
                },
                CustomAccessibilityAction(labels.delete) {
                    actions.onDelete()
                    true
                },
            ) + moves(labels, actions)
    }

/** In select mode the row is one toggle, "Pilih <judul>" (ui-08, REQ-14.5). */
internal fun Modifier.selectAction(
    labels: RowLabels,
    selected: Boolean,
    actions: RowCallbacks,
): Modifier =
    semantics(mergeDescendants = true) {
        role = Role.Checkbox
        contentDescription = labels.select
        toggleableState = ToggleableState(selected)
        onClick {
            actions.onTap(null)
            true
        }
    }

/** "Pindah ke atas" / "Pindah ke bawah", where the row can move that way (REQ-18.9). */
private fun moves(
    labels: RowLabels,
    actions: RowCallbacks,
): List<CustomAccessibilityAction> =
    listOfNotNull(
        actions.moves.up?.let { move ->
            CustomAccessibilityAction(labels.moves.first) {
                move()
                true
            }
        },
        actions.moves.down?.let { move ->
            CustomAccessibilityAction(labels.moves.second) {
                move()
                true
            }
        },
    )
