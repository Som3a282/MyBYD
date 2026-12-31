package com.bydmate.app.domain.stats

import com.bydmate.app.data.local.entity.ChargeEntity
import com.bydmate.app.data.local.entity.TripEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PeriodStatisticsTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(cairo).toInstant().toEpochMilli()

    @Test
    fun `previous range covers the same stretch of the period before`() {
        val now = ms("2026-12-16T14:30:00")
        assertEquals(ms("2026-12-15T00:00:00")..ms("2026-12-15T14:30:00"), previousRange(StatsPeriod.DAY, now, cairo))
        assertEquals(ms("2026-12-07T00:00:00")..ms("2026-12-09T14:30:00"), previousRange(StatsPeriod.WEEK, now, cairo))
        assertEquals(ms("2026-11-01T00:00:00")..ms("2026-11-16T14:30:00"), previousRange(StatsPeriod.MONTH, now, cairo))
        assertEquals(ms("2025-01-01T00:00:00")..ms("2025-12-16T14:30:00"), previousRange(StatsPeriod.YEAR, now, cairo))
    }

    @Test
    fun `the 31st compares with the whole shorter month`() {
        assertEquals(ms("2027-02-01T00:00:00")..ms("2027-02-28T09:00:00"), previousRange(StatsPeriod.MONTH, ms("2027-03-31T09:00:00"), cairo))
    }

    @Test
    fun `change needs two real values`() {
        assertEquals(-20, changePercent(80.0, 100.0))
        assertEquals(50, changePercent(15.0, 10.0))
        assertNull(changePercent(80.0, 0.0))
        assertNull(changePercent(0.0, 80.0))
        assertNull(changePercent(80.0, null))
    }

    @Test
    fun `cost per km leaves out trips without a price`() {
        val trips = listOf(trip(km = 10.0, cost = 5.0), trip(km = 10.0, cost = 3.0), trip(km = 80.0, cost = null))
        assertEquals(0.4, costPerKm(trips)!!, 1e-9)
        assertNull(costPerKm(listOf(trip(km = 80.0, cost = null))))
    }

    @Test
    fun `driving time counts trips and not stops`() {
        assertEquals(30L, drivingMinutes(listOf(trip(km = 10.0, cost = null), trip(km = 0.0, cost = null))))
    }

    @Test
    fun `charge shares split home, public and fast`() {
        val shares = chargeShares(
            listOf(charge(20.0, 40.0, "AC"), charge(30.0, 60.0, "AC"), charge(10.0, 36.0, "AC", public = true), charge(40.0, 240.0, "DC")),
        )
        assertEquals(listOf(ChargePlace.HOME_AC, ChargePlace.FAST_DC, ChargePlace.PUBLIC_AC), shares.map { it.place })
        assertEquals(listOf(50.0, 40.0, 10.0), shares.map { it.kwh })
        assertEquals(1f, shares.sumOf { it.part.toDouble() }.toFloat(), 1e-6f)
        assertTrue(chargeShares(emptyList()).isEmpty())
    }

    @Test
    fun `price per kwh ignores free and unpriced sessions`() {
        assertEquals(2.0, pricePerKwh(listOf(charge(20.0, 40.0, "AC"), charge(30.0, null, "AC"), charge(5.0, 0.0, "AC")))!!, 1e-9)
        assertNull(pricePerKwh(listOf(charge(30.0, null, "AC"))))
    }

    private fun trip(km: Double, cost: Double?) = TripEntity(startTs = 0L, endTs = 30 * 60_000L, distanceKm = km, cost = cost)

    private fun charge(kwh: Double, cost: Double?, type: String, public: Boolean = false) =
        ChargeEntity(startTs = 0L, kwhCharged = kwh, cost = cost, type = type, acPublic = public)
}
