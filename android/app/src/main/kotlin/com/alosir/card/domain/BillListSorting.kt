package com.alosir.card.domain

import java.time.LocalDate

data class BillListSortKey(
    val countsAsDue: Boolean,
    val dueDate: LocalDate? = null,
    val nextBillingDate: LocalDate? = null,
)

object BillListSorting {
    fun <T> sort(rows: List<T>, key: (T) -> BillListSortKey): List<T> {
        val comparator = compareBy<BillListSortKey>(
            { if (it.countsAsDue) 0 else 1 },
            { (if (it.countsAsDue) it.dueDate else it.nextBillingDate) ?: LocalDate.MAX },
        )
        return rows.sortedWith(Comparator { left, right ->
            comparator.compare(key(left), key(right))
        })
    }
}
