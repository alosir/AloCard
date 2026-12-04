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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.model.Installment
import com.alosir.card.domain.model.PeriodicBillDetail
import com.alosir.card.domain.util.Money
import com.alosir.card.ui.common.FilledButton
import com.alosir.card.ui.common.FilledField
import com.alosir.card.ui.common.HintText
import com.alosir.card.ui.common.PageScaffold
import com.alosir.card.ui.common.TonalButton
import com.alosir.card.ui.components.BankLogo
import com.alosir.card.ui.theme.AloCardTheme
import com.alosir.card.ui.theme.tabColorFor
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 周期账详情（贷款账单与通用周期账共用）。
 * 贷款：基础卡（总额/已还/剩余/进度）+ 分期列表 + 提前结清/删除。
 * 通用周期账：基础卡（规则/本期状态/累计已还）+ 期列表 + 结束账单/删除。
 */
@Composable
fun PeriodicDetailScreen(
    billId: Long,
    openAmountEntry: Boolean = false,
    onBack: () -> Unit,
    onEdit: (billId: Long, isLoan: Boolean) -> Unit,
    viewModel: PeriodicDetailViewModel = hiltViewModel(),
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    LaunchedEffect(deleted) { if (deleted) onBack() }

    val d = detail
    PageScaffold(
        title = d?.bill?.name ?: "",
        onBack = onBack,
        actions = {
            if (d != null && !d.bill.isArchived) {
                Text(
                    "编辑",
                    style = MaterialTheme.typography.labelMedium,
                    color = AloCardTheme.colors.goldText,
                    modifier = Modifier.clickable { onEdit(billId, d.bill.isLoan) }.padding(8.dp),
                )
            }
        },
    ) {
        if (d == null) return@PageScaffold
        val today = com.alosir.card.domain.util.DateProvider.today()
        var markTarget by remember { mutableStateOf<Installment?>(null) }
        var editTarget by remember { mutableStateOf<Installment?>(null) }
        var amountEntryTarget by remember { mutableStateOf<Installment?>(null) }

        // 录入引导通知直达：自动唤起本期金额录入（与信用卡账单行为一致）
        LaunchedEffect(d.installments, openAmountEntry) {
            if (openAmountEntry && amountEntryTarget == null) {
                amountEntryTarget = d.installments.firstOrNull {
                    !it.paid && it.amountCents == null &&
                        (it.billingDate == null || com.alosir.card.domain.DateEngine.isBillEntryOpen(it.billingDate, today))
                }
            }
        }
        var showEarlySettle by remember { mutableStateOf(false) }
        var showDelete by remember { mutableStateOf(false) }
        var showEnd by remember { mutableStateOf(false) }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp)) {
            item { HeroCard(d, today) }

            items(d.installments, key = { it.id }) { inst ->
                InstallmentRow(
                    inst = inst,
                    today = today,
                    onClick = {
                        val state = DateEngine.installmentState(inst.billingDate, inst.dueDate, inst.paid, today)
                        when {
                            inst.paid -> markTarget = inst           // 已还 → 可取消
                            inst.amountCents == null &&
                                state != DateEngine.INSTALLMENT_NOT_BILLED ->
                                amountEntryTarget = inst             // 待录入 → 唤起金额键盘
                            state == DateEngine.INSTALLMENT_DUE ||
                                state == DateEngine.INSTALLMENT_OVERDUE -> markTarget = inst // 待还/逾期 → 标记已还
                            else -> editTarget = inst                // 未出账 → 直接编辑
                        }
                    },
                )
            }

            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (!d.bill.isArchived) {
                        if (d.bill.isLoan) {
                            if (d.installments.any { !it.paid }) {
                                TonalButton(text = "提前结清", onClick = { showEarlySettle = true }, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(10.dp))
                            }
                        } else {
                            TonalButton(text = "结束账单", onClick = { showEnd = true }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, AloCardTheme.colors.overdue.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable { showDelete = true }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (d.bill.isLoan) "删除该贷款" else "删除该账单",
                            style = MaterialTheme.typography.labelMedium,
                            color = AloCardTheme.colors.overdue,
                        )
                    }
                }
                Spacer(Modifier.height(84.dp))
            }
        }

        // 标记已还 / 取消已还
        markTarget?.let { inst ->
            val isPaid = inst.paid
            AlertDialog(
                onDismissRequest = { markTarget = null },
                title = { Text(if (isPaid) "取消已还标记" else "标记第 ${inst.periodNo} 期已还") },
                text = {
                    Column {
                        Text(
                            "${inst.dueDate.monthValue}/${inst.dueDate.dayOfMonth} 还款" +
                                (inst.billingDate?.let { " · ${it.monthValue}/${it.dayOfMonth} 出账" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            inst.amountCents?.let { Money.format(it) } ?: "金额待录入",
                            style = MaterialTheme.typography.displayLarge,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Text(
                            if (isPaid) "将恢复为待还状态。"
                            else if (d.bill.isLoan) "贷款分期按全额结清，不支持部分还款。"
                            else "按该期金额全额结清。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "编辑该期（日期/金额）",
                            style = MaterialTheme.typography.labelSmall,
                            color = AloCardTheme.colors.goldText,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editTarget = inst
                                    markTarget = null
                                }
                                .padding(top = 10.dp),
                        )
                    }
                },
                confirmButton = {
                    Text(
                        if (isPaid) "取消已还" else "确认已还",
                        color = AloCardTheme.colors.goldText,
                        modifier = Modifier
                            .clickable {
                                if (isPaid) viewModel.markUnpaid(inst.id) else viewModel.markPaid(inst.id)
                                markTarget = null
                            }
                            .padding(8.dp),
                    )
                },
                dismissButton = {
                    Text(
                        "取消",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { markTarget = null }.padding(8.dp),
                    )
                },
            )
        }

        // 录入金额（通知直达 / 待录入期）
        amountEntryTarget?.let { inst ->
            com.alosir.card.ui.common.AmountPadSheet(
                title = "录入金额 · 第 ${inst.periodNo} 期",
                initial = "",
                onDone = { text ->
                    val cents = Money.parseToCents(text)
                    if (cents != null && cents > 0) {
                        viewModel.updateInstallment(inst.id, inst.billingDate, inst.dueDate, cents, inst.paidAt)
                        amountEntryTarget = null
                    }
                },
                onDismiss = { amountEntryTarget = null },
            )
        }

        // 编辑分期
        editTarget?.let { inst ->
            InstallmentEditDialog(
                inst = inst,
                onDismiss = { editTarget = null },
                onSave = { billing, due, amount, paidAt ->
                    viewModel.updateInstallment(inst.id, billing, due, amount, paidAt)
                    editTarget = null
                },
            )
        }

        // 提前结清
        if (showEarlySettle) {
            val unpaid = d.installments.filter { !it.paid }
            val planned = unpaid.mapNotNull { it.amountCents }.sum()
            var text by remember { mutableStateOf(Money.format(planned).removePrefix("¥").replace(",", "")) }
            AlertDialog(
                onDismissRequest = { showEarlySettle = false },
                title = { Text("提前结清") },
                text = {
                    Column {
                        Text(
                            "剩余 ${unpaid.size} 期计划合计 ${Money.format(planned)}。银行实际结清金额可能不同，可修改：",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        FilledField(
                            value = text,
                            onValueChange = { text = it },
                            label = "实际结清总额（元）",
                            placeholder = "0.00",
                            numeric = true,
                            supportingText = Money.parseToCents(text)?.let { actual ->
                                val diff = actual - planned
                                if (diff == 0L) "与计划合计一致"
                                else "与计划合计的差额 ${Money.format(kotlin.math.abs(diff))} 将并入最后一期记录"
                            },
                        )
                    }
                },
                confirmButton = {
                    Text(
                        "确认结清全部 ${unpaid.size} 期",
                        color = AloCardTheme.colors.goldText,
                        modifier = Modifier
                            .clickable {
                                Money.parseToCents(text)?.takeIf { it > 0 }?.let {
                                    viewModel.earlySettle(it)
                                    showEarlySettle = false
                                }
                            }
                            .padding(8.dp),
                    )
                },
                dismissButton = {
                    Text(
                        "再想想",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { showEarlySettle = false }.padding(8.dp),
                    )
                },
            )
        }

        // 结束账单
        if (showEnd) {
            AlertDialog(
                onDismissRequest = { showEnd = false },
                title = { Text("结束「${d.bill.name}」？") },
                text = { Text("结束后不再生成新一期，已出账的期仍可标记还款。") },
                confirmButton = {
                    Text(
                        "结束账单",
                        color = AloCardTheme.colors.overdue,
                        modifier = Modifier.clickable { viewModel.endRecurring(); showEnd = false }.padding(8.dp),
                    )
                },
                dismissButton = {
                    Text(
                        "取消",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { showEnd = false }.padding(8.dp),
                    )
                },
            )
        }

        // 删除
        if (showDelete) {
            AlertDialog(
                onDismissRequest = { showDelete = false },
                title = { Text("删除「${d.bill.name}」？") },
                text = { Text("将删除全部 ${d.installments.size} 期记录，不可恢复。") },
                confirmButton = {
                    Text(
                        "删除",
                        color = AloCardTheme.colors.overdue,
                        modifier = Modifier.clickable { viewModel.delete(); showDelete = false }.padding(8.dp),
                    )
                },
                dismissButton = {
                    Text(
                        "取消",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { showDelete = false }.padding(8.dp),
                    )
                },
            )
        }
    }
}

/** 顶部基础卡（曜石黑 + 金） */
@Composable
private fun HeroCard(d: PeriodicBillDetail, today: LocalDate) {
    val bill = d.bill
    val paid = d.installments.filter { it.paid }
    val unpaid = d.installments.filter { !it.paid }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF17161A))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BankLogo(
                bankName = bill.orgName ?: bill.name,
                glyph = (bill.orgName ?: bill.name).firstOrNull()?.toString() ?: "账",
                color = tabColorFor(bill.orgName),
                logoKey = bill.logoKey,
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    bill.orgName ?: bill.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF5F3EE),
                )
                Text(
                    if (bill.isLoan) "贷款总额 ${bill.loanTotalCents?.let { Money.format(it) } ?: "未填写"}"
                    else recurringRuleText(d),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFA3A1A8),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (bill.isLoan) {
            val paidSum = paid.mapNotNull { it.amountCents }.sum()
            val unpaidSum = unpaid.mapNotNull { it.amountCents }.sum()
            Row {
                HeroNum("已还金额", Money.format(paidSum), gold = true, modifier = Modifier.weight(1f))
                HeroNum("剩余待还", Money.format(unpaidSum), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            val total = d.installments.size
            val progress = if (total > 0) paid.size.toFloat() / total else 0f
            Box(
                Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)).background(Color(0xFF333338)),
            ) {
                Box(
                    Modifier.fillMaxWidth(progress).height(6.dp).clip(RoundedCornerShape(99.dp))
                        .background(AloCardTheme.colors.gold),
                )
            }
            Spacer(Modifier.height(6.dp))
            val next = unpaid.minByOrNull { it.dueDate }
            Text(
                "已还 ${paid.size}/$total 期" + (next?.let {
                    " · 下一期 ${it.dueDate.monthValue}/${it.dueDate.dayOfMonth} 还款 ${it.amountCents?.let { a -> Money.format(a) } ?: ""}"
                } ?: " · 已全部还清"),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFA3A1A8),
            )
        } else {
            val paidSum = paid.mapNotNull { it.amountCents }.sum()
            val current = unpaid.filter { it.billingDate == null || !it.billingDate.isAfter(today) }
                .minByOrNull { it.dueDate }
            Row {
                HeroNum(
                    "本期",
                    when {
                        bill.isArchived -> "已归档"
                        current == null -> "待出账"
                        current.amountCents == null -> "待录入"
                        else -> Money.format(current.amountCents!!)
                    },
                    gold = true,
                    modifier = Modifier.weight(1f),
                )
                HeroNum("累计已还", Money.format(paidSum), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            val nextBilling = bill.firstBillingDate?.let { first ->
                val idx = DateEngine.currentRecurringIndex(
                    first, bill.billingDayOfMonth ?: 1, bill.intervalMonths ?: 1, today,
                )
                DateEngine.recurringBillingDateAt(first, bill.billingDayOfMonth ?: 1, bill.intervalMonths ?: 1, idx + 1)
            }
            Text(
                if (bill.isArchived) "已归档"
                else nextBilling?.let { "下一期 ${it.monthValue}/${it.dayOfMonth} 出账" } ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFA3A1A8),
            )
        }
    }
}

