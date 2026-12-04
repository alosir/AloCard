package com.alosir.card.ui.screen.periodic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.model.AMOUNT_MODE_FIXED
import com.alosir.card.ui.common.ActionRow
import com.alosir.card.ui.common.BillingDayPicker
import com.alosir.card.ui.common.FilledField
import com.alosir.card.ui.common.HintText
import com.alosir.card.ui.common.PageScaffold
import com.alosir.card.ui.common.Section
import com.alosir.card.ui.common.SectionTitle
import com.alosir.card.ui.common.Stepper
import com.alosir.card.ui.theme.AloCardTheme

/**
 * 添加/编辑周期账单（通用周期账：房租、水电等）。
 * 出账日周期（每月 / 每 N 个月 1–36）+ 平铺日期（与信用卡账单日一致）；
 * 还款日沿用信用卡二选一（按出账日推后 N 天 / 每月固定日）。
 */
@Composable
fun RecurringFormScreen(
    billId: Long,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onPickIcon: () -> Unit = {},
    viewModel: RecurringFormViewModel = hiltViewModel(),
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

    PageScaffold(
        title = if (ui.isEditing) "编辑周期账单" else "添加周期账单",
        onBack = onBack,
        bottomBar = {
            ActionRow(
                cancelText = "取消",
                onCancel = onBack,
                confirmText = "保存",
                onConfirm = viewModel::save,
                confirmEnabled = !ui.saving && ui.nameError == null &&
                    ui.billingDayError == null && ui.dueError == null && ui.amountError == null,
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp),
        ) {
            Section {
                SectionTitle("名称")
                FilledField(
                    value = ui.name,
                    onValueChange = viewModel::onNameChange,
                    label = "账单名称",
                    placeholder = "如「房租」「水费」",
                    isError = ui.nameError != null,
                    supportingText = ui.nameError,
                )
                Spacer(Modifier.height(10.dp))
                FilledField(
                    value = ui.orgName,
                    onValueChange = viewModel::onOrgChange,
                    label = "机构（选填）",
                    placeholder = "如「自如」「供电公司」",
                    supportingText = "输入银行名称自动识别图标；也可点右侧图标自定义。",
                    trailingIcon = {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clickable(onClick = onPickIcon),
                        ) {
                            com.alosir.card.ui.components.GroupLogo(
                                bankName = ui.orgName,
                                logoKey = ui.logoKey,
                                glyph = "构",
                                color = androidx.compose.ui.graphics.Color.Transparent,
                                size = 28.dp,
                            )
                        }
                    },
                )
            }
            Section {
                SectionTitle("出账日")
                FieldLabel("出账日周期")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormChoiceChip(
                        selected = ui.intervalMonths == 1,
                        text = "每月",
                        onClick = { viewModel.onIntervalChange(1) },
                    )
                    FormChoiceChip(
                        selected = ui.intervalMonths > 1,
                        text = if (ui.intervalMonths > 1) "每 ${ui.intervalMonths} 个月" else "每 N 个月",
                        onClick = { viewModel.onIntervalChange(2) },
                    )
                }
                if (ui.intervalMonths > 1) {
                    Spacer(Modifier.height(8.dp))
                    Stepper(value = ui.intervalMonths, onChange = viewModel::onIntervalChange, min = 1, max = 36)
                }
                Spacer(Modifier.height(12.dp))
                FieldLabel("出账日（点选，周期内第几日）")
                Spacer(Modifier.height(8.dp))
                BillingDayPicker(
                    selected = ui.billingDay,
                    onSelect = viewModel::onBillingDayChange,
                )
                if ((ui.billingDay ?: 0) >= 29) {
                    HintText("无此日期的取月末最后一天", Modifier.padding(top = 6.dp))
                }
                if (ui.billingDayError != null) {
                    HintText(ui.billingDayError!!, Modifier.padding(top = 6.dp), color = AloCardTheme.colors.overdue)
                }
            }
            Section {
                SectionTitle("还款日")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormChoiceChip(
                        selected = ui.dueMode == DateEngine.DUE_MODE_OFFSET,
                        text = "按出账日推后",
                        onClick = { viewModel.onDueModeChange(DateEngine.DUE_MODE_OFFSET) },
                    )
                    FormChoiceChip(
                        selected = ui.dueMode == DateEngine.DUE_MODE_FIXED_DAY,
                        text = "每月固定",
                        onClick = { viewModel.onDueModeChange(DateEngine.DUE_MODE_FIXED_DAY) },
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (ui.dueMode == DateEngine.DUE_MODE_OFFSET) {
                    Stepper(value = ui.dueOffsetDays, onChange = viewModel::onDueOffsetChange, min = 1, max = 60)
                } else {
                    BillingDayPicker(
                        selected = ui.fixedDayText.trim().toIntOrNull(),
                        onSelect = { viewModel.onFixedDayChange(it.toString()) },
                    )
                    if ((ui.fixedDayText.trim().toIntOrNull() ?: 0) >= 29) {
                        HintText("无此日期的取月末最后一天", Modifier.padding(top = 6.dp))
                    }
                    ui.dueError?.let {
                        HintText(it, Modifier.padding(top = 6.dp), color = AloCardTheme.colors.overdue)
                    } ?: HintText("还款日固定，不再换算为推后天数。", Modifier.padding(top = 6.dp))
                }
            }
            Section {
                SectionTitle("金额")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormChoiceChip(
                        selected = ui.amountMode == AMOUNT_MODE_FIXED,
                        text = "固定金额",
                        onClick = { viewModel.onAmountModeChange(AMOUNT_MODE_FIXED) },
                    )
                    FormChoiceChip(
                        selected = ui.amountMode != AMOUNT_MODE_FIXED,
                        text = "每期手填",
                        onClick = { viewModel.onAmountModeChange("manual") },
                    )
                }
                if (ui.amountMode == AMOUNT_MODE_FIXED) {
                    Spacer(Modifier.height(10.dp))
                    FilledField(
                        value = ui.fixedAmountText,
                        onValueChange = viewModel::onFixedAmountChange,
                        label = "每期金额",
                        placeholder = "0.00",
                        numeric = true,
                        isError = ui.amountError != null,
                        supportingText = ui.amountError ?: "每期自动带出该金额；0 元期自动已结清。",
                    )
                } else {
                    HintText("出账后进入「待录入」，像水电费一样每期手工填写。", Modifier.padding(top = 8.dp))
                }
            }
            Section {
                SectionTitle("期限")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FormChoiceChip(
                        selected = ui.termCount == 0,
                        text = "无限期",
                        onClick = { viewModel.onTermCountChange(0) },
                    )
                    FormChoiceChip(
                        selected = ui.termCount > 0,
                        text = if (ui.termCount > 0) "共 ${ui.termCount} 期" else "共 N 期",
                        onClick = { viewModel.onTermCountChange(12) },
                    )
                }
                if (ui.termCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Stepper(value = ui.termCount, onChange = viewModel::onTermCountChange, min = 1, max = 360)
                } else {
                    HintText("无限期可随时在详情页「结束账单」。", Modifier.padding(top = 8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** 与 GroupFormScreen 的 ChoiceChip 同款（纸感二选一） */
@Composable
private fun FormChoiceChip(selected: Boolean, text: String, onClick: () -> Unit) {
    val colors = AloCardTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.goldSoft else colors.paperSunken)
            .border(
                1.dp,
                if (selected) colors.gold.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
