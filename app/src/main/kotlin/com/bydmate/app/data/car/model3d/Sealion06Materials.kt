package com.bydmate.app.data.car.model3d

/** The first pattern found in a part's name says what it is made of, so special cases come first. */
private val MATERIALS: List<Pair<Regex, CarMaterial>> = listOf(
    "CarPaint" to CarMaterial.PAINT,
    "skyGlass" to CarMaterial.ROOF_GLASS,
    "body_window_2" to CarMaterial.GLASS,
    "body_window_D1" to CarMaterial.DARK_GLASS,
    "window_01" to CarMaterial.GLASS,
    "glass_line" to CarMaterial.BLACK,
    "[Mm]irror_Glass" to CarMaterial.CHROME,
    "Trunk_glass" to CarMaterial.DARK_GLASS,
    "Door_LF_ext_glass|Door_RF_glass" to CarMaterial.GLASS,
    "Door_LR_ext_glass|Door_RR_glass" to CarMaterial.DARK_GLASS,
    "hub_.*_chome" to CarMaterial.RIM,
    "hub_" to CarMaterial.DARK_RIM,
    "wheel_logo" to CarMaterial.RIM,
    "tire" to CarMaterial.TYRE,
    "Calipers|Brake" to CarMaterial.DISC,
    "Lamps_glass|Lamps_in_glass" to CarMaterial.LENS,
    "Lamps_in_0" to CarMaterial.LAMP_INSIDE,
    "Light0[1-4]" to CarMaterial.DAY_LIGHT,
    "Light0[7-9]|Light10" to CarMaterial.LENS,
    "Light16_02.001" to CarMaterial.RED_DIM,
    "Light16|Light15|BackLight|Light20" to CarMaterial.RED_LIGHT,
    "Light1[1-478]|Light19" to CarMaterial.RED_DIM,
    "dengzhao|light_hou" to CarMaterial.RED_LENS,
    "Trunk_logo_BYD|Ext_LOGO" to CarMaterial.CHROME,
    "Trunk_matel|chome" to CarMaterial.DARK_CHROME,
    "blackline|Trunk_sujiao" to CarMaterial.PLASTIC,
    "cheqi" to CarMaterial.PAINT,
    "Pai_01|radar|Camera|Wipers|plastic|Luggage" to CarMaterial.PLASTIC,
    "door_int" to CarMaterial.TRIM,
    "Interior_01_Glass|Int_zhongkong_1" to CarMaterial.SCREEN,
    "Interior_0|Int_zhongkong" to CarMaterial.TRIM,
    "Int_zuoyi" to CarMaterial.SEAT,
).map { (pattern, material) -> Regex(pattern) to material }

internal fun materialOf(name: String): CarMaterial =
    MATERIALS.firstOrNull { (pattern, _) -> pattern.containsMatchIn(name) }?.second ?: CarMaterial.CARD
