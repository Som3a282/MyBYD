package com.bydmate.app.ui.dashboard

import androidx.annotation.StringRes
import com.bydmate.app.R
import com.bydmate.app.data.car.CarShape
import com.bydmate.app.data.remote.DiParsData

internal enum class CarControl { LOCKS, WINDOWS, ROOF, TRUNK, MIRRORS, CLIMATE }

internal enum class Hatch { OPEN, CLOSED, MOVING }

/** What the car reports right now. A null is "not reported" and is never shown as a guess. */
internal data class CarStatus(
    val connected: Boolean = false,
    val locked: Boolean? = null,
    val openDoors: Int? = null,
    val openWindows: Int? = null,
    val trunk: Hatch? = null,
    val mirrorsFolded: Boolean? = null,
    val climateOn: Boolean? = null,
    /** The set cabin temperature, °C. */
    val acTemp: Int? = null,
    val shape: CarShape = CarShape(),
)

/**
 * Commands of the dashboard buttons. They are the ones rules and voice already send, so the speed
 * and Park limits of [com.bydmate.app.data.automation.ActionDispatcher] apply to them too; the
 * sunroof ones move the sunshade on a car with a fixed glass roof. [confirm] is asked first.
 */
internal enum class CarAction(val command: String, @StringRes val label: Int, @StringRes val confirm: Int? = null) {
    LOCK("车门上锁", R.string.car_action_lock),
    UNLOCK("车门解锁", R.string.car_action_unlock, R.string.car_confirm_unlock),
    WINDOWS_OPEN("车窗全开", R.string.car_action_open),
    WINDOWS_HALF("车窗半开", R.string.car_action_half),
    WINDOWS_VENT("车窗通风", R.string.car_action_vent),
    WINDOWS_CLOSE("车窗关闭", R.string.car_action_close),
    ROOF_OPEN("天窗打开100", R.string.car_action_open),
    ROOF_HALF("天窗打开50", R.string.car_action_half),
    ROOF_STOP("天窗停止", R.string.car_action_stop),
    ROOF_CLOSE("天窗打开0", R.string.car_action_close),
    TRUNK_OPEN("开后备箱", R.string.car_action_open, R.string.car_confirm_trunk),
    TRUNK_CLOSE("关后备箱", R.string.car_action_close),
    MIRRORS_FOLD("后视镜折叠", R.string.car_action_fold),
    MIRRORS_UNFOLD("后视镜展开", R.string.car_action_open),
    CLIMATE_ON("自动空调", R.string.car_action_turn_on),
    CLIMATE_OFF("关闭空调", R.string.car_action_turn_off),
}

private const val UNLOCKED = 1
private const val LOCKED = 2
private const val TRUNK_OPEN = 1
private const val TRUNK_CLOSED = 2
private const val MIRRORS_FOLDED = 1
private const val MIRRORS_OPEN = 2

/** The set temperatures the car takes, °C. */
internal val CABIN_TEMPS = 16..33

/** Old readings are dropped as soon as the car stops answering: a stale "Locked" would be a lie. */
internal fun carStatus(data: DiParsData?, connected: Boolean): CarStatus {
    if (data == null || !connected) return CarStatus()
    return CarStatus(
        connected = true,
        locked = when (data.lockFL) {
            LOCKED -> true
            UNLOCKED -> false
            else -> null
        },
        openDoors = countAbove(0, data.doorFL, data.doorFR, data.doorRL, data.doorRR),
        openWindows = countAbove(0, data.windowFL, data.windowFR, data.windowRL, data.windowRR),
        trunk = data.trunk?.let {
            when (it) {
                TRUNK_CLOSED -> Hatch.CLOSED
                TRUNK_OPEN -> Hatch.OPEN
                else -> Hatch.MOVING
            }
        },
        mirrorsFolded = when (data.mirrorFold) {
            MIRRORS_FOLDED -> true
            MIRRORS_OPEN -> false
            else -> null
        },
        climateOn = data.acStatus?.let { it == 1 },
        acTemp = data.acTemp?.takeIf { it in CABIN_TEMPS },
        shape = CarShape.of(data),
    )
}

private fun countAbove(limit: Int, vararg values: Int?): Int? =
    values.filterNotNull().takeIf { it.isNotEmpty() }?.count { it > limit }

/** What can be asked of [control] now. One entry runs at once, several open the row of choices. */
internal fun actionsFor(control: CarControl, status: CarStatus): List<CarAction> = when {
    !status.connected -> emptyList()
    control == CarControl.WINDOWS ->
        listOf(CarAction.WINDOWS_OPEN, CarAction.WINDOWS_HALF, CarAction.WINDOWS_VENT, CarAction.WINDOWS_CLOSE)
    control == CarControl.ROOF ->
        listOf(CarAction.ROOF_OPEN, CarAction.ROOF_HALF, CarAction.ROOF_STOP, CarAction.ROOF_CLOSE)
    else -> listOfNotNull(flipAction(control, status))
}

private fun flipAction(control: CarControl, status: CarStatus): CarAction? = when (control) {
    CarControl.LOCKS -> flip(status.locked, CarAction.UNLOCK, CarAction.LOCK)
    CarControl.TRUNK -> when (status.trunk) {
        Hatch.CLOSED -> CarAction.TRUNK_OPEN
        Hatch.OPEN -> CarAction.TRUNK_CLOSE
        else -> null
    }
    CarControl.MIRRORS -> flip(status.mirrorsFolded, CarAction.MIRRORS_UNFOLD, CarAction.MIRRORS_FOLD)
    CarControl.CLIMATE -> flip(status.climateOn, CarAction.CLIMATE_OFF, CarAction.CLIMATE_ON)
    else -> null
}

/** What undoes the state [now]; nothing when the car does not report it. */
private fun flip(now: Boolean?, whenTrue: CarAction, whenFalse: CarAction): CarAction? = when (now) {
    true -> whenTrue
    false -> whenFalse
    null -> null
}
