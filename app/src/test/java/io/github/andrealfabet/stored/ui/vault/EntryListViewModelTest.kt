package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.CopyResult
import io.github.andrealfabet.stored.domain.SortMode
import io.github.andrealfabet.stored.security.PerfTrace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Tasks 21.1 to 21.4: list state, search, tap to copy, double tap to reveal (REQ-11, REQ-12, REQ-14, REQ-15.1). */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryListViewModelTest {
    private val rows = MutableStateFlow<List<EntryRowProjection>?>(null)
    private val mode = MutableStateFlow(SortMode.AZ)

    /** ListPrefs over [mode], so a test can switch the saved order directly. */
    private val prefs =
        object : ListPrefs {
            override val sortMode = mode

            override suspend fun setSortMode(mode: SortMode) {
                this.sortMode.value = mode
            }

            override suspend fun clear() = Unit
        }

    private val main = UnconfinedTestDispatcher()
    private val copied = mutableListOf<String>()
    private var copyResult: CopyResult = CopyResult.Copied
    private val trace = RecordingTrace()
    private var readResult: PasswordRead? = null
    private val softDeleted = mutableListOf<List<String>>()

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Rows stay null (no emission yet) until a test sets them. */
    private fun newVm(): EntryListViewModel {
        val root = { Locale.ROOT }
        return EntryListViewModel(
            rows.filterNotNull(),
            prefs,
            EntryAccess(
                copy = { id -> copyResult.also { if (it == CopyResult.Copied) copied += id } },
                read = { readResult },
                softDelete = { softDeleted += it },
            ),
            trace = trace,
            locale = root,
            compute = Dispatchers.Unconfined,
        )
    }

    private fun projection(
        id: String,
        title: String,
        sortIndex: Long = 0,
        changedAt: Long = 0,
    ) = EntryRowProjection(id, sortIndex, title, url = null, username = null, changedAt = changedAt)

    private fun withLogin(
        id: String,
        title: String,
        url: String? = null,
        username: String? = null,
    ) = EntryRowProjection(id, sortIndex = 0, title = title, url = url, username = username, changedAt = 0)

    /** Types into the search field the way the IME does, then lets snapshotFlow see it. */
    private fun search(
        vm: EntryListViewModel,
        text: String,
    ) {
        vm.query.setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
    }

    private fun titles(vm: EntryListViewModel) = (vm.state.value as EntryListUiState.Content).rows.map { it.title }

    @Test
    fun loadingUntilTheFirstRowsArrive() {
        val vm = newVm()
        assertEquals(EntryListUiState.Loading, vm.state.value)
        rows.value = emptyList()
        assertEquals(EntryListUiState.Empty, vm.state.value)
    }

    @Test
    fun rowsAreOrderedByTheSavedMode() {
        val vm = newVm()
        rows.value =
            listOf(
                projection("a", "zeta", sortIndex = 1, changedAt = 10),
                projection("b", "Alpha", sortIndex = 2, changedAt = 30),
                projection("c", "mid", sortIndex = 0, changedAt = 20),
            )
        assertEquals(listOf("Alpha", "mid", "zeta"), titles(vm))
        mode.value = SortMode.ZA
        assertEquals(listOf("zeta", "mid", "Alpha"), titles(vm))
        mode.value = SortMode.RECENT
        assertEquals(listOf("Alpha", "mid", "zeta"), titles(vm))
        mode.value = SortMode.MANUAL
        assertEquals(listOf("mid", "zeta", "Alpha"), titles(vm))
    }

    @Test
    fun followsChangesWithoutReload() {
        val vm = newVm()
        rows.value = listOf(projection("a", "GitHub"))
        assertEquals(listOf("GitHub"), titles(vm))
        rows.value = listOf(projection("a", "GitHub"), projection("b", "Bank"))
        assertEquals(listOf("Bank", "GitHub"), titles(vm))
        rows.value = emptyList()
        assertEquals(EntryListUiState.Empty, vm.state.value)
    }

    @Test
    fun searchMatchesTitleUrlOrUsernameIgnoringCase() {
        val vm = newVm()
        rows.value =
            listOf(
                withLogin("a", "GitHub", username = "dev.budi"),
                withLogin("b", "Bank Utama", url = "https://bankutama.co.id"),
                withLogin("c", "Email kantor", username = "BUDI@kantor.co.id"),
                projection("d", "Netflix"),
            )
        search(vm, "github")
        assertEquals(listOf("GitHub"), titles(vm))
        search(vm, "BANKUTAMA")
        assertEquals(listOf("Bank Utama"), titles(vm))
        search(vm, "budi")
        assertEquals(listOf("Email kantor", "GitHub"), titles(vm))
    }

    @Test
    fun searchKeepsTheSortMode() {
        val vm = newVm()
        rows.value =
            listOf(
                projection("a", "Kantor lama", changedAt = 10),
                projection("b", "Kantor baru", changedAt = 30),
                projection("c", "Rumah", changedAt = 20),
            )
        search(vm, "kantor")
        assertEquals(listOf("Kantor baru", "Kantor lama"), titles(vm))
        mode.value = SortMode.RECENT
        assertEquals(listOf("Kantor baru", "Kantor lama"), titles(vm))
        mode.value = SortMode.ZA
        assertEquals(listOf("Kantor lama", "Kantor baru"), titles(vm))
    }

    @Test
    fun noMatchThenClearedShowsEverything() {
        val vm = newVm()
        rows.value = listOf(projection("a", "GitHub"), projection("b", "Bank"))
        search(vm, "zzz")
        assertEquals(EntryListUiState.NoMatch, vm.state.value)

        vm.query.clearText()
        Snapshot.sendApplyNotifications()
        assertEquals(listOf("Bank", "GitHub"), titles(vm))
    }

    @Test
    fun emptyVaultStaysEmptyWhileSearching() {
        val vm = newVm()
        rows.value = listOf(projection("a", "GitHub"))
        search(vm, "git")
        rows.value = emptyList()
        assertEquals(EntryListUiState.Empty, vm.state.value)
    }

    @Test
    fun searchFollowsChangesToTheRows() {
        val vm = newVm()
        rows.value = listOf(projection("a", "GitHub"))
        search(vm, "bank")
        assertEquals(EntryListUiState.NoMatch, vm.state.value)
        rows.value = rows.value.orEmpty() + projection("b", "Bank Utama")
        assertEquals(listOf("Bank Utama"), titles(vm))
    }

    @Test
    fun tapCopiesOnceAndMarksTheRowFor1500Ms() {
        val vm = newVm()
        rows.value = listOf(projection("a", "GitHub"))
        vm.onTap("a")
        assertEquals(listOf("a"), copied)
        assertEquals("a", vm.copiedId.value)

        main.scheduler.advanceTimeBy(COPIED_MARK_MILLIS - 1)
        assertEquals("a", vm.copiedId.value)
        main.scheduler.advanceTimeBy(2)
        assertNull(vm.copiedId.value)
        assertNull(vm.notice.value)
    }

    @Test
    fun aNewCopyMovesTheMarkAndRestartsItsTimer() {
        val vm = newVm()
        vm.onTap("a")
        main.scheduler.advanceTimeBy(1_000)
        vm.onTap("b")
        assertEquals("b", vm.copiedId.value)
        main.scheduler.advanceTimeBy(1_000)
        assertEquals("b", vm.copiedId.value)
        main.scheduler.advanceTimeBy(COPIED_MARK_MILLIS)
        assertNull(vm.copiedId.value)
    }

    @Test
    fun readFailureShowsTheGenericMessageAndNoMark() {
        copyResult = CopyResult.ReadFailed
        val vm = newVm()
        vm.onTap("a")
        assertNull(vm.copiedId.value)
        assertEquals(ListNotice.ReadFailed, vm.notice.value)
        main.scheduler.advanceTimeBy(NOTICE_MILLIS + 1)
        assertNull(vm.notice.value)
    }

    @Test
    fun notCopiedSaysNothing() {
        copyResult = CopyResult.NotCopied
        val vm = newVm()
        vm.onTap("a")
        assertNull(vm.copiedId.value)
        assertNull(vm.notice.value)
    }

    @Test
    fun copyRunsInsideTheTraceSection() {
        val vm = newVm()
        vm.onTap("a")
        assertEquals(listOf("begin $COPY_TRACE", "end $COPY_TRACE"), trace.events)
    }

    @Test
    fun tapsCopyInTheOrderTheyCameIn() {
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val vm =
            EntryListViewModel(
                rows.filterNotNull(),
                prefs,
                EntryAccess(
                    copy = { id ->
                        if (id == "a") release.await()
                        order += id
                        CopyResult.Copied
                    },
                ),
                compute = Dispatchers.Unconfined,
            )
        vm.onTap("a")
        vm.onTap("b")
        assertEquals(emptyList<String>(), order)
        release.complete(Unit)
        assertEquals(listOf("a", "b"), order)
        assertEquals("b", vm.copiedId.value)
    }

    @Test
    fun vaultReplacedDropsEveryOfferAndSaysSo() {
        rows.value = listOf(projection("a", "GitHub"), projection("b", "Bank"))
        val vm = newVm()
        vm.deletes.delete(listOf("a"))
        vm.selection.start("b")
        vm.onReveal("b")

        vm.vaultReplaced(ListNotice.VaultRestored)

        // Task 30.2 (REQ-29.6, REQ-29.8): no Urungkan, no select mode, no popup, and the message for 4 seconds.
        assertNull(vm.deletes.state.value)
        assertNull(vm.order.undo.value)
        assertNull(vm.selection.state.value)
        assertNull(vm.revealId.value)
        assertEquals(ListNotice.VaultRestored, vm.notice.value)
        main.scheduler.advanceTimeBy(NOTICE_MILLIS + 1)
        assertNull(vm.notice.value)
        assertEquals(listOf(listOf("a")), softDeleted)
    }

    private fun tap(
        down: Long,
        up: Long = down + 50,
    ) = TapTiming(down, up, doubleTapTimeoutMillis = 300)

    @Test
    fun secondTapWithinTheWindowOpensRevealWithoutASecondCopy() {
        val vm = newVm()
        vm.onTap("a", tap(1_000))
        vm.onTap("a", tap(1_200))
        assertEquals(listOf("a"), copied)
        assertEquals("a", vm.revealId.value)
    }

    @Test
    fun windowIsMeasuredFromTheFirstUpToTheSecondDown() {
        val vm = newVm()
        vm.onTap("a", tap(1_000, up = 1_100))
        vm.onTap("a", tap(1_400))
        assertEquals("a", vm.revealId.value)

        vm.onRevealClosed()
        vm.onTap("b", tap(5_000, up = 5_100))
        vm.onTap("b", tap(5_401))
        assertNull(vm.revealId.value)
        assertEquals(listOf("a", "b", "b"), copied)
    }

    @Test
    fun aThirdTapStartsOver() {
        val vm = newVm()
        vm.onTap("a", tap(1_000))
        vm.onTap("a", tap(1_200))
        vm.onRevealClosed()
        vm.onTap("a", tap(1_400))
        assertNull(vm.revealId.value)
        assertEquals(listOf("a", "a"), copied)
    }

    @Test
    fun tapsOnTwoRowsCopyBoth() {
        val vm = newVm()
        vm.onTap("a", tap(1_000))
        vm.onTap("b", tap(1_100))
        assertNull(vm.revealId.value)
        assertEquals(listOf("a", "b"), copied)
    }

    @Test
    fun talkBackClicksAlwaysCopy() {
        val vm = newVm()
        vm.onTap("a")
        vm.onTap("a")
        assertNull(vm.revealId.value)
        assertEquals(listOf("a", "a"), copied)

        vm.onReveal("a")
        assertEquals("a", vm.revealId.value)
    }

    @Test
    fun readPasswordHandsTheArrayToTheCaller() =
        runTest(main) {
            val vm = newVm()
            vm.onReveal("a")
            readResult = PasswordRead.Ok("k7#Q".toCharArray())
            assertEquals("k7#Q", vm.readPassword("a")?.concatToString())
            assertEquals("a", vm.revealId.value)
        }

    @Test
    fun unreadablePasswordClosesRevealWithTheGenericMessage() =
        runTest(main) {
            val vm = newVm()
            vm.onReveal("a")
            readResult = PasswordRead.Failed
            assertNull(vm.readPassword("a"))
            assertNull(vm.revealId.value)
            assertEquals(ListNotice.ReadFailed, vm.notice.value)
        }

    @Test
    fun goneEntryClosesRevealQuietly() =
        runTest(main) {
            val vm = newVm()
            vm.onReveal("a")
            readResult = null
            assertNull(vm.readPassword("a"))
            assertNull(vm.revealId.value)
            assertNull(vm.notice.value)
        }

    @Test
    fun inSelectModeATapSelectsAndNeverCopies() {
        val vm = newVm()
        vm.selection.start("a")
        vm.onTap("b", tap(1_000))
        vm.onTap("b", tap(1_100))
        assertEquals(setOf("a"), vm.selection.state.value)
        vm.onTap("c")
        assertEquals(setOf("a", "c"), vm.selection.state.value)
        assertEquals(emptyList<String>(), copied)
        assertNull(vm.revealId.value)
    }

    @Test
    fun deleteSelectedIsOneSoftDeleteWithOneUrungkan() {
        val vm = newVm()
        rows.value = listOf(projection("a", "GitHub"), projection("b", "Bank"), projection("c", "Netflix"))
        vm.selection.start("a")
        vm.selection.toggle("c")
        vm.deleteSelected()
        assertEquals(1, softDeleted.size)
        assertEquals(setOf("a", "c"), softDeleted.single().toSet())
        assertNull(vm.selection.state.value)
        assertEquals(
            setOf("a", "c"),
            vm.deletes.state.value
                ?.ids
                ?.toSet(),
        )
    }

    @Test
    fun choosingAnOrderSavesItAndResortsAtOnce() {
        val vm = newVm()
        rows.value = listOf(projection("a", "Alpha"), projection("b", "Beta"))
        assertEquals(SortMode.AZ, vm.order.mode.value)
        vm.order.choose(SortMode.ZA)
        assertEquals(SortMode.ZA, mode.value)
        assertEquals(SortMode.ZA, vm.order.mode.value)
        assertEquals(listOf("Beta", "Alpha"), titles(vm))
    }

    private class RecordingTrace : PerfTrace {
        val events = mutableListOf<String>()

        override fun begin(name: String): Int {
            events += "begin $name"
            return 1
        }

        override fun end(
            name: String,
            cookie: Int,
        ) {
            events += "end $name"
        }
    }
}
