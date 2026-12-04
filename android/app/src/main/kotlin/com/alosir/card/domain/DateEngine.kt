package com.alosir.card.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * AloCard 账期日期计算引擎（Kotlin 版）
 *
 * 本文件是 [com.alosir.card.engine.dateEngine.js] 的严格移植。两者的行为必须逐条一致：
 * JS 版的单元测试用例在本工程的测试中以等价方式复跑。
 *
 * 规则来源：
 * - 账单日取值 1–31，无此日期取月末最后一天；账单日当日的消费计入本期账单。
 * - 还款日支持「账单日 + N 天」与「每月固定日期」两种模式。
 * - ADR-0001：免息期为「今日视角」的动态值。
 * - ADR-0008：距还款日 0 为「到期」而非「逾期」。
 *
 * 实现要点：
 * - 所有日期运算在本地日历日层面完成，不涉及时区偏移问题（LocalDate 无时区）。
 * - 「账单日 + 一个月」使用 plusMonths(1)，Kotlin/Java 的 LocalDate.plusMonths 自带
 *   月末钳制（1 月 31 日 + 1 月 = 2 月 28/29 日），与 JS 版的 clamp 行为一致。
 */
object DateEngine {

    /** 账单日取值范围：1–31，无此日期取月末最后一天 */
    const val MIN_BILLING_DAY = 1
    const val MAX_BILLING_DAY = 31

    const val DUE_MODE_OFFSET = "offset"
    const val DUE_MODE_FIXED_DAY = "fixed_day"

    // ---------- 时效标记 ----------

    /** 距还款日 > 0 */
    const val STATUS_NORMAL = "normal"

    /** 距还款日 = 0，今天正是最后还款日，尚未逾期 */
    const val STATUS_DUE = "due"

    /** 距还款日 < 0 */
    const val STATUS_OVERDUE = "overdue"

    // ---------- 账单状态 ----------

    /** 已出账但账单金额尚未录入 */
    const val BILL_PENDING_ENTRY = "pending_entry"

    /** 已录入账单金额，已还款金额为 0 */
    const val BILL_DUE_UNPAID = "due_unpaid"

    /** 0 < 已还款金额 < 账单金额 */
    const val BILL_PARTIALLY_PAID = "partially_paid"

    /** 已还款金额 ≥ 账单金额 */
    const val BILL_SETTLED = "settled"

    private val ISO = DateTimeFormatter.ISO_LOCAL_DATE

    // ---------- 内部工具 ----------

    /** 某年某月的天数（month 为 1–12） */
    private fun daysInMonth(year: Int, month: Int): Int =
        java.time.YearMonth.of(year, month).lengthOfMonth()

    /** 校验并归一化账单日：必须是 1–31 的整数 */
    fun normalizeBillingDay(billingDay: Int?): Int {
        requireNotNull(billingDay) { "billingDay 不能为 null" }
        require(billingDay in MIN_BILLING_DAY..MAX_BILLING_DAY) {
            "billingDay 必须落在 $MIN_BILLING_DAY–$MAX_BILLING_DAY" +
                "（1–31，无此日期取月末），收到 $billingDay"
        }
        return billingDay
    }

    /** 校验并归一化偏移天数 N：必须是正整数 */
    fun normalizeOffset(dueOffsetDays: Int?): Int {
        requireNotNull(dueOffsetDays) { "dueOffsetDays 不能为 null" }
        require(dueOffsetDays >= 1) {
            "dueOffsetDays 必须 ≥ 1（还款日必须晚于账单日），收到 $dueOffsetDays"
        }
        return dueOffsetDays
    }

    private fun isMissing(value: Any?): Boolean =
        value == null || (value is String && value.isEmpty())

    /** 解析参考日期：接受 LocalDate 或 'YYYY-MM-DD' 字符串 */
    fun parseRefDate(value: Any?): LocalDate {
        return when (value) {
            is LocalDate -> value
            is String -> {
                val text = value.trim()
                require(DATE_RE.matches(text)) {
                    "refDate 必须是 'YYYY-MM-DD' 字符串或 LocalDate，收到 $value"
                }
                LocalDate.parse(text, ISO)
            }
            else -> throw IllegalArgumentException(
                "refDate 必须是 'YYYY-MM-DD' 字符串或 LocalDate，收到 $value"
            )
        }
    }

    private val DATE_RE = Regex("""^\d{4}-\d{1,2}-\d{1,2}$""")

    /** 某账单组在指定参考日期的「本期账单日」 */
    private fun billingDateOf(billingDay: Int, date: LocalDate): LocalDate {
        val day = minOf(billingDay, date.lengthOfMonth())
        return date.withDayOfMonth(day)
    }

