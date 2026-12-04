package com.alosir.card.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * 贷款还款计划导入解析器。
 *
 * 把三方 AI 的输出解析成确认页可用的行列表与诊断信息。两种输入：
 * 1. JSON 数组（主格式，Prompt v3 约定）：[{"期数":1,"出账日":"YYYY-MM-DD"|null,"还款日":"YYYY-MM-DD","金额":5230.66}, …]
 *    容忍 markdown 围栏与前后多余文字（提取第一个 '[' 到最后一个 ']'）。
 * 2. 多行文本（兜底）：每行「还款日,金额」或「期数,还款日,金额」。
 *
 * 原则：解析器不做任何猜测——无法辨认的行标记 error 由用户在确认页决定跳过或修正。
 * 纯 Kotlin 零依赖（不引 org.json），保证 JVM 可测。
 */
object ImportPlanParser {

    data class Row(
        val periodNo: Int?,
        val billingDate: LocalDate?,
        val dueDate: LocalDate?,
        val amountCents: Long?,
        val raw: String,
        val error: String?,
    )

    data class Result(
        val rows: List<Row>,
        val fatalError: String?,
        val singleDateOnly: Boolean,
        val missingPeriods: List<Int>,
    ) {
        val validRows: List<Row> get() = rows.filter { it.error == null }
        val totalCents: Long get() = validRows.mapNotNull { it.amountCents }.sum()
    }

    private const val FATAL = "没有识别到有效内容，请检查是否完整粘贴"

    // 键名别名（AI 输出可能的近义写法）
    private val PERIOD_KEYS = listOf("期数", "期次", "期号")
    private val BILLING_KEYS = listOf("出账日", "账单日", "出账日期", "账单日期")
    private val DUE_KEYS = listOf("还款日", "最后还款日", "到期日", "还款日期")
    private val AMOUNT_KEYS = listOf("金额", "应还金额", "应还总额", "总额", "金额(元)", "应还总额(元)")

    fun parse(text: String): Result {
        if (text.isBlank()) return Result(emptyList(), FATAL, singleDateOnly = false, missingPeriods = emptyList())

        val rows = mutableListOf<Row>()

        // 1) JSON 主路径：提取第一个 '[' 到最后一个 ']'
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start >= 0 && end > start) {
            val parsed = try {
                MiniJson.parse(text.substring(start, end + 1)) as? List<*>
            } catch (e: Exception) {
                null
            }
            if (parsed != null) {
                parsed.forEachIndexed { i, el ->
                    rows += parseJsonElement(el, i)
                }
            }
        }

        // 2) 多行文本兜底（JSON 路径没有产出任何行时）
        if (rows.isEmpty()) {
            text.lines().forEach { line ->
                val t = line.trim()
                if (t.isNotEmpty()) rows += parseLine(t)
            }
        }

