package com.bydmate.app.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bydmate.app.ui.components.BotMood
import com.bydmate.app.voice.TtsEngine
import com.bydmate.app.voice.VoiceController
import com.bydmate.app.voice.VoiceUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The bot's mood from what the voice session is doing right now. */
internal fun botMood(listening: Boolean, state: VoiceUiState, speaking: Boolean): BotMood = when {
    speaking -> BotMood.SPEAKING
    state == VoiceUiState.Thinking -> BotMood.THINKING
    listening -> BotMood.LISTENING
    else -> BotMood.READY
}

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val voice: VoiceController,
    tts: TtsEngine,
) : ViewModel() {

    val mood: StateFlow<BotMood> = combine(voice.listening, voice.state, tts.speaking, ::botMood)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BotMood.READY)

    /** The same as the wheel button: starts listening, or stops what is running. */
    fun talk() = voice.onPttPressed()
}
