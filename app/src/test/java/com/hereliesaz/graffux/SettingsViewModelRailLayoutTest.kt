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
}
