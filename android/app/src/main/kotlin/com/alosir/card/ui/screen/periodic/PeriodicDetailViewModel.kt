package com.alosir.card.ui.screen.periodic

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alosir.card.domain.model.PeriodicBillDetail
import com.alosir.card.domain.repository.PeriodicBillRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class PeriodicDetailViewModel @Inject constructor(
    private val repo: PeriodicBillRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val billId: Long = savedStateHandle.get<Long>("billId") ?: -1L

    private val _detail = MutableStateFlow<PeriodicBillDetail?>(null)
    val detail: StateFlow<PeriodicBillDetail?> = _detail.asStateFlow()

    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    init {
        viewModelScope.launch {
            repo.observeDetail(billId).collect { _detail.value = it }
        }
        viewModelScope.launch { repo.syncRecurringPeriods() }
    }

    fun markPaid(installmentId: Long) {
        viewModelScope.launch { repo.markPaid(installmentId) }
    }

    fun markUnpaid(installmentId: Long) {
        viewModelScope.launch { repo.markUnpaid(installmentId) }
    }

    fun updateInstallment(installmentId: Long, billingDate: LocalDate?, dueDate: LocalDate, amountCents: Long?, paidAt: LocalDate?) {
        viewModelScope.launch {
            repo.updateInstallment(installmentId, billingDate, dueDate, amountCents, paidAt)
        }
    }

    fun addInstallment(periodNo: Int, billingDate: LocalDate?, dueDate: LocalDate, amountCents: Long) {
        viewModelScope.launch {
            repo.addInstallment(
                billId,
                com.alosir.card.domain.model.NewInstallment(periodNo, billingDate, dueDate, amountCents),
            )
        }
    }

    fun earlySettle(actualTotalCents: Long) {
        viewModelScope.launch { repo.earlySettle(billId, actualTotalCents) }
    }

    fun endRecurring() {
        viewModelScope.launch { repo.endRecurring(billId) }
    }

    fun delete() {
        viewModelScope.launch {
            repo.delete(billId)
            _deleted.value = true
        }
    }
}
