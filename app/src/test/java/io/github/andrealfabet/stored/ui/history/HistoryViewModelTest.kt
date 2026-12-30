package io.github.andrealfabet.stored.ui.history

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.EntryHistory
import io.github.andrealfabet.stored.domain.ReadHistory
import io.github.andrealfabet.stored.domain.RestoreVersion
import io.github.andrealfabet.stored.security.PerfTrace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tasks 25.1 and 25.2: state of the "Riwayat versi" screen and Pulihkan (REQ-22.3, REQ-22.5, REQ-24, ADR-23). */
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

    private fun restoring(vm: HistoryViewModel) = (vm.state.value as HistoryUiState.Content).restoring

    private fun newVm(id: String) =
        HistoryViewModel(read(id), restore = { RestoreVersion(store)(id, it) }, compute = Dispatchers.Unconfined)

    @Test
    fun restoreWritesOneVersionAndSaysSo() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
            val vm = newVm(id)
            val writes = store.writes
            vm.onRestore(1)
            assertEquals(writes + 1, store.writes)
            assertEquals(HistoryMessage.Restored(1), vm.message.value)
            assertTrue(vm.restoredAny)
            val top = (vm.state.value as HistoryUiState.Content).items.first()
            assertEquals(3, top.versionNo)
            assertEquals(1, top.restoredFrom)
            assertFalse(restoring(vm))
        }

    @Test
    fun secondTapWhileRestoringIsIgnored() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
            val vm =
                HistoryViewModel(
                    read(id),
                    restore = {
                        calls++
                        gate.await()
                        RestoreVersion(store)(id, it)
                    },
                    compute = Dispatchers.Unconfined,
                )
            vm.onRestore(1)
            assertTrue(restoring(vm))
            vm.onRestore(1)
            vm.onRestore(2)
            gate.complete(Unit)
            assertEquals(1, calls)
            assertEquals(3, store.versions.getValue(id).size)
            assertFalse(restoring(vm))
        }

    @Test
    fun sameContentWritesNothing() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
            store.newVersion(id, FIELDS, "one".toCharArray())
            val vm = newVm(id)
            val writes = store.writes
            vm.onRestore(1)
            assertEquals(writes, store.writes)
            assertEquals(HistoryMessage.Same(1), vm.message.value)
            assertFalse(vm.restoredAny)
        }

    @Test
    fun failureWritesNothingAndSaysNothingSpecific() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
            store.tamperedVersions += id to 1
            val vm = newVm(id)
            val writes = store.writes
            vm.onRestore(1)
            assertEquals(writes, store.writes)
            assertEquals(HistoryMessage.Failed, vm.message.value)
            assertFalse(restoring(vm))
        }

    @Test
    fun messageGoesAwayAfterFourSeconds() =
        runTest {
            val id = store.create(FIELDS, "one".toCharArray())
            store.newVersion(id, FIELDS.copy(username = "dev.budi"), "two".toCharArray())
            val vm = newVm(id)
            vm.onRestore(1)
            advanceTimeBy(HISTORY_MESSAGE_MILLIS - 1)
            assertEquals(HistoryMessage.Restored(1), vm.message.value)
            advanceTimeBy(2)
            assertNull(vm.message.value)
        }

    @Test
    fun openingIsTracedUntilTheFirstHistoryOnly() =
        runTest {
            val events = mutableListOf<String>()
            val trace =
                object : PerfTrace {
                    override fun begin(name: String): Int {
                        events += "begin $name"
                        return 7
                    }

                    override fun end(
                        name: String,
                        cookie: Int,
                    ) {
                        events += "end $name $cookie"
                    }
                }
            val history = MutableSharedFlow<EntryHistory?>()
            val vm = HistoryViewModel(history, trace = trace)
            assertEquals(listOf("begin stored.history"), events)
            history.emit(EntryHistory("GitHub", emptyList()))
            history.emit(EntryHistory("GitHub Pro", emptyList()))
            assertEquals(listOf("begin stored.history", "end stored.history 7"), events)
            assertTrue(vm.state.value is HistoryUiState.Content)
        }

    private companion object {
        val FIELDS = EntryFields("GitHub", "github.com", "budi-dev")
    }
}
