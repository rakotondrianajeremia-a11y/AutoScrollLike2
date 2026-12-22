package com.example.autoscrolllike

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Toast
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import kotlin.math.abs
import kotlin.random.Random

class AutoScrollService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    var targetX = 540f
    var targetY = 960f
    var minDelayMs = 2000L
    var maxDelayMs = 5000L
    var useDoubleTap = true
    var skipOrange = true
    private var swipeStart = 0.75f // fraction de la hauteur
    private var swipeEnd = 0.15f
    private var swipeMs = 180L
    private var session = 0 // ignore les réponses reçues après un arrêt

    companion object {
        var instance: AutoScrollService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        loadConfigFromPrefs()
    }

    fun loadConfigFromPrefs() {
        val prefs = getSharedPreferences("auto_cfg", MODE_PRIVATE)
        val dm = resources.displayMetrics
        targetX = prefs.getFloat("x", dm.widthPixels / 2f)
        targetY = prefs.getFloat("y", dm.heightPixels / 2f)
        minDelayMs = prefs.getLong("min_ms", 2000L).coerceAtLeast(0L)
        maxDelayMs = prefs.getLong("max_ms", 5000L).coerceAtLeast(minDelayMs)
        useDoubleTap = prefs.getBoolean("double_tap", true)
        skipOrange = prefs.getBoolean("skip_orange", true)
        swipeStart = prefs.getInt("swipe_start", 75).coerceIn(50, 95) / 100f
        swipeEnd = prefs.getInt("swipe_end", 15).coerceIn(5, 45) / 100f
        swipeMs = prefs.getLong("swipe_ms", 180L).coerceIn(50L, 1000L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() = stopAutomation()

    override fun onDestroy() {
        super.onDestroy()
        stopAutomation()
        removePicker()
        instance = null
    }

    fun startAutomation() {
        if (isRunning) return
        loadConfigFromPrefs()
        isRunning = true
        // 8 secondes pour ouvrir l'application vidéo
        Toast.makeText(this, "Démarrage dans 8 secondes", Toast.LENGTH_SHORT).show()
        handler.postDelayed({ runCycle() }, 8000L)
    }

    fun stopAutomation() {
        isRunning = false
        session++
        handler.removeCallbacksAndMessages(null)
    }

    private var picker: View? = null

    fun showPointPicker() {
        if (picker != null) return
        stopAutomation()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics
        val size = (40 * dm.density).toInt() // même taille que la zone de couleur vérifiée
        val slop = ViewConfiguration.get(this).scaledTouchSlop

        val circle = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x33FF0000)
                setStroke((3 * dm.density).toInt(), Color.RED)
            }
        }
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = (dm.widthPixels - size) / 2
            y = (dm.heightPixels - size) / 2
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        circle.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        wm.updateViewLayout(v, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) {
                    // Simple toucher = valider le centre du rond
                    val pos = IntArray(2)
                    v.getLocationOnScreen(pos)
                    getSharedPreferences("auto_cfg", MODE_PRIVATE).edit()
                        .putFloat("x", pos[0] + v.width / 2f)
                        .putFloat("y", pos[1] + v.height / 2f)
                        .apply()
                    removePicker()
                    Toast.makeText(this, "Point enregistré", Toast.LENGTH_SHORT).show()
                }
            }
            true
        }
        wm.addView(circle, params)
        picker = circle
        Toast.makeText(this, "Glissez le rond, puis touchez-le pour valider", Toast.LENGTH_LONG).show()
    }

    private fun removePicker() {
        picker?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        picker = null
    }

    private fun runCycle() {
        if (!isRunning) return
        val dm = resources.displayMetrics
        val x = targetX.coerceIn(10f, dm.widthPixels - 10f)
        val y = targetY.coerceIn(10f, dm.heightPixels - 10f)

        if (skipOrange && Build.VERSION.SDK_INT >= 30) {
            val current = session
            checkOrange(x.toInt(), y.toInt()) { orange ->
                if (!isRunning || current != session) return@checkOrange
                // null = vérification impossible : on ne clique pas
                if (orange == false) tapAt(x, y)
                scheduleSwipe()
            }
        } else {
            tapAt(x, y)
            scheduleSwipe()
        }
    }

    private fun tapAt(x: Float, y: Float) {
        val tap = Path().apply { moveTo(x, y) }
        if (useDoubleTap) dispatch(tap to 0L, tap to 120L, duration = 50)
        else dispatch(tap to 0L, duration = 60)

        // Compteur affiché par MainActivity (un double clic compte pour 1)
        val prefs = getSharedPreferences("auto_cfg", MODE_PRIVATE)
        prefs.edit().putInt("click_count", prefs.getInt("click_count", 0) + 1).apply()
    }

    @android.annotation.TargetApi(30)
    private fun checkOrange(x: Int, y: Int, result: (Boolean?) -> Unit) {
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val buffer = screenshot.hardwareBuffer
                val bitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                    ?.copy(Bitmap.Config.ARGB_8888, false)
                buffer.close()
                result(bitmap?.let { isOrange(it, x, y) })
            }

            override fun onFailure(errorCode: Int) = result(null)
        })
    }

    // Vrai si au moins 15 % des pixels autour du point sont orange
    private fun isOrange(bitmap: Bitmap, x: Int, y: Int): Boolean {
        val r = (20 * resources.displayMetrics.density).toInt()
        val hsv = FloatArray(3)
        var orange = 0
        var total = 0
        for (px in (x - r).coerceAtLeast(0)..(x + r).coerceAtMost(bitmap.width - 1)) {
            for (py in (y - r).coerceAtLeast(0)..(y + r).coerceAtMost(bitmap.height - 1)) {
                Color.colorToHSV(bitmap.getPixel(px, py), hsv)
                if (hsv[0] in 15f..45f && hsv[1] > 0.6f && hsv[2] > 0.6f) orange++
                total++
            }
        }
        return total > 0 && orange * 100 >= total * 15
    }

    private fun scheduleSwipe() {
        val dm = resources.displayMetrics
        val wait = if (maxDelayMs > minDelayMs) Random.nextLong(minDelayMs, maxDelayMs + 1) else minDelayMs
        handler.postDelayed({
            val swipe = Path().apply {
                moveTo(dm.widthPixels / 2f, dm.heightPixels * swipeStart)
                lineTo(dm.widthPixels / 2f, dm.heightPixels * swipeEnd)
            }
            dispatch(swipe to 0L, duration = swipeMs, reportCancel = true)
            handler.postDelayed({ runCycle() }, Random.nextLong(1400L, 2400L))
        }, wait)
    }

    private fun dispatch(
        vararg strokes: Pair<Path, Long>,
        duration: Long,
        reportCancel: Boolean = false
    ) {
        val builder = GestureDescription.Builder()
        strokes.forEach { (path, start) ->
            builder.addStroke(GestureDescription.StrokeDescription(path, start, duration))
        }
        val callback = if (!reportCancel) null else object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription?) {
                Toast.makeText(this@AutoScrollService, "Défilement annulé", Toast.LENGTH_SHORT).show()
            }
        }
        dispatchGesture(builder.build(), callback, null)
    }
}
