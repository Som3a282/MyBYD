package com.bydmate.app.domain.cost

import com.bydmate.app.data.car.EgyptCars
import com.bydmate.app.data.local.entity.TariffPeriodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EgyptPricesTest {

    private val period = TariffPeriodEntity(startTs = 0L, homeRate = 2.18, dcRate = 7.67, publicAcRate = 3.97)

    @Test fun `home, public AC and DC each use their own price`() {
        assertEquals(2.18, TariffSchedule.rateFor(period, "AC"), 0.0)
        assertEquals(3.97, TariffSchedule.rateFor(period, "AC", acPublic = true), 0.0)
        assertEquals(7.67, TariffSchedule.rateFor(period, "DC", acPublic = true), 0.0)
        // 9 kWh into the pack at 10% loss is 10 kWh paid for.
        assertEquals(39.7, TariffSchedule.chargeCost(period, "AC", 9.0, null, acPublic = true)!!, 1e-9)
    }

    @Test fun `without a public price a public charge costs as at home`() {
        assertEquals(2.18, TariffSchedule.rateFor(period.copy(publicAcRate = null), "AC", acPublic = true), 0.0)
    }

    @Test fun `home tiers follow each other without gaps and the default is one of them`() {
        val tiers = EgyptTariffs.HOME_TIERS
        tiers.zipWithNext { a, b ->
            assertEquals(a.toKwh!! + 1, b.fromKwh)
            assertTrue(a.rate.toDouble() < b.rate.toDouble())
        }
        assertNull(tiers.last().toKwh)
        assertTrue(tiers.any { it.rate == EgyptTariffs.DEFAULT_HOME })
    }

    @Test fun `cars have unique ids and a believable battery`() {
        assertEquals(EgyptCars.ALL.size, EgyptCars.ALL.map { it.id }.toSet().size)
        EgyptCars.ALL.forEach { assertTrue(it.id, it.batteryKwh.toDouble() in 10.0..120.0) }
    }

    @Test fun `a hand-typed battery size drops the picked car`() {
        assertEquals("sealion_06_ev_78", EgyptCars.selected("sealion_06_ev_78", "78,72")?.id)
        assertNull(EgyptCars.selected("sealion_06_ev_78", "70"))
        assertNull(EgyptCars.selected(null, "78.72"))
    }
}
