@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.DispatcherProvider
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelRailLayoutTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val stored = MutableStateFlow(RailLayout.DEFAULT)
    private val repo = mockk<SettingsRepository>(relaxed = true)

    private val dispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = dispatcher
        override val io: CoroutineDispatcher = dispatcher
        override val default: CoroutineDispatcher = dispatcher
        override val unconfined: CoroutineDispatcher = dispatcher
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { repo.railLayout } returns stored
        coEvery { repo.setRailLayout(any()) } answers { stored.value = firstArg(); true }
        coEvery { repo.resetRailLayout() } answers { stored.value = RailLayout.DEFAULT; true }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `it mirrors the stored layout`() {
        val saved = RailLayout.DEFAULT.addRail()
        stored.value = saved
        assertEquals(saved, SettingsViewModel(repo, dispatchers).railLayout.value)
    }

    @Test
    fun `an edit shows at once and is persisted`() {
        val vm = SettingsViewModel(repo, dispatchers)
        val next = RailLayout.DEFAULT.unplace(RailControls.BRUSH_SIZE)
        vm.setRailLayout(next)
        assertEquals(next, vm.railLayout.value)
        coVerify { repo.setRailLayout(next) }
    }

    @Test
    fun `reset goes back to the default and forgets the stored layout`() {
        val vm = SettingsViewModel(repo, dispatchers)
        vm.setRailLayout(RailLayout(emptyList()))
        vm.resetRailLayout()
        assertEquals(RailLayout.DEFAULT, vm.railLayout.value)
        coVerify { repo.resetRailLayout() }
    }

    @Test
    fun `a late emission from an earlier write does not take the screen back`() {
        val vm = SettingsViewModel(repo, dispatchers)
        val first = RailLayout.DEFAULT.addRail()
        val second = first.addRail()
        vm.setRailLayout(first)
        vm.setRailLayout(second)
        // The store reports the first write after the second was already shown.
        stored.value = first
        assertEquals(second, vm.railLayout.value)
        // The second write's own emission is accepted.
        stored.value = second
        assertEquals(second, vm.railLayout.value)
    }

    @Test
    fun `writes reach the store in the order they were made even when an earlier one is slow`() = runTest {
        val scheduler = testScheduler
        val standard = StandardTestDispatcher(scheduler)
        Dispatchers.setMain(standard)
        val ordered = object : DispatcherProvider {
            override val main: CoroutineDispatcher = standard
            override val io: CoroutineDispatcher = standard
            override val default: CoroutineDispatcher = standard
            override val unconfined: CoroutineDispatcher = standard
        }
        val a = RailLayout.DEFAULT.addRail()
        val b = a.addRail()
        val c = RailLayout(emptyList())
        val landed = mutableListOf<RailLayout>()
        // The first write is slow: written one launch per edit, the later two would land before it.
        coEvery { repo.setRailLayout(any()) } coAnswers {
            val layout = firstArg<RailLayout>()
            if (layout == a) delay(1_000)
            landed += layout
            stored.value = layout
            true
        }
        val vm = SettingsViewModel(repo, ordered)
        scheduler.advanceUntilIdle()
        vm.setRailLayout(a)
        vm.setRailLayout(b)
        vm.setRailLayout(c)
        scheduler.advanceUntilIdle()
        assertEquals(listOf(a, b, c), landed)
        assertEquals(c, vm.railLayout.value)
    }

    @Test
    fun `a write that fails puts the stored layout back and says so, and the next edit clears the message`() {
        val vm = SettingsViewModel(repo, dispatchers)
        val kept = vm.railLayout.value
        coEvery { repo.setRailLayout(any()) } returns false
        vm.setRailLayout(RailLayout.DEFAULT.addRail())
        assertEquals(kept, vm.railLayout.value)
        assertEquals(true, vm.railSaveFailed.value)
        // A store that works again: the message goes with the next edit and the edit sticks.
        coEvery { repo.setRailLayout(any()) } answers { stored.value = firstArg(); true }
        val next = RailLayout.DEFAULT.addRail().addRail()
        vm.setRailLayout(next)
        assertEquals(false, vm.railSaveFailed.value)
        assertEquals(next, vm.railLayout.value)
    }

    @Test
    fun `a write that throws is a failed write too`() {
        val vm = SettingsViewModel(repo, dispatchers)
        coEvery { repo.resetRailLayout() } throws java.io.IOException("disk")
        vm.setRailLayout(RailLayout.DEFAULT.addRail())
        vm.resetRailLayout()
        assertEquals(true, vm.railSaveFailed.value)
        assertEquals(stored.value, vm.railLayout.value)
    }

    @Test
    fun `the designer is not ready until the store has answered`() {
        every { repo.railLayout } returns kotlinx.coroutines.flow.emptyFlow()
        assertEquals(false, SettingsViewModel(repo, dispatchers).railReady.value)
        every { repo.railLayout } returns stored
        assertEquals(true, SettingsViewModel(repo, dispatchers).railReady.value)
    }

    @Test
    fun `nothing is saved before the store has answered, so a failed read cannot overwrite a stored layout`() {
        every { repo.railLayout } returns kotlinx.coroutines.flow.emptyFlow()
        val vm = SettingsViewModel(repo, dispatchers)
        vm.setRailLayout(RailLayout.DEFAULT.addRail())
        vm.resetRailLayout()
        assertEquals(RailLayout.DEFAULT, vm.railLayout.value)
        coVerify(exactly = 0) { repo.setRailLayout(any()) }
        coVerify(exactly = 0) { repo.resetRailLayout() }
    }
}