@Composable
private fun HeroNum(label: String, value: String, gold: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFA3A1A8))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (gold) AloCardTheme.colors.gold else Color(0xFFF5F3EE),
        )
    }
}

private fun recurringRuleText(d: PeriodicBillDetail): String {
    val bill = d.bill
    val interval = bill.intervalMonths ?: 1
    val intervalText = if (interval == 1) "每月" else "每 ${interval} 个月"
    val dueText = when (bill.dueMode) {
        DateEngine.DUE_MODE_FIXED_DAY -> "每月 ${bill.dueDayOfMonth ?: 1} 日还款"
        else -> "出账后 ${bill.dueOffsetDays ?: 1} 天还款"
    }
    return "$intervalText ${bill.billingDayOfMonth ?: 1} 日出账 · $dueText"
}

/** 分期行 */
@Composable
private fun InstallmentRow(
    inst: Installment,
    today: LocalDate,
    onClick: () -> Unit,
) {
    val colors = AloCardTheme.colors
    val state = DateEngine.installmentState(inst.billingDate, inst.dueDate, inst.paid, today)
    val overdueDays = if (state == DateEngine.INSTALLMENT_OVERDUE) {
        ChronoUnit.DAYS.between(inst.dueDate, today).toInt()
    } else 0
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.paperRaised)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${inst.periodNo}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                "${inst.dueDate.monthValue}/${inst.dueDate.dayOfMonth} 还款",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                inst.billingDate?.let { "${it.monthValue}/${it.dayOfMonth} 出账" } ?: "出账日 —",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            inst.amountCents?.let { Money.format(it) } ?: "—",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(10.dp))
        val (bg, fg, text) = when (state) {
            DateEngine.INSTALLMENT_SETTLED -> Triple(colors.doneBg, colors.done, "已还清")
            DateEngine.INSTALLMENT_NOT_BILLED -> Triple(colors.pendingBg, colors.pending, "未出账")
            DateEngine.INSTALLMENT_OVERDUE -> Triple(colors.overdueBg, colors.overdue, "逾期 $overdueDays 天")
            else -> if (inst.amountCents == null) {
                Triple(colors.pendingBg, colors.pending, "待录入")
            } else {
                Triple(colors.dueBg, colors.due, "待还")
            }
        }
        Box(
            Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, color = fg)
        }
    }
}

