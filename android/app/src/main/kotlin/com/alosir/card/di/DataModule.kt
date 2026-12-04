package com.alosir.card.di

import android.content.Context
import com.alosir.card.data.local.AloCardDatabase
import com.alosir.card.data.local.dao.AppSettingsDao
import com.alosir.card.data.local.dao.BillDao
import com.alosir.card.data.local.dao.BillingGroupDao
import com.alosir.card.data.local.dao.CardDao
import com.alosir.card.data.local.dao.NotificationLogDao
import com.alosir.card.data.local.dao.QuotaDao
import com.alosir.card.data.repository.BillRepositoryImpl
import com.alosir.card.data.repository.BillingGroupRepositoryImpl
import com.alosir.card.data.repository.CardRepositoryImpl
import com.alosir.card.data.repository.NotificationLogRepositoryImpl
import com.alosir.card.data.repository.SettingsRepositoryImpl
import com.alosir.card.data.security.CryptoManager
import com.alosir.card.domain.repository.BillRepository
import com.alosir.card.domain.repository.BillingGroupRepository
import com.alosir.card.domain.repository.CardRepository
import com.alosir.card.domain.repository.NotificationLogRepository
import com.alosir.card.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 数据层依赖模块。
 *
 * 提供 Database、DAO 与安全组件，并把 Repository 实现绑定到 domain 层接口——
 * UI 层只依赖接口，不关心实现（技术规范 §1.2 依赖方向铁律）。
 */
@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AloCardDatabase =
        AloCardDatabase.build(context)

    @Provides
    fun provideBillingGroupDao(db: AloCardDatabase): BillingGroupDao = db.billingGroupDao()

    @Provides
    fun provideCardDao(db: AloCardDatabase): CardDao = db.cardDao()

    @Provides
    fun provideBillDao(db: AloCardDatabase): BillDao = db.billDao()

    @Provides
    fun provideAppSettingsDao(db: AloCardDatabase): AppSettingsDao = db.appSettingsDao()

    @Provides
    fun provideNotificationLogDao(db: AloCardDatabase): NotificationLogDao = db.notificationLogDao()

    @Provides
    fun provideQuotaDao(db: AloCardDatabase): QuotaDao = db.quotaDao()

    @Provides
    fun provideCustomIconDao(db: AloCardDatabase): com.alosir.card.data.local.dao.CustomIconDao = db.customIconDao()

    @Provides
    fun providePeriodicBillDao(db: AloCardDatabase): com.alosir.card.data.local.dao.PeriodicBillDao =
        db.periodicBillDao()

    @Provides
    @Singleton
    fun provideCryptoManager(): CryptoManager = CryptoManager()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBillingGroupRepository(impl: BillingGroupRepositoryImpl): BillingGroupRepository

    @Binds
    @Singleton
    abstract fun bindCardRepository(impl: CardRepositoryImpl): CardRepository

    @Binds
    @Singleton
    abstract fun bindBillRepository(impl: BillRepositoryImpl): BillRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindNotificationLogRepository(
        impl: NotificationLogRepositoryImpl,
    ): NotificationLogRepository

    @Binds
    @Singleton
    abstract fun bindPeriodicBillRepository(
        impl: com.alosir.card.data.repository.PeriodicBillRepositoryImpl,
    ): com.alosir.card.domain.repository.PeriodicBillRepository
}
