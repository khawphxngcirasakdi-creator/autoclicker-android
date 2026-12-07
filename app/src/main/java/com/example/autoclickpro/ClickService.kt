package com.example.autoclickpro

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Accessibility service that shows a floating panel, a tap-target marker and a detection box.
 *  - taps the marker position with dispatchGesture
 *  - (Android 11+) screenshots the screen and counts crystal colours that appear inside the box
 */
class ClickService : AccessibilityService() {

    companion object {
        @Volatile var instance: ClickService? = null
        private const val POLL_MS = 350L          // takeScreenshot has a ~333 ms minimum interval
        private const val STABLE_FRAMES = 2       // colour must be seen this many polls in a row
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())

    private var panel: LinearLayout? = null
    private var marker: TextView? = null
    private var markerLp: WindowManager.LayoutParams? = null
    private var box: FrameLayout? = null
    private var boxLp: WindowManager.LayoutParams? = null
    private var corner: View? = null
    private var cMarker: TextView? = null
    private var cLp: WindowManager.LayoutParams? = null
    private var collectBtn: TextView? = null
    private var collecting = false
    private var playBtn: TextView? = null
    private var detectBtn: TextView? = null
    private var info: TextView? = null
    private var seen: TextView? = null
    private val countViews = HashMap<Char, TextView>()

    private var running = false
    private var clicks = 0

