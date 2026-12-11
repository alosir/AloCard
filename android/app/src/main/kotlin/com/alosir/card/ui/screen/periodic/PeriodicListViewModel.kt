package com.alosir.card.ui.screen.periodic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alosir.card.domain.BillListSorting
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.PeriodicBillStatus
import com.alosir.card.domain.PeriodicViewState
import com.alosir.card.domain.model.PeriodicBillDetail
import com.alosir.card.domain.repository.PeriodicBillRepository
import com.alosir.card.domain.util.Money
import com.alosir.card.ui.components.BillState
import com.alosir.card.ui.components.DueState
import com.alosir.card.ui.screen.periodicBillListSortKey
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 周期账列表行（展示字段已按信用卡账单同构口径推导，见 PeriodicBillStatus） */
data class PeriodicRow(
    val billId: Long,
    val name: String,
    /** 贷款 / 周期 */
    val typeLabel: String,
    val orgName: String?,
    val logoKey: String?,
    val orgGlyph: String,
    /** 副标题：贷款「机构 · 已还 N/M 期」；周期「每月 1 日出账」 */
    val subLabel: String,
    /** 左侧大文字：金额 / 待录入 / 本期已还清 / 未出账 / 全部还清 / 已结束 */
    val leftMain: String,
    /** 大文字下小标签（剩余待还），可空 */
    val leftSub: String,
    /** 右侧一行文案：还款日（X天后）/ 下期出账日 / 状态说明 */
    val rightText: String,
    val state: PeriodicViewState,
    val billState: BillState,
    val dueState: DueState,
    val archived: Boolean,
    /** 「待还 X 个」计数口径 */
    val countsAsDue: Boolean,
    /** 排序：最近一个未还期还款日 */
    val nextDueDate: LocalDate?,
    /** 排序：已结清或未出账时的下期出账日 */
    val nextBillingDate: LocalDate?,
    val overdueDays: Int,
)

data class PeriodicListUiState(
    val loading: Boolean = true,
    val active: List<PeriodicRow> = emptyList(),
    val archived: List<PeriodicRow> = emptyList(),
) {
    val dueCount: Int get() = active.count { it.countsAsDue }
    val totalCount: Int get() = active.size + archived.size
}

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
                active = BillListSorting.sort(rows.filter { !it.archived }) {
                    periodicBillListSortKey(it.state, it.nextDueDate, it.nextBillingDate)
                },
                archived = rows.filter { it.archived },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeriodicListUiState())

    private fun toRow(d: PeriodicBillDetail, today: LocalDate): PeriodicRow {
        val bill = d.bill

        // 下一个出账日：通用周期账按 cadence；贷款取下一未出账期的出账日
        val nextScheduledBilling: LocalDate? = when {
            bill.isRecurring && bill.firstBillingDate != null -> {
                val idx = DateEngine.currentRecurringIndex(
                    bill.firstBillingDate, bill.billingDayOfMonth ?: 1, bill.intervalMonths ?: 1, today,
                )
                DateEngine.recurringBillingDateAt(
                    bill.firstBillingDate, bill.billingDayOfMonth ?: 1, bill.intervalMonths ?: 1, idx + 1,
                )
            }
            else -> d.installments
                .filter { !it.paid && it.billingDate != null && !DateEngine.isBillEntryOpen(it.billingDate, today) }
                .minByOrNull { it.billingDate!! }?.billingDate
        }

        val status = PeriodicBillStatus.derive(
            archived = bill.settledAt != null,
            ended = bill.endedAt != null,
            installments = d.installments,
            today = today,
            nextScheduledBilling = nextScheduledBilling,
        )

        val subLabel = if (bill.isLoan) {
            val total = d.installments.size
            val paidCount = d.installments.count { it.paid }
            listOfNotNull(bill.orgName, if (total > 0) "已还 $paidCount/$total 期" else null)
                .joinToString(" · ")
        } else {
            val interval = bill.intervalMonths ?: 1
            val intervalText = if (interval == 1) "每月" else "每 ${interval} 个月"
            "$intervalText ${bill.billingDayOfMonth ?: 1} 日出账"
        }

        var leftMain = ""
        var leftSub = ""
        var rightText = ""
        var billState = BillState.DUE_UNPAID
        var dueState = DueState.NORMAL
        when (status.state) {
            PeriodicViewState.ARCHIVED_SETTLED -> {
                leftMain = "全部还清"
                rightText = "共 ${d.installments.size} 期 · 已全部还清"
                billState = BillState.SETTLED
            }
            PeriodicViewState.ARCHIVED_ENDED -> {
                leftMain = "已结束"
                rightText = bill.endedAt?.let { "已于 ${it.monthValue}/${it.dayOfMonth} 结束" } ?: "已结束"
                billState = BillState.SETTLED
            }
            PeriodicViewState.DUE -> {
                leftMain = Money.format(status.billedUnpaidCents)
                leftSub = "剩余待还"
                val due = status.nearestUnpaidDue
                rightText = due?.let {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(today, it).toInt()
                    if (days < 0) "${it.monthValue}/${it.dayOfMonth} 还款（${-days}天前）"
                    else "${it.monthValue}/${it.dayOfMonth} 还款（${days}天后）"
                } ?: ""
                if (status.overdueDays > 0) {
                    dueState = DueState.OVERDUE
                } else if (due != null && due.isEqual(today)) {
                    dueState = DueState.DUE
                }
            }
            PeriodicViewState.PENDING_ENTRY -> {
                leftMain = "待录入"
                billState = BillState.PENDING_ENTRY
                val due = status.nearestUnpaidDue
                rightText = due?.let {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(today, it).toInt()
                    "${it.monthValue}/${it.dayOfMonth} 还款（${days}天后）"
                } ?: ""
            }
            PeriodicViewState.SETTLED_CURRENT -> {
                leftMain = "本期已还清"
                billState = BillState.SETTLED
                rightText = status.nextBillingDate?.let {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(today, it).toInt()
                    "${it.monthValue}/${it.dayOfMonth} 出账（${days}天后）"
                } ?: "本期已结清"
            }
            PeriodicViewState.NOT_BILLED -> {
                leftMain = "未出账"
                rightText = status.nextBillingDate?.let {
                    val days = java.time.temporal.ChronoUnit.DAYS.between(today, it).toInt()
                    "首期 ${it.monthValue}/${it.dayOfMonth} 出账（${days}天后）"
                } ?: ""
            }
        }

        return PeriodicRow(
            billId = bill.id,
            name = bill.name,
            typeLabel = if (bill.isLoan) "贷款" else "周期",
            orgName = bill.orgName,
            logoKey = bill.logoKey,
            orgGlyph = (bill.orgName ?: bill.name).firstOrNull()?.toString() ?: "账",
            subLabel = subLabel,
            leftMain = leftMain,
            leftSub = leftSub,
            rightText = rightText,
            state = status.state,
            billState = billState,
            dueState = dueState,
            archived = bill.isArchived,
            countsAsDue = status.countsAsDue,
            nextDueDate = status.nearestUnpaidDue,
            nextBillingDate = status.nextBillingDate,
            overdueDays = status.overdueDays,
        )
    }
}
