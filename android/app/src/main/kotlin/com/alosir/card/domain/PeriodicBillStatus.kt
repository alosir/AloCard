package com.alosir.card.domain

import com.alosir.card.domain.model.Installment
import java.time.LocalDate

/**
 * 周期账列表状态口径（与信用卡账单同构，docs/周期账-需求定稿.md + v0.3.1 修复轮 Q1/Q2）。
 * 纯函数，JVM 可测；UI 只负责把结果映射成文案。
 */
enum class PeriodicViewState {
    /** 全部还清（归档） */
    ARCHIVED_SETTLED,

    /** 已结束（归档） */
    ARCHIVED_ENDED,

    /** 待还：存在已出账未还期（金额已知） */
    DUE,

    /** 待录入：存在已出账未还期但金额未填（可变金额周期账） */
    PENDING_ENTRY,

    /** 本期已还清：无已出账未还，但有已还历史（或全部已还） */
    SETTLED_CURRENT,

    /** 未出账：从未有过已出账的期 */
    NOT_BILLED,
}

data class PeriodicStatus(
    val state: PeriodicViewState,
    /** 已出账未还金额合计（分），DUE 时有效 */
    val billedUnpaidCents: Long = 0,
    /** 最近一个已出账未还期的还款日 */
    val nearestUnpaidDue: LocalDate? = null,
    /** 最早未还期的逾期天数（0 = 未逾期） */
    val overdueDays: Int = 0,
    /** 下期出账日（SETTLED_CURRENT / NOT_BILLED 用） */
    val nextBillingDate: LocalDate? = null,
    /** 「待还 X 个」计数口径：存在已出账未结清 */
    val countsAsDue: Boolean,
)

object PeriodicBillStatus {

    /**
     * @param nextScheduledBilling 调用方按类型算好的「下一个出账日」：
     * 通用周期账 = 下一 cadence 日；贷款 = 下一未出账期的出账日。
     */
    fun derive(
        archived: Boolean,
        ended: Boolean,
        installments: List<Installment>,
        today: LocalDate,
        nextScheduledBilling: LocalDate?,
    ): PeriodicStatus {
        if (archived) {
            return PeriodicStatus(PeriodicViewState.ARCHIVED_SETTLED, countsAsDue = false)
        }
        if (ended) {
            return PeriodicStatus(PeriodicViewState.ARCHIVED_ENDED, countsAsDue = false)
        }

        // 已出账未还：出账日为空的期按已出账处理；出账日次日才开放（与信用卡同一语义）
        val billedUnpaid = installments.filter {
            !it.paid && (it.billingDate == null || DateEngine.isBillEntryOpen(it.billingDate, today))
        }

        if (billedUnpaid.any { it.amountCents == null }) {
            return PeriodicStatus(
                state = PeriodicViewState.PENDING_ENTRY,
                nearestUnpaidDue = billedUnpaid.minOfOrNull { it.dueDate },
                overdueDays = overdueDaysOf(billedUnpaid, today),
                countsAsDue = true,
            )
        }
        if (billedUnpaid.isNotEmpty()) {
            return PeriodicStatus(
                state = PeriodicViewState.DUE,
                billedUnpaidCents = billedUnpaid.sumOf { it.amountCents ?: 0L },
                nearestUnpaidDue = billedUnpaid.minOfOrNull { it.dueDate },
                overdueDays = overdueDaysOf(billedUnpaid, today),
                countsAsDue = true,
            )
        }
        if (installments.any { it.paid }) {
            return PeriodicStatus(
                state = PeriodicViewState.SETTLED_CURRENT,
                nextBillingDate = nextScheduledBilling,
                countsAsDue = false,
            )
        }
        return PeriodicStatus(
            state = PeriodicViewState.NOT_BILLED,
            nextBillingDate = nextScheduledBilling,
            countsAsDue = false,
        )
    }

    private fun overdueDaysOf(billedUnpaid: List<Installment>, today: LocalDate): Int {
        val earliest = billedUnpaid.minOfOrNull { it.dueDate } ?: return 0
        val days = java.time.temporal.ChronoUnit.DAYS.between(earliest, today).toInt()
        return if (days > 0) days else 0
    }
}