    // detection state
    private var detecting = false
    private var lastSeen: Char? = null
    private var stable = 0
    private var current: Char? = null

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    // The system calls this when focus/feedback changes (e.g. when another app opens). Must NOT stop clicking.
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        hidePanel()
        instance = null
        return super.onUnbind(intent)
    }

    // ---------------------------------------------------------------- UI helpers
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun overlayParams(w: Int, h: Int, x: Int, y: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }

    private fun chip(text: String, color: Int, onClick: () -> Unit) = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(color) }
        setOnClickListener { onClick() }
    }

    private fun margin(v: View) {
        v.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
    }

    private fun makeDraggable(
        handle: View, target: View, lp: WindowManager.LayoutParams,
        onUp: () -> Unit = {}, enabled: () -> Boolean = { true }
    ) {
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        handle.setOnTouchListener { _, e ->
            if (!enabled()) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = sx + (e.rawX - tx).toInt()
                    lp.y = sy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(target, lp)
                }
                MotionEvent.ACTION_UP -> onUp()
            }
            true
        }
    }

    // ---------------------------------------------------------------- show / hide
    fun showPanel() {
        if (panel != null) return

        // --- tap target marker (white, so it never looks like a crystal colour) ---
        val size = dp(48)
        val m = TextView(this).apply {
            text = "+"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(80, 128, 128, 128)); setStroke(dp(2), Color.WHITE)
            }
        }
        val mlp = overlayParams(size, size, prefs.markerX, prefs.markerY)
        makeDraggable(m, m, mlp, onUp = { prefs.markerX = mlp.x; prefs.markerY = mlp.y }, enabled = { !running })
        wm.addView(m, mlp)
        marker = m; markerLp = mlp

        // --- detection box (yellow outline + resize corner) ---
        val b = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(dp(2), Color.YELLOW) }
        }
        val c = View(this).apply { setBackgroundColor(Color.argb(200, 255, 235, 0)) }
        b.addView(c, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM or Gravity.END))
        val blp = overlayParams(prefs.detW, prefs.detH, prefs.detX, prefs.detY)
        makeDraggable(b, b, blp, onUp = { prefs.detX = blp.x; prefs.detY = blp.y }, enabled = { !detecting })
        var sw = 0; var sh = 0; var tx = 0f; var ty = 0f
        c.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sw = blp.width; sh = blp.height; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    blp.width = (sw + (e.rawX - tx)).toInt().coerceAtLeast(dp(40))
                    blp.height = (sh + (e.rawY - ty)).toInt().coerceAtLeast(dp(40))
                    wm.updateViewLayout(b, blp)
                }
                MotionEvent.ACTION_UP -> { prefs.detW = blp.width; prefs.detH = blp.height }
            }
            true
        }
        wm.addView(b, blp)
        box = b; boxLp = blp; corner = c

        // --- collect tap marker (cyan "C"): tapped after a crystal is detected ---
        val cm = TextView(this).apply {
            text = "C"; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.CYAN)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(80, 0, 200, 255)); setStroke(dp(2), Color.CYAN)
            }
        }
        val clp = overlayParams(size, size, prefs.collectX, prefs.collectY)
        makeDraggable(cm, cm, clp, onUp = { prefs.collectX = clp.x; prefs.collectY = clp.y }, enabled = { !running && !detecting })
        wm.addView(cm, clp)
        cMarker = cm; cLp = clp

        // --- control panel ---
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.argb(225, 25, 27, 32)) }
        }
        val handle = chip("✥", Color.DKGRAY) {}
        val play = chip("▶ Start", Color.parseColor("#1f9d55")) { toggle() }
        val close = chip("✕", Color.parseColor("#555555")) { hidePanel() }
        playBtn = play
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(handle, play, close).forEach { margin(it); row1.addView(it) }

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf('g' to "#1f9d55", 'p' to "#8b43d6", 'r' to "#d83a3a").forEach { (ch, col) ->
            val v = chip("", Color.parseColor(col)) { prefs.tally(ch); refresh() }
            countViews[ch] = v; margin(v); row2.addView(v)
        }
        val undo = chip("↩", Color.parseColor("#555555")) { prefs.undo(); refresh() }
        margin(undo); row2.addView(undo)

        val row3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val det = chip("👁 Detect: OFF", Color.parseColor("#2f6fdd")) { toggleDetect() }
        detectBtn = det
        val col = chip(collectLabel(), Color.parseColor("#0a8fa8")) {
            prefs.collectOn = !prefs.collectOn
            collectBtn?.text = collectLabel()
        }
        collectBtn = col
        listOf(det, col).forEach { margin(it); row3.addView(it) }

        info = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f }
        seen = TextView(this).apply { setTextColor(Color.LTGRAY); textSize = 11f }

        p.addView(row1); p.addView(row2); p.addView(row3); p.addView(info); p.addView(seen)
        val plp = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, dp(8), dp(100))
        makeDraggable(handle, p, plp)
        wm.addView(p, plp)
        panel = p
        refresh()
    }

    fun hidePanel() {
        stopClicking()
        stopDetect()
        listOf(panel, marker, box, cMarker).forEach { v -> v?.let { runCatching { wm.removeView(it) } } }
        panel = null; marker = null; box = null; cMarker = null; countViews.clear()
    }

    private fun collectLabel() = if (prefs.collectOn) "✋ Collect: ON" else "✋ Collect: OFF"

    private fun refresh() {
        countViews['g']?.text = "G ${prefs.count('g')}"
        countViews['p']?.text = "P ${prefs.count('p')}"
        countViews['r']?.text = "R ${prefs.count('r')}"
        info?.text = "Clicks $clicks · Pulls ${prefs.pulls} · Stones ${prefs.pulls * prefs.cost}"
    }

    private fun updateCollectLock() {
        val lp = cLp ?: return
        val v = cMarker ?: return
        val lock = running || detecting
        lp.flags = if (lock) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                   else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        runCatching { wm.updateViewLayout(v, lp) }
    }

    // ---------------------------------------------------------------- auto clicking
    private fun toggle() { if (running) stopClicking() else startClicking() }

    private fun startClicking() {
        val m = marker ?: return
        val lp = markerLp ?: return
        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE   // let taps pass through
        wm.updateViewLayout(m, lp)
        clicks = 0
        running = true
        playBtn?.text = "■ Stop"
        updateCollectLock()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun stopClicking() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        cancelCollect()
        updateCollectLock()
        markerLp?.let { lp ->
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            marker?.let { runCatching { wm.updateViewLayout(it, lp) } }
        }
        playBtn?.text = "▶ Start"
        refresh()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val maxClicks = prefs.maxClicks
            if (maxClicks > 0 && clicks >= maxClicks) { stopClicking(); return }
            tapOnce()
            clicks++
            refresh()
            val base = prefs.interval.coerceAtLeast(30)
            val factor = 1 + (Random.nextDouble() * 2 - 1) * prefs.jitter / 100.0
            handler.postDelayed(this, (base * factor).toLong().coerceAtLeast(30))
        }
    }

    private fun tapOnce() { marker?.let { tapView(it) } }

    private fun tapView(m: View) {
        val loc = IntArray(2)
        m.getLocationOnScreen(loc)
        val path = Path().apply { moveTo(loc[0] + m.width / 2f, loc[1] + m.height / 2f) }
        val stroke = GestureDescription.StrokeDescription(path, 0, prefs.tapMs.toLong().coerceAtLeast(1))
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    // ---------------------------------------------------------------- crystal detection
    private fun toggleDetect() { if (detecting) stopDetect() else startDetect() }

    private fun setBoxLocked(locked: Boolean) {
        val b = box ?: return
        val lp = boxLp ?: return
        lp.flags = if (locked) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                   else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        corner?.visibility = if (locked) View.GONE else View.VISIBLE
        runCatching { wm.updateViewLayout(b, lp) }
    }

    private fun startDetect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            seen?.text = "Auto-detect needs Android 11 or newer"
            return
        }
        detecting = true
        lastSeen = null; stable = 0; current = null
        updateCollectLock()
        setBoxLocked(true)
        detectBtn?.text = "👁 Detect: ON"
        handler.post(detectTick)
    }

    private fun stopDetect() {
        if (!detecting) return
        detecting = false
        handler.removeCallbacks(detectTick)
        cancelCollect()
        updateCollectLock()
        setBoxLocked(false)
        detectBtn?.text = "👁 Detect: OFF"
        seen?.text = ""
    }

    private val detectTick = object : Runnable {
        override fun run() {
            if (!detecting) return
            capture()
            handler.postDelayed(this, POLL_MS)
        }
    }

    private fun capture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hb = result.hardwareBuffer
                val hw = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                hw?.recycle()
                hb.close()
                if (bmp != null) {
                    if (detecting) classify(bmp)
                    bmp.recycle()
                }
            }
            override fun onFailure(errorCode: Int) {}
        })
    }

    // The game freezes on the reward: pause clicking, tap the collect point, then resume.
    private val collectTapRun = Runnable {
        cMarker?.let { tapView(it) }
        handler.postDelayed(resumeRun, prefs.resumeDelay.toLong())
    }
    private val resumeRun = Runnable {
        collecting = false
        if (running) { handler.removeCallbacks(tick); handler.post(tick) }
    }

    private fun onCrystalCounted() {
        if (!prefs.collectOn || collecting) return
        collecting = true
        handler.removeCallbacks(tick)
        handler.postDelayed(collectTapRun, prefs.collectDelay.toLong())
    }

    private fun cancelCollect() {
        handler.removeCallbacks(collectTapRun)
        handler.removeCallbacks(resumeRun)
        collecting = false
    }

    private fun classify(bmp: Bitmap) {
        val b = box ?: return
        val loc = IntArray(2)
        b.getLocationOnScreen(loc)
        val inset = dp(4)
        val x0 = (loc[0] + inset).coerceIn(0, bmp.width - 1)
        val y0 = (loc[1] + inset).coerceIn(0, bmp.height - 1)
        val x1 = (loc[0] + b.width - inset).coerceIn(x0 + 1, bmp.width)
        val y1 = (loc[1] + b.height - inset).coerceIn(y0 + 1, bmp.height)

        val step = max(1, sqrt(((x1 - x0) * (y1 - y0)) / 2500.0).toInt())
        val hsv = FloatArray(3)
        var g = 0; var p = 0; var r = 0; var n = 0
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                Color.colorToHSV(bmp.getPixel(x, y), hsv)
                n++
                if (hsv[1] >= 0.45f && hsv[2] >= 0.35f) {
                    val h = hsv[0]
                    when {
                        h in 80f..170f -> g++
                        h in 255f..310f -> p++
                        h <= 15f || h >= 340f -> r++
                    }
                }
                x += step
            }
            y += step
        }
        if (n == 0) return
        val fg = g * 100f / n; val fp = p * 100f / n; val fr = r * 100f / n
        seen?.text = "Seeing  G %.0f%%  P %.0f%%  R %.0f%%  (need %d%%)".format(fg, fp, fr, prefs.detThreshold)

        val best = maxOf(fg, fp, fr)
        val cls: Char? = if (best < prefs.detThreshold) null else when (best) { fg -> 'g'; fp -> 'p'; else -> 'r' }

        // a colour must be stable for a couple of polls, then it is counted once per appearance
        if (cls == lastSeen) stable++ else { lastSeen = cls; stable = 1 }
        if (stable == STABLE_FRAMES && cls != current) {
            current = cls
            // while waiting to collect (the long reward animation), colour changes are not counted again
            if (cls != null && !collecting) { prefs.tally(cls); refresh(); onCrystalCounted() }
        }
    }
}
