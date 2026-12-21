package io.github.andrealfabet.stored.ui.vault

import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Task 21.1: list state from the projection flow and the sort mode (REQ-11.1, REQ-11.2, REQ-11.6). */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryListViewModelTest {
    private val rows = MutableStateFlow<List<EntryRowProjection>?>(null)
    private val mode = MutableStateFlow(SortMode.AZ)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Rows stay null (no emission yet) until a test sets them. */
    private fun newVm(): EntryListViewModel {
        val root = { Locale.ROOT }
        return EntryListViewModel(rows.filterNotNull(), mode, root, compute = Dispatchers.Unconfined)
    }

    private fun projection(
        id: String,
        title: String,
        sortIndex: Long = 0,
        changedAt: Long = 0,
    ) = EntryRowProjection(id, sortIndex, title, url = null, username = null, changedAt = changedAt)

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
}