        val deduped = markDuplicatePeriods(rows)
        val valid = deduped.filter { it.error == null }
        if (valid.isEmpty()) {
            return Result(deduped, FATAL, singleDateOnly = false, missingPeriods = emptyList())
        }
        return Result(
            rows = deduped,
            fatalError = null,
            singleDateOnly = valid.all { it.billingDate == null },
            missingPeriods = findMissingPeriods(valid),
        )
    }

    // ---------- JSON 元素 → 行 ----------

    private fun parseJsonElement(el: Any?, index: Int): Row {
        val raw = el?.toString() ?: "第 ${index + 1} 行"
        if (el !is Map<*, *>) {
            return Row(null, null, null, null, raw, "无法识别的条目")
        }
        fun field(keys: List<String>): Any? {
            for (k in keys) {
                val v = el[k]
                if (v != null) return v
            }
            return null
        }

        val periodNo = parsePeriodNo(field(PERIOD_KEYS))
        val billingRaw = field(BILLING_KEYS)
        val dueRaw = field(DUE_KEYS)
        val amountRaw = field(AMOUNT_KEYS)

        val billingDate = if (billingRaw == null) null else parseDate(billingRaw.toString())
        if (billingRaw != null && billingDate == null) {
            return Row(periodNo, null, null, null, raw, "出账日无法识别「$billingRaw」")
        }
        val dueDate = if (dueRaw == null) null else parseDate(dueRaw.toString())
        if (dueDate == null) {
            return Row(periodNo, billingDate, null, null, raw,
                if (dueRaw == null) "还款日缺失" else "还款日无法识别「$dueRaw」")
        }
        val amount = parseAmount(amountRaw)
        if (amount == null) {
            return Row(periodNo, billingDate, dueDate, null, raw, "金额缺失或无法识别")
        }
        if (amount <= 0) {
            return Row(periodNo, billingDate, dueDate, null, raw,
                if (amount == 0L) "金额为 0" else "金额为负数")
        }
        return Row(periodNo, billingDate, dueDate, amount, raw, null)
    }

    // ---------- 多行文本 → 行 ----------

    /** 可选期数 + 日期 + 金额（金额允许千分位逗号） */
    private val LINE_RE = Regex(
        """^\s*(?:(\d{1,5})\s*[,，\t、 ]\s*)?(\d{4}[-/年.]\d{1,2}[-/月.]\d{1,2}日?)\s*[,，\t ]\s*[¥￥]?([\d,]+(?:\.\d+)?)\s*$"""
    )

    private fun parseLine(line: String): Row {
        val m = LINE_RE.matchEntire(line)
            ?: return Row(null, null, null, null, line, "无法识别的行")
        val periodNo = m.groupValues[1].takeIf { it.isNotEmpty() }?.toIntOrNull()
        val dateText = m.groupValues[2]
        val dueDate = parseDate(dateText)
            ?: return Row(periodNo, null, null, null, line, "还款日无法识别「$dateText」")
        val amount = parseAmount(m.groupValues[3])
            ?: return Row(periodNo, null, dueDate, null, line, "金额无法识别")
        if (amount <= 0) {
            return Row(periodNo, null, dueDate, null, line,
                if (amount == 0L) "金额为 0" else "金额为负数")
        }
        return Row(periodNo, null, dueDate, amount, line, null)
    }

    // ---------- 字段解析 ----------

    private fun parsePeriodNo(v: Any?): Int? = when (v) {
        null -> null
        is Number -> if (v.toDouble() % 1.0 == 0.0 && v.toInt() >= 1) v.toInt() else null
        else -> v.toString().trim().toIntOrNull()?.takeIf { it >= 1 }
    }

    /** 金额（元）→ 分；超过两位小数四舍五入；非数字返回 null */
    private fun parseAmount(v: Any?): Long? {
        if (v == null) return null
        val text = v.toString().trim().removePrefix("¥").removePrefix("￥").replace(",", "")
        if (text.isEmpty()) return null
        val bd = text.toBigDecimalOrNull() ?: return null
        return bd.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
    }

    /** 支持 2026-02-03 / 2026/2/3 / 2026.2.3 / 2026年2月3日 */
    private val DATE_RE = Regex("""^(\d{4})[-/年.](\d{1,2})[-/月.](\d{1,2})日?$""")

    private fun parseDate(text: String): LocalDate? {
        val m = DATE_RE.matchEntire(text.trim()) ?: return null
        val y = m.groupValues[1].toInt()
        val mo = m.groupValues[2].toInt()
        val d = m.groupValues[3].toInt()
        return try {
            LocalDate.of(y, mo, d)
        } catch (e: Exception) {
            null
        }
    }

    // ---------- 诊断 ----------

    private fun markDuplicatePeriods(rows: List<Row>): List<Row> {
        val seen = mutableSetOf<Int>()
        return rows.map { row ->
            val p = row.periodNo
            if (row.error == null && p != null) {
                if (!seen.add(p)) row.copy(error = "期数 $p 重复") else row
            } else {
                row
            }
        }
    }

    private fun findMissingPeriods(valid: List<Row>): List<Int> {
        val periods = valid.mapNotNull { it.periodNo }
        if (periods.size < 2 || periods.size != valid.size) return emptyList()
        val set = periods.toSet()
        return ((periods.min() + 1) until periods.max()).filter { it !in set }
    }
}

/**
 * 极简 JSON 解析器（递归下降）：对象/数组/字符串/数字/布尔/null。
 * 仅服务于导入解析，不支持科学计数法以外的奇技淫巧，但覆盖 AI 输出的常见形态。
 */
internal object MiniJson {

    fun parse(text: String): Any? {
        val p = P(text)
        val v = p.value()
        p.skipWs()
        if (!p.atEnd()) throw IllegalArgumentException("JSON 末尾有多余内容")
        return v
    }

    private class P(val s: String) {
        var i = 0

        fun atEnd() = i >= s.length

        fun skipWs() {
            while (i < s.length && s[i] in " \t\r\n") i++
        }

        fun expect(c: Char) {
            skipWs()
            if (atEnd() || s[i] != c) throw IllegalArgumentException("期望 '$c'，位置 $i")
            i++
        }

        fun value(): Any? {
            skipWs()
            if (atEnd()) throw IllegalArgumentException("意外结束")
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> num()
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            if (s.startsWith(word, i)) {
                i += word.length
                return v
            }
            throw IllegalArgumentException("无法识别的字面量，位置 $i")
        }

        private fun obj(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (!atEnd() && s[i] == '}') {
                i++
                return out
            }
            while (true) {
                skipWs()
                val key = str()
                expect(':')
                out[key] = value()
                skipWs()
                when {
                    atEnd() -> throw IllegalArgumentException("对象未闭合")
                    s[i] == ',' -> i++
                    s[i] == '}' -> {
                        i++
                        return out
                    }
                    else -> throw IllegalArgumentException("对象中期望 ',' 或 '}'，位置 $i")
                }
            }
        }

        private fun arr(): List<Any?> {
            expect('[')
            val out = ArrayList<Any?>()
            skipWs()
            if (!atEnd() && s[i] == ']') {
                i++
                return out
            }
            while (true) {
                out += value()
                skipWs()
                when {
                    atEnd() -> throw IllegalArgumentException("数组未闭合")
                    s[i] == ',' -> i++
                    s[i] == ']' -> {
                        i++
                        return out
                    }
                    else -> throw IllegalArgumentException("数组中期望 ',' 或 ']'，位置 $i")
                }
            }
        }

        private fun str(): String {
            expect('"')
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) break
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            'r' -> sb.append('\r')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("\\u 转义不完整")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("未知转义 \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("字符串未闭合")
        }

        private fun num(): Any {
            val start = i
            if (!atEnd() && (s[i] == '-' || s[i] == '+')) i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val text = s.substring(start, i)
            return text.toDoubleOrNull() ?: throw IllegalArgumentException("非法数字「$text」")
        }
    }
}
