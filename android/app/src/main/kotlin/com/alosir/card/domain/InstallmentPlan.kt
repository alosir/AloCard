package com.alosir.card.domain

/**
 * 贷款分期计划的纯计算（金额一律分）。
 */
object InstallmentPlan {

    /**
     * 提前结清：把「实际结清总额」与剩余期计划合计的差额并入最后一期，
     * 返回调整后的各期金额（长度与入参一致）。
     */
    fun earlySettle(remainingAmountsCents: List<Long>, actualTotalCents: Long): List<Long> {
        require(remainingAmountsCents.isNotEmpty()) { "剩余期不能为空" }
        require(actualTotalCents > 0) { "实际结清总额必须为正，收到 $actualTotalCents" }
        val planned = remainingAmountsCents.sum()
        val diff = actualTotalCents - planned
        if (diff == 0L) return remainingAmountsCents
        val adjusted = remainingAmountsCents.toMutableList()
        val last = adjusted[adjusted.lastIndex] + diff
        require(last > 0) { "调整后最后一期金额必须为正（差额 $diff 超过最后一期计划金额）" }
        adjusted[adjusted.lastIndex] = last
        return adjusted
    }
}
