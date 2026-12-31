package com.bydmate.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bydmate.app.R

/** The sound outside once the car is locked, and a way to hear it without locking. */
@Composable
internal fun LockChimeRows(state: SettingsUiState, viewModel: SettingsViewModel) {
    SettingToggleRow(
        title = stringResource(R.string.settings_lock_chime_title),
        traceId = "lock_chime",
        description = stringResource(R.string.settings_lock_chime_description),
        checked = state.lockChime,
        onCheckedChange = viewModel::setLockChime,
    )
    LockSoundRow(state, viewModel)
    SettingActionRow(
        title = stringResource(R.string.settings_lock_chime_test_title),
        description = stringResource(
            when (state.lockChimeTest) {
                LockChimeTest.FAILED -> R.string.settings_lock_chime_test_failed
                LockChimeTest.PLAYED -> R.string.settings_lock_chime_test_played
                else -> R.string.settings_lock_chime_test_description
            },
        ),
        buttonLabel = stringResource(R.string.settings_lock_chime_test_button),
        onClick = viewModel::playLockChime,
        enabled = state.lockChimeTest != LockChimeTest.PLAYING,
        style = SettingButtonStyle.Secondary,
    )
}
