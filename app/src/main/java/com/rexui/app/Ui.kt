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

const val GIB = 1073741824.0

fun gb(bytes: Double): String = String.format(Locale.US, if (bytes / GIB < 10) "%.2f" else "%.1f", bytes / GIB)

fun Context.label(text: CharSequence, size: Float, color: Int, bold: Boolean = false): android.widget.TextView {
    val t = android.widget.TextView(this)
    t.text = text
    t.textSize = size
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
    return t
}

fun Context.chip(text: String, on: Boolean): android.widget.TextView {
    val t = label(text, 13f, if (on) android.graphics.Color.WHITE else C.text)
    t.background = box(if (on) C.accent else C.card2, dp(20).toFloat(), if (on) C.accent else C.line, 1)
    t.setPadding(dp(12), dp(6), dp(12), dp(6))
    return t
}

fun Context.input(hint: String, type: Int, value: String = ""): android.widget.EditText {
    val e = android.widget.EditText(this)
    e.hint = hint
    e.inputType = type
    e.setSingleLine()
    e.setText(value)
    e.setTextColor(C.text)
    e.setHintTextColor(C.muted)
    e.textSize = 15f
    e.background = box(C.card2, dp(10).toFloat(), C.line, 1)
    e.setPadding(dp(12), dp(10), dp(12), dp(10))
    return e
}

fun Context.button(text: String, primary: Boolean): android.widget.Button {
    val b = android.widget.Button(this)
    b.text = text
    b.isAllCaps = false
    b.textSize = 15f
    b.setTextColor(if (primary) android.graphics.Color.WHITE else C.text)
    b.background = box(if (primary) C.accent else C.card2, dp(12).toFloat(), if (primary) C.accent else C.line, 1)
    return b
}

/** A wrapping row of chips. */
class FlowRow(ctx: Context) : android.view.ViewGroup(ctx) {
    private val gap = (6 * ctx.resources.displayMetrics.density).toInt()
    override fun onMeasure(w: Int, h: Int) {
        val max = MeasureSpec.getSize(w) - paddingLeft - paddingRight
        var x = 0; var y = 0; var line = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + c.measuredWidth > max) { x = 0; y += line + gap; line = 0 }
            x += c.measuredWidth + gap
            line = maxOf(line, c.measuredHeight)
        }
        setMeasuredDimension(MeasureSpec.getSize(w), y + line + paddingTop + paddingBottom)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val max = r - l - paddingLeft - paddingRight
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        var x = 0; var y = paddingTop; var line = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (x > 0 && x + c.measuredWidth > max) { x = 0; y += line + gap; line = 0 }
            val left = if (rtl) r - l - paddingRight - x - c.measuredWidth else paddingLeft + x
            c.layout(left, y, left + c.measuredWidth, y + c.measuredHeight)
            x += c.measuredWidth + gap
            line = maxOf(line, c.measuredHeight)
        }
    }
}

/** Speed like the panel shows it: B/s, KB/s, MB/s (1024 based). */
fun speed(bps: Double): String {
    val u = arrayOf("B", "KB", "MB", "GB")
    var v = maxOf(0.0, bps)
    var i = 0
    while (v >= 1024 && i < 3) { v /= 1024; i++ }
    return String.format(Locale.US, if (i > 0 && v < 10) "%.1f %s/s" else "%.0f %s/s", v, u[i])
}

/** Data size like the panel: 1024 based. */
fun size(b: Double): String {
    val u = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = maxOf(0.0, b)
    var i = 0
    while (v >= 1024 && i < 4) { v /= 1024; i++ }
    return String.format(Locale.US, if (i > 0 && v < 10) "%.2f %s" else "%.1f %s", v, u[i])
}