    // ---------- 规则 1 / 规则 2 ----------

    /**
     * 规则 1：消费所属账单日（最近下一次账单日）
     * = 满足 billDate >= D 的最小账单日；账单日当天（相等）计入以该账单日出账的本期账单。
     */
    fun nextBillingDate(billingDay: Int, refDate: Any?): LocalDate {
        val day = normalizeBillingDay(billingDay)
        val ref = parseRefDate(refDate)
        val sameMonth = billingDateOf(day, ref)
        if (!sameMonth.isBefore(ref)) return sameMonth
        return billingDateOf(day, ref.plusMonths(1))
    }

    /**
     * 规则 2：本期账单日（最近一次已出账账单）
     * = 满足 billDate <= D 的最大账单日；D 恰为账单日时与规则 1 结果相同。
     */
    fun currentBillingDate(billingDay: Int, refDate: Any?): LocalDate {
        val day = normalizeBillingDay(billingDay)
        val ref = parseRefDate(refDate)
        val sameMonth = billingDateOf(day, ref)
        if (!sameMonth.isAfter(ref)) return sameMonth
        return billingDateOf(day, ref.minusMonths(1))
    }

    // ---------- 规则 6 ----------

    /** 规则 6：当前账单周期长度（天）= 本期账单日到下一个账单日的天数 */
    fun cycleLength(billingDay: Int, refDate: Any?): Int {
        val day = normalizeBillingDay(billingDay)
        val ref = parseRefDate(refDate)
        val start = currentBillingDate(day, ref)
        val end = billingDateOf(day, start.plusMonths(1))
        return java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt()
    }

    /** 规则 6：校验偏移天数 N 是否落在当前周期内 */
    fun validateOffset(dueOffsetDays: Int, billingDay: Int, refDate: Any?) {
        val offset = normalizeOffset(dueOffsetDays)
        val len = cycleLength(billingDay, refDate)
        require(offset <= len) {
            "dueOffsetDays ($offset) 超过当前账单周期长度 ($len 天)：会导致还款日早于下一个账单日、" +
                "或免息期超过一个完整周期，属于非法配置"
        }
    }

    // ---------- 规则 3 / 规则 4 ----------

    fun gracePeriod(billingDay: Int?, dueOffsetDays: Int?, refDate: Any?): Int? =
        gracePeriod(billingDay, dueOffsetDays, DUE_MODE_OFFSET, null, refDate)

    fun gracePeriod(
        billingDay: Int?,
        dueOffsetDays: Int?,
        dueMode: String,
        dueDayOfMonth: Int?,
        refDate: Any?,
    ): Int? {
        if (isMissing(billingDay)) return null
        if (dueMode == DUE_MODE_OFFSET && isMissing(dueOffsetDays)) return null
        if (dueMode == DUE_MODE_FIXED_DAY && isMissing(dueDayOfMonth)) return null
        val day = normalizeBillingDay(billingDay)
        val ref = parseRefDate(refDate)
        if (dueMode == DUE_MODE_OFFSET) validateOffset(normalizeOffset(dueOffsetDays), day, ref)
        val bill = nextBillingDate(day, ref)
        val due = dueDateForBill(bill, dueOffsetDays, dueMode, dueDayOfMonth)
        return java.time.temporal.ChronoUnit.DAYS.between(ref, due).toInt()
    }

    fun daysUntilDue(billingDay: Int?, dueOffsetDays: Int?, refDate: Any?): Int? =
        daysUntilDue(billingDay, dueOffsetDays, DUE_MODE_OFFSET, null, refDate)

    fun daysUntilDue(
        billingDay: Int?,
        dueOffsetDays: Int?,
        dueMode: String,
        dueDayOfMonth: Int?,
        refDate: Any?,
    ): Int? {
        if (isMissing(billingDay)) return null
        if (dueMode == DUE_MODE_OFFSET && isMissing(dueOffsetDays)) return null
        if (dueMode == DUE_MODE_FIXED_DAY && isMissing(dueDayOfMonth)) return null
        val day = normalizeBillingDay(billingDay)
        val ref = parseRefDate(refDate)
        if (dueMode == DUE_MODE_OFFSET) validateOffset(normalizeOffset(dueOffsetDays), day, ref)
        val bill = currentBillingDate(day, ref)
        val due = dueDateForBill(bill, dueOffsetDays, dueMode, dueDayOfMonth)
        return java.time.temporal.ChronoUnit.DAYS.between(ref, due).toInt()
    }

