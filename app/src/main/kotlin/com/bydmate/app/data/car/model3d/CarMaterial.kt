package com.bydmate.app.data.car.model3d

/** What a part looks like. The colours and finishes are MyBYD's own; the model file only gives shapes. */
@Suppress("LongParameterList")
enum class CarMaterial(
    val red: Float,
    val green: Float,
    val blue: Float,
    val rough: Float,
    val metal: Float = 0f,
    val opacity: Float = 1f,
    val coat: Float = 0f,
    val glow: Float = 0f,
) {
    /** Takes the colour the owner picked. */
    PAINT(0.40f, 0.315f, 0.215f, 0.36f, metal = 0.3f, coat = 1f),
    BLACK(0.012f, 0.012f, 0.013f, 0.12f, coat = 0.6f),
    PLASTIC(0.022f, 0.022f, 0.024f, 0.55f),
    CHROME(0.55f, 0.56f, 0.58f, 0.16f, metal = 1f),
    DARK_CHROME(0.10f, 0.10f, 0.108f, 0.22f, metal = 1f),
    SEAT(0.36f, 0.31f, 0.255f, 0.55f),
    TRIM(0.10f, 0.092f, 0.082f, 0.6f),
    CARD(0.05f, 0.048f, 0.046f, 0.6f),
    TYRE(0.012f, 0.012f, 0.013f, 0.8f),
    RIM(0.30f, 0.31f, 0.33f, 0.26f, metal = 1f),
    DARK_RIM(0.055f, 0.056f, 0.062f, 0.3f, metal = 0.4f, coat = 0.4f),
    DISC(0.30f, 0.30f, 0.31f, 0.35f, metal = 1f),
    LAMP_INSIDE(0.20f, 0.20f, 0.215f, 0.3f, metal = 0.6f),
    DAY_LIGHT(0.86f, 0.93f, 1f, 0.3f, glow = 1.6f),
    RED_LIGHT(0.50f, 0.004f, 0.004f, 0.25f, glow = 0.7f),
    RED_DIM(0.30f, 0.006f, 0.008f, 0.2f, coat = 0.5f),
    SCREEN(0.004f, 0.005f, 0.008f, 0.08f),
    ROOF_GLASS(0.006f, 0.007f, 0.008f, 0.03f),
    GLASS(0.010f, 0.013f, 0.015f, 0.02f, opacity = 0.66f),
    DARK_GLASS(0.006f, 0.007f, 0.008f, 0.02f, opacity = 0.88f),
    LENS(0.75f, 0.80f, 0.85f, 0.02f, opacity = 0.10f),
    RED_LENS(0.10f, 0.004f, 0.005f, 0.05f, opacity = 0.45f),
    ;

    /** Drawn after everything else, so that what is behind it shows through. */
    val clear: Boolean get() = opacity < 1f

    /** The roof is too dark to look through, but the cabin still gets light from it. */
    val letsLightIn: Boolean get() = clear || this == ROOF_GLASS
}
