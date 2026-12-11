package com.alosir.card.ui.screen

import com.alosir.card.domain.BillListSortKey
import com.alosir.card.domain.PeriodicViewState
import com.alosir.card.ui.components.BillState
import java.time.LocalDate

internal fun creditBillListSortKey(
    state: BillState,
    dueDate: LocalDate?,
    nextBillingDate: LocalDate?,
) = BillListSortKey(
    countsAsDue = state != BillState.SETTLED,
    dueDate = dueDate,
    nextBillingDate = nextBillingDate,
)

internal fun periodicBillListSortKey(
    state: PeriodicViewState,
    dueDate: LocalDate?,
    nextBillingDate: LocalDate?,
) = BillListSortKey(
    countsAsDue = state == PeriodicViewState.DUE || state == PeriodicViewState.PENDING_ENTRY,
    dueDate = dueDate,
    nextBillingDate = nextBillingDate,
)
