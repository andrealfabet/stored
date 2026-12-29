package io.github.andrealfabet.stored.ui.about

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** Task 36.4: the licence asset format and the screen's two states (REQ-36.6, ADR-47). */
@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun parsesEveryLicenceWithItsLibrariesAndText() {
        val notices = "[a] Licence A\ng:one 1.0\ng:two 2.0\n\n[b] Licence B (MIT)\nh:three 3\n"
        val expected =
            listOf(
                LicenseGroup("a", "Licence A", listOf("g:one 1.0", "g:two 2.0"), "text of a"),
                LicenseGroup("b", "Licence B (MIT)", listOf("h:three 3"), "text of b"),
            )
        assertEquals(expected, parseNotices(notices) { "text of $it\n" })
        assertEquals(expected, parseNotices(notices.replace("\n", "\r\n")) { "text of $it\r\n" })
    }

    @Test
    fun rejectsLibrariesWithoutALicenceHeader() {
        assertThrows(IllegalArgumentException::class.java) { parseNotices("g:one 1.0\n") { "" } }
    }

    @Test
    fun loadsThenShowsVersionAndLicences() =
        runTest(dispatcher) {
            val groups = listOf(LicenseGroup("a", "Licence A", listOf("g:one 1.0"), "text"))
            val vm = AboutViewModel(AppVersion("1.0.0", 10_000), dispatcher) { groups }
            assertEquals(AboutUiState.Loading, vm.state.value)
            runCurrent()
            assertEquals(AboutUiState.Ready(AppVersion("1.0.0", 10_000), groups), vm.state.value)
        }
}
