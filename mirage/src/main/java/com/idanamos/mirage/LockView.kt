package com.idanamos.mirage

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Full-screen PIN lock that imitates the One UI PIN screen. */
class LockView(context: Context, private val prefs: Prefs, private val onResult: (Prefs.PinResult) -> Unit) :
    FrameLayout(context) {

    private val main = Handler(Looper.getMainLooper())
    private val entered = StringBuilder()
    private val dots: LinearLayout
    private val hint: TextView
    private val clock: TextView
    private val date: TextView
    private val keys = mutableListOf<View>()

    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            updateCooldown()
            main.postDelayed(this, 1000)
        }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR

        val m = resources.displayMetrics
        val bg = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val bmp = prefs.wallpaper(m.widthPixels, m.heightPixels)
        if (bmp != null) bg.setImageDrawable(BitmapDrawable(resources, bmp)) else bg.setImageDrawable(defaultWall())
        addView(bg, LayoutParams(-1, -1))
        addView(View(context).apply { setBackgroundColor(0x99000000.toInt()) }, LayoutParams(-1, -1))

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, context.dp(70), 0, context.dp(30))
        }
        clock = context.text("", 64f)
        date = context.text("", 16f, 0xDDFFFFFF.toInt())
        col.addView(clock)
        col.addView(date)

        col.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))

        hint = context.text("הזן PIN", 17f)
        col.addView(hint)

        dots = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            minimumHeight = context.dp(28)
        }
        col.addView(dots, LinearLayout.LayoutParams(-2, -2).apply { topMargin = context.dp(14); bottomMargin = context.dp(26) })

        val pad = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "אישור"))
        val size = context.dp(78)
        for (r in rows) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
            for (k in r) {
                val b = context.text(k, if (k.length == 1 && k[0].isDigit()) 30f else 17f)
                if (k[0].isDigit()) b.background = oval(0x26FFFFFF)
                b.setOnClickListener { it.haptic(); press(k) }
                if (k == "⌫") b.setOnLongClickListener { entered.clear(); redraw(); true }
                keys += b
                row.addView(b, LinearLayout.LayoutParams(size, size).apply {
                    marginStart = context.dp(14); marginEnd = context.dp(14)
                })
            }
            pad.addView(row, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = context.dp(14) })
        }
        col.addView(pad)

        addView(col, LayoutParams(-1, -1))
        updateClock()
        updateCooldown()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
        main.post(tick)
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    /** Swallow back / menu while locked. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_APP_SWITCH -> true
        else -> super.dispatchKeyEvent(event)
    }

    fun reset() {
        entered.clear()
        redraw()
        updateClock()
        updateCooldown()
    }

    private fun press(k: String) {
        if (cooling()) return
        when (k) {
            "⌫" -> if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1)
            "אישור" -> { submit(); return }
            else -> if (entered.length < 12) entered.append(k)
        }
        redraw()
    }

    private fun submit() {
        if (entered.length < 4) { shake(); return }
        val r = prefs.check(entered.toString())
        entered.clear()
        redraw()
        if (r == Prefs.PinResult.WRONG) {
            val f = prefs.failCount + 1
            prefs.failCount = f
            if (f % 5 == 0) prefs.lockedUntil = System.currentTimeMillis() + 30_000L * (f / 5)
            hint.text = "PIN שגוי"
            shake()
            updateCooldown()
        } else {
            prefs.failCount = 0
            hint.text = "הזן PIN"
            onResult(r)
        }
    }

    private fun cooling() = System.currentTimeMillis() < prefs.lockedUntil

    private fun updateCooldown() {
        val left = ((prefs.lockedUntil - System.currentTimeMillis()) / 1000).toInt()
        if (left > 0) {
            hint.text = "יותר מדי ניסיונות. נסה שוב בעוד $left שניות"
            keys.forEach { it.alpha = 0.35f }
        } else {
            if (hint.text.startsWith("יותר")) hint.text = "הזן PIN"
            keys.forEach { it.alpha = 1f }
        }
    }

    private fun redraw() {
        dots.removeAllViews()
        repeat(entered.length) {
            dots.addView(View(context).apply { background = oval(Color.WHITE) },
                LinearLayout.LayoutParams(context.dp(12), context.dp(12)).apply {
                    marginStart = context.dp(7); marginEnd = context.dp(7)
                })
        }
    }

    private fun shake() {
        ObjectAnimator.ofFloat(dots, "translationX", 0f, 25f, -25f, 18f, -18f, 8f, -8f, 0f).setDuration(400).start()
        ObjectAnimator.ofFloat(hint, "translationX", 0f, 25f, -25f, 18f, -18f, 8f, -8f, 0f).setDuration(400).start()
    }

    private fun updateClock() {
        val now = Date()
        clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        date.text = SimpleDateFormat("EEEE, d בMMMM", Locale("he")).format(now)
    }
}
