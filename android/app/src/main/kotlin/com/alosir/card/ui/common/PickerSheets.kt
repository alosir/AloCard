package com.alosir.card.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alosir.card.domain.CalendarGrid
import com.alosir.card.ui.theme.AloCardTheme
import java.time.LocalDate
import java.time.YearMonth

/**
 * 日期选择浮窗（月视图日历，v0.3.1 修复轮 Q3）。
 * 顶部「‹ 年 月 ›」切换月份；今天金圈、选中金底；点选即回填并关闭。
 * allowClear = true 时提供「清除（留空）」（出账日等可空字段）。
 */
@Composable
fun DatePickerSheet(
    title: String,
    initial: LocalDate?,
    allowClear: Boolean,
    onPick: (LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AloCardTheme.colors
    var month by remember { mutableStateOf(YearMonth.from(initial ?: LocalDate.now())) }
    val today = LocalDate.now()
    val cells = remember(month) { CalendarGrid.monthCells(month) }

    SlideUpSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonthNav("‹") { month = month.minusMonths(1) }
                Text(
                    "${month.year} 年 ${month.monthValue} 月",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                MonthNav("›") { month = month.plusMonths(1) }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { d ->
                    Text(
                        d,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(44.dp)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        date == null -> androidx.compose.ui.graphics.Color.Transparent
                                        date == initial -> colors.gold
                                        else -> colors.paperSunken
                                    }
                                )
                                .then(
                                    if (date == today && date != initial) {
                                        Modifier.border(1.dp, colors.gold, RoundedCornerShape(10.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = date != null) { onPick(date) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (date != null) {
                                Text(
                                    "${date.dayOfMonth}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (date == initial) FontWeight.Bold else FontWeight.Normal,
                                    color = if (date == initial) colors.onGold
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            if (allowClear) {
                Text(
                    "清除（留空）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(null) }
                        .padding(vertical = 12.dp),
                )
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MonthNav(text: String, onClick: () -> Unit) {
    val colors = AloCardTheme.colors
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.paperSunken)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * 金额输入浮窗（v0.3.1 修复轮 Q4）：只读大字号金额 + APP 内置数字键盘。
 * 与录入账单同一套 AmountKeypad 与过滤规则（单点小数、最多 2 位）。
 */
@Composable
fun AmountPadSheet(
    title: String,
    initial: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    SlideUpSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AloCardTheme.colors.paperSunken)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    "¥",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text.ifEmpty { "0.00" },
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (text.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
            HintText("支持小数，最多 2 位小数", Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            AmountKeypad(onKey = { key ->
                text = amountInputFilter(text, if (key == "⌫") "del" else key)
            })
            Spacer(Modifier.height(12.dp))
            FilledButton(
                text = "完成",
                onClick = { onDone(text) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
