package com.bydmate.app.data.car.model3d

import com.bydmate.app.data.car.model3d.Placement.Companion.move
import com.bydmate.app.data.car.model3d.Placement.Companion.size
import com.bydmate.app.data.car.model3d.Placement.Companion.turn

/** The pieces of the car that move on their own. A pane moves with its door and also slides in it. */
enum class CarGroup {
    BODY, DOOR_FL, DOOR_RL, DOOR_FR, DOOR_RR, TRUNK, PANE_FL, PANE_RL, PANE_FR, PANE_RR;

    /** The door a pane sits in, the piece itself for all others. */
    val carrier: CarGroup get() = if (this >= PANE_FL) entries[ordinal - PANE_FL.ordinal + DOOR_FL.ordinal] else this
}

/** What to do with one part of the file. */
class PartPlan(val group: CarGroup, val material: CarMaterial, val placement: Placement)

/**
 * How the parts of BYD's Sealion 06 model go together. The file is read from BYD's own app on the
 * car; nothing of it comes with MyBYD. The finished car stands on z = 0 with its nose to -y and its
 * left side to +x, in metres.
 */
object Sealion06Recipe {

    const val FOLDER = "UGE"

    /** Without these the car would have holes, so the pictures are shown instead. */
    val REQUIRED = listOf(
        "others_ext_body_CarPaint", "Engine_Hood_CarPaint", "Trunk_cheqi", "Trunk_glass", "Interior_01",
        "lf_door_ext_CarPaint", "lr_door_ext_CarPaint", "rf_door_ext_CarPaint", "rr_door_ext_CarPaint",
        "Door_LF_ext_glass", "Door_LR_ext_glass", "Door_RF_glass", "Door_RR_glass", "others_ext_body_window_2",
        "wheel_tire_LF", "wheel_tire_LR", "wheel_tire_RF", "wheel_tire_RR", "others_ext_skyGlass_2",
    )

    /** From the file's axes (nose to -x, left to -y) to ours. */
    private val TO_CAR = turn(90f, 0f, 0f, 1f)
    private val SKIPPED = Regex("skyball|yuanguang|juanguang|Hydraulic", RegexOption.IGNORE_CASE)
    private val DOOR = Regex("^(?:door_)?(lf|lr|rf|rr)_.*", RegexOption.IGNORE_CASE)
    private val WHEEL = Regex("^wheel_(?:hub|logo|tire)_(lf|lr|rf|rr).*", RegexOption.IGNORE_CASE)
    private val ON_TRUNK = setOf("11", "12", "13_02", "14_02", "15", "16_02", "16_02.001", "17", "18", "20").map { "Lamps_Light$it" }
    private val IN_PLACE = Regex("carpaint|chome_01|plastic|window_01", RegexOption.IGNORE_CASE)

    private val DOORS = mapOf(
        "lf" to Door(CarGroup.DOOR_FL, move(-1.084f, -0.948f, 0.876f), move(1.084f, 2.02f, -0.275f)),
        "lr" to Door(CarGroup.DOOR_RL, move(0.002f, -0.948f, 0.876f), move(-0.002f, 2.02f, -0.275f)),
        "rf" to Door(CarGroup.DOOR_FR, move(-1.084f, 0.948f, 0.876f), move(1.061f, -2.02f, -0.275f)),
        "rr" to Door(CarGroup.DOOR_RR, move(0.002f, 0.948f, 0.876f), move(-0.025f, -2.02f, -0.275f)),
    )
    private val MIRROR_LEFT = move(0.205f, 0.028f, 0.266f)
    private val MIRROR_RIGHT = move(0.205f, -0.028f, 0.266f)
    private val WHEELS = mapOf(
        "lf" to move(-1.567f, -0.806f, 0.359f), "lr" to move(1.231f, -0.806f, 0.359f),
        "rf" to move(-1.567f, 0.806f, 0.359f), "rr" to move(1.231f, 0.806f, 0.359f),
    )

    private val MIRROR_LAMPS = mapOf("Lamps_Light09" to "lf", "Lamps_Light10" to "rf")

    private class Door(val group: CarGroup, val hinge: Placement, val pane: Placement)

    /** Null for parts that are not drawn. */
    fun plan(name: String): PartPlan? {
        if (SKIPPED.containsMatchIn(name)) return null
        val (group, placement) = onDoor(name) ?: onBody(name)
        return PartPlan(group, materialOf(name), TO_CAR * placement)
    }

    private fun onDoor(name: String): Pair<CarGroup, Placement>? {
        val side = MIRROR_LAMPS[name] ?: DOOR.find(name)?.groupValues?.get(1)?.lowercase() ?: return null
        val door = DOORS.getValue(side)
        val inWindow = name.startsWith("Door_") && name.contains("glass", ignoreCase = true)
        return when {
            name in MIRROR_LAMPS || name.contains("mirror", ignoreCase = true) -> door.group to door.hinge * (if (side == "lf") MIRROR_LEFT else MIRROR_RIGHT)
            inWindow && name.endsWith("glass") -> CarGroup.entries[door.group.ordinal - 1 + CarGroup.PANE_FL.ordinal] to door.hinge * door.pane
            inWindow -> door.group to door.hinge * door.pane
            side == "lf" && IN_PLACE.containsMatchIn(name) -> door.group to Placement.NONE
            else -> door.group to door.hinge
        }
    }

    private fun onBody(name: String): Pair<CarGroup, Placement> {
        WHEEL.find(name)?.let { return CarGroup.BODY to WHEELS.getValue(it.groupValues[1].lowercase()) }
        if (name.startsWith("Trunk_") || name in ON_TRUNK) return CarGroup.TRUNK to move(1.411f, 0f, 1.586f)
        return CarGroup.BODY to when {
            name.startsWith("Int_") -> move(-1.57f, 0f, 0.346f) * size(0.1f)
            name == "others_ext_body_window_D1" || name == "others_ext_body_plastic_05" -> turn(90f, 1f, 0f, 0f)
            name == "Engine_Hood_CarPaint" -> move(-1.275f, -0.781f, 1.118f)
            name.startsWith("Sump_R") -> move(1.271f, 0.912f, 1.02f) * turn(15.98f, 1f, 0f, 0f)
            name == "BackLight_LOGO_L" -> move(-0.525f, 0.19f, -0.224f) * size(1.2f)
            name == "BackLight_LOGO_R" -> move(-0.525f, -0.19f, -0.224f) * size(1.2f)
            else -> Placement.NONE
        }
    }
}
