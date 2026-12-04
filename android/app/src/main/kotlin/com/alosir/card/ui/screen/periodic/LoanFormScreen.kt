package com.alosir.card.ui.screen.periodic

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alosir.card.domain.IMPORT_PLAN_PROMPT
import com.alosir.card.domain.util.Money
import com.alosir.card.ui.common.ActionRow
import com.alosir.card.ui.common.FilledField
import com.alosir.card.ui.common.FilledButton
import com.alosir.card.ui.common.HintText
import com.alosir.card.ui.common.PageScaffold
import com.alosir.card.ui.common.Section
import com.alosir.card.ui.common.SectionTitle
import com.alosir.card.ui.common.TonalButton
import com.alosir.card.ui.theme.AloCardTheme

/**
 * 添加/编辑贷款账单。
 * 新建两步：① 基础信息 ② 还款计划（逐条录入 或 批量导入 → 确认页）。
 * 编辑只改基础信息（名称/机构/总额/期数）；分期在详情页逐期管理。
 */
@Composable
fun LoanFormScreen(
    billId: Long,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onPickIcon: () -> Unit = {},
    viewModel: LoanFormViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()

    LaunchedEffect(com.alosir.card.ui.screen.icons.IconSelectionBus.selectedLogoKey) {
        val key = com.alosir.card.ui.screen.icons.IconSelectionBus.selectedLogoKey
        if (key != null) {
            viewModel.onLogoSelected(key)
            com.alosir.card.ui.screen.icons.IconSelectionBus.selectedLogoKey = null
        }
    }
    LaunchedEffect(billId) { if (billId > 0) viewModel.load(billId) }
    LaunchedEffect(ui.saved) { if (ui.saved) onSaved() }

    val title = when {
        ui.isEditing -> "编辑贷款账单"
        ui.step == LoanStep.BASE -> "添加贷款账单"
        ui.step == LoanStep.PLAN -> "逐条录入还款计划"
        ui.step == LoanStep.IMPORT -> "批量导入还款计划"
        else -> "确认导入"
    }

    PageScaffold(
        title = title,
        onBack = {
            when (ui.step) {
                LoanStep.PLAN, LoanStep.IMPORT -> viewModel.backToBase()
                LoanStep.CONFIRM -> viewModel.goImport()
                LoanStep.BASE -> onBack()
            }
        },
        bottomBar = {
            when (ui.step) {
                LoanStep.BASE -> if (ui.isEditing) {
                    ActionRow(
                        cancelText = "取消", onCancel = onBack,
                        confirmText = "保存修改", onConfirm = viewModel::save,
                        confirmEnabled = !ui.saving,
                    )
                }
                LoanStep.PLAN -> ActionRow(
                    cancelText = "上一步", onCancel = viewModel::backToBase,
                    confirmText = "保存", onConfirm = viewModel::save,
                    confirmEnabled = !ui.saving,
                )
                LoanStep.CONFIRM -> {
                    val active = ui.confirmRows.count { !it.skipped }
                    val skipped = ui.confirmRows.count { it.skipped }
                    ActionRow(
                        cancelText = "上一步", onCancel = viewModel::goImport,
                        confirmText = "导入 $active 期" + if (skipped > 0) "（跳过 $skipped 行）" else "",
                        onConfirm = viewModel::save,
                        confirmEnabled = !ui.saving && active > 0,
                    )
                }
                LoanStep.IMPORT -> {}
            }
        },
    ) {
        when (ui.step) {
            LoanStep.BASE -> LoanBaseStep(ui, viewModel, onPickIcon)
            LoanStep.PLAN -> LoanPlanStep(ui, viewModel)
            LoanStep.IMPORT -> LoanImportStep(ui, viewModel)
            LoanStep.CONFIRM -> LoanConfirmStep(ui, viewModel)
        }
    }
}

// ---------- 第一步：基础信息 ----------

