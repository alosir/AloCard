package com.alosir.card.ui.screen.periodic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alosir.card.domain.ImportPlanParser
import com.alosir.card.domain.model.NewInstallment
import com.alosir.card.domain.repository.PeriodicBillRepository
import com.alosir.card.domain.util.Money
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 贷款表单分步 */
enum class LoanStep { BASE, PLAN, IMPORT, CONFIRM }

/** 逐条录入的计划行（文本态，保存时校验） */
data class PlanRow(
    val periodNo: Int,
    val billingText: String = "",
    val dueText: String = "",
    val amountText: String = "",
)

/** 导入确认行 */
data class ConfirmRow(
    val periodNo: Int?,
    val billingText: String,
    val dueText: String,
    val amountText: String,
    val error: String?,
    val skipped: Boolean = false,
)

data class LoanFormUiState(
    val billId: Long = -1L,
    val isEditing: Boolean = false,
    val step: LoanStep = LoanStep.BASE,
    // 基础信息
    val name: String = "",
    val orgName: String = "",
    val logoKey: String? = null,
    val loanTotalText: String = "",
    val periodCountText: String = "",
    // 逐条录入
    val planRows: List<PlanRow> = emptyList(),
    // 批量导入
    val pasteText: String = "",
    val confirmRows: List<ConfirmRow> = emptyList(),
    val singleDateOnly: Boolean = false,
    val missingPeriods: List<Int> = emptyList(),
    val parseFailed: Boolean = false,
    // 校验与流转
    val nameError: String? = null,
    val totalError: String? = null,
    val countError: String? = null,
    val planError: String? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
)

