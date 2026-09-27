package com.example.aphoto

import android.app.Application

class APhotoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            CrashLog.record(this, throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }
}
