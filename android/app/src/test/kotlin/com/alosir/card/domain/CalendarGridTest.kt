package com.alosir.card.domain

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 月视图日历网格（日期浮窗用）：周一开头，固定 42 格，月初前空格为 null。
 */
class CalendarGridTest {

    @Test
    fun `固定42格且日期数等于当月天数`() {
        val cells = CalendarGrid.monthCells(YearMonth.of(2026, 2))
        assertEquals(42, cells.size)
        assertEquals(28, cells.count { it != null })
    }

    @Test
    fun `首格偏移等于1号前导空格数`() {
        // 2026-02-01 是周日 → 周一开头时有 6 个前导空格
        val cells = CalendarGrid.monthCells(YearMonth.of(2026, 2))
        assertEquals(6, cells.takeWhile { it == null }.size)
        assertEquals(LocalDate.of(2026, 2, 1), cells.first { it != null })
    }

    @Test
    fun `1号周一无前导空格`() {
        // 2026-06-01 是周一
        val cells = CalendarGrid.monthCells(YearMonth.of(2026, 6))
        assertEquals(LocalDate.of(2026, 6, 1), cells[0])
        assertEquals(30, cells.count { it != null })
    }

    @Test
    fun `日期连续递增`() {
        val cells = CalendarGrid.monthCells(YearMonth.of(2026, 12)).filterNotNull()
        cells.zipWithNext().forEach { (a, b) -> assertEquals(a.plusDays(1), b) }
    }
}
