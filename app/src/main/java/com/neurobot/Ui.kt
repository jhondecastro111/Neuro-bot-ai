package com.neurobot

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

object C {
    const val BG = "#070B16"
    const val CYAN = "#00E5FF"
    const val GREEN = "#00FF9C"
    const val PURPLE = "#B388FF"
    const val YELLOW = "#FFD600"
    const val RED = "#FF1744"
    const val MINT = "#69F0AE"
    const val ORANGE = "#FF9100"
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.dpf(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.box(fill: String, stroke: String, radius: Int): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(Color.parseColor(fill))
    g.cornerRadius = dp(radius).toFloat()
    g.setStroke(dpf(1.5f), Color.parseColor(stroke))
    return g
}

fun Context.label(text: String, color: String, sizeSp: Float, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.setTextColor(Color.parseColor(color))
    t.textSize = sizeSp
    t.gravity = Gravity.CENTER
    t.setTypeface(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
    return t
}

fun Context.neonButton(text: String, color: String, onClick: () -> Unit): TextView {
    val t = label(text, color, 12f, true)
    t.setPadding(dp(10), dp(7), dp(10), dp(7))
    t.background = box("#33000000", color, 6)
    val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    p.setMargins(dp(2), dp(2), dp(2), dp(2))
    t.layoutParams = p
    t.setOnClickListener { onClick() }
    return t
}
