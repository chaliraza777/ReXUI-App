package com.rexui.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import java.util.Locale

/** ReXUI panel dark colors. */
object C {
    val bg = 0xFF0E1117.toInt()
    val card = 0xFF161B24.toInt()
    val card2 = 0xFF1D2330.toInt()
    val line = 0xFF262D3B.toInt()
    val text = 0xFFE5E9F0.toInt()
    val muted = 0xFF8B94A5.toInt()
    val accent = 0xFF4C8DFF.toInt()
    val green = 0xFF3FD18B.toInt()
    val red = 0xFFF26B6B.toInt()
    val amber = 0xFFF0B44C.toInt()
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun box(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = radius
    if (strokeW > 0) g.setStroke(strokeW, stroke)
    return g
}

fun bytes(b: Double): String {
    val u = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = b
    var i = 0
    while (v >= 1000 && i < u.size - 1) { v /= 1000; i++ }
    return if (i == 0) "${v.toInt()} B" else String.format(Locale.US, if (v < 10) "%.1f %s" else "%.0f %s", v, u[i])
}
