package com.bydmate.app.ui.assistant

import com.bydmate.app.ui.components.BotMood
import com.bydmate.app.voice.VoiceUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class BotMoodTest {

    @Test
    fun `bot follows the voice session`() {
        assertEquals(BotMood.READY, botMood(false, VoiceUiState.Idle, speaking = false))
        assertEquals(BotMood.LISTENING, botMood(true, VoiceUiState.Listening, speaking = false))
        assertEquals(BotMood.THINKING, botMood(true, VoiceUiState.Thinking, speaking = false))
        assertEquals(BotMood.SPEAKING, botMood(true, VoiceUiState.Listening, speaking = true))
    }

    @Test
    fun `an answer still being spoken after the session ended counts as speaking`() {
        assertEquals(BotMood.SPEAKING, botMood(false, VoiceUiState.Idle, speaking = true))
    }
}
