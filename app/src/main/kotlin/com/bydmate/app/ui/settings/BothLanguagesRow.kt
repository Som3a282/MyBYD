package com.bydmate.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bydmate.app.R
import com.bydmate.app.voice.AsrModelSpec
import com.bydmate.app.voice.VoiceLanguage
import com.bydmate.app.voice.pair

/** Only English and Arabic have a partner; the other languages do not show the row. */
@Composable
internal fun BothLanguagesRow(state: SettingsUiState, viewModel: SettingsViewModel) {
    val spec = VoiceLanguage.fromCode(state.voiceLanguage).pair()?.let(AsrModelSpec::forLanguage) ?: return
    SettingToggleRow(
        title = stringResource(R.string.settings_voice_both_label),
        traceId = "both_languages",
        description = stringResource(R.string.settings_voice_both_description, spec.sizeMb),
        checked = state.bothLanguages,
        onCheckedChange = { viewModel.setBothLanguages(it) },
    )
    state.asrDownloadProgress[spec.id]?.let { SettingHint("$it%") }
    SettingDivider()
}
