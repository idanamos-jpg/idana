package com.idanamos.mirage

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.TextView

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun oval(color: Int) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
}

fun Context.text(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false, gravity: Int = Gravity.CENTER) =
    TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        this.gravity = gravity
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        else typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

fun View.haptic() = performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)

/** One UI-ish default wallpaper when the user didn't pick one. */
fun defaultWall() = GradientDrawable(
    GradientDrawable.Orientation.TL_BR,
    intArrayOf(0xFF1D2B53.toInt(), 0xFF3B2F6B.toInt(), 0xFF0E4F6B.toInt())
)
