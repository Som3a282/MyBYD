package com.bydmate.app.data.charging

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bydmate.app.data.local.entity.ChargeEntity
import com.bydmate.app.data.repository.ChargeRepository
import com.bydmate.app.domain.cost.CostCalculator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChargePlaceQuestionTest {
    private val now = System.currentTimeMillis()
    private val rows = MutableStateFlow(listOf(charge(1, now - 1000)))
    private val costs = mockk<CostCalculator>(relaxed = true)
    private val repo = mockk<ChargeRepository>(relaxed = true).also { repo ->
        every { repo.getAllCharges() } returns rows
        coEvery { repo.getChargeById(any()) } answers { rows.value.firstOrNull { it.id == firstArg<Long>() } }
        coEvery { repo.updateCharge(any()) } answers {
            val new = firstArg<ChargeEntity>()
            rows.value = rows.value.map { if (it.id == new.id) new else it }
        }
    }

    private fun charge(id: Long, start: Long, type: String = "AC", source: String? = "autoservice_cap_delta") =
        ChargeEntity(id = id, startTs = start, type = type, kwhCharged = 5.0, detectionSource = source)

    private fun question() = ChargePlaceQuestion(ApplicationProvider.getApplicationContext<Context>(), repo, costs)

    @Test fun `public is saved and priced again, and the question goes away for good`() = runTest {
        val q = question()
        q.answer(q.waiting.first()!!, public = true)
        assertEquals(true, rows.value.single().acPublic)
        coVerify(exactly = 1) { costs.recalculate(now - 1000, Long.MAX_VALUE) }
        assertNull(q.waiting.first())
        assertNull(question().waiting.first())
    }

    @Test fun `home changes nothing but is remembered`() = runTest {
        val q = question()
        q.answer(q.waiting.first()!!, public = false)
        coVerify(exactly = 0) { repo.updateCharge(any()) }
        assertNull(question().waiting.first())
    }

    @Test fun `unanswered charges wait, newest first`() = runTest {
        rows.value = listOf(charge(1, now - 5000), charge(2, now - 1000))
        val q = question()
        assertEquals(2L, q.waiting.first()!!.id)
        q.answer(q.waiting.first()!!, public = true)
        assertEquals(1L, q.waiting.first()!!.id)
        q.settle(now - 5000)
        assertNull(q.waiting.first())
    }

    @Test fun `DC, hand-made and old charges are not asked about`() = runTest {
        rows.value = listOf(
            charge(1, now - 1000, type = "DC"),
            charge(2, now - 1000, source = "manual"),
            charge(3, now - 1000, source = null),
            charge(4, now - 3 * 24 * 3_600_000L),
        )
        assertNull(question().waiting.first())
    }
}
