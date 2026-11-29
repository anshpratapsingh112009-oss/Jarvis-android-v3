import android.view.inputmethod.InputMethodManager
package com.smilespreader05.jarvis

import android.app.*
import android.content.Intent
import android.graphics.*
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlinx.coroutines.*

class JarvisHudService : Service() {
    companion object { var isRunning = false }
    private var wm: WindowManager? = null
    private var rootLayout: LinearLayout? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        startForegroundNotif()
        if (Settings.canDrawOverlays(this)) setupOverlay()
    }

    private fun startForegroundNotif() {
        val chId = "jarvis_omni_v5"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(chId, "JARVIS Core", NotificationManager.IMPORTANCE_LOW))
        val notif = Notification.Builder(this, chId)
            .setContentTitle("J.A.R.V.I.S. V5.0 ACTIVE")
            .setContentText("Stark Omni-Core HUD & Sentinel Online")
            .setSmallIcon(android.R.drawable.ic_dialog_info).build()
        startForeground(101, notif)
    }

    private fun setupOverlay() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 40; y = 260 }

        var expanded = false
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val reactor = ArcReactorView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(24, 20, 24, 20)
            setBackgroundColor(Color.parseColor("#E607111F"))
        }

        val logTv = TextView(this).apply {
            setTextColor(Color.parseColor("#80DEEA")); textSize = 12f; maxLines = 4
        }
        val input = EditText(this).apply {
            hint = "Command JARVIS..."; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(lbl: String, col: String, fn: () -> Unit) = Button(this).apply {
            text = lbl; textSize = 10f; setTextColor(Color.parseColor(col))
            setBackgroundColor(Color.parseColor("#102238"))
            setOnClickListener { fn() }
        }
        row.addView(btn("SEND", "#00E5FF") {
            val t = input.text.toString().trim()
            if (t.isNotEmpty()) { input.setText(""); HudBus.onVoiceCommand?.invoke(t) }
        })
        row.addView(btn("MIC", "#00E676") { HudBus.onVoiceCommand?.invoke("__MIC__") })
        row.addView(btn("SHUTDOWN", "#FF1744") { HudBus.onShutdownAll?.invoke() })

        panel.addView(logTv); panel.addView(input); panel.addView(row)
        container.addView(reactor, LinearLayout.LayoutParams(150, 150))
        container.addView(panel)

        var ix = 0; var iy = 0; var tx = 0f; var ty = 0f
        reactor.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { ix = params.x; iy = params.y; tx = ev.rawX; ty = ev.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    params.x = ix + (ev.rawX - tx).toInt(); params.y = iy + (ev.rawY - ty).toInt()
                    wm?.updateViewLayout(container, params); true
                }
                MotionEvent.ACTION_UP -> {
                    if (kotlin.math.abs(ev.rawX - tx) < 12 && kotlin.math.abs(ev.rawY - ty) < 12) {
                        expanded = !expanded
                        panel.visibility = if (expanded) View.VISIBLE else View.GONE
                        params.flags = if (expanded) {
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        } else {
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        }
                        wm?.updateViewLayout(container, params)
                        if (expanded) {
                            input.requestFocus()
                            input.postDelayed({
                                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
                            }, 120)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        scope.launch {
            HudBus.lastResponse.collect { logTv.text = it }
        }
        rootLayout = container
        wm?.addView(container, params)
    }

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        rootLayout?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}

class ArcReactorView(ctx: android.content.Context) : View(ctx) {
    private var angle = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = when (HudBus.state.value) {
            HudAlertState.ONLINE_CYAN -> Color.parseColor("#00E5FF")
            HudAlertState.THINKING_YELLOW -> Color.parseColor("#FFD600")
            HudAlertState.AEGIS_RED -> Color.parseColor("#FF1744")
        }
        paint.color = c
        val cx = width / 2f; val cy = height / 2f; val r = (minOf(width, height) / 2f) - 10f
        canvas.drawCircle(cx, cy, r * 0.35f, paint)
        canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), angle, 110f, false, paint)
        canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), angle + 180f, 110f, false, paint)
        canvas.drawArc(RectF(cx - r * 0.68f, cy - r * 0.68f, cx + r * 0.68f, cy + r * 0.68f), -angle * 1.5f, 140f, false, paint)
        angle = (angle + 5f) % 360f
        postInvalidateDelayed(30)
    }
}
