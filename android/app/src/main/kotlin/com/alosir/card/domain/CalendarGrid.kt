package com.alosir.card.domain

import java.time.LocalDate
import java.time.YearMonth

/**
 * 月视图日历网格（日期选择浮窗用）：周一开头，固定 42 格（6 行 × 7 列），
 * 月初前与月末后的空格为 null。
 */
object CalendarGrid {

    fun monthCells(yearMonth: YearMonth): List<LocalDate?> {
        val first = yearMonth.atDay(1)
        val leading = first.dayOfWeek.value - 1 // 周一 = 1 → 0 个前导空格
        val days = yearMonth.lengthOfMonth()
        return (0 until 42).map { i ->
            val dayNum = i - leading + 1
            if (dayNum in 1..days) yearMonth.atDay(dayNum) else null
        }
    }
}
