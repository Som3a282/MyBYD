package com.bydmate.app.domain.cost

/** One step of the household electricity price; [toKwh] is null for the last, open one. */
data class HomeTier(val fromKwh: Int, val toKwh: Int?, val rate: String) {
    val range: String get() = if (toKwh == null) "$fromKwh+" else "$fromKwh–$toKwh"
}

/**
 * Electricity prices in Egypt in EGP per kWh, checked in December 2026.
 *
 * Home: the household steps in force since the August 2026 bill. Public: decree 101 of 2025 sets
 * the price of a public station from the low voltage supply price (2.74 since April 2026), times
 * 1.45 on AC up to 22 kW and times 2.8 on DC.
 */
object EgyptTariffs {
    const val CURRENCY = "EGP"
    const val PUBLIC_AC = "3.97"
    const val PUBLIC_DC = "7.67"

    val HOME_TIERS: List<HomeTier> = listOf(
        HomeTier(0, 50, "0.68"),
        HomeTier(51, 100, "0.87"),
        HomeTier(101, 200, "1.06"),
        HomeTier(201, 350, "1.74"),
        HomeTier(351, 650, "2.18"),
        HomeTier(651, 1000, "2.35"),
        HomeTier(1001, null, "2.89"),
    )

    /** A home that also charges a car usually lands in the 351–650 kWh step. */
    const val DEFAULT_HOME = "2.18"
}
