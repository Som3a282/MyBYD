package com.bydmate.app.ui.dashboard

import com.bydmate.app.data.automation.ActionDispatcher
import com.bydmate.app.data.automation.DispatchResult
import com.bydmate.app.data.local.entity.ActionDef
import com.bydmate.app.data.remote.DiParsData
import com.bydmate.app.service.TrackingService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The set temperature on the dashboard: taps add up, one command goes out, nothing after "turn off". */
@OptIn(ExperimentalCoroutinesApi::class)
class CarControlsViewModelTest {
    private val sent = mutableListOf<String>()
    private val dispatcher = mockk<ActionDispatcher> {
        coEvery { dispatch(any<ActionDef>(), any()) } answers {
            sent += firstArg<ActionDef>().command
            DispatchResult(success = true)
        }
    }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkObject(TrackingService.Companion)
    }

    @After fun tearDown() {
        unmockkObject(TrackingService.Companion)
        Dispatchers.resetMain()
    }

    private fun TestScope.model(temp: Int?): CarControlsViewModel {
        val data = mockk<DiParsData>(relaxed = true) {
            every { acTemp } returns temp
            every { acStatus } returns 1
        }
        every { TrackingService.lastData } returns MutableStateFlow<DiParsData?>(data)
        every { TrackingService.vehicleDataConnected } returns MutableStateFlow(true)
        return CarControlsViewModel(dispatcher).also { vm -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.status.collect {} } }
    }

    @Test fun `quick taps send one command with the last value`() = runTest(UnconfinedTestDispatcher()) {
        val vm = model(temp = 22)
        repeat(3) { vm.onTemperature(1) }
        assertEquals(25, vm.ui.value.targetTemp)
        advanceTimeBy(1_000)
        assertEquals(listOf("设置温度25"), sent)
    }

    @Test fun `it stops at the ends and does nothing without a reading`() = runTest(UnconfinedTestDispatcher()) {
        val hot = model(temp = 33)
        hot.onTemperature(1)
        advanceTimeBy(1_000)
        val unknown = model(temp = null)
        unknown.onTemperature(1)
        advanceTimeBy(1_000)
        assertNull(unknown.ui.value.targetTemp)
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun `turning off drops a temperature still waiting to go out`() = runTest(UnconfinedTestDispatcher()) {
        val vm = model(temp = 22)
        vm.onTemperature(1)
        vm.onAction(CarAction.CLIMATE_OFF)
        advanceTimeBy(2_000)
        assertEquals(listOf(CarAction.CLIMATE_OFF.command), sent)
        assertNull(vm.ui.value.targetTemp)
    }
}
