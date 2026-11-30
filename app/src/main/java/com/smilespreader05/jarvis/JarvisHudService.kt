package com.smilespreader05.jarvis

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class JarvisHudService : Service() {
    private var wm: WindowManager? = null
    private var container: LinearLayout? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var expanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        val orb = TextView(this).apply {
            text = "J.A.R.V.I.S."
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E606101E"))
                setStroke(4, Color.parseColor("#00E5FF"))
            }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(20, 18, 20, 18)
            background = GradientDrawable().apply {
                cornerRadius = 24f
                setColor(Color.parseColor("#F2070D19"))
                setStroke(3, Color.parseColor("#00E5FF"))
            }
        }

        val statusTxt = TextView(this).apply {
            text = HudBus.lastResponse.value
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 4
            setPadding(0, 0, 0, 12)
        }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val input = EditText(this).apply {
            hint = "Command Boss..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 13f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(18, 12, 18, 12)
            background = GradientDrawable().apply {
                cornerRadius = 14f
                setColor(Color.parseColor("#111B2E"))
                setStroke(2, Color.parseColor("#00E5FF"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 10
            }
        }

        val sendBtn = Button(this).apply {
            text = "SEND"
            textSize = 11f
            setTextColor(Color.BLACK)
            setPadding(22, 10, 22, 10)
            minWidth = 0
            minimumWidth = 0
            background = GradientDrawable().apply {
                cornerRadius = 14f
                setColor(Color.parseColor("#00E5FF"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val submitCmd = {
            val q = input.text.toString().trim()
            if (q.isNotEmpty()) {
                input.setText("")
                statusTxt.text = "Processing: $q..."
                HudBus.onVoiceCommand?.invoke(q)
            }
        }

        sendBtn.setOnClickListener { submitCmd() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitCmd(); true
            } else false
        }

        inputRow.addView(input)
        inputRow.addView(sendBtn)
        panel.addView(statusTxt)
        panel.addView(inputRow)

        val dm = resources.displayMetrics
        val panelWidth = (dm.widthPixels * 0.86).toInt()
        root.addView(orb)
        root.addView(panel, LinearLayout.LayoutParams(panelWidth, LinearLayout.LayoutParams.WRAP_CONTENT))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40; y = 260
        }

        var initX = 0; var initY = 0; var touchX = 0f; var touchY = 0f
        orb.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x; initY = params.y; touchX = ev.rawX; touchY = ev.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (ev.rawX - touchX).toInt()
                    params.y = initY + (ev.rawY - touchY).toInt()
                    wm?.updateViewLayout(root, params); true
                }
                MotionEvent.ACTION_UP -> {
                    if (Math.abs(ev.rawX - touchX) < 12 && Math.abs(ev.rawY - touchY) < 12) {
                        expanded = !expanded
                        panel.visibility = if (expanded) View.VISIBLE else View.GONE
                        params.flags = if (expanded) {
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        } else {
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        }
                        wm?.updateViewLayout(root, params)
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
            HudBus.lastResponse.collect { statusTxt.text = it }
        }

        container = root
        wm?.addView(root, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        container?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
    }
}
