package com.alosir.card.domain

import com.alosir.card.domain.model.Installment
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 周期账列表状态口径（Q1/Q2）：
 * 与信用卡账单同构——已出账未还 → 待还（合计）；无已出账未还但有已还历史 → 本期已还清；
 * 从未出账 → 未出账；出账日当天不算出账（次日开放）。
 */
class PeriodicBillStatusTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 4)

    private fun inst(
        no: Int,
        billing: LocalDate?,
        due: LocalDate,
        amount: Long? = 10000L,
        paid: Boolean = false,
    ) = Installment(
        id = no.toLong(), periodicBillId = 1L, periodNo = no,
        billingDate = billing, dueDate = due, amountCents = amount,
        paidAt = if (paid) due else null,
    )

    @Test
    fun `已归档全部还清`() {
        val r = PeriodicBillStatus.derive(
            archived = true, ended = false,
            installments = listOf(inst(1, today.minusDays(40), today.minusDays(10), paid = true)),
            today = today, nextScheduledBilling = null,
        )
        assertEquals(PeriodicViewState.ARCHIVED_SETTLED, r.state)
        assertFalse(r.countsAsDue)
    }

    @Test
    fun `已归档已结束`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = true,
            installments = emptyList(),
            today = today, nextScheduledBilling = null,
        )
        assertEquals(PeriodicViewState.ARCHIVED_ENDED, r.state)
    }

    @Test
    fun `已出账未还合计为待还`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(
                inst(1, today.minusDays(30), today.plusDays(3), amount = 10000L),
                inst(2, today.minusDays(2), today.plusDays(33), amount = 20000L),
                inst(3, today.plusDays(28), today.plusDays(63), amount = 40000L), // 未出账不计入
            ),
            today = today, nextScheduledBilling = today.plusDays(28),
        )
        assertEquals(PeriodicViewState.DUE, r.state)
        assertEquals(30000L, r.billedUnpaidCents)
        assertEquals(today.plusDays(3), r.nearestUnpaidDue)
        assertEquals(0, r.overdueDays)
        assertTrue(r.countsAsDue)
    }

    @Test
    fun `出账日当天不算出账`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(inst(1, today, today.plusDays(20))),
            today = today, nextScheduledBilling = today,
        )
        assertEquals(PeriodicViewState.NOT_BILLED, r.state)
        assertFalse(r.countsAsDue)
    }

    @Test
    fun `出账日为空的期按已出账处理`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(inst(1, null, today.plusDays(5))),
            today = today, nextScheduledBilling = null,
        )
        assertEquals(PeriodicViewState.DUE, r.state)
        assertEquals(10000L, r.billedUnpaidCents)
    }

    @Test
    fun `已出账未还且金额为空为待录入`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(inst(1, today.minusDays(3), today.plusDays(10), amount = null)),
            today = today, nextScheduledBilling = null,
        )
        assertEquals(PeriodicViewState.PENDING_ENTRY, r.state)
        assertTrue(r.countsAsDue)
    }

    @Test
    fun `全部已还有下期出账日为本期已还清`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(inst(1, today.minusDays(30), today.minusDays(5), paid = true)),
            today = today, nextScheduledBilling = today.plusDays(10),
        )
        assertEquals(PeriodicViewState.SETTLED_CURRENT, r.state)
        assertEquals(today.plusDays(10), r.nextBillingDate)
        assertFalse(r.countsAsDue)
    }

    @Test
    fun `从未出账为未出账`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(inst(1, today.plusDays(10), today.plusDays(30))),
            today = today, nextScheduledBilling = today.plusDays(10),
        )
        assertEquals(PeriodicViewState.NOT_BILLED, r.state)
        assertEquals(today.plusDays(10), r.nextBillingDate)
    }

    @Test
    fun `逾期天数取最早未还期`() {
        val r = PeriodicBillStatus.derive(
            archived = false, ended = false,
            installments = listOf(
                inst(1, today.minusDays(40), today.minusDays(6)),
                inst(2, today.minusDays(10), today.plusDays(20)),
            ),
            today = today, nextScheduledBilling = null,
        )
        assertEquals(PeriodicViewState.DUE, r.state)
        assertEquals(6, r.overdueDays)
    }
}
