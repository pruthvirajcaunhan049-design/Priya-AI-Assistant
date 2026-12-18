package com.priya.ai.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import com.priya.ai.ai.VisionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

object EyeOverlay {
    private val main = Handler(Looper.getMainLooper())
    private val sc = CoroutineScope(Dispatchers.Main)
    private var btn: TextView? = null
    private var wm: WindowManager? = null
    private var tts: TextToSpeech? = null

    fun show(): Boolean {
        val s = ScreenGrab.service() ?: return false
        main.post {
            if (btn != null) return@post
            try {
                val w = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                if (tts == null) {
                    tts = TextToSpeech(s.applicationContext) { st ->
                        if (st == TextToSpeech.SUCCESS) tts?.language = Locale("hi", "IN")
                    }
                }
                val b = TextView(s).apply {
                    text = "👁️"
                    textSize = 22f
                    setPadding(24, 16, 24, 16)
                    setBackgroundColor(Color.parseColor("#CC050805"))
                    setTextColor(Color.parseColor("#00FF41"))
                }
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 20
                    y = 250
                }
                var ix = 0
                var iy = 0
                var tx = 0f
                var ty = 0f
                var moved = false
                var longPressed = false
                val longPressRunnable = Runnable {
                    longPressed = true
                    hide()
                }
                b.setOnTouchListener { _, e ->
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> {
                            ix = lp.x
                            iy = lp.y
                            tx = e.rawX
                            ty = e.rawY
                            moved = false
                            longPressed = false
                            main.postDelayed(longPressRunnable, 800)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (Math.abs(e.rawX - tx) > 10 || Math.abs(e.rawY - ty) > 10) {
                                moved = true
                                main.removeCallbacks(longPressRunnable)
                            }
                            lp.x = ix + (e.rawX - tx).toInt()
                            lp.y = iy + (e.rawY - ty).toInt()
                            w.updateViewLayout(b, lp)
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            main.removeCallbacks(longPressRunnable)
                            if (!moved && !longPressed && e.action == MotionEvent.ACTION_UP) look()
                            true
                        }
                        else -> false
                    }
                }
                w.addView(b, lp)
                wm = w
                btn = b
            } catch (e: Exception) {
                Toast.makeText(s, "बटन नहीं जुड़ा: " + e.message, Toast.LENGTH_LONG).show()
            }
        }
        return true
    }

    fun hide() {
        main.post {
            try {
                btn?.let { wm?.removeView(it) }
            } catch (e: Exception) {
            }
            btn = null
        }
    }

    private fun look() {
        val s = ScreenGrab.service() ?: return
        sc.launch {
            btn?.visibility = View.INVISIBLE
            delay(200)
            val bmp = ScreenGrab.capture()
            btn?.visibility = View.VISIBLE
            if (bmp == null) {
                Toast.makeText(s, "स्क्रीन नहीं पकड़ पाई, फिर दबाएँ", Toast.LENGTH_SHORT).show()
                return@launch
            }
            Toast.makeText(s, "👁️ प्रिया स्क्रीन देख रही है...", Toast.LENGTH_SHORT).show()
            val ans = VisionHelper.read(s, bmp, "मेरी स्क्रीन पर अभी क्या चल रहा है या कौन-सा गेम/ऐप खुला है, बहुत संक्षेप में बताओ।")
            Toast.makeText(s, ans, Toast.LENGTH_LONG).show()
            tts?.speak(ans, TextToSpeech.QUEUE_FLUSH, null, null)
        }
    }
}
