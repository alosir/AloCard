package com.alosir.card.sub.work

import android.content.Context
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.repository.BillingGroupRepository
import com.alosir.card.domain.repository.PeriodicBillRepository
import com.alosir.card.domain.util.DateProvider
import com.alosir.card.domain.util.Money
import com.alosir.card.sub.notification.AppNotifier
import com.alosir.card.widget.GracePeriodWidgetReceiver
import com.alosir.card.widget.WidgetRow
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 每日信息位刷新（PRD F7.5 / ADR-0012）：
 * 同一份「今日免息期排序」数据，小组件按尺寸展示，常驻通知展示前 3 行，
 * 保证两个被动信息位口径一致。
 *
 * 刷新时机：每日 00:05（DailyRefreshWorker）+ 每次 App 打开/回前台。
 */
@Singleton
class DailySurfacesRefresher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val billingGroups: BillingGroupRepository,
    private val periodicBills: PeriodicBillRepository,
    private val notifier: AppNotifier,
    private val icons: com.alosir.card.data.icon.IconRepository,
) {

    suspend fun refresh() {
        val groups = billingGroups.observeGroupsWithCards().first()
        val today = DateProvider.today()

        // 全部可用组按今日免息期降序；实际展示数量由每个组件的尺寸决定
        val ranked = groups
            .filter { it.hasCompleteSchedule }
            .map { group ->
                group to DateEngine.gracePeriod(group, today)
            }
            .filter { it.second != null }
            .sortedByDescending { it.second }

        GracePeriodWidgetReceiver.render(
            context,
            ranked.map { (group, days) -> WidgetRow(bankName = group.name, days = days) },
        )

        // 每组一行；总额、笔数保留全部已录入且未还清账单的口径
        data class DueEntry(
            val dueDays: Int,
            val outstandingCents: Long,
            val groupId: Long,
            val bankName: String,
            val logoKey: String?,
            val customLogoPath: String?,
        )
        val dueEntries = groups.mapNotNull { group ->
            if (!group.hasCompleteSchedule) return@mapNotNull null
            val dueDays = DateEngine.daysUntilDue(group, today) ?: return@mapNotNull null
            val outstanding = group.currentBill?.outstandingCents ?: return@mapNotNull null
            if (outstanding <= 0L) return@mapNotNull null
            val customPath = group.logoKey?.takeIf { it.startsWith("custom:") }?.let {
                icons.getIcon(it.removePrefix("custom:"))?.croppedPath
            }
            DueEntry(dueDays, outstanding, group.id, group.name, group.logoKey, customPath)
        }
        // 周期账：每个进行中账单取最近一个未还期（金额已知），与信用卡按同一口径混排（Q19）
        data class PeriodicDueEntry(
            val dueDays: Int,
            val amountCents: Long,
            val billId: Long,
            val name: String,
            val periodNo: Int,
            val orgName: String?,
            val logoKey: String?,
            val customLogoPath: String?,
        )
        val periodicDetails = periodicBills.observeList().first()
        val periodicEntries = periodicDetails.mapNotNull { d ->
            if (d.bill.isArchived) return@mapNotNull null
            val next = d.installments.filter { !it.paid && it.amountCents != null }
                .minByOrNull { it.dueDate } ?: return@mapNotNull null
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, next.dueDate).toInt()
            val customPath = d.bill.logoKey?.takeIf { it.startsWith("custom:") }?.let {
                icons.getIcon(it.removePrefix("custom:"))?.croppedPath
            }
            PeriodicDueEntry(
                dueDays = days,
                amountCents = next.amountCents!!,
                billId = d.bill.id,
                name = d.bill.name,
                periodNo = next.periodNo,
                orgName = d.bill.orgName,
                logoKey = d.bill.logoKey,
                customLogoPath = customPath,
            )
        }

        fun dueLabel(days: Int) = when {
            days < 0 -> "逾期"
            days == 0 -> "今天"
            days == 1 -> "明天"
            days == 2 -> "后天"
            else -> "${days}天后"
        }

        val dueRows = (
            dueEntries.map { entry ->
                Triple(entry.dueDays, entry.outstandingCents,
                    com.alosir.card.widget.DueWidgetRow(
                        bankName = entry.bankName,
                        logoKey = entry.logoKey,
                        customLogoPath = entry.customLogoPath,
                        label = "${entry.bankName} · ${dueLabel(entry.dueDays)}",
                        amountCents = entry.outstandingCents,
                        groupId = entry.groupId,
                    ))
            } + periodicEntries.map { entry ->
                Triple(entry.dueDays, entry.amountCents,
                    com.alosir.card.widget.DueWidgetRow(
                        bankName = entry.orgName ?: entry.name,
                        logoKey = entry.logoKey,
                        customLogoPath = entry.customLogoPath,
                        label = "${entry.name} · 第${entry.periodNo}期 · ${dueLabel(entry.dueDays)}",
                        amountCents = entry.amountCents,
                        groupId = -1L,
                        periodicBillId = entry.billId,
                    ))
            }
            )
            .sortedWith(compareBy({ if (it.first < 0) 0 else 1 }, { it.first }))
            .map { it.third }
        com.alosir.card.widget.DueBillsWidgetReceiver.render(
            context,
            dueRows,
            dueEntries.sumOf { it.outstandingCents } + periodicEntries.sumOf { it.amountCents },
        )

        // 2. 常驻通知：有临近到期 → 还款提醒内容；否则 → 免息期建议（DESIGN.md 5.9）
        val dueLines = groups.mapNotNull { group ->
            if (!group.hasCompleteSchedule) return@mapNotNull null
            val dueDays = DateEngine.daysUntilDue(group, today) ?: return@mapNotNull null
            val bill = group.currentBill ?: return@mapNotNull null
            val settled = bill.billAmountCents != null && bill.paidAmountCents >= bill.billAmountCents
            if (settled || dueDays > 0) return@mapNotNull null
            val dueText = if (dueDays == 0) "今天还款" else "已逾期 ${-dueDays} 天"
            val outstanding = bill.billAmountCents?.let {
                Money.format((it - bill.paidAmountCents).coerceAtLeast(0L))
            } ?: "金额待录入"
            "${group.name} · $dueText · 待还 $outstanding"
        }

        val periodicDueLines = periodicDetails.mapNotNull { d ->
            if (d.bill.isArchived) return@mapNotNull null
            val next = d.installments.filter { !it.paid && it.amountCents != null }
                .minByOrNull { it.dueDate } ?: return@mapNotNull null
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, next.dueDate).toInt()
            if (days > 0) return@mapNotNull null
            val dueText = if (days == 0) "今天还款" else "已逾期 ${-days} 天"
            "${d.bill.name} · 第 ${next.periodNo} 期 · $dueText · 待还 ${Money.format(next.amountCents!!)}"
        }
        val allDueLines = dueLines + periodicDueLines

        if (allDueLines.isNotEmpty()) {
            notifier.updatePersistentNotification(AppNotifier.PersistentContent.DueAlerts(allDueLines))
        } else {
            val weekday = "一二三四五六日"
            val todayLabel = "${today.monthValue}/${today.dayOfMonth} 周${weekday[today.dayOfWeek.value - 1]}"
            notifier.updatePersistentNotification(
                AppNotifier.PersistentContent.TopGrace(
                    todayLabel = todayLabel,
                    lines = ranked.take(3).map { (group, days) -> "${group.name} 免息 ${days} 天" },
                )
            )
        }
    }
}