/** 分期编辑弹窗（日期/金额；已还状态在标记弹窗中处理） */
@Composable
private fun InstallmentEditDialog(
    inst: Installment,
    onDismiss: () -> Unit,
    onSave: (billingDate: LocalDate?, dueDate: LocalDate, amountCents: Long?, paidAt: LocalDate?) -> Unit,
) {
    var billingText by remember { mutableStateOf(inst.billingDate?.toString() ?: "") }
    var dueText by remember { mutableStateOf(inst.dueDate.toString()) }
    var amountText by remember {
        mutableStateOf(inst.amountCents?.let { Money.format(it).removePrefix("¥").replace(",", "") } ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑第 ${inst.periodNo} 期") },
        text = {
            Column {
                FilledField(
                    value = dueText,
                    onValueChange = { dueText = it; error = null },
                    label = "还款日",
                    placeholder = "2026-02-03",
                )
                Spacer(Modifier.height(8.dp))
                FilledField(
                    value = billingText,
                    onValueChange = { billingText = it; error = null },
                    label = "出账日（可空）",
                    placeholder = "2026-01-15",
                )
                Spacer(Modifier.height(8.dp))
                FilledField(
                    value = amountText,
                    onValueChange = { amountText = it; error = null },
                    label = "金额（元）",
                    placeholder = "0.00",
                    numeric = true,
                )
                error?.let {
                    HintText(it, Modifier.padding(top = 6.dp), color = AloCardTheme.colors.overdue)
                }
            }
        },
        confirmButton = {
            Text(
                "保存",
                color = AloCardTheme.colors.goldText,
                modifier = Modifier
                    .clickable {
                        val due = runCatching { LocalDate.parse(dueText.trim()) }.getOrNull()
                        val billing = if (billingText.isBlank()) null
                        else runCatching { LocalDate.parse(billingText.trim()) }.getOrNull()
                        val cents = if (amountText.isBlank()) null else Money.parseToCents(amountText)
                        when {
                            due == null -> error = "还款日格式应为 YYYY-MM-DD"
                            billingText.isNotBlank() && billing == null -> error = "出账日格式应为 YYYY-MM-DD"
                            amountText.isNotBlank() && (cents == null || cents <= 0) -> error = "金额需大于 0"
                            else -> onSave(billing, due, cents, inst.paidAt)
                        }
                    }
                    .padding(8.dp),
            )
        },
        dismissButton = {
            Text(
                "取消",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { onDismiss() }.padding(8.dp),
            )
        },
    )
}
