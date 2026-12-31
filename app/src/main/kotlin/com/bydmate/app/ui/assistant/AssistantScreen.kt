package com.bydmate.app.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.ui.components.BotFace
import com.bydmate.app.ui.components.BotMood
import com.bydmate.app.ui.components.BydPrimaryButton
import com.bydmate.app.ui.overlay.ListeningOverlay
import com.bydmate.app.ui.settings.SettingsViewModel
import com.bydmate.app.ui.settings.VoiceSettingsContent
import com.bydmate.app.ui.theme.BydTheme

private val SideBySideMinWidth = 820.dp

/** The assistant's own screen: the bot to talk to, and everything that can be set about it. */
@Composable
fun AssistantScreen(
    settingsViewModel: SettingsViewModel,
    onOpenSetup: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenChat: () -> Unit,
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val liveMood by viewModel.mood.collectAsStateWithLifecycle()
    val mood = if (settings.voiceEnabled) liveMood else BotMood.OFF
    val scroll = rememberScrollState()
    LifecycleResumeEffect(Unit) {
        ListeningOverlay.setScreenShowsSession(true)
        onPauseOrDispose { ListeningOverlay.setScreenShowsSession(false) }
    }
    val options: @Composable () -> Unit = {
        VoiceSettingsContent(
            state = settings,
            viewModel = settingsViewModel,
            onNavigateToVoiceJournal = onOpenJournal,
            onNavigateToAgentChat = onOpenChat,
            onOpenAssistantSetup = onOpenSetup,
            paneScrollState = scroll,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(BydTheme.colors.navyDark).padding(horizontal = 24.dp)) {
        if (maxWidth >= SideBySideMinWidth) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(
                    Modifier.weight(0.36f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                ) { BotPanel(mood, settings.wakeWord, 220.dp, viewModel::talk) }
                Column(
                    Modifier.weight(0.64f).fillMaxHeight().verticalScroll(scroll).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { options() }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BotPanel(mood, settings.wakeWord, 140.dp, viewModel::talk)
                options()
            }
        }
    }
}

@Composable
private fun BotPanel(mood: BotMood, wakeWord: Boolean, faceSize: Dp, onTalk: () -> Unit) {
    val colors = BydTheme.colors
    val busy = mood != BotMood.OFF && mood != BotMood.READY
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BotFace(mood, Modifier.size(faceSize))
        Text(
            stringResource(moodText(mood, wakeWord)),
            color = colors.textPrimary, fontSize = 22.sp, lineHeight = 30.sp, textAlign = TextAlign.Center,
        )
        BydPrimaryButton(
            text = stringResource(if (busy) R.string.assistant_stop else R.string.assistant_talk),
            onClick = onTalk,
            enabled = mood != BotMood.OFF,
            icon = if (busy) Icons.Outlined.Stop else Icons.Outlined.Mic,
        )
        BotDialog(busy)
    }
}

/** What was said and answered while a session runs, else what can be said. */
@Composable
private fun BotDialog(busy: Boolean) {
    val colors = BydTheme.colors
    val heard by ListeningOverlay.heard.collectAsStateWithLifecycle()
    val answer by ListeningOverlay.answer.collectAsStateWithLifecycle()
    val style = LocalTextStyle.current.copy(textAlign = TextAlign.Center, textDirection = TextDirection.Content)
    if (!busy || heard == null && answer == null) {
        Text(
            stringResource(R.string.assistant_examples),
            color = colors.textSecondary, fontSize = 15.sp, lineHeight = 24.sp, textAlign = TextAlign.Center,
        )
        return
    }
    heard?.let { Text(it, color = colors.textSecondary, fontSize = 15.sp, lineHeight = 22.sp, style = style) }
    answer?.let { Text(it, color = colors.textPrimary, fontSize = 18.sp, lineHeight = 26.sp, style = style) }
}

private fun moodText(mood: BotMood, wakeWord: Boolean): Int = when (mood) {
    BotMood.OFF -> R.string.assistant_mood_off
    BotMood.READY -> if (wakeWord) R.string.assistant_mood_ready_wake else R.string.assistant_mood_ready
    BotMood.LISTENING -> R.string.assistant_mood_listening
    BotMood.THINKING -> R.string.voice_thinking
    BotMood.SPEAKING -> R.string.assistant_mood_speaking
}
