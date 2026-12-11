package com.alosir.card.ui.screen.periodic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alosir.card.domain.util.Money
import com.alosir.card.ui.components.BankLogo
import com.alosir.card.ui.components.BillState
import com.alosir.card.ui.components.DueState
import com.alosir.card.ui.components.EmptyState
import com.alosir.card.ui.components.StatusChip
import com.alosir.card.ui.theme.AloCardTheme
import com.alosir.card.ui.theme.tabColorFor

/**
 * 周期账列表（账单页「周期账」分段）。
 * 进行中待还/待录入按还款日升序，已结清/未出账按下期出账日升序；已完结置灰折叠在末尾（Q21）。
 */
@Composable
fun PeriodicListContent(
    ui: PeriodicListUiState,
    onBillClick: (Long) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (ui.active.isEmpty() && ui.archived.isEmpty() && !ui.loading) {
        // 无按钮：右下角已有「+」入口（v0.3.1 修复轮 2）
        EmptyState(
            title = "还没有周期账",
            description = "可添加贷款的还款计划，或房租、水电等周期账单",
        )
        return
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp)) {
        items(ui.active, key = { it.billId }) { row ->
            PeriodicLedgerRow(row = row, onClick = { onBillClick(row.billId) })
        }
        if (ui.archived.isNotEmpty()) {
            item {
                Text(
                    "已完结（${ui.archived.size}）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
                )
            }
            items(ui.archived, key = { it.billId }) { row ->
                PeriodicLedgerRow(row = row, onClick = { onBillClick(row.billId) }, modifier = Modifier.alpha(0.55f))
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }
}

/**
 * 周期账行：结构与 BankLedgerRow 一致（白瓷 raised 卡 + logo + 名称/副标 + 状态徽标 +
 * 左侧大金额 + 右侧时效文案），但不带信用卡专属的免息窗口格带。
 */
@Composable
fun PeriodicLedgerRow(
    row: PeriodicRow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AloCardTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.paperRaised)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BankLogo(
                    bankName = row.orgName ?: row.name,
                    glyph = row.orgGlyph,
                    color = tabColorFor(row.orgName),
                    logoKey = row.logoKey,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            row.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(6.dp))
                        TypePill(row.typeLabel)
                    }
                    Text(
                        row.subLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (row.state == com.alosir.card.domain.PeriodicViewState.NOT_BILLED) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.pendingBg)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(
                            "未出账",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = colors.pending,
                        )
                    }
                } else {
                    StatusChip(billState = row.billState, dueState = row.dueState)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    row.leftMain,
                    style = MaterialTheme.typography.displayLarge,
                    fontSize = 22.sp,
                    color = when {
                        row.archived -> MaterialTheme.colorScheme.onSurfaceVariant
                        row.dueState == DueState.OVERDUE -> colors.overdue
                        row.state == com.alosir.card.domain.PeriodicViewState.DUE -> colors.goldText
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                if (row.leftSub.isNotEmpty()) {
                    Text(
                        row.leftSub,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    row.rightText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (row.dueState == DueState.NORMAL) FontWeight.Normal else FontWeight.Medium,
                    color = when {
                        row.archived -> MaterialTheme.colorScheme.onSurfaceVariant
                        row.dueState == DueState.OVERDUE -> colors.overdue
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/** 类型小标：贷款 / 周期 */
@Composable
private fun TypePill(text: String) {
    val colors = AloCardTheme.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.goldSoft)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = colors.goldText,
            fontSize = 10.sp,
        )
    }
}

/**
 * 「+」类型选择浮窗内容：贷款账单 / 周期账单。
 */
@Composable
fun PeriodicTypeSheet(
    onLoan: () -> Unit,
    onRecurring: () -> Unit,
) {
    val colors = AloCardTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            "添加账单",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "选择要添加的账单类型",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        TypeOption(
            glyph = "贷",
            title = "贷款账单",
            desc = "房贷、车贷等，有完整还款计划",
            onClick = onLoan,
        )
        Spacer(Modifier.height(10.dp))
        TypeOption(
            glyph = "期",
            title = "周期账单",
            desc = "房租、水电等，按周期重复出账",
            onClick = onRecurring,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TypeOption(glyph: String, title: String, desc: String, onClick: () -> Unit) {
    val colors = AloCardTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.paperRaised)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(38.dp)
                .height(38.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.paperSunken),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.goldText)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
