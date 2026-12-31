package com.bydmate.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bydmate.app.R
import com.bydmate.app.helper.offreport.CarSound
import com.bydmate.app.helper.offreport.LockSound
import com.bydmate.app.voice.LockPhrase
import com.bydmate.app.voice.VoiceLanguage

/** Which sound the car makes outside once it is locked. */
@Composable
internal fun LockSoundRow(state: SettingsUiState, viewModel: SettingsViewModel) {
    val carHasSound = remember { CarSound.exists() }
    val names = mapOf(
        LockSound.TWO_TONE to stringResource(R.string.settings_lock_sound_two_tone),
        LockSound.BELL to stringResource(R.string.settings_lock_sound_bell),
        LockSound.RISING to stringResource(R.string.settings_lock_sound_rising),
        LockSound.FALLING to stringResource(R.string.settings_lock_sound_falling),
        LockSound.DOUBLE_BEEP to stringResource(R.string.settings_lock_sound_double_beep),
        LockSound.CAR_BRAND to stringResource(R.string.settings_lock_sound_car_brand),
        LockSound.PHRASE to stringResource(R.string.settings_lock_sound_phrase),
    )
    SettingDropdownRow(
        title = stringResource(R.string.settings_lock_sound_title),
        description = stringResource(R.string.settings_lock_sound_description),
        options = LockSound.entries.filter { it != LockSound.CAR_BRAND || carHasSound },
        selected = state.lockSound,
        optionLabel = names::getValue,
        onSelect = viewModel::setLockSound,
    )
    if (state.lockSound == LockSound.PHRASE) {
        SettingsTextField(
            label = stringResource(R.string.settings_lock_phrase_label),
            value = state.lockPhrase,
            onValueChange = viewModel::setLockPhrase,
            keyboardType = KeyboardType.Text,
        )
        SettingHint(
            stringResource(R.string.settings_lock_phrase_hint, LockPhrase.text(null, VoiceLanguage.fromCode(state.voiceLanguage))),
        )
    }
}
