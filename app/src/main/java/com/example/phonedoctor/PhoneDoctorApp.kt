package com.example.phonedoctor

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.phonedoctor.diagnostics.battery.MonitorNotifications
import com.example.phonedoctor.workers.DailySnapshotWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PhoneDoctorApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        MonitorNotifications.createChannels(this)
        DailySnapshotWorker.schedule(this)
    }
}
