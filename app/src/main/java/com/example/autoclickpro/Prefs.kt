package com.example.autoclickpro

import android.content.Context

/** Settings + crystal tally. The tally is stored as a string log: one char per pull (g / p / r). */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("autoclick", Context.MODE_PRIVATE)

    var interval: Int
        get() = sp.getInt("interval", 100)
        set(v) = sp.edit().putInt("interval", v).apply()
    var jitter: Int
        get() = sp.getInt("jitter", 10)
        set(v) = sp.edit().putInt("jitter", v).apply()
    var tapMs: Int
        get() = sp.getInt("tapMs", 20)
        set(v) = sp.edit().putInt("tapMs", v).apply()
    var maxClicks: Int
        get() = sp.getInt("maxClicks", 0)   // 0 = until stopped
        set(v) = sp.edit().putInt("maxClicks", v).apply()
    var cost: Int
        get() = sp.getInt("cost", 2)        // stones per pull
        set(v) = sp.edit().putInt("cost", v).apply()
    var markerX: Int
        get() = sp.getInt("markerX", 400)
        set(v) = sp.edit().putInt("markerX", v).apply()
    var markerY: Int
        get() = sp.getInt("markerY", 800)
        set(v) = sp.edit().putInt("markerY", v).apply()
    var detX: Int
        get() = sp.getInt("detX", 300)
        set(v) = sp.edit().putInt("detX", v).apply()
    var detY: Int
        get() = sp.getInt("detY", 400)
        set(v) = sp.edit().putInt("detY", v).apply()
    var detW: Int
        get() = sp.getInt("detW", 300)
        set(v) = sp.edit().putInt("detW", v).apply()
    var detH: Int
        get() = sp.getInt("detH", 300)
        set(v) = sp.edit().putInt("detH", v).apply()
    var detThreshold: Int   // % of pixels in the box that must match a colour
        get() = sp.getInt("detThreshold", 4)
        set(v) = sp.edit().putInt("detThreshold", v).apply()
    var collectX: Int
        get() = sp.getInt("collectX", 500)
        set(v) = sp.edit().putInt("collectX", v).apply()
    var collectY: Int
        get() = sp.getInt("collectY", 1200)
        set(v) = sp.edit().putInt("collectY", v).apply()
    var collectOn: Boolean
        get() = sp.getBoolean("collectOn", true)
        set(v) = sp.edit().putBoolean("collectOn", v).apply()
    var collectDelay: Int   // ms to wait after a crystal is detected before tapping "collect"
        get() = sp.getInt("collectDelay", 9000)
        set(v) = sp.edit().putInt("collectDelay", v).apply()
    var resumeDelay: Int    // ms to wait after the collect tap before auto-clicking resumes
        get() = sp.getInt("resumeDelay", 800)
        set(v) = sp.edit().putInt("resumeDelay", v).apply()
    var log: String
        get() = sp.getString("log", "") ?: ""
        set(v) = sp.edit().putString("log", v).apply()

    fun count(c: Char) = log.count { it == c }
    val pulls get() = log.length
    fun tally(c: Char) { log += c }
    fun undo() { if (log.isNotEmpty()) log = log.dropLast(1) }
    fun reset() { log = "" }
}