    // ---------- 规则 5 / 规则 7 / 规则 8 ----------

    /** 规则 5：时效标记 */
    fun dueStatus(days: Int?): String {
        requireNotNull(days) { "days 不能为 null" }
        return when {
            days > 0 -> STATUS_NORMAL
            days == 0 -> STATUS_DUE
            else -> STATUS_OVERDUE
        }
    }

    /** 账单日包含在本期，次日才开放金额录入 */
    fun isBillEntryOpen(billingDate: LocalDate, refDate: Any?): Boolean =
        billingDate.isBefore(parseRefDate(refDate))

    /** 规则 7：账单状态机（纯金额判定，无日期维度） */
    fun billStatus(billAmount: Double?, paidAmount: Double?): String {
        if (billAmount == null) return BILL_PENDING_ENTRY
        require(billAmount >= 0) { "billAmount 不能为负数，收到 $billAmount" }
        val paid = paidAmount ?: 0.0
        require(paid >= 0) { "paidAmount 不能为负数，收到 $paid" }
        if (billAmount == 0.0) return BILL_SETTLED
        return when {
            paid == 0.0 -> BILL_DUE_UNPAID
            paid < billAmount -> BILL_PARTIALLY_PAID
            else -> BILL_SETTLED
        }
    }

    /** 规则 8：账单组完整度。缺少 billingDay 或 dueOffsetDays → 'incomplete' */
    fun groupCompleteness(billingDay: Int?, dueOffsetDays: Int?): String {
        return if (isMissing(billingDay) || isMissing(dueOffsetDays)) "incomplete" else "complete"
    }

    fun gracePeriod(group: com.alosir.card.domain.model.GroupWithCards, refDate: Any?): Int? =
        gracePeriod(group.billingDay, group.dueOffsetDays, group.dueMode, group.dueDayOfMonth, refDate)

    fun daysUntilDue(group: com.alosir.card.domain.model.GroupWithCards, refDate: Any?): Int? =
        daysUntilDue(group.billingDay, group.dueOffsetDays, group.dueMode, group.dueDayOfMonth, refDate)

    fun dueDateOf(group: com.alosir.card.domain.model.GroupWithCards, refDate: Any?): LocalDate? {
        val billingDay = group.billingDay ?: return null
        return dueDateOf(billingDay, group.dueOffsetDays, group.dueMode, group.dueDayOfMonth, refDate)
    }

    fun nextDueDateOf(group: com.alosir.card.domain.model.GroupWithCards, refDate: Any?): LocalDate? {
        val billingDay = group.billingDay ?: return null
        return nextDueDateOf(billingDay, group.dueOffsetDays, group.dueMode, group.dueDayOfMonth, refDate)
    }

    // ---------- 便利方法 ----------

    fun dueDateOf(billingDay: Int, dueOffsetDays: Int, refDate: Any?): LocalDate =
        dueDateOf(billingDay, dueOffsetDays, DUE_MODE_OFFSET, null, refDate)

    fun dueDateOf(
        billingDay: Int,
        dueOffsetDays: Int?,
        dueMode: String,
        dueDayOfMonth: Int?,
        refDate: Any?,
    ): LocalDate {
        val bill = currentBillingDate(normalizeBillingDay(billingDay), refDate)
        return dueDateForBill(bill, dueOffsetDays, dueMode, dueDayOfMonth)
    }

    fun nextDueDateOf(billingDay: Int, dueOffsetDays: Int, refDate: Any?): LocalDate =
        nextDueDateOf(billingDay, dueOffsetDays, DUE_MODE_OFFSET, null, refDate)

    fun nextDueDateOf(
        billingDay: Int,
        dueOffsetDays: Int?,
        dueMode: String,
        dueDayOfMonth: Int?,
        refDate: Any?,
    ): LocalDate {
        val bill = nextBillingDate(normalizeBillingDay(billingDay), refDate)
        return dueDateForBill(bill, dueOffsetDays, dueMode, dueDayOfMonth)
    }

    fun dueDateForBill(
        billDate: LocalDate,
        dueOffsetDays: Int?,
        dueMode: String,
        dueDayOfMonth: Int?,
    ): LocalDate {
        require(dueMode == DUE_MODE_OFFSET || dueMode == DUE_MODE_FIXED_DAY)
        if (dueMode == DUE_MODE_FIXED_DAY) {
            val fixedDay = normalizeBillingDay(dueDayOfMonth)
            val sameMonth = billingDateOf(fixedDay, billDate)
            if (!sameMonth.isBefore(billDate)) return sameMonth
            return billingDateOf(fixedDay, billDate.plusMonths(1))
        }
        return billDate.plusDays(normalizeOffset(dueOffsetDays).toLong())
    }

