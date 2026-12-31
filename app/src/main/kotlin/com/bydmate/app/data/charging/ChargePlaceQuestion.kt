package com.bydmate.app.data.charging

import android.content.Context
import com.bydmate.app.data.local.entity.ChargeEntity
import com.bydmate.app.data.repository.ChargeRepository
import com.bydmate.app.domain.cost.CostCalculator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Home or public?" for AC charges the car recorded by itself. The car tells AC from DC but not
 * where it was plugged in, so such a row is saved at the home price until the driver answers.
 * Answers are kept by start time, not in the database, so its version stays the same.
 */
@Singleton
class ChargePlaceQuestion @Inject constructor(
    @ApplicationContext context: Context,
    private val charges: ChargeRepository,
    private val costs: CostCalculator,
) {
    private val prefs = context.getSharedPreferences("charge_place", Context.MODE_PRIVATE)
    private val answered = MutableStateFlow(prefs.getStringSet(KEY_ANSWERED, null).orEmpty().toSet())

    /** Charges older than this were recorded before the question existed; they are left alone. */
    private val since: Long = prefs.getLong(KEY_SINCE, 0L).takeIf { it > 0L }
        ?: (System.currentTimeMillis() - FIRST_RUN_LOOKBACK_MS).also { prefs.edit().putLong(KEY_SINCE, it).apply() }

    /** The newest charge still waiting for an answer, or null. */
    val waiting: Flow<ChargeEntity?> = combine(charges.getAllCharges(), answered) { all, done ->
        waitingCharge(all, done, since)
    }.distinctUntilChanged()

    suspend fun answer(charge: ChargeEntity, public: Boolean) {
        // Read again: the row may have been priced or edited since the question was drawn.
        val row = charges.getChargeById(charge.id)
        if (row != null && row.acPublic != public) {
            charges.updateCharge(row.copy(acPublic = public))
            costs.recalculate(row.startTs, Long.MAX_VALUE)
        }
        settle(charge.startTs)
    }

    /** The driver saved this charge in the edit window, which also asks for its type. */
    fun settle(startTs: Long) {
        answered.update { it + startTs.toString() }
        prefs.edit().putStringSet(KEY_ANSWERED, answered.value).apply()
    }

    internal companion object {
        private const val KEY_ANSWERED = "answered"
        private const val KEY_SINCE = "since"
        private const val FIRST_RUN_LOOKBACK_MS = 24 * 3_600_000L

        fun waitingCharge(all: List<ChargeEntity>, answered: Set<String>, since: Long): ChargeEntity? =
            all.filter { asksAbout(it) && it.startTs >= since && it.startTs.toString() !in answered }
                .maxByOrNull { it.startTs }

        private fun asksAbout(charge: ChargeEntity): Boolean =
            charge.type == "AC" && !charge.acPublic && charge.detectionSource.orEmpty().startsWith("autoservice_")
    }
}
