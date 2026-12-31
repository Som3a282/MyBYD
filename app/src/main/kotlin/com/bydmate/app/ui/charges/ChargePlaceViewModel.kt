package com.bydmate.app.ui.charges

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bydmate.app.data.charging.ChargePlaceQuestion
import com.bydmate.app.data.local.entity.ChargeEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChargePlaceViewModel @Inject constructor(private val question: ChargePlaceQuestion) : ViewModel() {
    val waiting: StateFlow<ChargeEntity?> =
        question.waiting.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), null)

    fun answer(charge: ChargeEntity, public: Boolean, then: () -> Unit) {
        viewModelScope.launch {
            question.answer(charge, public)
            then()
        }
    }

    fun settle(startTs: Long) = question.settle(startTs)

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}
