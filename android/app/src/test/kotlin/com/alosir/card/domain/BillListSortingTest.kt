package com.alosir.card.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class BillListSortingTest {

    private val today = LocalDate.of(2026, 12, 11)

    @Test
    fun `待还与待录入按本期还款日升序`() {
        val rows = listOf(
            row(1, countsAsDue = true, due = today.plusDays(10)),
            row(2, countsAsDue = true, due = today.plusDays(2)),
            row(3, countsAsDue = true, due = today.minusDays(1)),
        )

        assertEquals(listOf(3L, 2L, 1L), BillListSorting.sort(rows) { it.key }.map { it.id })
    }

    @Test
    fun `已结清与未出账按下期出账日升序且空日期置尾`() {
        val rows = listOf(
            row(1, countsAsDue = false, nextBilling = today.plusDays(10)),
            row(2, countsAsDue = false, nextBilling = null),
            row(3, countsAsDue = false, nextBilling = today.plusDays(2)),
        )

        assertEquals(listOf(3L, 1L, 2L), BillListSorting.sort(rows) { it.key }.map { it.id })
    }

    @Test
    fun `待办组排在已结清与未出账组之前`() {
        val rows = listOf(
            row(1, countsAsDue = false, nextBilling = today.plusDays(1)),
            row(2, countsAsDue = true, due = today.plusDays(20)),
        )

        assertEquals(listOf(2L, 1L), BillListSorting.sort(rows) { it.key }.map { it.id })
    }

    @Test
    fun `待办空还款日置尾`() {
        val rows = listOf(
            row(1, countsAsDue = true, due = null),
            row(2, countsAsDue = true, due = today.plusDays(2)),
        )

        assertEquals(listOf(2L, 1L), BillListSorting.sort(rows) { it.key }.map { it.id })
    }

    @Test
    fun `相同还款日保持原顺序`() {
        val date = today.plusDays(5)
        val rows = listOf(
            row(2, countsAsDue = true, due = date),
            row(1, countsAsDue = true, due = date),
        )

        assertEquals(listOf(2L, 1L), BillListSorting.sort(rows) { it.key }.map { it.id })
    }

    @Test
    fun `已结清相同出账日保持原顺序`() {
        val date = today.plusDays(5)
        val rows = listOf(
            row(2, countsAsDue = false, nextBilling = date),
            row(1, countsAsDue = false, nextBilling = date),
        )

        assertEquals(listOf(2L, 1L), BillListSorting.sort(rows) { it.key }.map { it.id })
    }

    private fun row(
        id: Long,
        countsAsDue: Boolean,
        due: LocalDate? = null,
        nextBilling: LocalDate? = null,
    ) = Row(id, BillListSortKey(countsAsDue, due, nextBilling))

    private data class Row(val id: Long, val key: BillListSortKey)
}
