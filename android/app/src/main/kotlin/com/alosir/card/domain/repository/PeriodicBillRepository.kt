package com.alosir.card.domain.repository

import com.alosir.card.domain.model.NewInstallment
import com.alosir.card.domain.model.PeriodicBill
import com.alosir.card.domain.model.PeriodicBillDetail
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/**
 * 周期账仓库（贷款账单 + 通用周期账单）。
 */
interface PeriodicBillRepository {

    /** 列表页：账单 + 分期（分期变化也触发刷新） */
    fun observeList(): Flow<List<PeriodicBillDetail>>

    fun observeDetail(billId: Long): Flow<PeriodicBillDetail?>

    /** 创建贷款账单并铺入还款计划（逐条录入或导入确认后的行） */
    suspend fun createLoan(
        name: String,
        orgName: String?,
        logoKey: String?,
        loanTotalCents: Long?,
        periodCount: Int,
        rows: List<NewInstallment>,
    ): Long

    /** 创建通用周期账；首期出账日由 DateEngine 按创建日算出并作为 cadence 锚点 */
    suspend fun createRecurring(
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
    ): Long

    /**
     * 修改贷款基础信息。期数减少时删除超出期数的「未出账且未还」分期；
     * 已出账与已还期不动（Q11）；期数增加不自动补行（金额未知，由编辑/导入补）。
     */
    suspend fun updateLoanBase(
        billId: Long,
        name: String,
        orgName: String?,
        logoKey: String?,
        loanTotalCents: Long?,
        periodCount: Int,
    )

    /** 修改通用周期账规则：重算 cadence 锚点，删除未出账未还期后按新规则重新生成 */
    suspend fun updateRecurringBase(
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
    )

    /** 导入确认入库：整段替换「未出账且未还」的分期；已出账、已还期不动（Q16） */
    suspend fun replaceUnbilledInstallments(billId: Long, rows: List<NewInstallment>)

    /** 手动补录单期（如期数不连续缺的期）；同期已存在则忽略 */
    suspend fun addInstallment(billId: Long, row: NewInstallment)

    /** 编辑单期（日期/金额/已还状态） */
    suspend fun updateInstallment(
        installmentId: Long,
        billingDate: LocalDate?,
        dueDate: LocalDate,
        amountCents: Long?,
        paidAt: LocalDate?,
    )

    /** 全额标记已还（无部分还款）；全部期还清时自动归档「全部还清」 */
    suspend fun markPaid(installmentId: Long, paidAt: LocalDate = LocalDate.now())

    /** 取消已还标记；若账单已归档则同时取消归档 */
    suspend fun markUnpaid(installmentId: Long)

    /** 提前结清：差额并入最后一期，全部未还期标记已还并归档（Q18） */
    suspend fun earlySettle(billId: Long, actualTotalCents: Long, settledAt: LocalDate = LocalDate.now())

    /** 结束通用周期账：不再生成新期，删除未出账未还期；已出账待还期保留（Q21/Q23） */
    suspend fun endRecurring(billId: Long, endedAt: LocalDate = LocalDate.now())

    /** 删除整个账单（分期级联删除） */
    suspend fun delete(billId: Long)

    /** 为进行中的通用周期账滚动生成已出账期（含有限期封顶与自动归档） */
    suspend fun syncRecurringPeriods(today: LocalDate = LocalDate.now())
}
