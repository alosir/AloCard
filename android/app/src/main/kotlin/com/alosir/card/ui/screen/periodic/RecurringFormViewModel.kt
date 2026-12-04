package com.alosir.card.ui.screen.periodic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.model.AMOUNT_MODE_FIXED
import com.alosir.card.domain.model.AMOUNT_MODE_MANUAL
import com.alosir.card.domain.repository.PeriodicBillRepository
import com.alosir.card.domain.util.Money
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 通用周期账表单状态（新建/编辑共用） */
data class RecurringFormUiState(
    val billId: Long = -1L,
    val isEditing: Boolean = false,
    val name: String = "",
    val orgName: String = "",
    val logoKey: String? = null,
    /** 出账日周期（月），1–36 */
    val intervalMonths: Int = 1,
    val billingDay: Int? = null,
    val dueMode: String = DateEngine.DUE_MODE_OFFSET,
    val dueOffsetDays: Int = 4,
    val fixedDayText: String = "",
    val amountMode: String = AMOUNT_MODE_FIXED,
    val fixedAmountText: String = "",
    /** 期限：0 = 无限期；>0 = 共 N 期 */
    val termCount: Int = 0,
    val nameError: String? = null,
    val billingDayError: String? = null,
    val dueError: String? = null,
    val amountError: String? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
)

@HiltViewModel
class RecurringFormViewModel @Inject constructor(
    private val repo: PeriodicBillRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(RecurringFormUiState())
    val ui: StateFlow<RecurringFormUiState> = _ui.asStateFlow()

    fun load(billId: Long) {
        viewModelScope.launch {
            repo.observeDetail(billId).collect { detail ->
                if (detail == null) return@collect
                val b = detail.bill
                if (_ui.value.billId == billId && _ui.value.isEditing) return@collect
                _ui.update {
                    it.copy(
                        billId = billId,
                        isEditing = true,
                        name = b.name,
                        orgName = b.orgName ?: "",
                        logoKey = b.logoKey,
                        intervalMonths = b.intervalMonths ?: 1,
                        billingDay = b.billingDayOfMonth,
                        dueMode = b.dueMode,
                        dueOffsetDays = b.dueOffsetDays ?: 4,
                        fixedDayText = b.dueDayOfMonth?.toString() ?: "",
                        amountMode = b.amountMode,
                        fixedAmountText = b.fixedAmountCents?.let { cents ->
                            Money.format(cents).removePrefix("¥").replace(",", "")
                        } ?: "",
                        termCount = b.termCount ?: 0,
                    )
                }
            }
        }
    }

    fun onNameChange(v: String) = _ui.update { it.copy(name = v, nameError = null) }
    fun onOrgChange(v: String) = _ui.update { it.copy(orgName = v) }
    fun onLogoSelected(key: String) = _ui.update { it.copy(logoKey = key) }
    fun onIntervalChange(v: Int) = _ui.update { it.copy(intervalMonths = v.coerceIn(1, 36)) }
    fun onBillingDayChange(v: Int) = _ui.update { it.copy(billingDay = v, billingDayError = null) }
    fun onDueModeChange(v: String) = _ui.update { it.copy(dueMode = v, dueError = null) }
    fun onDueOffsetChange(v: Int) = _ui.update { it.copy(dueOffsetDays = v) }
    fun onFixedDayChange(v: String) = _ui.update { it.copy(fixedDayText = v, dueError = null) }
    fun onAmountModeChange(v: String) = _ui.update { it.copy(amountMode = v, amountError = null) }
    fun onFixedAmountChange(v: String) = _ui.update { it.copy(fixedAmountText = v, amountError = null) }
    fun onTermCountChange(v: Int) = _ui.update { it.copy(termCount = v.coerceIn(0, 360)) }

    fun save() {
        val s = _ui.value
        val nameError = if (s.name.isBlank()) "请填写账单名称" else null
        val billingDayError = if (s.billingDay == null) "请选择出账日" else null
        val dueError = if (s.dueMode == DateEngine.DUE_MODE_FIXED_DAY) {
            val d = s.fixedDayText.trim().toIntOrNull()
            if (d == null || d !in 1..31) "请填写 1–31 的固定还款日" else null
        } else null
        val amountError = if (s.amountMode == AMOUNT_MODE_FIXED) {
            val cents = Money.parseToCents(s.fixedAmountText)
            if (cents == null || cents <= 0) "请填写正确的固定金额" else null
        } else null
        if (nameError != null || billingDayError != null || dueError != null || amountError != null) {
            _ui.update {
                it.copy(nameError = nameError, billingDayError = billingDayError,
                    dueError = dueError, amountError = amountError)
            }
            return
        }
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            val fixedCents = if (s.amountMode == AMOUNT_MODE_FIXED) Money.parseToCents(s.fixedAmountText) else null
            val dueDayOfMonth = if (s.dueMode == DateEngine.DUE_MODE_FIXED_DAY) s.fixedDayText.trim().toInt() else null
            val dueOffset = if (s.dueMode == DateEngine.DUE_MODE_OFFSET) s.dueOffsetDays else null
            val term = if (s.termCount > 0) s.termCount else null
            val org = s.orgName.trim().ifEmpty { null }
            if (s.isEditing) {
                repo.updateRecurringBase(
                    billId = s.billId, name = s.name.trim(), orgName = org, logoKey = s.logoKey,
                    intervalMonths = s.intervalMonths, billingDayOfMonth = s.billingDay!!,
                    dueMode = s.dueMode, dueOffsetDays = dueOffset, dueDayOfMonth = dueDayOfMonth,
                    amountMode = s.amountMode, fixedAmountCents = fixedCents, termCount = term,
                )
            } else {
                repo.createRecurring(
                    name = s.name.trim(), orgName = org, logoKey = s.logoKey,
                    intervalMonths = s.intervalMonths, billingDayOfMonth = s.billingDay!!,
                    dueMode = s.dueMode, dueOffsetDays = dueOffset, dueDayOfMonth = dueDayOfMonth,
                    amountMode = s.amountMode, fixedAmountCents = fixedCents, termCount = term,
                )
            }
            _ui.update { it.copy(saving = false, saved = true) }
        }
    }
}
