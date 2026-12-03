package com.spiraldine.waiter

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import com.spiraldine.waiter.data.config.FirebaseConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class SpiralDineWaiterApplication : Application() {

    companion object {
        const val CRASH_LOG_FILE = "last_crash.log"
        @Volatile
        var startupError: Throwable? = null

        fun getCrashLog(context: Context): String? {
            return try {
                val file = File(context.filesDir, CRASH_LOG_FILE)
                if (file.exists()) file.readText() else null
            } catch (_: Throwable) {
                null
            }
        }

        fun saveCrashLog(context: Context, t: Throwable) {
            try {
                val sw = StringWriter()
                t.printStackTrace(PrintWriter(sw))
                val log = "Time: ${System.currentTimeMillis()}\nError: ${t.javaClass.name}: ${t.message}\n\nStack Trace:\n$sw"
                File(context.filesDir, CRASH_LOG_FILE).writeText(log)
            } catch (_: Throwable) {}
        }

        fun clearCrashLog(context: Context) {
            try {
                File(context.filesDir, CRASH_LOG_FILE).delete()
            } catch (_: Throwable) {}
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Global uncaught exception interceptor with automatic CrashReportActivity dispatch
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                Log.e("WaiterApp", "UNCAUGHT FATAL EXCEPTION on thread ${thread.name}", throwable)
                saveCrashLog(this, throwable)

                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))

                val crashIntent = Intent(this, CrashReportActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    putExtra("error_type", throwable.javaClass.name)
                    putExtra("error_message", throwable.message ?: "No error message")
                    putExtra("stack_trace", sw.toString())
                    putExtra("thread_name", thread.name)
                }
                startActivity(crashIntent)
                android.os.Process.killProcess(android.os.Process.myPid())
            } catch (e: Throwable) {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }

        try {
            FirebaseConfig.initialize(this)
        } catch (e: Throwable) {
            startupError = e
            Log.e("WaiterApp", "Firebase initialization warning in Application.onCreate", e)
        }
    }
}
