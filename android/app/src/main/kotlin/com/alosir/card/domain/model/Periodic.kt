package com.alosir.card.domain.model

import java.time.LocalDate

/**
 * 周期账领域模型（docs/周期账-需求定稿.md）。
 * 金额一律分；日历日一律 LocalDate（实体层为 epochDay）。
 */

const val PERIODIC_TYPE_LOAN = "loan"
const val PERIODIC_TYPE_RECURRING = "recurring"

const val AMOUNT_MODE_FIXED = "fixed"
const val AMOUNT_MODE_MANUAL = "manual"

data class PeriodicBill(
    val id: Long,
    val type: String,
    val name: String,
    val orgName: String?,
    val logoKey: String?,
    // 贷款
    val loanTotalCents: Long?,
    val periodCount: Int?,
    val settledAt: LocalDate?,
    // 通用周期账
    val intervalMonths: Int?,
    val billingDayOfMonth: Int?,
    val firstBillingDate: LocalDate?,
    val dueMode: String,
    val dueOffsetDays: Int?,
    val dueDayOfMonth: Int?,
    val amountMode: String,
    val fixedAmountCents: Long?,
    val termCount: Int?,
    val endedAt: LocalDate?,
) {
    val isLoan: Boolean get() = type == PERIODIC_TYPE_LOAN
    val isRecurring: Boolean get() = type == PERIODIC_TYPE_RECURRING
    /** 已归档（全部还清 / 已结束） */
    val isArchived: Boolean get() = settledAt != null || endedAt != null
}

data class Installment(
    val id: Long,
    val periodicBillId: Long,
    val periodNo: Int,
    val billingDate: LocalDate?,
    val dueDate: LocalDate,
    /** null = 待录入（仅通用周期账 manual 模式） */
    val amountCents: Long?,
    val paidAt: LocalDate?,
) {
    val paid: Boolean get() = paidAt != null
}

data class PeriodicBillDetail(
    val bill: PeriodicBill,
    val installments: List<Installment>,
)

/** 新建/导入分期的输入；periodNo 为 null 时由仓库按位置顺延编号 */
data class NewInstallment(
    val periodNo: Int?,
    val billingDate: LocalDate?,
    val dueDate: LocalDate,
    val amountCents: Long?,
)
