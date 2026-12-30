package com.scratch.pausa.di

import android.content.Context
import androidx.room.Room
import com.scratch.pausa.core.common.SystemTimeProvider
import com.scratch.pausa.core.common.TimeProvider
import com.scratch.pausa.data.local.BlockingEventDao
import com.scratch.pausa.data.local.DiagnosticLogDao
import com.scratch.pausa.data.local.PausaDatabase
import com.scratch.pausa.data.local.SessionHistoryDao
import com.scratch.pausa.data.repository.DataStoreSessionPreferenceProvider
import com.scratch.pausa.data.repository.DiagnosticRepository
import com.scratch.pausa.data.repository.HistoryRepository
import com.scratch.pausa.data.repository.InsightsRepository
import com.scratch.pausa.data.repository.RoomDiagnosticRepository
import com.scratch.pausa.data.repository.RoomHistoryRepository
import com.scratch.pausa.data.repository.RoomInsightsRepository
import com.scratch.pausa.data.repository.SessionPreferenceProvider
import com.scratch.pausa.session.manager.SessionExpiryScheduler
import com.scratch.pausa.session.manager.SessionMonitorController
import com.scratch.pausa.session.manager.SessionNotificationHelper
import com.scratch.pausa.session.manager.SessionNotifier
import com.scratch.pausa.session.repository.DataStoreSessionRepository
import com.scratch.pausa.session.repository.SessionRepository
import com.scratch.pausa.system.lifecycle.WorkManagerSessionExpiryScheduler
import com.scratch.pausa.system.service.AndroidSessionMonitorController
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PausaDatabase =
        Room.databaseBuilder(
            context,
            PausaDatabase::class.java,
            "pausa_local.db"
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideSessionHistoryDao(database: PausaDatabase): SessionHistoryDao =
        database.sessionHistoryDao()

    @Provides
    fun provideDiagnosticLogDao(database: PausaDatabase): DiagnosticLogDao =
        database.diagnosticLogDao()

    @Provides
    fun provideBlockingEventDao(database: PausaDatabase): BlockingEventDao =
        database.blockingEventDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {

    @Binds
    @Singleton
    abstract fun bindTimeProvider(impl: SystemTimeProvider): TimeProvider

    @Binds
    @Singleton
    abstract fun bindHistoryRepository(impl: RoomHistoryRepository): HistoryRepository

    @Binds
    @Singleton
    abstract fun bindDiagnosticRepository(impl: RoomDiagnosticRepository): DiagnosticRepository

    @Binds
    @Singleton
    abstract fun bindInsightsRepository(impl: RoomInsightsRepository): InsightsRepository

    @Binds
    @Singleton
    abstract fun bindSessionRepository(impl: DataStoreSessionRepository): SessionRepository

    @Binds
    @Singleton
    abstract fun bindSessionNotifier(impl: SessionNotificationHelper): SessionNotifier

    @Binds
    @Singleton
    abstract fun bindExpiryScheduler(impl: WorkManagerSessionExpiryScheduler): SessionExpiryScheduler

    @Binds
    @Singleton
    abstract fun bindSessionMonitorController(
        impl: AndroidSessionMonitorController
    ): SessionMonitorController

    @Binds
    @Singleton
    abstract fun bindSessionPreferenceProvider(
        impl: DataStoreSessionPreferenceProvider
    ): SessionPreferenceProvider
}
