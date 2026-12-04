package com.alosir.card.ui.screen.periodic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.model.PeriodicBillDetail
import com.alosir.card.domain.repository.PeriodicBillRepository
import com.alosir.card.ui.components.BillState
import com.alosir.card.ui.components.DueState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 周期账列表行 */
data class PeriodicRow(
    val billId: Long,
    val name: String,
    /** 贷款 / 周期 */
    val typeLabel: String,
    val orgName: String?,
    val logoKey: String?,
    val orgGlyph: String,
    /** 副标题：贷款「机构 · 第 N/M 期」；周期「每月 1 日出账 · 每月 5 日还款」 */
    val subLabel: String,
    /** 右侧金额（下一期待还）；待录入/无待还为 null */
    val amountCents: Long?,
    val billState: BillState,
    val dueState: DueState,
    /** 状态文案：待还 N 天后 / 今天还款 / 已逾期 N 天 / 待录入 / 全部还清 / 已结束 / 待出账 */
    val statusText: String,
    /** 右下：「11/20 还款」 */
    val dueSubText: String,
    val archived: Boolean,
    val overdueDays: Int,
    /** 最近一个未还期的还款日（排序用；无待还期为 null） */
    val nextDueDate: LocalDate?,
)

data class PeriodicListUiState(
    val loading: Boolean = true,
    val active: List<PeriodicRow> = emptyList(),
    val archived: List<PeriodicRow> = emptyList(),
)

@HiltViewModel
class PeriodicListViewModel @Inject constructor(
    repo: PeriodicBillRepository,
) : ViewModel() {

    val uiState: StateFlow<PeriodicListUiState> =
        repo.observeList().map { details ->
            val today = com.alosir.card.domain.util.DateProvider.today()
            val rows = details.map { toRow(it, today) }
            PeriodicListUiState(
                loading = false,
                // 逾期优先，其余按最近还款日升序（与信用卡账单同口径）
                active = rows.filter { !it.archived }.sortedWith(
                    compareBy<PeriodicRow> { if (it.overdueDays > 0) 0 else 1 }
                        .thenBy { it.nextDueDate ?: LocalDate.MAX }
                ),
                archived = rows.filter { it.archived },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeriodicListUiState())

    private fun toRow(d: PeriodicBillDetail, today: LocalDate): PeriodicRow {
        val bill = d.bill
        val unpaid = d.installments.filter { !it.paid }
        val next = unpaid.minByOrNull { it.dueDate }
        val overdueDays = unpaid.mapNotNull {
            val days = ChronoUnit.DAYS.between(it.dueDate, today).toInt()
            if (days > 0 && it.amountCents != null) days else null
        }.maxOrNull() ?: 0

        val dueState = when {
            next == null -> DueState.NORMAL
            next.dueDate.isBefore(today) -> DueState.OVERDUE
            next.dueDate.isEqual(today) -> DueState.DUE
            else -> DueState.NORMAL
        }
        val pendingEntry = next != null && next.amountCents == null
        val billState = when {
            bill.isArchived -> BillState.SETTLED
            pendingEntry -> BillState.PENDING_ENTRY
            else -> BillState.DUE_UNPAID
        }

        val statusText: String
        val dueSubText: String
        when {
            bill.settledAt != null -> {
                statusText = "全部还清"; dueSubText = "共 ${d.installments.size} 期 · 已全部还清"
            }
            bill.endedAt != null -> {
                statusText = "已结束"; dueSubText = "已于 ${bill.endedAt!!.monthValue}/${bill.endedAt!!.dayOfMonth} 结束"
            }
            next == null -> {
                statusText = "待出账"
                dueSubText = bill.firstBillingDate?.let { "首期 ${it.monthValue}/${it.dayOfMonth} 出账" } ?: ""
            }
            pendingEntry -> {
                statusText = "待录入"
                dueSubText = "${next!!.dueDate.monthValue}/${next.dueDate.dayOfMonth} 还款"
            }
            overdueDays > 0 -> {
                statusText = "已逾期 $overdueDays 天"
                dueSubText = "${next!!.dueDate.monthValue}/${next.dueDate.dayOfMonth} 还款"
            }
            dueState == DueState.DUE -> {
                statusText = "今天还款"
                dueSubText = "${next!!.dueDate.monthValue}/${next.dueDate.dayOfMonth} 还款"
            }
            else -> {
                val days = ChronoUnit.DAYS.between(today, next!!.dueDate).toInt()
                statusText = "${days}天后还款"
                dueSubText = "${next.dueDate.monthValue}/${next.dueDate.dayOfMonth} 还款"
            }
        }

        val subLabel = if (bill.isLoan) {
            val total = d.installments.size
            val paidCount = d.installments.count { it.paid }
            listOfNotNull(bill.orgName, if (total > 0) "第 ${paidCount + 1}/$total 期" else null)
                .joinToString(" · ")
        } else {
            val interval = bill.intervalMonths ?: 1
            val intervalText = if (interval == 1) "每月" else "每 ${interval} 个月"
            "$intervalText ${bill.billingDayOfMonth ?: 1} 日出账"
        }

        return PeriodicRow(
            billId = bill.id,
            name = bill.name,
            typeLabel = if (bill.isLoan) "贷款" else "周期",
            orgName = bill.orgName,
            logoKey = bill.logoKey,
            orgGlyph = (bill.orgName ?: bill.name).firstOrNull()?.toString() ?: "账",
            subLabel = subLabel,
            amountCents = if (bill.isArchived) null else next?.amountCents,
            billState = billState,
            dueState = if (bill.isArchived) DueState.NORMAL else dueState,
            statusText = statusText,
            dueSubText = dueSubText,
            archived = bill.isArchived,
            overdueDays = overdueDays,
            nextDueDate = next?.dueDate,
        )
    }
}
