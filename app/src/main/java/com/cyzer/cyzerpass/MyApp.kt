package com.cyzer.cyzerpass

import android.app.Application
import android.content.Context

class MyApp : Application() {
    companion object {
        lateinit var appContext: Context
            private set
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        AppLockManager.initialize(this)
        AutoBackupScheduler.sync(this)
    }
}