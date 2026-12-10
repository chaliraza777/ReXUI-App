package com.rexui.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import java.util.Locale

/** ReXUI panel dark colors. */
object C {
    val bg = 0xFF0B0F19.toInt()
    val card = 0xFF131A2A.toInt()
    val card2 = 0xFF1C2436.toInt()
    val line = 0xFF222B3D.toInt()
    val text = 0xFFE5E9F0.toInt()
    val muted = 0xFF8B94A5.toInt()
    val accent = 0xFF4C8DFF.toInt()
    val purple = 0xFF8B5CF6.toInt()
    val teal = 0xFF14B8A6.toInt()
    val pink = 0xFFEC4899.toInt()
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

fun grad(a: Int, b: Int, radius: Float): GradientDrawable {
    val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(a, b))
    g.cornerRadius = radius
    return g
}

/** Colours for avatars / chart slices. */
val PAL = intArrayOf(C.purple, C.green, C.accent, C.amber, C.pink, C.teal)

fun Context.avatar(name: String, color: Int, sizeDp: Int = 34): android.widget.TextView {
    val t = label(name.take(1).uppercase(), 14f, android.graphics.Color.WHITE, true)
    t.gravity = android.view.Gravity.CENTER
    t.background = box(color, dp(sizeDp / 2).toFloat())
    t.layoutParams = android.widget.LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    return t
}

/** Thin progress bar. */
fun Context.pbar(part: Double, color: Int, hDp: Int = 5): android.widget.LinearLayout {
    val bar = android.widget.LinearLayout(this)
    bar.background = box(C.card2, dp(3).toFloat())
    val p = part.coerceIn(0.0, 1.0).toFloat()
    val fill = android.view.View(this)
    fill.background = box(color, dp(3).toFloat())
    bar.addView(fill, android.widget.LinearLayout.LayoutParams(0, dp(hDp), maxOf(p, 0.001f)))
    bar.addView(android.view.View(this), android.widget.LinearLayout.LayoutParams(0, dp(hDp), maxOf(1f - p, 0.001f)))
    return bar
}

fun Context.pill(text: String, color: Int): android.widget.TextView {
    val t = label(text, 11f, color)
    t.background = box((color and 0x00FFFFFF) or 0x24000000, dp(20).toFloat())
    t.setPadding(dp(8), dp(2), dp(8), dp(2))
    return t
}

fun Context.flagBox(cc: String, sizeDp: Int = 36): android.widget.TextView {
    val t = label(Net.flag(cc), (sizeDp * 0.5f), C.text)
    t.gravity = android.view.Gravity.CENTER
    t.background = box(C.card2, dp(10).toFloat())
    t.layoutParams = android.widget.LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    return t
}

/** "just now", "5 min ago", "3 h ago", "2 days ago" for a unix time in seconds. */
fun Context.ago(t: Long): String {
    val m = ((System.currentTimeMillis() / 1000 - t) / 60).coerceAtLeast(0)
    return when {
        m < 1 -> getString(R.string.just_now)
        m < 60 -> getString(R.string.ago_m, m.toInt())
        m < 1440 -> getString(R.string.ago_h, (m / 60).toInt())
        else -> getString(R.string.ago_d, (m / 1440).toInt())
    }
}

/** Card with an optional small title, added to a column. */
fun Context.card(parent: android.widget.LinearLayout, title: String = ""): android.widget.LinearLayout {
    val c = android.widget.LinearLayout(this)
    c.orientation = android.widget.LinearLayout.VERTICAL
    c.background = box(C.card, dp(16).toFloat(), C.line, 1)
    c.setPadding(dp(14), dp(12), dp(14), dp(14))
    if (title.isNotEmpty()) {
        val t = label(title, 13f, C.muted, true)
        t.setPadding(0, 0, 0, dp(8))
        c.addView(t)
    }
    val lp = android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.topMargin = dp(10)
    parent.addView(c, lp)
    return c
}

fun uptime(sec: Double): String {
    val s = sec.toLong()
    val d = s / 86400; val h = (s % 86400) / 3600; val m = (s % 3600) / 60
    return if (d > 0) "${d}d ${h}h" else if (h > 0) "${h}h ${m}m" else "${m}m"
}

/** "2026-12-10" -> "10 Dec" (in the phone's language). */
fun dayLabel(d: String): String = try {
    java.time.LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
} catch (e: Exception) { d }

/** Card background that shows a soft ripple when pressed. */
fun Context.press(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0): android.graphics.drawable.Drawable =
    android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), box(color, radius, stroke, strokeW), box(-0x1, radius))
