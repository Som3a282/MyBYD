package com.bydmate.app.data.car.model3d

import com.bydmate.app.split.fakeSplitSharedPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveCarChoiceTest {

    private val prefs = fakeSplitSharedPrefs(mutableMapOf())

    private fun appStart(version: Int = 562) = LiveCarChoice(prefs, version)

    @Test
    fun `on by default`() {
        assertEquals(true, appStart().wanted.value)
        assertEquals(LiveCarState.WAITING, appStart().state.value)
    }

    @Test
    fun `two crashes in a row and it stays with the pictures`() {
        appStart().starting()
        assertEquals(LiveCarState.WAITING, appStart().state.value)
        appStart().starting()
        assertEquals(LiveCarState.FAILED, appStart().state.value)
    }

    @Test
    fun `a car that was shown clears the marks`() {
        appStart().starting()
        appStart().apply { starting(); shown() }
        appStart().starting()
        assertEquals(LiveCarState.WAITING, appStart().state.value)
    }

    @Test
    fun `an error or leaving early is not a crash`() {
        repeat(3) { appStart().apply { starting(); failed() } }
        repeat(3) { appStart().apply { starting(); endedWell() } }
        assertEquals(LiveCarState.WAITING, appStart().state.value)
    }

    @Test
    fun `an update or turning it on again gives another try`() {
        repeat(2) { appStart().starting() }
        assertEquals(LiveCarState.WAITING, appStart(563).state.value)
        val choice = appStart()
        assertEquals(LiveCarState.FAILED, choice.state.value)
        choice.setWanted(false)
        choice.setWanted(true)
        assertEquals(LiveCarState.WAITING, choice.state.value)
        assertEquals(LiveCarState.WAITING, appStart().state.value)
    }

    @Test
    fun `turned off stays off`() {
        appStart().setWanted(false)
        assertEquals(false, appStart().wanted.value)
    }
}
