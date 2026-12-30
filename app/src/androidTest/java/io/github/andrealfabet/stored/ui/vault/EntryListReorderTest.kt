package io.github.andrealfabet.stored.ui.vault

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tasks 22.2 and 22.3: drag to reorder, first drag, search, TalkBack moves (REQ-18.5 to REQ-18.10, ADR-13). */
@RunWith(AndroidJUnit4::class)
class EntryListReorderTest {
    @get:Rule
    val compose = storedAndroidComposeRule<ComponentActivity>()

    private val rows =
        MutableStateFlow(
            listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo").mapIndexed { i, title ->
                val id = "${i + 1}"
                EntryRowProjection(id, i.toLong(), title, url = null, username = null, changedAt = 0)
            },
        )
    private val writes = mutableListOf<List<String>>()

    private val access =
        EntryAccess(
            order =
                ManualOrderAccess(
                    apply = { ids ->
                        synchronized(writes) { writes += ids }
                        val byId = rows.value.associateBy { it.id }
                        rows.value = ids.mapIndexed { i, id -> byId.getValue(id).copy(sortIndex = i.toLong()) }
                    },
                    snapshot = { rows.value.associate { it.id to it.sortIndex } },
                    restore = { snapshot ->
                        synchronized(writes) { writes += listOf("restore") }
                        rows.value = rows.value.map { it.copy(sortIndex = snapshot.getValue(it.id)) }
                    },
                ),
        )

    private fun writes(): List<List<String>> = synchronized(writes) { writes.toList() }

    private fun show(prefs: InMemoryListPrefs = InMemoryListPrefs(SortMode.MANUAL)): InMemoryListPrefs {
        val vm = EntryListViewModel(rows, prefs, access, compute = Dispatchers.Main)
        compose.setContent { StoredTheme { EntryListRoute(vm, onAddEntry = {}, onSettings = {}) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(ENTRY_LIST_TAG).fetchSemanticsNodes().isNotEmpty() }
        return prefs
    }

    private fun row(id: String) = compose.onNodeWithTag(entryRowTag(id))

    private fun rowHeight() = row("2").fetchSemanticsNode().boundsInRoot.height

    /** Ids of the rows on screen, top to bottom. */
    private fun shownIds(vararg ids: String) {
        val list = compose.onNodeWithTag(ENTRY_LIST_TAG).onChildren()
        list.assertCountEquals(ids.size)
        ids.forEachIndexed { i, id -> list[i].assert(hasTestTag(entryRowTag(id))) }
    }

    /** Where the finger is, on screen, while a test drags. */
    private var fingerX = 0f
    private var fingerY = 0f
    private var downTime = 0L

    /**
     * Sends a real touch event through the system, the path a finger takes. Compose test injection was not used:
     * a gesture sent through several `performTouchInput` calls arrives as more than one gesture.
     */
    private fun touch(action: Int) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, fingerX, fingerY, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
        event.recycle()
        compose.waitForIdle()
    }

    /** Puts the finger on row [id] and holds it past the long-press timeout. */
    private fun lift(id: String) {
        val origin = IntArray(2)
        compose.runOnUiThread { compose.activity.findViewById<View>(android.R.id.content).getLocationOnScreen(origin) }
        val bounds = row(id).fetchSemanticsNode().boundsInRoot
        fingerX = origin[0] + bounds.center.x
        fingerY = origin[1] + bounds.center.y
        downTime = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN)
        // The long-press timeout runs on the test clock.
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 200L)
    }

    /** Moves the held finger by [rows] row heights, in quarter-row steps. */
    private fun move(rows: Float) {
        val step = rowHeight() / 4 * if (rows > 0) 1 else -1
        repeat((kotlin.math.abs(rows) * 4).toInt()) {
            fingerY += step
            touch(MotionEvent.ACTION_MOVE)
        }
    }

    private fun liftAndMove(
        id: String,
        rows: Float,
    ) {
        lift(id)
        move(rows)
    }

    private fun release() = touch(MotionEvent.ACTION_UP)

    @Test
    fun dragDownMovesTheRowAndWritesOnceOnRelease() {
        show()
        liftAndMove("1", rows = 2.2f)
        compose.onNodeWithText("Seret ke atas atau ke bawah, lalu lepas").assertExists()
        compose.onNodeWithText("Tambah").assertDoesNotExist()
        // Nothing is written while dragging (REQ-18.6).
        assertEquals(emptyList<List<String>>(), writes())

        release()
        assertEquals(listOf(listOf("2", "3", "1", "4", "5")), writes())
        shownIds("2", "3", "1", "4", "5")
        compose.onNodeWithText("Seret ke atas atau ke bawah, lalu lepas").assertDoesNotExist()
        compose.onNodeWithText("Tambah").assertExists()
    }

    @Test
    fun dragUpMovesTheRow() {
        show()
        liftAndMove("4", rows = -3.2f)
        release()
        assertEquals(listOf(listOf("4", "1", "2", "3", "5")), writes())
        shownIds("4", "1", "2", "3", "5")
    }

    @Test
    fun droppedBackInPlaceWritesNothing() {
        show()
        liftAndMove("2", rows = 1.2f)
        move(-1.25f)
        release()
        assertEquals(emptyList<List<String>>(), writes())
        shownIds("1", "2", "3", "4", "5")
    }

    @Test
    fun dragInAnotherModeSwitchesToManual() {
        val prefs = show(InMemoryListPrefs(SortMode.ZA))
        shownIds("5", "4", "3", "2", "1")
        liftAndMove("5", rows = 1.2f)
        release()
        assertEquals(listOf(listOf("4", "5", "3", "2", "1")), writes())
        compose.waitUntil(5_000) { prefs.sortMode.value == SortMode.MANUAL }
        shownIds("4", "5", "3", "2", "1")
    }

    @Test
    fun longPressWithoutMovingStillSelects() {
        show()
        lift("3")
        release()
        compose.onNodeWithText("1 dipilih").assertExists()
        assertEquals(emptyList<List<String>>(), writes())
    }

    @Test
    fun firstDragOffersUrungkanForOrderAndMode() {
        val prefs = show(InMemoryListPrefs(SortMode.ZA))
        liftAndMove("5", rows = 1.2f)
        release()
        compose.onNodeWithText("Urutan diubah ke Manual").assertExists()
        compose.waitUntil(5_000) { prefs.sortMode.value == SortMode.MANUAL }
        shownIds("4", "5", "3", "2", "1")

        compose.onNodeWithText("Urungkan").performClick()
        compose.waitUntil(5_000) { prefs.sortMode.value == SortMode.ZA }
        compose.onNodeWithText("Urutan diubah ke Manual").assertDoesNotExist()
        shownIds("5", "4", "3", "2", "1")
        assertEquals(listOf(listOf("4", "5", "3", "2", "1"), listOf("restore")), writes())
        val restored = rows.value.associate { it.id to it.sortIndex }
        assertEquals(mapOf("1" to 0L, "2" to 1L, "3" to 2L, "4" to 3L, "5" to 4L), restored)
    }

    @Test
    fun noDragWhileSearchingButLongPressStillSelects() {
        show()
        compose.onNodeWithContentDescription("Cari").performTextReplacement("a")
        compose.waitForIdle()
        liftAndMove("1", rows = 2.2f)
        compose.onNodeWithText("Seret ke atas atau ke bawah, lalu lepas").assertDoesNotExist()
        release()
        assertEquals(emptyList<List<String>>(), writes())

        lift("2")
        release()
        compose.onNodeWithText("1 dipilih").assertExists()
    }

    @Test
    fun talkBackMovesByOnePlaceAndSaysWhere() {
        show()
        assertEquals(emptySet<String>(), actionsOf("1").filter { it == "Pindah ke atas" }.toSet())
        assertEquals(emptySet<String>(), actionsOf("5").filter { it == "Pindah ke bawah" }.toSet())

        runAction("1", "Pindah ke bawah")
        compose.waitUntil(5_000) { writes().isNotEmpty() }
        assertEquals(listOf(listOf("2", "1", "3", "4", "5")), writes())
        compose.onNodeWithContentDescription("Alpha di posisi 2").assertExists()

        runAction("4", "Pindah ke atas")
        compose.waitUntil(5_000) { writes().size == 2 }
        assertEquals(listOf("2", "1", "4", "3", "5"), writes()[1])
        compose.onNodeWithContentDescription("Delta di posisi 3").assertExists()
    }

    @Test
    fun noMovesWhileSearching() {
        show()
        compose.onNodeWithContentDescription("Cari").performTextReplacement("a")
        compose.waitForIdle()
        assertEquals(emptyList<String>(), actionsOf("2").filter { it.startsWith("Pindah") })
    }

    /** The TalkBack actions of row [id]. */
    private fun actionsOf(id: String): List<String> {
        val title = rows.value.single { it.id == id }.title
        val click = "Salin password $title"
        val node =
            compose
                .onNode(SemanticsMatcher(click) { it.config.getOrNull(SemanticsActions.OnClick)?.label == click })
                .fetchSemanticsNode()
        return node.config[SemanticsActions.CustomActions].map { it.label }
    }

    private fun runAction(
        id: String,
        label: String,
    ) {
        val title = rows.value.single { it.id == id }.title
        val click = "Salin password $title"
        val node =
            compose
                .onNode(SemanticsMatcher(click) { it.config.getOrNull(SemanticsActions.OnClick)?.label == click })
                .fetchSemanticsNode()
        val action = node.config[SemanticsActions.CustomActions].single { it.label == label }
        compose.runOnUiThread { action.action() }
    }
}
