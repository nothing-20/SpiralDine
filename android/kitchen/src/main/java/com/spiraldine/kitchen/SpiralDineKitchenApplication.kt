package com.spiraldine.kitchen

import android.app.Application
import android.util.Log
import com.spiraldine.kitchen.data.repository.FirebaseConfig

class SpiralDineKitchenApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            FirebaseConfig.initialize(this)
        } catch (e: Exception) {
            Log.e("KitchenApp", "Firebase initialization warning in Application.onCreate", e)
        }
    }
}
