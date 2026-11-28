package com.spiraldine.waiter

import android.app.Application
import android.util.Log
import com.spiraldine.waiter.data.config.FirebaseConfig

class SpiralDineWaiterApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            FirebaseConfig.initialize(this)
        } catch (e: Exception) {
            Log.e("WaiterApp", "Firebase initialization warning in Application.onCreate", e)
        }
    }
}
