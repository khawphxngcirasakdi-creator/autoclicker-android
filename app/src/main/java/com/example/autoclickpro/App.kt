package com.example.autoclickpro

import android.app.Application
import android.content.Context
import android.util.Log
import java.io.File

/** Saves the stack trace of any crash so the next launch can show it (and it can be copied to the developer). */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "crash.txt")

    fun save(c: Context, e: Throwable) {
        try { file(c).writeText(Log.getStackTraceString(e)) } catch (t: Throwable) { }
    }

    fun read(c: Context): String? =
        try { file(c).takeIf { it.exists() }?.readText() } catch (t: Throwable) { null }

    fun clear(c: Context) {
        try { file(c).delete() } catch (t: Throwable) { }
    }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            CrashLog.save(this, e)
            old?.uncaughtException(thread, e)
        }
    }
}
