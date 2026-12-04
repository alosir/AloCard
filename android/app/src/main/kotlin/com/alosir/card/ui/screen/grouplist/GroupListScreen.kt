package com.alosir.card.ui.screen.grouplist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alosir.card.ui.common.goldBrush
import com.alosir.card.ui.components.BankLedgerRow
import com.alosir.card.ui.components.BillState
import com.alosir.card.ui.components.DueState
import com.alosir.card.ui.components.EmptyState
import com.alosir.card.ui.screen.periodic.PeriodicListContent
import com.alosir.card.ui.screen.periodic.PeriodicListViewModel
import com.alosir.card.ui.screen.periodic.PeriodicTypeSheet
import com.alosir.card.ui.theme.AloCardTheme
import com.alosir.card.ui.theme.tabColorFor

/**
 * 账单页 · v3。
 * 顶部分段「信用卡 | 周期账」（记住上次选择）：
 * 信用卡 = 按银行呈现（同银行多卡合并出账）；周期账 = 贷款账单与通用周期账单。
 */
@Composable
fun GroupListScreen(
    onGroupClick: (Long) -> Unit,
    onAddCard: () -> Unit,
    onPeriodicClick: (Long) -> Unit = {},
    onAddLoan: () -> Unit = {},
    onAddRecurring: () -> Unit = {},
    viewModel: GroupListViewModel = hiltViewModel(),
    periodicViewModel: PeriodicListViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val tab by viewModel.billsTab.collectAsStateWithLifecycle()
    val periodicUi by periodicViewModel.uiState.collectAsStateWithLifecycle()
    val colors = AloCardTheme.colors
    var showAddBill by remember { mutableStateOf(false) }
    var showPeriodicType by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets.systemBars.only(
            androidx.compose.foundation.layout.WindowInsetsSides.Top + androidx.compose.foundation.layout.WindowInsetsSides.Horizontal,
        ),
        topBar = {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "账单",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.weight(1f))
                val dueCount = if (tab == "periodic") {
                    periodicUi.dueCount
                } else {
                    ui.rows.count { it.billState != BillState.SETTLED }
                }
                val totalCount = if (tab == "periodic") periodicUi.totalCount else ui.rows.size
                Text(
                    "待还 $dueCount 个 / 共 $totalCount 个",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        floatingActionButton = {
            // 「+」：信用卡段 = 添加账单（补录）；周期账段 = 选择类型（贷款/周期）
            Box(
                Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(goldBrush())
                    .clickable {
                        if (tab == "periodic") showPeriodicType = true else showAddBill = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Add, contentDescription = "添加账单", tint = colors.onGold)
            }
        },
    ) { innerPadding ->
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(innerPadding)) {
            BillsTabSegment(tab = tab, onSelect = viewModel::setBillsTab)
            Box(Modifier.fillMaxSize()) {
            if (tab == "periodic") {
                PeriodicListContent(
                    ui = periodicUi,
                    onBillClick = onPeriodicClick,
                    onAdd = { showPeriodicType = true },
                )
            } else if (ui.rows.isEmpty() && !ui.loading) {
                EmptyState(
                    title = "还没有账单",
                    description = "添加第一张信用卡时会自动创建银行账单。",
                    actionLabel = "添加卡片",
                    onAction = onAddCard,
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp)) {
                    items(ui.rows, key = { it.groupId }) { row ->
                        val outstanding = row.billAmountCents?.let { (it - row.paidAmountCents).coerceAtLeast(0L) }
                        val nextBillDate = row.nextBillDate
                        var leftMain = ""
                        var leftSub = ""
                        var rightText = ""
                        var rightColor: androidx.compose.ui.graphics.Color? = null
                        when {
                            row.billState == BillState.SETTLED -> {
                                // 已结清：显示「本期已还清」，右侧改为下期出账日
                                leftMain = "本期已还清"
                                rightText = nextBillDate?.let { next ->
                                    val dayCount = java.time.temporal.ChronoUnit.DAYS.between(
                                        com.alosir.card.domain.util.DateProvider.today(), next,
                                    ).toInt()
                                    "${next.monthValue}/${next.dayOfMonth} 出账（${dayCount}天后）"
                                } ?: "本期已结清"
                            }
                            row.billState == BillState.PENDING_ENTRY -> {
                                leftMain = "待录入"
                                rightText = row.dueSubText.removeSuffix(" 还款") + " 还款（${row.dueDays}天后）"
                            }
                            outstanding == null -> {
                                leftMain = "未出账"
                                rightText = row.dueSubText.removeSuffix(" 还款") + " 还款（${row.dueDays}天后）"
                            }
                            else -> {
                                // 未还清：左侧剩余待还金额，右侧本期还款日
                                leftMain = com.alosir.card.domain.util.Money.format(outstanding)
                                leftSub = "剩余待还"
                                rightText = if (row.dueState == DueState.OVERDUE) {
                                    rightColor = colors.overdue
                                    "${row.dueSubText.removeSuffix(" 还款")} 还款（${-row.dueDays!!}天前）"
                                } else {
                                    row.dueSubText.removeSuffix(" 还款") + " 还款（${row.dueDays}天后）"
                                }
                            }
                        }
                        BankLedgerRow(
                            bankName = row.bankName,
                            logoKey = row.logoKey,
                            subLabel = if (row.cardCount > 1) "${row.cardCount} 张卡合并出账" else "尾号 ${row.firstTail}",
                            leftMain = leftMain,
                            leftSub = leftSub,
                            rightText = rightText,
                            rightColor = rightColor,
                            dueState = row.dueState,
                            billState = row.billState,
                            billDate = row.billDate,
                            dueDate = row.dueDate,
                            today = com.alosir.card.domain.util.DateProvider.today(),
                            tabColor = tabColorFor(hue = row.hue),
                            tabGlyph = row.bankName.firstOrNull()?.toString() ?: "卡",
                            onClick = { onGroupClick(row.groupId) },
                        )
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }
            }
        }
    }

    // 添加账单弹窗：独立 Dialog 窗口，遮住底部导航栏；上滑入、下滑出
    if (showAddBill) {
        com.alosir.card.ui.common.SlideUpSheet(onDismiss = { showAddBill = false }) {
            AddBillSheet(onDismiss = { showAddBill = false }, onAddCard = onAddCard)
        }
    }
    // 周期账类型选择弹窗
    if (showPeriodicType) {
        com.alosir.card.ui.common.SlideUpSheet(onDismiss = { showPeriodicType = false }) {
            PeriodicTypeSheet(
                onLoan = {
                    showPeriodicType = false
                    onAddLoan()
                },
                onRecurring = {
                    showPeriodicType = false
                    onAddRecurring()
                },
            )
        }
    }
}

/** 顶部分段「信用卡 | 周期账」：与 ChoiceChip 同族的纸感分段控件 */
@Composable
private fun BillsTabSegment(tab: String, onSelect: (String) -> Unit) {
    val colors = AloCardTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.paperSunken)
            .padding(3.dp),
    ) {
        SegmentItem("信用卡", tab != "periodic", Modifier.weight(1f)) { onSelect("credit") }
        SegmentItem("周期账", tab == "periodic", Modifier.weight(1f)) { onSelect("periodic") }
    }
}

@Composable
private fun SegmentItem(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = AloCardTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) colors.paperRaised else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.goldText else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
