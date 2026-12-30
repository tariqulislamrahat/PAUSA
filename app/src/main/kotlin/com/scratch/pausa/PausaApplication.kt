package com.scratch.pausa

import android.app.Application
import com.scratch.pausa.session.manager.SessionManager
import com.scratch.pausa.session.manager.SessionNotificationHelper
import com.scratch.pausa.system.network.AppNetworkBlockController
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PausaApplication : Application() {

    @Inject lateinit var sessionNotificationHelper: SessionNotificationHelper
    @Inject lateinit var sessionManager: SessionManager
    @Inject lateinit var appNetworkBlockController: AppNetworkBlockController

    override fun onCreate() {
        super.onCreate()
        sessionNotificationHelper.ensureChannel()
    }
}
