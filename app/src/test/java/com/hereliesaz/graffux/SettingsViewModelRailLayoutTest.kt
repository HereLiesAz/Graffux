@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.DispatcherProvider
import com.hereliesaz.graffitixr.common.model.RailControls
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
        coEvery { repo.resetRailLayout() } answers { stored.value = RailLayout.DEFAULT }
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
    fun `writes reach the store in the order they were made`() {
        val vm = SettingsViewModel(repo, dispatchers)
        val a = RailLayout.DEFAULT.addRail()
        val b = a.addRail()
        val c = RailLayout(emptyList())
        vm.setRailLayout(a)
        vm.setRailLayout(b)
        vm.setRailLayout(c)
        coVerifyOrder {
            repo.setRailLayout(a)
            repo.setRailLayout(b)
            repo.setRailLayout(c)
        }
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
