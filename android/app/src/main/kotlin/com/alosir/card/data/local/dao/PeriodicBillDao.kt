package com.alosir.card.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.alosir.card.data.local.entity.PeriodicBillEntity
import com.alosir.card.data.local.entity.PeriodicBillInstallmentEntity
import kotlinx.coroutines.flow.Flow

/**
 * 周期账 DAO（周期账 + 分期）。
 */
@Dao
interface PeriodicBillDao {

    // ---------- 周期账 ----------

    @Query("SELECT * FROM periodic_bills ORDER BY created_at ASC")
    fun observeAll(): Flow<List<PeriodicBillEntity>>

    @Query("SELECT * FROM periodic_bills WHERE id = :id")
    fun observeById(id: Long): Flow<PeriodicBillEntity?>

    @Query("SELECT * FROM periodic_bills WHERE id = :id")
    suspend fun getById(id: Long): PeriodicBillEntity?

    @Query("SELECT * FROM periodic_bills WHERE type = 'recurring' AND ended_at IS NULL")
    suspend fun getActiveRecurringOnce(): List<PeriodicBillEntity>

    @Insert
    suspend fun insert(bill: PeriodicBillEntity): Long

    @Update
    suspend fun update(bill: PeriodicBillEntity)

    @Query("DELETE FROM periodic_bills WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** 备份导出用：一次性全量读取 */
    @Query("SELECT * FROM periodic_bills ORDER BY id ASC")
    suspend fun getAllOnce(): List<PeriodicBillEntity>

    /** 备份恢复用：清空（先于分期表调用） */
    @Query("DELETE FROM periodic_bills")
    fun deleteAll(): Int

    // ---------- 分期 ----------

    @Query("SELECT * FROM periodic_bill_installments WHERE periodic_bill_id = :billId ORDER BY period_no ASC")
    fun observeInstallments(billId: Long): Flow<List<PeriodicBillInstallmentEntity>>

    @Query("SELECT * FROM periodic_bill_installments WHERE periodic_bill_id = :billId ORDER BY period_no ASC")
    suspend fun getInstallments(billId: Long): List<PeriodicBillInstallmentEntity>

    @Query("SELECT * FROM periodic_bill_installments WHERE periodic_bill_id = :billId AND period_no = :periodNo LIMIT 1")
    suspend fun findInstallment(billId: Long, periodNo: Int): PeriodicBillInstallmentEntity?

    @Insert
    suspend fun insertInstallments(items: List<PeriodicBillInstallmentEntity>): List<Long>

    /** 单期补录：同期已存在则忽略（唯一索引兜底） */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInstallmentIgnore(item: PeriodicBillInstallmentEntity): Long

    @Update
    suspend fun updateInstallment(item: PeriodicBillInstallmentEntity)

    @Query("DELETE FROM periodic_bill_installments WHERE id = :id")
    suspend fun deleteInstallment(id: Long)

    @Query("DELETE FROM periodic_bill_installments WHERE periodic_bill_id = :billId AND id IN (:ids)")
    suspend fun deleteInstallments(billId: Long, ids: List<Long>)

    /** 备份导出用：一次性全量读取 */
    @Query("SELECT * FROM periodic_bill_installments ORDER BY periodic_bill_id ASC, period_no ASC")
    suspend fun getAllInstallmentsOnce(): List<PeriodicBillInstallmentEntity>

    /** 列表页用：全量分期的响应式流（与账单表 combine） */
    @Query("SELECT * FROM periodic_bill_installments ORDER BY periodic_bill_id ASC, period_no ASC")
    fun observeAllInstallments(): Flow<List<PeriodicBillInstallmentEntity>>

    /** 备份恢复用：清空 */
    @Query("DELETE FROM periodic_bill_installments")
    fun deleteAllInstallments(): Int
}
