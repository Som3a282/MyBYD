package com.bydmate.app.data.car

import com.bydmate.app.data.vehicle.RoofShade

/** Body colours a picture exists in; only cars with more than one picture offer the choice. */
enum class CarColour(val key: String) {
    SAND("sand"),
    WHITE("white"),
    GREY("grey"),
    ;

    companion object {
        fun fromKey(key: String?): CarColour? = entries.firstOrNull { it.key == key }
    }
}

/** A car drawn from the pictures in the app's assets, with doors, windows and trunk that open. */
data class CarModel(val car: String, val colour: String)

/**
 * Picture of one car: a [model] that comes with the app, or a cut-out photo that is downloaded once,
 * when the car is picked. The [sha256] pins the exact file, so a damaged or swapped download is
 * never shown.
 */
data class CarPicture(
    val id: String,
    val carIds: Set<String>,
    val bytes: Int = 0,
    val sha256: String = "",
    val colour: CarColour? = null,
    val model: CarModel? = null,
) {
    val fileName: String get() = "$id.webp"
}

/** Pictures for the cars in [EgyptCars]. Authors and licences are in THIRD_PARTY_LICENSES.md. */
object CarPictures {

    const val BASE_URL = "https://raw.githubusercontent.com/Som3a282/MyBYD/main/car-pictures/v1/"
    private const val SEALION_06 = "sealion_06_ev_78"

    val ALL: List<CarPicture> = CarColour.entries.map {
        CarPicture(
            id = "sealion_06_${it.key}",
            carIds = setOf(SEALION_06, "sealion_06_ev_65"),
            colour = it,
            model = CarModel("sealion_06", it.key),
        )
    } + listOf(
        CarPicture("dolphin_surf", setOf("dolphin_surf"), 103600,
            "790699252956a45700bd44f908d43221875b342dff39bce2d859d7a7eb7c1204"),
        CarPicture("atto_2", setOf("atto_2"), 92816,
            "1c77daee06a0c05af53c4786ab5e7fabbedafdd6f0061ac9027d1e1d51306a99"),
        CarPicture("sealion_6_ev", setOf("sealion_6_ev_ultra", "sealion_6_ev_luxury"), 128956,
            "295a2fbae5d546794c5e8c3d677c9845eb8132831a0b9a99e314cd0cbbd1f1f7"),
        CarPicture("sealion_5", setOf("sealion_5_dmi_ultra", "sealion_5_dmi_luxury"), 89170,
            "94281dc22071529f1f89698789dd4e364479b7cf371212d82f8c0e548053171b"),
        CarPicture("sealion_6_dmi", setOf("sealion_6_dmi"), 110112,
            "d6c94dcca7c3e969c647b636cf56cee18bf4e4290bc98dd9d287b44492f7a7ac"),
        CarPicture("ti7", setOf("ti7_dmi"), 111462,
            "3bb9ebc4d528afc75e4f526321d1af7516df8d1377d44e0b06037fb5c9a74ad3"),
        CarPicture("atto_8", setOf("atto_8_dmi"), 109926,
            "759ea93b652215770bf7a555fc77d424b55dbcd0eb967f5cfa668164201b07a1"),
        CarPicture("m9", setOf("m9_dmi_ultra", "m9_dmi_luxury"), 71596,
            "150671516423a47e9ca7d534e96e872c37d85d2a5e8baff0fbb5227bdf257c28"),
        CarPicture("shark_6", setOf("shark_6"), 105872,
            "fb889c48f736ecebd52513e2c663b3b38c48efe4ca81f1a3ead99c632ee050d7"),
    )

    /** The car picked in the settings, else the one the car itself reports when it is a Sealion 06. */
    fun carIdFor(pickedId: String?, autoType: Int?): String? =
        EgyptCars.byId(pickedId)?.id ?: SEALION_06.takeIf { RoofShade.hasNoSunroof(autoType) }

    fun coloursFor(carId: String?): List<CarColour> = ALL.filter { carId in it.carIds }.mapNotNull { it.colour }

    /** The picture of [carId] in [colour], or its first one when that colour does not exist. */
    fun find(carId: String?, colour: CarColour?): CarPicture? {
        val all = ALL.filter { carId in it.carIds }
        return all.firstOrNull { it.colour == colour } ?: all.firstOrNull()
    }
}
