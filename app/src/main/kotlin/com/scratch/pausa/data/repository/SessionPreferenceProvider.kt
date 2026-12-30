package com.scratch.pausa.data.repository

import com.scratch.pausa.data.local.PausaPreferences
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

interface SessionPreferenceProvider {
    suspend fun areSessionNotificationsEnabled(): Boolean
}

@Singleton
class DataStoreSessionPreferenceProvider @Inject constructor(
    private val preferences: PausaPreferences
) : SessionPreferenceProvider {
    override suspend fun areSessionNotificationsEnabled(): Boolean =
        preferences.userPreferencesFlow.first().notificationsEnabled
}
