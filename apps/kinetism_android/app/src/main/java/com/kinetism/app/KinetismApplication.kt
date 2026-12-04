package com.kinetism.app

import android.app.Application
import com.kinetism.app.push.Push
import com.kinetism.app.reminders.Notifications
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.data.sync.RepositoryHost
import com.kinetism.data.sync.SyncWorker

class KinetismApplication :
    Application(),
    RepositoryHost {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        if (container.serverConfigured) {
            SyncWorker.schedulePeriodic(this)
            Push.registerWhenSignedIn(this, container.scope)
        }
    }

    override suspend fun syncRepository(): KinetismRepository? = container.realRepository()
}
