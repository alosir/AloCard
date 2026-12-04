package com.alosir.card.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 提前结清（docs/周期账-需求定稿.md §3）：
 * 默认剩余期按计划合计，允许改为实际结清总额，差额并入最后一期。
 */
class InstallmentPlanTest {

    @Test
    fun `无差额时按计划金额不变`() {
        val r = InstallmentPlan.earlySettle(listOf(100L, 200L, 300L), 600L)
        assertEquals(listOf(100L, 200L, 300L), r)
    }

    @Test
    fun `实际总额低于计划时差额从最后一期扣减`() {
        // 银行减免利息：3000 → 2900，最后一期 1000 → 900
        val r = InstallmentPlan.earlySettle(listOf(1000L, 1000L, 1000L), 2900L)
        assertEquals(listOf(1000L, 1000L, 900L), r)
    }

    @Test
    fun `实际总额高于计划时差额并入最后一期`() {
        // 违约金：3000 → 3150，最后一期 1000 → 1150
        val r = InstallmentPlan.earlySettle(listOf(1000L, 1000L, 1000L), 3150L)
        assertEquals(listOf(1000L, 1000L, 1150L), r)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `实际总额必须为正`() {
        InstallmentPlan.earlySettle(listOf(100L), 0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `剩余期不能为空`() {
        InstallmentPlan.earlySettle(emptyList(), 100L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `调整后最后一期必须为正`() {
        // 100+100 的计划只还 50：最后一期 100 + (50-200) = -50，非法
        InstallmentPlan.earlySettle(listOf(100L, 100L), 50L)
    }
}
