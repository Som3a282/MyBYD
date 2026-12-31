package com.bydmate.app.domain.stats

import com.bydmate.app.data.local.entity.ChargeEntity
import com.bydmate.app.data.local.entity.TripEntity
import com.bydmate.app.util.CalendarPeriods
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

enum class StatsPeriod { DAY, WEEK, MONTH, YEAR }

/**
 * The same stretch of the period before: on the 12th it is the 1st to the 12th of last month, up to
 * the same time of day. A whole month against a started one would always look like a drop.
 */
fun previousRange(period: StatsPeriod, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): LongRange {
    val now = Instant.ofEpochMilli(nowMs).atZone(zone)
    val end: ZonedDateTime = when (period) {
        StatsPeriod.DAY -> now.minusDays(1)
        StatsPeriod.WEEK -> now.minusWeeks(1)
        StatsPeriod.MONTH -> now.minusMonths(1)
        StatsPeriod.YEAR -> now.minusYears(1)
    }
    val endMs = end.toInstant().toEpochMilli()
    val timeZone = java.util.TimeZone.getTimeZone(zone)
    val start = when (period) {
        StatsPeriod.DAY -> end.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        StatsPeriod.WEEK -> CalendarPeriods.startOfWeek(endMs, timeZone)
        StatsPeriod.MONTH -> CalendarPeriods.startOfMonth(endMs, timeZone)
        StatsPeriod.YEAR -> CalendarPeriods.startOfYear(endMs, timeZone)
    }
    return start..endMs
}

/** Whole percent from [previous] to [current]; null when there was nothing to compare with. */
fun changePercent(current: Double?, previous: Double?): Int? {
    val now = current?.takeIf { it > 0.0 } ?: return null
    val before = previous?.takeIf { it > 0.0 } ?: return null
    return ((now - before) / before * 100).roundToInt()
}

/** Money per kilometre over the trips that know both, so an unpriced trip does not make driving look cheap. */
fun costPerKm(trips: List<TripEntity>): Double? {
    val priced = trips.filter { it.cost != null && (it.distanceKm ?: 0.0) > 0.0 }
    val km = priced.sumOf { it.distanceKm ?: 0.0 }
    val cost = priced.sumOf { (it.cost ?: 0.0) + (it.fuelCost ?: 0.0) }
    return if (km > 0.0 && cost > 0.0) cost / km else null
}

fun drivingMinutes(trips: List<TripEntity>): Long =
    trips.filter { (it.distanceKm ?: 0.0) > 0.0 }.sumOf { ((it.endTs ?: it.startTs) - it.startTs).coerceAtLeast(0L) } / MS_PER_MINUTE

enum class ChargePlace { HOME_AC, PUBLIC_AC, FAST_DC }

data class ChargeShare(val place: ChargePlace, val kwh: Double, val cost: Double, val part: Float)

/** Where the energy came from, largest first, without the places that gave none. */
fun chargeShares(charges: List<ChargeEntity>): List<ChargeShare> {
    val total = charges.sumOf { it.kwhCharged ?: 0.0 }
    if (total <= 0.0) return emptyList()
    return charges.groupBy(::placeOf).map { (place, rows) ->
        val kwh = rows.sumOf { it.kwhCharged ?: 0.0 }
        ChargeShare(place, kwh, rows.sumOf { it.cost ?: 0.0 }, (kwh / total).toFloat())
    }.filter { it.kwh > 0.0 }.sortedByDescending { it.kwh }
}

private fun placeOf(charge: ChargeEntity): ChargePlace = when {
    charge.type == "DC" -> ChargePlace.FAST_DC
    charge.acPublic -> ChargePlace.PUBLIC_AC
    else -> ChargePlace.HOME_AC
}

/** Average price of a kWh over the sessions that have a cost. */
fun pricePerKwh(charges: List<ChargeEntity>): Double? {
    val priced = charges.filter { (it.cost ?: 0.0) > 0.0 && (it.kwhCharged ?: 0.0) > 0.0 }
    val kwh = priced.sumOf { it.kwhCharged ?: 0.0 }
    return if (kwh > 0.0) priced.sumOf { it.cost ?: 0.0 } / kwh else null
}

private const val MS_PER_MINUTE = 60_000L
