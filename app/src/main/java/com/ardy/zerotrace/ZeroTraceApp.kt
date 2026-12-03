package com.ardy.zerotrace

import android.app.Application
import android.content.Intent

class ZeroTraceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AdBlocker.init(this)
        PrivacyCleaner.wipeAll(this, null)
        try {
            startService(Intent(this, SessionCleanupService::class.java))
        } catch (_: Exception) {
        }
    }
}
