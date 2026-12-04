package com.alosir.card.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导入解析器测试。
 *
 * 接缝：ImportPlanParser.parse(text) —— 把三方 AI 的输出（JSON 数组 / 多行文本）
 * 解析成确认页所需的行列表与诊断信息。规则来源：docs/周期账-需求定稿.md §5。
 */
class ImportPlanParserTest {

    // ---------- 批次 1：JSON 主路径 ----------

    @Test
    fun `标准JSON数组完整解析`() {
        val text = """
            [{"期数":1,"出账日":"2026-01-15","还款日":"2026-02-03","金额":5230.66},
             {"期数":2,"出账日":"2026-02-15","还款日":"2026-03-03","金额":5230.66}]
        """.trimIndent()
        val r = ImportPlanParser.parse(text)
        assertNull(r.fatalError)
        assertEquals(2, r.rows.size)
        val row = r.rows[0]
        assertEquals(1, row.periodNo)
        assertEquals(LocalDate.of(2026, 1, 15), row.billingDate)
        assertEquals(LocalDate.of(2026, 2, 3), row.dueDate)
        assertEquals(523066L, row.amountCents)
        assertNull(row.error)
        assertEquals(2, r.validRows.size)
        assertEquals(1046132L, r.totalCents)
    }

    @Test
    fun `容忍markdown围栏与前后多余文字`() {
        val text = "好的，识别结果如下：\n```json\n[{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-02-03\",\"金额\":5230.66}]\n```\n希望对你有帮助！"
        val r = ImportPlanParser.parse(text)
        assertNull(r.fatalError)
        assertEquals(1, r.validRows.size)
        assertEquals(LocalDate.of(2026, 2, 3), r.validRows[0].dueDate)
    }

    @Test
    fun `出账日null与单日期诊断`() {
        val text = "[{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-02-03\",\"金额\":100.0}]"
        val r = ImportPlanParser.parse(text)
        assertNull(r.validRows[0].billingDate)
        assertTrue(r.singleDateOnly)
    }

    @Test
    fun `部分行有出账日则非单日期`() {
        val text = "[{\"期数\":1,\"出账日\":\"2026-01-15\",\"还款日\":\"2026-02-03\",\"金额\":100.0}," +
            "{\"期数\":2,\"出账日\":null,\"还款日\":\"2026-03-03\",\"金额\":100.0}]"
        val r = ImportPlanParser.parse(text)
        assertEquals(false, r.singleDateOnly)
    }

    @Test
    fun `键名别名映射`() {
        val text = "[{\"期次\":3,\"账单日\":\"2026-01-15\",\"最后还款日\":\"2026-02-03\",\"应还总额\":5230.66}]"
        val r = ImportPlanParser.parse(text)
        val row = r.validRows[0]
        assertEquals(3, row.periodNo)
        assertEquals(LocalDate.of(2026, 1, 15), row.billingDate)
        assertEquals(LocalDate.of(2026, 2, 3), row.dueDate)
        assertEquals(523066L, row.amountCents)
    }

    // ---------- 批次 2：多行文本兜底 ----------

    @Test
    fun `多行文本 还款日加金额`() {
        val text = "2026-02-03,5230.66\n2026-03-03,5230.66"
        val r = ImportPlanParser.parse(text)
        assertNull(r.fatalError)
        assertEquals(2, r.validRows.size)
        assertNull(r.validRows[0].periodNo)
        assertNull(r.validRows[0].billingDate)
        assertEquals(LocalDate.of(2026, 2, 3), r.validRows[0].dueDate)
        assertEquals(523066L, r.validRows[0].amountCents)
    }

    @Test
    fun `多行文本带期数与中文逗号与人民币符号`() {
        val text = "1，2026-02-03，¥5,230.66\n2，2026/3/3，3,500"
        val r = ImportPlanParser.parse(text)
        assertEquals(2, r.validRows.size)
        assertEquals(1, r.validRows[0].periodNo)
        assertEquals(523066L, r.validRows[0].amountCents)
        assertEquals(LocalDate.of(2026, 3, 3), r.validRows[1].dueDate)
        assertEquals(350000L, r.validRows[1].amountCents)
    }

    @Test
    fun `多行文本中文日期格式`() {
        val text = "2026年2月3日 5230.66"
        val r = ImportPlanParser.parse(text)
        assertEquals(1, r.validRows.size)
        assertEquals(LocalDate.of(2026, 2, 3), r.validRows[0].dueDate)
    }

    // ---------- 批次 3：错行与校验 ----------

    @Test
    fun `缺还款日的行标记错误`() {
        val text = "[{\"期数\":1,\"出账日\":\"2026-01-15\",\"还款日\":null,\"金额\":100.0}]"
        val r = ImportPlanParser.parse(text)
        assertEquals(1, r.rows.size)
        assertNotNull(r.rows[0].error)
        assertEquals(0, r.validRows.size)
    }

    @Test
    fun `金额为0或负数的行标记错误`() {
        val text = "[{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-02-03\",\"金额\":0}," +
            "{\"期数\":2,\"出账日\":null,\"还款日\":\"2026-03-03\",\"金额\":-5}]"
        val r = ImportPlanParser.parse(text)
        assertEquals(2, r.rows.size)
        assertNotNull(r.rows[0].error)
        assertNotNull(r.rows[1].error)
        assertEquals(0, r.validRows.size)
    }

    @Test
    fun `日期非法的行标记错误`() {
        val text = "2026-13-40,100.0\n2026-02-30,100.0"
        val r = ImportPlanParser.parse(text)
        assertEquals(2, r.rows.size)
        assertTrue(r.rows.all { it.error != null })
    }

    @Test
    fun `金额超过两位小数四舍五入`() {
        val text = "[{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-02-03\",\"金额\":5230.666}]"
        val r = ImportPlanParser.parse(text)
        assertEquals(523067L, r.validRows[0].amountCents)
    }

    // ---------- 批次 4：期数诊断与致命失败 ----------

    @Test
    fun `期数不连续检出缺口`() {
        val text = "[{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-02-03\",\"金额\":1}," +
            "{\"期数\":2,\"出账日\":null,\"还款日\":\"2026-03-03\",\"金额\":1}," +
            "{\"期数\":4,\"出账日\":null,\"还款日\":\"2026-05-03\",\"金额\":1}," +
            "{\"期数\":5,\"出账日\":null,\"还款日\":\"2026-06-03\",\"金额\":1}]"
        val r = ImportPlanParser.parse(text)
        assertEquals(listOf(3), r.missingPeriods)
    }

    @Test
    fun `期数重复时后一行标记错误`() {
        val text = "[{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-02-03\",\"金额\":1}," +
            "{\"期数\":1,\"出账日\":null,\"还款日\":\"2026-03-03\",\"金额\":1}]"
        val r = ImportPlanParser.parse(text)
        assertNull(r.rows[0].error)
        assertNotNull(r.rows[1].error)
    }

    @Test
    fun `完全无法解析时给出致命错误`() {
        val r = ImportPlanParser.parse("今天天气不错")
        assertNotNull(r.fatalError)
        assertEquals(0, r.validRows.size)
    }

    @Test
    fun `空白输入给出致命错误`() {
        val r = ImportPlanParser.parse("   \n  ")
        assertNotNull(r.fatalError)
    }
}
