package com.bydmate.app.data.car

/** How a car reached the Egyptian market. */
enum class EgyptCarSource { OFFICIAL, IMPORTED }

/** One car version with its nominal battery size; [batteryKwh] is stored as typed in Settings. */
data class EgyptCar(
    val id: String,
    val name: String,
    val batteryKwh: String,
    val source: EgyptCarSource = EgyptCarSource.OFFICIAL,
)

/**
 * BYD cars with a battery sold in Egypt, checked in December 2026 against the price list of the
 * agent (Man Dream) and dealer specifications of each trim. The petrol F3 is left out.
 */
object EgyptCars {

    val ALL: List<EgyptCar> = listOf(
        EgyptCar("dolphin_surf", "Dolphin Surf", "38.88"),
        EgyptCar("atto_2", "Atto 2 Luxury", "64.87"),
        EgyptCar("sealion_6_ev_ultra", "Sealion 6 EV Ultra", "71.8"),
        EgyptCar("sealion_6_ev_luxury", "Sealion 6 EV Luxury", "87.04"),
        EgyptCar("sealion_5_dmi_ultra", "Sealion 5 DM-i Ultra", "12.96"),
        EgyptCar("sealion_5_dmi_luxury", "Sealion 5 DM-i Luxury", "18.3"),
        EgyptCar("sealion_6_dmi", "Sealion 6 DM-i", "18.3"),
        EgyptCar("ti7_dmi", "Ti7 DM-i", "26.6"),
        EgyptCar("atto_8_dmi", "Atto 8 DM-i", "19"),
        EgyptCar("m9_dmi_ultra", "M9 DM-i Ultra", "20.39"),
        EgyptCar("m9_dmi_luxury", "M9 DM-i Luxury", "36.6"),
        EgyptCar("shark_6", "Shark 6", "29.6"),
        EgyptCar("sealion_06_ev_78", "Sealion 06 EV", "78.72", EgyptCarSource.IMPORTED),
        EgyptCar("sealion_06_ev_65", "Sealion 06 EV", "65.28", EgyptCarSource.IMPORTED),
    )

    fun byId(id: String?): EgyptCar? = ALL.firstOrNull { it.id == id }

    /** The picked car, or null once the battery size was changed by hand to something else. */
    fun selected(id: String?, batteryCapacity: String): EgyptCar? = byId(id)?.takeIf {
        batteryCapacity.trim().replace(',', '.').toDoubleOrNull() == it.batteryKwh.toDouble()
    }
}
