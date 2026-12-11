package com.alosir.card.ui.screen

import com.alosir.card.domain.BillListSortKey
import com.alosir.card.domain.PeriodicViewState
import com.alosir.card.ui.components.BillState
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class BillListSortKeyMappingTest {

    private val due = LocalDate.of(2026, 12, 20)
    private val nextBilling = LocalDate.of(2027, 1, 5)

    @Test
    fun `信用卡待录入待还部分还款使用还款日而已结清使用出账日`() {
        listOf(BillState.PENDING_ENTRY, BillState.DUE_UNPAID, BillState.PARTIALLY_PAID).forEach {
            assertEquals(
                BillListSortKey(countsAsDue = true, dueDate = due, nextBillingDate = nextBilling),
                creditBillListSortKey(it, due, nextBilling),
            )
        }
        assertEquals(
            BillListSortKey(countsAsDue = false, dueDate = due, nextBillingDate = nextBilling),
            creditBillListSortKey(BillState.SETTLED, due, nextBilling),
        )
    }

    @Test
    fun `周期账待还待录入使用还款日而已结清未出账使用出账日`() {
        listOf(PeriodicViewState.DUE, PeriodicViewState.PENDING_ENTRY).forEach {
            assertEquals(
                BillListSortKey(countsAsDue = true, dueDate = due, nextBillingDate = nextBilling),
                periodicBillListSortKey(it, due, nextBilling),
            )
        }
        listOf(PeriodicViewState.SETTLED_CURRENT, PeriodicViewState.NOT_BILLED).forEach {
            assertEquals(
                BillListSortKey(countsAsDue = false, dueDate = due, nextBillingDate = nextBilling),
                periodicBillListSortKey(it, due, nextBilling),
            )
        }
    }
}
