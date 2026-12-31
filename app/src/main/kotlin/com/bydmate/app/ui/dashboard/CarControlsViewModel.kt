package com.bydmate.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bydmate.app.data.automation.ActionDispatcher
import com.bydmate.app.data.local.entity.ActionDef
import com.bydmate.app.service.TrackingService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the row under the car shows: its buttons, the choices of one of them, or a question. */
internal sealed interface CarPanel {
    data object Buttons : CarPanel
    data class Choices(val control: CarControl) : CarPanel
    /** Climate on/off and the set temperature. */
    data object Climate : CarPanel
    data class Confirm(val action: CarAction) : CarPanel
}

/**
 * The last command: still [running], refused with an [error], or neither once the car took it.
 * A null [action] is a new set temperature.
 */
internal data class CarCommand(val action: CarAction?, val running: Boolean, val error: String? = null)

internal data class CarControlsUi(
    val panel: CarPanel = CarPanel.Buttons,
    val command: CarCommand? = null,
    /** The temperature being set, shown until the car reports it or the command is over. */
    val targetTemp: Int? = null,
)

@HiltViewModel
internal class CarControlsViewModel @Inject constructor(
    private val dispatcher: ActionDispatcher,
) : ViewModel() {

    val status: StateFlow<CarStatus> =
        combine(TrackingService.lastData, TrackingService.vehicleDataConnected, ::carStatus)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), CarStatus())

    private val _ui = MutableStateFlow(CarControlsUi())
    val ui: StateFlow<CarControlsUi> = _ui.asStateFlow()
    private var clearJob: Job? = null
    private var tempJob: Job? = null

    fun onControl(control: CarControl) {
        val actions = actionsFor(control, status.value)
        if (control == CarControl.CLIMATE && actions.isNotEmpty()) {
            _ui.update { it.copy(panel = CarPanel.Climate) }
            return
        }
        when (actions.size) {
            0 -> Unit
            1 -> onAction(actions.single())
            else -> _ui.update { it.copy(panel = CarPanel.Choices(control)) }
        }
    }

    fun onAction(action: CarAction) {
        if (action.confirm != null && _ui.value.panel != CarPanel.Confirm(action)) {
            _ui.update { it.copy(panel = CarPanel.Confirm(action)) }
            return
        }
        if (_ui.value.command?.running == true) return
        // A temperature still waiting to go out would switch the climate back on after "turn off".
        tempJob?.cancel()
        _ui.update { CarControlsUi(if (it.panel is CarPanel.Confirm) CarPanel.Buttons else it.panel, CarCommand(action, true)) }
        clearJob?.cancel()
        viewModelScope.launch {
            val error = send(action.command, action.name)
            _ui.update { it.copy(command = CarCommand(action, running = false, error = error)) }
            clearLater()
        }
    }

    /**
     * One step up or down from what is shown. Quick taps add up and only the last value goes out,
     * [SETTLE_MS] after the last tap. Nothing happens while the car does not report its setting.
     */
    fun onTemperature(step: Int) {
        val shown = _ui.value.targetTemp ?: status.value.acTemp ?: return
        val target = (shown + step).coerceIn(CABIN_TEMPS)
        if (_ui.value.command?.let { it.running && it.action != null } == true || target == shown) return
        clearJob?.cancel()
        tempJob?.cancel()
        _ui.update { it.copy(command = null, targetTemp = target) }
        tempJob = viewModelScope.launch {
            delay(SETTLE_MS)
            _ui.update { it.copy(command = CarCommand(null, running = true)) }
            val error = send("设置温度$target", "AC_TEMP_$target")
            _ui.update { it.copy(command = CarCommand(null, running = false, error = error), targetTemp = target.takeIf { error == null }) }
            clearLater()
        }
    }

    /** Null when the car took it, else why not. */
    private suspend fun send(command: String, name: String): String? {
        val result = dispatcher.dispatch(ActionDef(command, name), TrackingService.lastData.value)
        return if (result.success) null else result.reason.orEmpty()
    }

    private fun clearLater() {
        clearJob = viewModelScope.launch {
            delay(MESSAGE_MS)
            _ui.update { it.copy(command = null, targetTemp = null) }
        }
    }

    fun back() = _ui.update { it.copy(panel = CarPanel.Buttons) }

    private companion object {
        const val MESSAGE_MS = 5_000L
        const val SETTLE_MS = 700L
    }
}
