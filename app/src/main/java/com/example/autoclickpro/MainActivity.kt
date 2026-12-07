package com.example.autoclickpro

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private val fields = LinkedHashMap<String, EditText>()
    private var crashShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crash = CrashLog.read(this)
        if (crash != null) { showCrash(crash); return }
        prefs = Prefs(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }

        col.addView(TextView(this).apply { text = "AutoClick Pro"; textSize = 24f })
        status = TextView(this).apply { textSize = 14f }
        col.addView(status)

        field(col, "Interval between taps (ms)", "interval", prefs.interval)
        field(col, "Random jitter (± %)", "jitter", prefs.jitter)
        field(col, "Tap duration (ms)", "tapMs", prefs.tapMs)
        field(col, "Stop after N taps (0 = until stopped)", "maxClicks", prefs.maxClicks)
        field(col, "Stones spent per pull", "cost", prefs.cost)
        field(col, "Delay before collect tap (ms)", "collectDelay", prefs.collectDelay)
        field(col, "Wait after collect tap (ms)", "resumeDelay", prefs.resumeDelay)
        field(col, "Auto-detect sensitivity (% of box pixels, lower = more sensitive)", "detThreshold", prefs.detThreshold)

        col.addView(Button(this).apply {
            text = "1. Enable accessibility service"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        col.addView(Button(this).apply {
            text = "2. Show floating panel"
            setOnClickListener { save(); ClickService.instance?.showPanel() ?: updateStatus(true) }
        })
        col.addView(Button(this).apply {
            text = "Reset crystal counter"
            setOnClickListener { prefs.reset() }
        })
        col.addView(TextView(this).apply {
            textSize = 13f
            text = "Drag the white + onto the spot you want tapped, then press ▶ Start on the panel. " +
                "AUTO-DETECT (Android 11+): drag the yellow box over the spot where the crystal appears after a pull " +
                "(resize with its corner), then press 👁 on the panel. Each time green / purple / red shows up it is counted " +
                "and stones are deducted. If the game freezes on the reward, drag the cyan C marker onto the tap that collects it: " +
                "after a crystal is detected the app pauses clicking, taps C, then resumes. " +
                "G / P / R buttons still work for manual correction."
        })
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun showCrash(text: String) {
        crashShown = true
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        col.addView(TextView(this).apply {
            this.text = "The app crashed last time. Press Copy error and send the text to the developer."
            textSize = 16f
        })
        col.addView(Button(this).apply {
            this.text = "Copy error"
            setOnClickListener {
                val cm = this@MainActivity.getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("crash", text))
                Toast.makeText(this@MainActivity, "Copied", Toast.LENGTH_SHORT).show()
            }
        })
        col.addView(Button(this).apply {
            this.text = "Clear and open app"
            setOnClickListener { CrashLog.clear(this@MainActivity); recreate() }
        })
        col.addView(TextView(this).apply {
            this.text = text.take(3500)
            textSize = 11f
            setTextIsSelectable(true)
        })
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun field(parent: LinearLayout, label: String, key: String, value: Int) {
        parent.addView(TextView(this).apply { text = label; setPadding(0, 24, 0, 0) })
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(value.toString()) }
        fields[key] = e
        parent.addView(e)
    }

    private fun save() {
        fun v(k: String) = fields[k]?.text?.toString()?.toIntOrNull()
        v("interval")?.let { prefs.interval = it.coerceAtLeast(30) }
        v("jitter")?.let { prefs.jitter = it.coerceIn(0, 90) }
        v("tapMs")?.let { prefs.tapMs = it.coerceAtLeast(1) }
        v("maxClicks")?.let { prefs.maxClicks = it.coerceAtLeast(0) }
        v("cost")?.let { prefs.cost = it.coerceAtLeast(1) }
        v("collectDelay")?.let { prefs.collectDelay = it.coerceAtLeast(0) }
        v("resumeDelay")?.let { prefs.resumeDelay = it.coerceAtLeast(0) }
        v("detThreshold")?.let { prefs.detThreshold = it.coerceIn(1, 90) }
    }

    private fun updateStatus(warn: Boolean = false) {
        val on = ClickService.instance != null
        status.text = if (on) "Service: ON" else "Service: OFF" +
            (if (warn) " - enable it first (step 1)" else "")
        status.visibility = View.VISIBLE
    }

    override fun onResume() { super.onResume(); if (!crashShown) updateStatus() }
    override fun onPause() { super.onPause(); if (!crashShown) save() }
}