    // ---------- 周期账（贷款分期 / 通用周期账单） ----------

    /** 分期视图状态：未出账 */
    const val INSTALLMENT_NOT_BILLED = "not_billed"

    /** 分期视图状态：待还（含到期当天） */
    const val INSTALLMENT_DUE = "due"

    /** 分期视图状态：已还清 */
    const val INSTALLMENT_SETTLED = "settled"

    /** 分期视图状态：逾期 */
    const val INSTALLMENT_OVERDUE = "overdue"

    /** 周期账出账日间隔月数取值范围（产品规则：每月 或 每 N 个月，N 为 1–36） */
    const val MIN_INTERVAL_MONTHS = 1
    const val MAX_INTERVAL_MONTHS = 36

    /**
     * 分期视图状态（贷款分期与通用周期账共用）：
     * 已还清优先；出账日非空且未开放（出账日当天或未来）→ 未出账；
     * 出账日为 null 不按未出账处理；还款日 < 参考日 → 逾期；其余 → 待还（含到期当天）。
     */
    fun installmentState(
        billingDate: LocalDate?,
        dueDate: LocalDate,
        paid: Boolean,
        refDate: Any?,
    ): String {
        if (paid) return INSTALLMENT_SETTLED
        val ref = parseRefDate(refDate)
        if (billingDate != null && !isBillEntryOpen(billingDate, ref)) return INSTALLMENT_NOT_BILLED
        if (dueDate.isBefore(ref)) return INSTALLMENT_OVERDUE
        return INSTALLMENT_DUE
    }

    /** 校验并归一化间隔月数：1–36 的整数 */
    fun normalizeIntervalMonths(intervalMonths: Int?): Int {
        requireNotNull(intervalMonths) { "intervalMonths 不能为 null" }
        require(intervalMonths in MIN_INTERVAL_MONTHS..MAX_INTERVAL_MONTHS) {
            "intervalMonths 必须落在 $MIN_INTERVAL_MONTHS–$MAX_INTERVAL_MONTHS，收到 $intervalMonths"
        }
        return intervalMonths
    }

    /**
     * 通用周期账首期出账日：满足 date >= refDate 的最近一个 cadence 日。
     * cadence 锚定参考日所在月：当月日（钳制后）>= 参考日取当月，否则按间隔月数推进。
     */
    fun firstRecurringBillingDate(dayOfMonth: Int, intervalMonths: Int, refDate: Any?): LocalDate {
        val day = normalizeBillingDay(dayOfMonth)
        val interval = normalizeIntervalMonths(intervalMonths)
        val ref = parseRefDate(refDate)
        val sameMonth = billingDateOf(day, ref)
        if (!sameMonth.isBefore(ref)) return sameMonth
        return billingDateOf(day, ref.plusMonths(interval.toLong()))
    }

    /**
     * 第 index 期出账日（index 从 0 起）：首期的年月 + index×间隔月，再把出账日钳制进目标月。
     * 必须按目标月钳制而非在上期日期上累加，否则 1 月 31 日会漂移成 2 月 28 日后再也回不到 31 日。
     */
    fun recurringBillingDateAt(
        firstDate: Any?,
        dayOfMonth: Int,
        intervalMonths: Int,
        index: Int,
    ): LocalDate {
        val first = parseRefDate(firstDate)
        val day = normalizeBillingDay(dayOfMonth)
        val interval = normalizeIntervalMonths(intervalMonths)
        require(index >= 0) { "index 必须是非负整数，收到 $index" }
        val target = first.plusMonths((index * interval).toLong())
        return billingDateOf(day, target)
    }

    /**
     * 参考日所处的期序号（最大 index 使第 index 期出账日 <= refDate）；
     * 首期尚未到来返回 -1。cadence 严格递增，至多需要一次回退。
     */
    fun currentRecurringIndex(
        firstDate: Any?,
        dayOfMonth: Int,
        intervalMonths: Int,
        refDate: Any?,
    ): Int {
        val first = parseRefDate(firstDate)
        val day = normalizeBillingDay(dayOfMonth)
        val interval = normalizeIntervalMonths(intervalMonths)
        val ref = parseRefDate(refDate)
        val diffMonths =
            (ref.year * 12 + ref.monthValue) - (first.year * 12 + first.monthValue)
        var index = Math.floorDiv(diffMonths, interval)
        if (index < 0) return -1
        if (recurringBillingDateAt(first, day, interval, index).isAfter(ref)) {
            index -= 1
        }
        return index
    }
}