@Composable
private fun LoanBaseStep(ui: LoanFormUiState, viewModel: LoanFormViewModel, onPickIcon: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        Section {
            SectionTitle("贷款")
            FilledField(
                value = ui.name,
                onValueChange = viewModel::onNameChange,
                label = "贷款名称",
                placeholder = "如「房贷」「车贷」",
                isError = ui.nameError != null,
                supportingText = ui.nameError,
            )
            Spacer(Modifier.height(10.dp))
            FilledField(
                value = ui.orgName,
                onValueChange = viewModel::onOrgChange,
                label = "机构（选填）",
                placeholder = "如「招商银行」",
                supportingText = "输入银行名称自动识别图标；也可点右侧图标自定义。",
                trailingIcon = {
                    Box(Modifier.size(28.dp).clickable(onClick = onPickIcon)) {
                        com.alosir.card.ui.components.GroupLogo(
                            bankName = ui.orgName,
                            logoKey = ui.logoKey,
                            glyph = "贷",
                            color = androidx.compose.ui.graphics.Color.Transparent,
                            size = 28.dp,
                        )
                    }
                },
            )
        }
        Section {
            SectionTitle("总额与期数")
            FilledField(
                value = ui.loanTotalText,
                onValueChange = viewModel::onTotalChange,
                label = "贷款总额（本金 + 利息，元）",
                placeholder = "0.00",
                numeric = true,
                isError = ui.totalError != null,
                supportingText = ui.totalError ?: "用于与各期金额合计对账，不影响每期计划。",
            )
            Spacer(Modifier.height(10.dp))
            FilledField(
                value = ui.periodCountText,
                onValueChange = viewModel::onCountChange,
                label = "期数",
                placeholder = "如 360",
                numeric = true,
                isError = ui.countError != null,
                supportingText = ui.countError,
            )
        }
        if (!ui.isEditing) {
            Section {
                SectionTitle("还款计划")
                FilledButton(text = "逐条录入", onClick = viewModel::goPlan)
                Spacer(Modifier.height(10.dp))
                TonalButton(text = "批量导入（AI 识别截图）", onClick = viewModel::goImport)
                HintText("已有还款计划截图？用「批量导入」一键识别", Modifier.padding(top = 8.dp))
            }
        } else {
            HintText(
                "期数减少时仅删除未出账的分期；已出账与已还的期不变。分期明细在详情页逐期管理。",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ---------- 第二步 A：逐条录入 ----------

@Composable
private fun LoanPlanStep(ui: LoanFormUiState, viewModel: LoanFormViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        Section {
            SectionTitle("还款计划（共 ${ui.periodCountText} 期，已录入 ${ui.planRows.size} 行）")
            ui.planRows.forEachIndexed { index, row ->
                PlanRowEditor(
                    row = row,
                    onChange = { viewModel.onPlanRowChange(index, it) },
                    onRemove = if (ui.planRows.size > 1) ({ viewModel.removePlanRow(index) }) else null,
                )
                Spacer(Modifier.height(10.dp))
            }
            TonalButton(text = "＋ 添加一行", onClick = viewModel::addPlanRow)
            ui.planError?.let {
                HintText(it, Modifier.padding(top = 8.dp), color = AloCardTheme.colors.overdue)
            }
            HintText("出账日可留空；金额需大于 0。日期格式 YYYY-MM-DD。", Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PlanRowEditor(row: PlanRow, onChange: (PlanRow) -> Unit, onRemove: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AloCardTheme.colors.paperSunken)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "第 ${row.periodNo} 期",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = AloCardTheme.colors.goldText,
            )
            Spacer(Modifier.weight(1f))
            if (onRemove != null) {
                Text(
                    "删除",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onRemove).padding(4.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                FilledField(
                    value = row.dueText,
                    onValueChange = { onChange(row.copy(dueText = it)) },
                    label = "还款日",
                    placeholder = "2026-02-03",
                )
            }
            Box(Modifier.weight(1f)) {
                FilledField(
                    value = row.billingText,
                    onValueChange = { onChange(row.copy(billingText = it)) },
                    label = "出账日（可空）",
                    placeholder = "2026-01-15",
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        FilledField(
            value = row.amountText,
            onValueChange = { onChange(row.copy(amountText = it)) },
            label = "金额（元）",
            placeholder = "0.00",
            numeric = true,
        )
    }
}

// ---------- 第二步 B：批量导入 ----------

@Composable
private fun LoanImportStep(ui: LoanFormUiState, viewModel: LoanFormViewModel) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        Section {
            SectionTitle("第一步：复制识别指令")
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(androidx.compose.ui.graphics.Color(0xFF232327))
                    .padding(12.dp),
            ) {
                Text(
                    IMPORT_PLAN_PROMPT.take(120) + "……",
                    style = MaterialTheme.typography.labelSmall,
                    color = androidx.compose.ui.graphics.Color(0xFFE8E6E1),
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 16.sp,
                )
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AloCardTheme.colors.gold)
                        .clickable {
                            clipboard.setText(AnnotatedString(IMPORT_PLAN_PROMPT))
                            Toast.makeText(context, "已复制，去 AI 工具粘贴并附上截图", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        "复制",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = AloCardTheme.colors.onGold,
                    )
                }
            }
            HintText(
                "把指令和还款计划截图一起发给你常用的 AI（豆包 / Kimi / DeepSeek 等）。它会先反问你几个问题（比如某个日期是出账日还是还款日、缺失期的金额），请如实回答；它确认无误后会输出最终 JSON。",
                Modifier.padding(top = 8.dp),
            )
        }
        Section {
            SectionTitle("第二步：粘贴 AI 最终输出的 JSON")
            Column {
                Text(
                    "AI 输出",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                androidx.compose.material3.OutlinedTextField(
                    value = ui.pasteText,
                    onValueChange = viewModel::onPasteChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            "长按粘贴 AI 最后一轮输出的 JSON（也兼容多行文本：还款日,金额）",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    minLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    colors = androidx.compose.material3.TextFieldDefaults.colors(
                        focusedContainerColor = AloCardTheme.colors.paperSunken,
                        unfocusedContainerColor = AloCardTheme.colors.paperSunken,
                        focusedIndicatorColor = AloCardTheme.colors.gold,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        errorIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                )
            }
            if (ui.parseFailed) {
                HintText("没有识别到有效内容，请检查是否完整粘贴", Modifier.padding(top = 6.dp), color = AloCardTheme.colors.overdue)
            }
            Spacer(Modifier.height(10.dp))
            FilledButton(text = "解析", onClick = viewModel::parse, enabled = ui.pasteText.isNotBlank())
            HintText("识别全程在本机完成，不会上传任何内容", Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ---------- 确认页 ----------

@Composable
private fun LoanConfirmStep(ui: LoanFormUiState, viewModel: LoanFormViewModel) {
    var editingIndex by remember { mutableStateOf(-1) }
    val active = ui.confirmRows.filter { !it.skipped }
    val totalCents = active.mapNotNull { Money.parseToCents(it.amountText) }.sum()
    val loanTotal = Money.parseToCents(ui.loanTotalText)
    val activePeriods = active.mapNotNull { it.periodNo }.toSet()
    val missing = if (activePeriods.size >= 2) {
        ((activePeriods.min() + 1) until activePeriods.max()).filter { it !in activePeriods }
    } else emptyList()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        Section {
            SectionTitle("共解析出 ${ui.confirmRows.size} 期，请核对后导入。点任意一行可修改。")
            if (ui.singleDateOnly) {
                ReconBanner("截图中每期只有一个日期，已全部作为「还款日」导入；若它实际是出账日，请逐行修改。出账日可导入后补充。")
            }
            if (missing.isNotEmpty()) {
                ReconBanner("期数不连续：缺第 ${missing.joinToString("、")} 期。可导入后在详情页手动补录。")
            }
            ui.confirmRows.forEachIndexed { index, row ->
                ConfirmRowItem(
                    row = row,
                    onClick = { if (!row.skipped) editingIndex = index },
                    onToggleSkip = { viewModel.toggleSkip(index) },
                )
                Spacer(Modifier.height(6.dp))
            }
            // 对账条
            if (loanTotal != null && loanTotal > 0) {
                val diff = totalCents - loanTotal
                if (diff == 0L) {
                    ReconBanner("各期合计与贷款总额一致 ✓", ok = true)
                } else {
                    ReconBanner(
                        "各期合计 ${Money.format(totalCents)}，与贷款总额 ${Money.format(loanTotal)} 相差 " +
                            "${Money.format(kotlin.math.abs(diff))}。可导入后逐期调整，不阻止导入。"
                    )
                }
            } else {
                ReconBanner("各期合计 ${Money.format(totalCents)}（未填贷款总额，无法对账）", ok = true)
            }
            ui.planError?.let {
                HintText(it, Modifier.padding(top = 6.dp), color = AloCardTheme.colors.overdue)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (editingIndex >= 0 && editingIndex < ui.confirmRows.size) {
        val row = ui.confirmRows[editingIndex]
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editingIndex = -1 },
            title = { Text("修改第 ${row.periodNo ?: (editingIndex + 1)} 期") },
            text = {
                Column {
                    FilledField(
                        value = row.dueText,
                        onValueChange = { viewModel.onConfirmRowChange(editingIndex, row.copy(dueText = it)) },
                        label = "还款日",
                        placeholder = "2026-02-03",
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledField(
                        value = row.billingText,
                        onValueChange = { viewModel.onConfirmRowChange(editingIndex, row.copy(billingText = it)) },
                        label = "出账日（可空）",
                        placeholder = "2026-01-15",
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledField(
                        value = row.amountText,
                        onValueChange = { viewModel.onConfirmRowChange(editingIndex, row.copy(amountText = it)) },
                        label = "金额（元）",
                        placeholder = "0.00",
                        numeric = true,
                    )
                }
            },
            confirmButton = {
                Text(
                    "完成",
                    color = AloCardTheme.colors.goldText,
                    modifier = Modifier.clickable { editingIndex = -1 }.padding(8.dp),
                )
            },
        )
    }
}

@Composable
private fun ConfirmRowItem(row: ConfirmRow, onClick: () -> Unit, onToggleSkip: () -> Unit) {
    val colors = AloCardTheme.colors
    val hasError = row.error != null
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (row.skipped) 0.45f else 1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (hasError && !row.skipped) colors.overdueBg else colors.paperSunken)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.periodNo?.toString() ?: "—",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(30.dp),
        )
        Column(Modifier.weight(1f)) {
            if (hasError && !row.skipped) {
                Text(row.error!!, style = MaterialTheme.typography.labelSmall, color = colors.overdue)
            } else {
                Text(
                    "${row.dueText} 还款 · " + if (row.billingText.isBlank()) "出账日 —" else "${row.billingText} 出",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            row.amountText.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (row.skipped) "已跳过" else "跳过",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(onClick = onToggleSkip).padding(4.dp),
        )
    }
}

@Composable
private fun ReconBanner(text: String, ok: Boolean = false) {
    val colors = AloCardTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (ok) colors.doneBg else colors.dueBg)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) colors.done else colors.due,
        )
    }
}
