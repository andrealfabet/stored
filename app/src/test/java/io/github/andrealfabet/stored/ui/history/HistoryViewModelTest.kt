package io.github.andrealfabet.stored.ui.history

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.EntryHistory
import io.github.andrealfabet.stored.domain.ReadHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Task 25.1: state of the "Riwayat versi" screen (REQ-22.3, REQ-22.5). */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val store = FakeEntryVersions()
    private val read = ReadHistory(store, Dispatchers.Unconfined)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadingUntilTheFirstHistory() {
        val history = MutableSharedFlow<EntryHistory?>()
        val vm = HistoryViewModel(history)
        assertEquals(HistoryUiState.Loading, vm.state.value)
    }

    @Test
    fun contentHasTheTitleAndTheCardsNewestFirst() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(title = "GitHub Pro"), "two".toCharArray())
            val vm = HistoryViewModel(read(id))
            val content = vm.state.value as HistoryUiState.Content
            assertEquals("GitHub Pro", content.entryTitle)
            assertEquals(listOf(2, 1), content.items.map { it.versionNo })
        }

    @Test
    fun followsVersionsWrittenLater() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            val vm = HistoryViewModel(read(id))
            store.newVersion(id, FIELDS, "two".toCharArray())
            val content = vm.state.value as HistoryUiState.Content
            assertEquals(listOf(2, 1), content.items.map { it.versionNo })
        }

    @Test
    fun deletedEntryIsGone() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            val vm = HistoryViewModel(read(id))
            assertTrue(vm.state.value is HistoryUiState.Content)
            store.delete(id)
            assertEquals(HistoryUiState.Gone, vm.state.value)
        }

    @Test
    fun unknownEntryIsGone() {
        val vm = HistoryViewModel(read("no-such-entry"))
        assertEquals(HistoryUiState.Gone, vm.state.value)
    }

    @Test
    fun failedReadKeepsTheLastState() {
        val vm = HistoryViewModel(flow { throw IllegalStateException("locked") })
        assertEquals(HistoryUiState.Loading, vm.state.value)
    }

    private companion object {
        val FIELDS = EntryFields("GitHub", "github.com", "budi-dev")
    }
}
