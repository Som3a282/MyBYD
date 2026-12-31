package com.bydmate.app.data.vehicle

import com.bydmate.app.data.dtc.CarAutoType

/**
 * Cars with a fixed glass roof have no sunroof, only a sunshade under the glass. On them every
 * sunroof command means the sunshade, wherever it comes from: voice, a rule, a button.
 */
internal object RoofShade {

    /** Sealion 06 EV, confirmed by its owner. Other models keep their sunroof commands. */
    private val FIXED_GLASS_ROOF = setOf(201)

    private val POSITION = Regex("天窗打开(\\d{1,3})")
    private const val HALF = 50

    const val OPEN = "遮阳帘打开"
    const val HALF_OPEN = "遮阳帘打开50"
    const val CLOSE = "遮阳帘关闭"
    private const val STOP = "遮阳帘停止"

    fun hasNoSunroof(autoType: Int? = CarAutoType.detected.value): Boolean = autoType in FIXED_GLASS_ROOF

    /** The command this car should get: [command] itself unless it is about a sunroof it lacks. */
    fun forThisCar(command: String, autoType: Int? = CarAutoType.detected.value): String =
        if (hasNoSunroof(autoType)) shadeFor(command) else command

    private fun shadeFor(command: String): String {
        val percent = POSITION.matchEntire(command)?.groupValues?.get(1)?.toInt()
        return when {
            percent == 0 -> CLOSE
            percent != null -> if (percent <= HALF) HALF_OPEN else OPEN
            command == "天窗停止" -> STOP
            command == "天窗通风" -> HALF_OPEN
            command == "天窗舒适打开" -> OPEN
            else -> command
        }
    }
}