@HiltViewModel
class LoanFormViewModel @Inject constructor(
    private val repo: PeriodicBillRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(LoanFormUiState())
    val ui: StateFlow<LoanFormUiState> = _ui.asStateFlow()

    fun load(billId: Long) {
        viewModelScope.launch {
            repo.observeDetail(billId).collect { detail ->
                if (detail == null) return@collect
                if (_ui.value.billId == billId && _ui.value.isEditing) return@collect
                val b = detail.bill
                _ui.update {
                    it.copy(
                        billId = billId,
                        isEditing = true,
                        name = b.name,
                        orgName = b.orgName ?: "",
                        logoKey = b.logoKey,
                        loanTotalText = b.loanTotalCents?.let { c ->
                            Money.format(c).removePrefix("¥").replace(",", "")
                        } ?: "",
                        periodCountText = b.periodCount?.toString() ?: "",
                    )
                }
            }
        }
    }

    // ---------- 基础信息 ----------

    fun onNameChange(v: String) = _ui.update { it.copy(name = v, nameError = null) }
    fun onOrgChange(v: String) = _ui.update { it.copy(orgName = v) }
    fun onLogoSelected(key: String) = _ui.update { it.copy(logoKey = key) }
    fun onTotalChange(v: String) = _ui.update { it.copy(loanTotalText = v, totalError = null) }
    fun onCountChange(v: String) = _ui.update { it.copy(periodCountText = v, countError = null) }

    private fun validateBase(): Boolean {
        val s = _ui.value
        val nameError = if (s.name.isBlank()) "请填写贷款名称" else null
        val count = s.periodCountText.trim().toIntOrNull()
        val countError = if (count == null || count < 1 || count > 600) "请填写 1–600 的期数" else null
        val totalError = if (s.loanTotalText.isNotBlank()) {
            val cents = Money.parseToCents(s.loanTotalText)
            if (cents == null || cents <= 0) "总额格式不正确" else null
        } else null
        _ui.update { it.copy(nameError = nameError, countError = countError, totalError = totalError) }
        return nameError == null && countError == null && totalError == null
    }

    /** 第一步 → 逐条录入：按上一步填写的期数直接生成对应数量的行（v0.3.1 修复轮 8） */
    fun goPlan() {
        if (!validateBase()) return
        _ui.update { s ->
            val count = s.periodCountText.trim().toIntOrNull() ?: 0
            s.copy(
                step = LoanStep.PLAN,
                planRows = if (s.planRows.isEmpty()) (1..count).map { PlanRow(it) } else s.planRows,
            )
        }
    }

    /** 第一步 → 批量导入 */
    fun goImport() {
        if (!validateBase()) return
        _ui.update { it.copy(step = LoanStep.IMPORT) }
    }

    fun backToBase() = _ui.update { it.copy(step = LoanStep.BASE) }

    // ---------- 逐条录入 ----------

    fun onPlanRowChange(index: Int, row: PlanRow) = _ui.update { s ->
        s.copy(planRows = s.planRows.mapIndexed { i, r -> if (i == index) row else r }, planError = null)
    }

    /** 删除后补加：填补 1..期数 中最小的缺号，最多补到期数上限 */
    fun addPlanRow() = _ui.update { s ->
        val count = s.periodCountText.trim().toIntOrNull() ?: return@update s
        if (s.planRows.size >= count) return@update s
        val existing = s.planRows.map { it.periodNo }.toSet()
        val missing = (1..count).firstOrNull { it !in existing } ?: return@update s
        s.copy(planRows = (s.planRows + PlanRow(missing)).sortedBy { it.periodNo })
    }

    fun removePlanRow(index: Int) = _ui.update { s ->
        s.copy(planRows = s.planRows.filterIndexed { i, _ -> i != index })
    }

    // ---------- 批量导入 ----------

    fun onPasteChange(v: String) = _ui.update { it.copy(pasteText = v, parseFailed = false) }

    fun parse() {
        val result = ImportPlanParser.parse(_ui.value.pasteText)
        if (result.fatalError != null) {
            _ui.update { it.copy(parseFailed = true) }
            return
        }
        _ui.update {
            it.copy(
                step = LoanStep.CONFIRM,
                confirmRows = result.rows.map { row ->
                    ConfirmRow(
                        periodNo = row.periodNo,
                        billingText = row.billingDate?.toString() ?: "",
                        dueText = row.dueDate?.toString() ?: "",
                        amountText = row.amountCents?.let { c ->
                            Money.format(c).removePrefix("¥").replace(",", "")
                        } ?: "",
                        error = row.error,
                    )
                },
                singleDateOnly = result.singleDateOnly,
                missingPeriods = result.missingPeriods,
            )
        }
    }

    fun onConfirmRowChange(index: Int, row: ConfirmRow) = _ui.update { s ->
        s.copy(confirmRows = s.confirmRows.mapIndexed { i, r ->
            if (i == index) revalidate(row) else r
        })
    }

    fun toggleSkip(index: Int) = _ui.update { s ->
        s.copy(confirmRows = s.confirmRows.mapIndexed { i, r ->
            if (i == index) r.copy(skipped = !r.skipped) else r
        })
    }

    /** 确认行文本改动后重新校验（与解析器同一套规则） */
    private fun revalidate(row: ConfirmRow): ConfirmRow {
        if (row.skipped) return row
        val due = parseDateText(row.dueText)
            ?: return row.copy(error = if (row.dueText.isBlank()) "还款日缺失" else "还款日无法识别「${row.dueText}」")
        val billing = if (row.billingText.isBlank()) null else parseDateText(row.billingText)
        if (row.billingText.isNotBlank() && billing == null) {
            return row.copy(error = "出账日无法识别「${row.billingText}」", dueText = due.toString())
        }
        val cents = Money.parseToCents(row.amountText)
            ?: return row.copy(error = "金额无法识别", dueText = due.toString(), billingText = billing?.toString() ?: "")
        if (cents <= 0) {
            return row.copy(error = if (cents == 0L) "金额为 0" else "金额为负数",
                dueText = due.toString(), billingText = billing?.toString() ?: "")
        }
        return row.copy(error = null, dueText = due.toString(), billingText = billing?.toString() ?: "")
    }

    // ---------- 保存 ----------

    fun save() {
        val s = _ui.value
        when (s.step) {
            LoanStep.BASE -> {
                // 编辑模式直接保存基础信息
                if (!validateBase()) return
                _ui.update { it.copy(saving = true) }
                viewModelScope.launch {
                    repo.updateLoanBase(
                        billId = s.billId, name = s.name.trim(),
                        orgName = s.orgName.trim().ifEmpty { null }, logoKey = s.logoKey,
                        loanTotalCents = Money.parseToCents(s.loanTotalText),
                        periodCount = s.periodCountText.trim().toInt(),
                    )
                    _ui.update { it.copy(saving = false, saved = true) }
                }
            }
            LoanStep.PLAN -> {
                if (!validateBase()) return
                val rows = mutableListOf<NewInstallment>()
                for (row in s.planRows) {
                    val due = parseDateText(row.dueText)
                    val cents = Money.parseToCents(row.amountText)
                    if (due == null || cents == null || cents <= 0) {
                        _ui.update { it.copy(planError = "第 ${row.periodNo} 期：请检查还款日与金额（金额需大于 0）") }
                        return
                    }
                    val billing = if (row.billingText.isBlank()) null else parseDateText(row.billingText)
                    if (row.billingText.isNotBlank() && billing == null) {
                        _ui.update { it.copy(planError = "第 ${row.periodNo} 期：出账日格式应为 YYYY-MM-DD") }
                        return
                    }
                    rows += NewInstallment(row.periodNo, billing, due, cents)
                }
                if (rows.isEmpty()) {
                    _ui.update { it.copy(planError = "至少录入一期还款计划") }
                    return
                }
                persist(rows)
            }
            LoanStep.CONFIRM -> {
                if (!validateBase()) return
                val active = s.confirmRows.filter { !it.skipped }
                val invalid = active.firstOrNull { it.error != null }
                if (invalid != null) {
                    _ui.update { it.copy(planError = "仍有无法导入的行（${invalid.error}），请修正或跳过") }
                    return
                }
                if (active.isEmpty()) {
                    _ui.update { it.copy(planError = "没有可导入的分期") }
                    return
                }
                val rows = active.map {
                    NewInstallment(
                        periodNo = it.periodNo,
                        billingDate = if (it.billingText.isBlank()) null else parseDateText(it.billingText),
                        dueDate = parseDateText(it.dueText)!!,
                        amountCents = Money.parseToCents(it.amountText),
                    )
                }
                persist(rows)
            }
            LoanStep.IMPORT -> Unit
        }
    }

    private fun persist(rows: List<NewInstallment>) {
        val s = _ui.value
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            if (s.isEditing) {
                repo.replaceUnbilledInstallments(s.billId, rows)
            } else {
                repo.createLoan(
                    name = s.name.trim(),
                    orgName = s.orgName.trim().ifEmpty { null },
                    logoKey = s.logoKey,
                    loanTotalCents = Money.parseToCents(s.loanTotalText),
                    periodCount = s.periodCountText.trim().toInt(),
                    rows = rows,
                )
            }
            _ui.update { it.copy(saving = false, saved = true) }
        }
    }

    private fun parseDateText(text: String): LocalDate? {
        val t = text.trim()
        if (!Regex("""^\d{4}-\d{1,2}-\d{1,2}$""").matches(t)) return null
        return try {
            LocalDate.parse(t)
        } catch (e: Exception) {
            null
        }
    }
}
