package com.alosir.card.data.repository

import com.alosir.card.data.local.dao.PeriodicBillDao
import com.alosir.card.data.local.entity.PeriodicBillEntity
import com.alosir.card.data.local.entity.PeriodicBillInstallmentEntity
import com.alosir.card.domain.DateEngine
import com.alosir.card.domain.InstallmentPlan
import com.alosir.card.domain.model.AMOUNT_MODE_FIXED
import com.alosir.card.domain.model.Installment
import com.alosir.card.domain.model.NewInstallment
import com.alosir.card.domain.model.PERIODIC_TYPE_LOAN
import com.alosir.card.domain.model.PERIODIC_TYPE_RECURRING
import com.alosir.card.domain.model.PeriodicBill
import com.alosir.card.domain.model.PeriodicBillDetail
import com.alosir.card.domain.repository.PeriodicBillRepository
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * 周期账仓库实现。
 * 分期的「未出账」判定统一走 [DateEngine.installmentState] / [DateEngine.isBillEntryOpen]，
 * 与信用卡「账单日次日才出账」同一语义。
 */
@Singleton
class PeriodicBillRepositoryImpl @Inject constructor(
    private val dao: PeriodicBillDao,
) : PeriodicBillRepository {

    // ---------- 读取 ----------

    override fun observeList(): Flow<List<PeriodicBillDetail>> =
        combine(dao.observeAll(), dao.observeAllInstallments()) { bills, allInst ->
            val byBill = allInst.groupBy { it.periodicBillId }
            bills.map { bill ->
                PeriodicBillDetail(toModel(bill), (byBill[bill.id] ?: emptyList()).map(::toModel))
            }
        }

    override fun observeDetail(billId: Long): Flow<PeriodicBillDetail?> =
        combine(dao.observeById(billId), dao.observeInstallments(billId)) { bill, inst ->
            bill?.let { PeriodicBillDetail(toModel(it), inst.map(::toModel)) }
        }

    // ---------- 创建 ----------

    override suspend fun createLoan(
        name: String,
        orgName: String?,
        logoKey: String?,
        loanTotalCents: Long?,
        periodCount: Int,
        rows: List<NewInstallment>,
    ): Long {
        val now = System.currentTimeMillis()
        val billId = dao.insert(
            PeriodicBillEntity(
                type = PERIODIC_TYPE_LOAN,
                name = name,
                orgName = orgName,
                logoKey = logoKey,
                loanTotalCents = loanTotalCents,
                periodCount = periodCount,
                createdAt = now,
                updatedAt = now,
            )
        )
        dao.insertInstallments(
            rows.mapIndexed { i, row ->
                PeriodicBillInstallmentEntity(
                    periodicBillId = billId,
                    periodNo = row.periodNo ?: (i + 1),
                    billingDate = row.billingDate?.toEpochDay(),
                    dueDate = row.dueDate.toEpochDay(),
                    amountCents = row.amountCents,
                    createdAt = now,
                    updatedAt = now,
                )
            }
        )
        return billId
    }

    override suspend fun createRecurring(
        name: String,
        orgName: String?,
        logoKey: String?,
        intervalMonths: Int,
        billingDayOfMonth: Int,
        dueMode: String,
        dueOffsetDays: Int?,
        dueDayOfMonth: Int?,
        amountMode: String,
        fixedAmountCents: Long?,
        termCount: Int?,
    ): Long {
        val now = System.currentTimeMillis()
        val first = DateEngine.firstRecurringBillingDate(billingDayOfMonth, intervalMonths, LocalDate.now())
        val billId = dao.insert(
            PeriodicBillEntity(
                type = PERIODIC_TYPE_RECURRING,
                name = name,
                orgName = orgName,
                logoKey = logoKey,
                intervalMonths = intervalMonths,
                billingDayOfMonth = billingDayOfMonth,
                firstBillingDate = first.toEpochDay(),
                dueMode = dueMode,
                dueOffsetDays = dueOffsetDays,
                dueDayOfMonth = dueDayOfMonth,
                amountMode = amountMode,
                fixedAmountCents = fixedAmountCents,
                termCount = termCount,
                createdAt = now,
                updatedAt = now,
            )
        )
        syncRecurringPeriods()
        return billId
    }

    // ---------- 编辑 ----------

    override suspend fun updateLoanBase(
        billId: Long,
        name: String,
        orgName: String?,
        logoKey: String?,
        loanTotalCents: Long?,
        periodCount: Int,
    ) {
        val bill = dao.getById(billId) ?: return
        dao.update(
            bill.copy(
                name = name,
                orgName = orgName,
                logoKey = logoKey,
                loanTotalCents = loanTotalCents,
                periodCount = periodCount,
                updatedAt = System.currentTimeMillis(),
            )
        )
        // 期数减少：删除超出期数的「未出账且未还」分期
        val today = LocalDate.now()
        val overflow = dao.getInstallments(billId).filter {
            it.periodNo > periodCount && it.paidAt == null && isUnbilled(it, today)
        }
        if (overflow.isNotEmpty()) {
            dao.deleteInstallments(billId, overflow.map { it.id })
        }
    }

    override suspend fun updateRecurringBase(
        billId: Long,
        name: String,
        orgName: String?,
        logoKey: String?,
        intervalMonths: Int,
        billingDayOfMonth: Int,
        dueMode: String,
        dueOffsetDays: Int?,
        dueDayOfMonth: Int?,
        amountMode: String,
        fixedAmountCents: Long?,
        termCount: Int?,
    ) {
        val bill = dao.getById(billId) ?: return
        val today = LocalDate.now()
        // 未出账未还期按新规则重排；已出账与已还期不动
        val stale = dao.getInstallments(billId).filter { it.paidAt == null && isUnbilled(it, today) }
        if (stale.isNotEmpty()) {
            dao.deleteInstallments(billId, stale.map { it.id })
        }
        val first = DateEngine.firstRecurringBillingDate(billingDayOfMonth, intervalMonths, today)
        dao.update(
            bill.copy(
                name = name,
                orgName = orgName,
                logoKey = logoKey,
                intervalMonths = intervalMonths,
                billingDayOfMonth = billingDayOfMonth,
                firstBillingDate = first.toEpochDay(),
                dueMode = dueMode,
                dueOffsetDays = dueOffsetDays,
                dueDayOfMonth = dueDayOfMonth,
                amountMode = amountMode,
                fixedAmountCents = fixedAmountCents,
                termCount = termCount,
                updatedAt = System.currentTimeMillis(),
            )
        )
        syncRecurringPeriods(today)
    }

    override suspend fun replaceUnbilledInstallments(billId: Long, rows: List<NewInstallment>) {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val existing = dao.getInstallments(billId)
        val unbilled = existing.filter { it.paidAt == null && isUnbilled(it, today) }
        if (unbilled.isNotEmpty()) {
            dao.deleteInstallments(billId, unbilled.map { it.id })
        }
        val keptMax = (existing - unbilled.toSet()).map { it.periodNo }.maxOrNull() ?: 0
        dao.insertInstallments(
            rows.mapIndexed { i, row ->
                PeriodicBillInstallmentEntity(
                    periodicBillId = billId,
                    periodNo = row.periodNo ?: (keptMax + i + 1),
                    billingDate = row.billingDate?.toEpochDay(),
                    dueDate = row.dueDate.toEpochDay(),
                    amountCents = row.amountCents,
                    createdAt = now,
                    updatedAt = now,
                )
            }
        )
        refreshSettledAt(billId)
    }

    override suspend fun addInstallment(billId: Long, row: NewInstallment) {
        val now = System.currentTimeMillis()
        val periodNo = row.periodNo
            ?: ((dao.getInstallments(billId).map { it.periodNo }.maxOrNull() ?: 0) + 1)
        dao.insertInstallmentIgnore(
            PeriodicBillInstallmentEntity(
                periodicBillId = billId,
                periodNo = periodNo,
                billingDate = row.billingDate?.toEpochDay(),
                dueDate = row.dueDate.toEpochDay(),
                amountCents = row.amountCents,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    override suspend fun updateInstallment(
        installmentId: Long,
        billingDate: LocalDate?,
        dueDate: LocalDate,
        amountCents: Long?,
        paidAt: LocalDate?,
    ) {
        val billId = findBillIdOfInstallment(installmentId) ?: return
        val item = dao.getInstallments(billId).firstOrNull { it.id == installmentId } ?: return
        dao.updateInstallment(
            item.copy(
                billingDate = billingDate?.toEpochDay(),
                dueDate = dueDate.toEpochDay(),
                amountCents = amountCents,
                paidAt = paidAt?.toEpochDay(),
                updatedAt = System.currentTimeMillis(),
            )
        )
        refreshSettledAt(billId)
    }

    // ---------- 还款与结清 ----------

    override suspend fun markPaid(installmentId: Long, paidAt: LocalDate) {
        val billId = findBillIdOfInstallment(installmentId) ?: return
        val item = dao.getInstallments(billId).firstOrNull { it.id == installmentId } ?: return
        dao.updateInstallment(item.copy(paidAt = paidAt.toEpochDay(), updatedAt = System.currentTimeMillis()))
        refreshSettledAt(billId)
    }

    override suspend fun markUnpaid(installmentId: Long) {
        val billId = findBillIdOfInstallment(installmentId) ?: return
        val item = dao.getInstallments(billId).firstOrNull { it.id == installmentId } ?: return
        dao.updateInstallment(item.copy(paidAt = null, updatedAt = System.currentTimeMillis()))
        refreshSettledAt(billId)
    }

    override suspend fun earlySettle(billId: Long, actualTotalCents: Long, settledAt: LocalDate) {
        val now = System.currentTimeMillis()
        val unpaid = dao.getInstallments(billId).filter { it.paidAt == null }
        if (unpaid.isEmpty()) return
        val adjusted = InstallmentPlan.earlySettle(unpaid.map { it.amountCents ?: 0L }, actualTotalCents)
        unpaid.forEachIndexed { i, item ->
            dao.updateInstallment(
                item.copy(amountCents = adjusted[i], paidAt = settledAt.toEpochDay(), updatedAt = now)
            )
        }
        dao.getById(billId)?.let {
            dao.update(it.copy(settledAt = settledAt.toEpochDay(), updatedAt = now))
        }
    }

    override suspend fun endRecurring(billId: Long, endedAt: LocalDate) {
        val bill = dao.getById(billId) ?: return
        val today = LocalDate.now()
        // 未出账未还期删除（不再生成）；已出账待还期保留可继续标记
        val future = dao.getInstallments(billId).filter { it.paidAt == null && isUnbilled(it, today) }
        if (future.isNotEmpty()) {
            dao.deleteInstallments(billId, future.map { it.id })
        }
        dao.update(bill.copy(endedAt = endedAt.toEpochDay(), updatedAt = System.currentTimeMillis()))
    }

    override suspend fun delete(billId: Long) {
        dao.deleteById(billId)
    }

    // ---------- 通用周期账滚动生成 ----------

    override suspend fun syncRecurringPeriods(today: LocalDate) {
        val now = System.currentTimeMillis()
        dao.getActiveRecurringOnce().forEach { bill ->
            val first = bill.firstBillingDate ?: return@forEach
            val day = bill.billingDayOfMonth ?: return@forEach
            val interval = bill.intervalMonths ?: return@forEach
            var currentIndex = DateEngine.currentRecurringIndex(
                LocalDate.ofEpochDay(first), day, interval, today
            )
            if (currentIndex < 0) return@forEach
            bill.termCount?.let { term -> if (currentIndex > term - 1) currentIndex = term - 1 }
            val firstDate = LocalDate.ofEpochDay(first)
            for (i in 0..currentIndex) {
                if (dao.findInstallment(bill.id, i + 1) != null) continue
                val billingDate = DateEngine.recurringBillingDateAt(firstDate, day, interval, i)
                val dueDate = DateEngine.dueDateForBill(billingDate, bill.dueOffsetDays, bill.dueMode, bill.dueDayOfMonth)
                dao.insertInstallmentIgnore(
                    PeriodicBillInstallmentEntity(
                        periodicBillId = bill.id,
                        periodNo = i + 1,
                        billingDate = billingDate.toEpochDay(),
                        dueDate = dueDate.toEpochDay(),
                        amountCents = if (bill.amountMode == AMOUNT_MODE_FIXED) bill.fixedAmountCents else null,
                        createdAt = now,
                        updatedAt = now,
                    )
                )
            }
            // 有限期且全部期已生成、全部已还 → 自动归档「全部还清」
            val term = bill.termCount
            if (term != null) {
                val items = dao.getInstallments(bill.id)
                if (items.size >= term && items.all { it.paidAt != null } && bill.settledAt == null) {
                    dao.update(bill.copy(settledAt = today.toEpochDay(), updatedAt = now))
                }
            }
        }
    }

    // ---------- 内部 ----------

    /** 全部期已还 → 归档「全部还清」；出现未还期 → 取消归档 */
    private suspend fun refreshSettledAt(billId: Long) {
        val bill = dao.getById(billId) ?: return
        if (bill.type != PERIODIC_TYPE_LOAN && bill.termCount == null) return
        val items = dao.getInstallments(billId)
        if (items.isEmpty()) return
        val allPaid = items.all { it.paidAt != null }
        val now = System.currentTimeMillis()
        if (allPaid && bill.settledAt == null) {
            dao.update(bill.copy(settledAt = LocalDate.now().toEpochDay(), updatedAt = now))
        } else if (!allPaid && bill.settledAt != null) {
            dao.update(bill.copy(settledAt = null, updatedAt = now))
        }
    }

    private fun isUnbilled(item: PeriodicBillInstallmentEntity, today: LocalDate): Boolean {
        val billing = item.billingDate ?: return false // 出账日为空不按未出账处理
        return !DateEngine.isBillEntryOpen(LocalDate.ofEpochDay(billing), today)
    }

    private suspend fun findBillIdOfInstallment(installmentId: Long): Long? {
        // 分期表没有按 id 反查的专用 SQL；账单量级小（个位数账单 × 数百期），
        // 用全量分期反查代价可接受，避免为低频操作加索引。
        return dao.getAllInstallmentsOnce().firstOrNull { it.id == installmentId }?.periodicBillId
    }

    private fun toModel(e: PeriodicBillEntity) = PeriodicBill(
        id = e.id,
        type = e.type,
        name = e.name,
        orgName = e.orgName,
        logoKey = e.logoKey,
        loanTotalCents = e.loanTotalCents,
        periodCount = e.periodCount,
        settledAt = e.settledAt?.let(LocalDate::ofEpochDay),
        intervalMonths = e.intervalMonths,
        billingDayOfMonth = e.billingDayOfMonth,
        firstBillingDate = e.firstBillingDate?.let(LocalDate::ofEpochDay),
        dueMode = e.dueMode,
        dueOffsetDays = e.dueOffsetDays,
        dueDayOfMonth = e.dueDayOfMonth,
        amountMode = e.amountMode,
        fixedAmountCents = e.fixedAmountCents,
        termCount = e.termCount,
        endedAt = e.endedAt?.let(LocalDate::ofEpochDay),
    )

    private fun toModel(e: PeriodicBillInstallmentEntity) = Installment(
        id = e.id,
        periodicBillId = e.periodicBillId,
        periodNo = e.periodNo,
        billingDate = e.billingDate?.let(LocalDate::ofEpochDay),
        dueDate = LocalDate.ofEpochDay(e.dueDate),
        amountCents = e.amountCents,
        paidAt = e.paidAt?.let(LocalDate::ofEpochDay),
    )
}
