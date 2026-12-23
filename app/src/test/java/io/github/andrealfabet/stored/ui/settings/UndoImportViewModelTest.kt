package io.github.andrealfabet.stored.ui.settings

import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.domain.UndoResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Task 30.3: the "Batalkan import terakhir" row and its dialog (REQ-30.1 to REQ-30.3, REQ-30.6). */
@OptIn(ExperimentalCoroutinesApi::class)
class UndoImportViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private var snapshotAt: Long? = SNAPSHOT_AT
    private var result: UndoResult = UndoResult.Undone
    private var gate: CompletableDeferred<Unit>? = null
    private var undos = 0

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm() =
        UndoImportViewModel(
            createdAt = { snapshotAt },
            undo = {
                gate?.await()
                undos++
                if (result == UndoResult.Undone) snapshotAt = null
                result
            },
        )

    @Test
    fun noSnapshotNoRow() {
        snapshotAt = null
        val vm = newVm()
        assertNull(vm.action)
        vm.onAsk()
        assertFalse(vm.confirming)
    }

    @Test
    fun rowCarriesTheSnapshotTime() {
        val vm = newVm()
        assertEquals(SNAPSHOT_AT, vm.action?.since)
        assertNotNull(vm.action?.onClick)
    }

    @Test
    fun batalChangesNothing() {
        val vm = newVm()
        vm.onAsk()
        assertTrue(vm.confirming)
        vm.onDismiss()
        assertFalse(vm.confirming)
        assertEquals(0, undos)
        assertEquals(SNAPSHOT_AT, vm.since)
    }

    @Test
    fun kembalikanUndoesAndEnds() {
        val vm = newVm()
        vm.onAsk()
        vm.onConfirm()
        assertTrue(vm.done)
        assertEquals(1, undos)
        assertNull("the snapshot is gone, so is the row", vm.action)
    }

    @Test
    fun theRowIsOffWhileUndoing() {
        gate = CompletableDeferred()
        val vm = newVm()
        vm.onAsk()
        vm.onConfirm()
        assertTrue(vm.undoing)
        assertNull(vm.action?.onClick)
        vm.onAsk()
        assertFalse(vm.confirming)
        checkNotNull(gate).complete(Unit)
        assertTrue(vm.done)
    }

    @Test
    fun failuresSayWhyAndKeepTheRow() {
        result = UndoResult.Failed
        val vm = newVm()
        vm.onAsk()
        vm.onConfirm()
        assertEquals(R.string.undo_import_failed, vm.failure)
        assertFalse(vm.done)
        assertEquals(SNAPSHOT_AT, vm.action?.since)
        main.scheduler.advanceTimeBy(4_001)
        assertNull(vm.failure)

        result = UndoResult.Unreadable
        vm.onAsk()
        vm.onConfirm()
        assertEquals(R.string.undo_import_unreadable, vm.failure)
        assertFalse(vm.done)
    }

    private companion object {
        const val SNAPSHOT_AT = 1_766_400_000_000L
    }
}
