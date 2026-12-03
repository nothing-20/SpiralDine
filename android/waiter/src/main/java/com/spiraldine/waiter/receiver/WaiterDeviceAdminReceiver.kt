package com.spiraldine.waiter.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * SpiralDine Waiter Device Administrator Receiver.
 * Enables Android Enterprise MDM enrollment, Device Owner kiosk mode lock-task whitelisting,
 * and automated single-app lockdown on dedicated waiter handhelds.
 */
class WaiterDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "SpiralDine Waiter device admin privileges successfully granted.")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.w(TAG, "SpiralDine Waiter device admin privileges revoked.")
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String) {
        super.onLockTaskModeEntering(context, intent, pkg)
        Log.i(TAG, "LockTask kiosk mode entered for package: $pkg")
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        Log.i(TAG, "LockTask kiosk mode exited.")
    }

    companion object {
        private const val TAG = "WaiterDeviceAdmin"
    }
}
