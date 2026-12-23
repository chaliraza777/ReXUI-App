package com.rexui.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import java.util.Locale

/** App colours; set by the theme (dark, white). */
object C {
    var bg = 0; var card = 0; var card2 = 0; var line = 0; var text = 0; var muted = 0
    var accent = 0; var purple = 0; var teal = 0; var pink = 0; var green = 0; var red = 0; var amber = 0
    var nav = 0; var navOn = 0; var ripple = 0; var track = 0; var snack = 0; var sel = 0
    /** fill of buttons and chosen chips (white text on it), and the two ends of the big coloured card */
    var fill = 0; var hero1 = 0; var hero2 = 0
    /** a switch that is off: grey enough to be seen with its white knob */
    var off = 0
    /** download and upload have the same colour everywhere: as text, and as a line or bar */
    var down = 0; var up = 0; var downLine = 0
    var light = false
    init { set(0) }

    /** 1 = white, everything else = dark. The values are the ones of the panel, tested for reading. */
    fun set(t: Int) {
        light = t == 1
        if (light) {
            bg = 0xFFF6F6F7.toInt(); card = 0xFFFFFFFF.toInt(); card2 = 0xFFF0F0F2.toInt(); line = 0xFFE4E4E9.toInt()
            text = 0xFF111114.toInt(); muted = 0xFF5C5C65.toInt(); accent = 0xFF6D3DF0.toInt()
            green = 0xFF087A50.toInt(); red = 0xFFC9303F.toInt(); amber = 0xFF955600.toInt()
            down = 0xFF0B7A70.toInt(); downLine = 0xFF0D9F91.toInt(); pink = 0xFFBE185D.toInt()
            fill = accent; hero1 = 0xFF3E1FA8.toInt(); hero2 = 0xFF7C52F7.toInt()
            nav = 0xFFFFFFFF.toInt(); ripple = 0x1F000000; track = 0x12000000; off = 0xFFC2C2CC.toInt()
            snack = 0xFF1C1C20.toInt(); sel = 0xFFEAE2FE.toInt()
        } else {
            bg = 0xFF000000.toInt(); card = 0xFF151518.toInt(); card2 = 0xFF232328.toInt(); line = 0xFF34343C.toInt()
            text = 0xFFF5F5F7.toInt(); muted = 0xFFB9B9C3.toInt(); accent = 0xFFA78BFF.toInt()
            green = 0xFF3DD598.toInt(); red = 0xFFFF7081.toInt(); amber = 0xFFF2B64A.toInt()
            down = 0xFF2DD4BF.toInt(); downLine = down; pink = 0xFFF472B6.toInt()
            fill = 0xFF6D3DF0.toInt(); hero1 = 0xFF3E1FA8.toInt(); hero2 = 0xFF7C52F7.toInt()
            nav = card; ripple = 0x22FFFFFF; track = 0x18FFFFFF; off = 0xFF4A4A55.toInt()
            snack = 0xFF2E2E35.toInt(); sel = 0xFF2A2145.toInt()
        }
        navOn = accent; up = accent; purple = accent; teal = down
        // chart slices: far apart from each other
        intArrayOf(0xFF7C52F7.toInt(), downLine, 0xFFF59E0B.toInt(), 0xFF3B82F6.toInt(), 0xFFEC4899.toInt(), 0xFF7C8AA0.toInt()).copyInto(PAL)
    }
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

/** Used data as it is read best: "553.3 KB", "82.5 MB", "13.3 GB". */
fun data(b: Double): String = if (b < 1) "0 GB" else if (b < GIB) size(b) else gb(b) + " GB"

/** The panel sends only the first 40 letters of a provider: end at a whole word then. */
fun provider(s: String) = if (s.length >= 40) s.substringBeforeLast(' ').trimEnd(',', '.', ' ') + "…" else s

fun Context.label(text: CharSequence, size: Float, color: Int, bold: Boolean = false): android.widget.TextView {
    val t = android.widget.TextView(this)
    t.text = text
    t.textSize = size * Fonts.scale
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
    return t
}

fun Context.chip(text: String, on: Boolean): android.widget.TextView {
    val t = label(text, 13f, if (on) android.graphics.Color.WHITE else C.text)
    t.background = box(if (on) C.fill else C.card, dp(12).toFloat(), if (on) C.fill else C.line, 1)
    t.setPadding(dp(14), dp(8), dp(14), dp(8))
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
    e.background = box(C.card2, dp(14).toFloat(), C.line, 1)
    e.setPadding(dp(14), dp(12), dp(14), dp(12))
    return e
}

fun Context.button(text: String, primary: Boolean): android.widget.Button {
    val b = android.widget.Button(this)
    b.text = text
    b.isAllCaps = false
    b.textSize = 15f
    b.setTextColor(if (primary) android.graphics.Color.WHITE else C.text)
    b.background = press(if (primary) C.fill else C.card2, dp(16).toFloat(), if (primary) C.fill else C.line, 1)
    b.stateListAnimator = null
    b.elevation = 0f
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

/** Speed as people know it from a speed test: Kbps, Mbps, Gbps. [bps] = bytes per second from the panel. */
fun speed(bps: Double): String {
    val u = arrayOf("Kbps", "Mbps", "Gbps")
    var v = maxOf(0.0, bps) * 8 / 1000
    var i = 0
    while (v >= 999.5 && i < 2) { v /= 1000; i++ }
    return String.format(Locale.US, if (i > 0 && v < 9.95) "%.1f %s" else "%.0f %s", v, u[i])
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

/** Colours for chart slices. */
val PAL = IntArray(6)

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
    bar.background = box(C.track, dp(3).toFloat())   // seen on a card and on a grey tile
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
    c.background = box(C.card, dp(20).toFloat(), C.line, 1)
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
    android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C.ripple), box(color, radius, stroke, strokeW), box(-0x1, radius))

/** Copy text marked as sensitive, so Android 13+ hides it in the clipboard preview and keyboard suggestions. */
fun Context.copySecret(t: String) {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    val clip = android.content.ClipData.newPlainText("ReXUI", t)
    if (android.os.Build.VERSION.SDK_INT >= 24) {
        val ex = android.os.PersistableBundle()
        ex.putBoolean(if (android.os.Build.VERSION.SDK_INT >= 33) android.content.ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        clip.description.extras = ex
    }
    cm.setPrimaryClip(clip)
    if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
}

/** Dialog title with the ReXUI logo. */
fun Context.dlgTitle(text: String): android.view.View {
    val r = android.widget.LinearLayout(this)
    r.orientation = android.widget.LinearLayout.HORIZONTAL
    r.gravity = android.view.Gravity.CENTER_VERTICAL
    r.setPadding(dp(24), dp(22), dp(24), dp(4))
    val iv = android.widget.ImageView(this)
    iv.setImageResource(R.drawable.logo)
    val lp = android.widget.LinearLayout.LayoutParams(dp(34), dp(34))
    lp.marginEnd = dp(12)
    r.addView(iv, lp)
    r.addView(label(text, 19f, C.text, true))
    return r
}

/** Text for a number box: no limit = an empty box. */
fun limText(v: Double): String = if (v <= 0.0) "" else if (v == Math.floor(v)) v.toLong().toString() else v.toString()

/** A number box: empty = 0 = no limit. Anything that is not a clear number gives null (never "unlimited" by accident). */
fun numOf(t: CharSequence): Double? {
    val s = t.toString().trim().replace(',', '.')
    if (s.isEmpty()) return 0.0
    return s.toDoubleOrNull()?.takeIf { it in 0.0..1000000.0 }
}
fun intOf(t: CharSequence): Int? = numOf(t)?.takeIf { it == Math.floor(it) }?.toInt()

/** Speed limit in Mbps (empty = full speed) with quick chips. Works for SSH, OpenVPN, UDP and WireGuard users. */
fun Context.slimBox(v: Int): Pair<android.widget.LinearLayout, android.widget.EditText> {
    val box = android.widget.LinearLayout(this)
    box.orientation = android.widget.LinearLayout.VERTICAL
    val h = label(getString(R.string.speed_limit), 13f, C.muted)
    h.setPadding(0, dp(12), 0, dp(6))
    box.addView(h)
    val row = android.widget.LinearLayout(this)
    row.gravity = android.view.Gravity.CENTER_VERTICAL
    val e = input("∞", android.text.InputType.TYPE_CLASS_NUMBER, limText(v.toDouble()))
    e.gravity = android.view.Gravity.CENTER
    row.addView(e, android.widget.LinearLayout.LayoutParams(dp(76), android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
    val hs = android.widget.HorizontalScrollView(this)
    hs.isHorizontalScrollBarEnabled = false
    val chips = android.widget.LinearLayout(this)
    fun draw() {
        chips.removeAllViews()
        val cur = intOf(e.text) ?: -1
        for (x in listOf(0, 5, 10, 20, 50)) {
            val c = chip(if (x == 0) getString(R.string.full_speed) else "$x Mbps", cur == x)
            c.setOnClickListener { e.setText(limText(x.toDouble())); draw() }
            val lp = android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(6)
            chips.addView(c, lp)
        }
    }
    draw()
    hs.addView(chips)
    row.addView(hs, android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    box.addView(row)
    return box to e
}

fun slimKind(k: String) = k == "ssh" || k == "both" || k == "ovpn" || k == "hy2" || k == "wg"


/** 19: text size for the whole app (Small / Normal / Large). */
object Fonts {
    var scale = 1f
    fun load(c: Context) { scale = c.getSharedPreferences("rexui", Context.MODE_PRIVATE).getFloat("font", 1f) }
}

/** 13: data bar colour: normal, 70% amber, 90% red. */
fun barColor(part: Double, normal: Int = C.accent) = when { part >= 0.9 -> C.red; part >= 0.7 -> C.amber; else -> normal }

/** 10: a light tap on the phone when something is done. */
fun android.app.Activity.buzz() {
    try { window.decorView.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.VIRTUAL_KEY) } catch (e: Exception) { }
}

/** 12: "3 d 4 h left" / "5 h left" until a unix time (seconds). */
fun Context.leftText(ts: Long): String {
    val s = ts - System.currentTimeMillis() / 1000
    if (s <= 0) return getString(R.string.expired)
    val d = s / 86400; val h = (s % 86400) / 3600; val m = maxOf(if (s < 60) 1L else 0L, (s % 3600) / 60)   // the last minute is "1m", not "0m"
    return getString(R.string.time_left, if (d > 0) "${d}d ${h}h" else if (h > 0) "${h}h ${m}m" else "${m}m")
}

/** 18: a friendly empty screen: big icon and one line. */
fun Context.emptyBox(icon: String, text: String): android.widget.LinearLayout {
    val v = android.widget.LinearLayout(this)
    v.orientation = android.widget.LinearLayout.VERTICAL
    v.gravity = android.view.Gravity.CENTER_HORIZONTAL
    v.setPadding(dp(24), dp(50), dp(24), dp(20))
    val i = label(icon, 44f, C.muted)
    i.gravity = android.view.Gravity.CENTER
    i.alpha = 0.8f
    v.addView(i)
    val t = label(text, 15f, C.muted)
    t.gravity = android.view.Gravity.CENTER
    t.setPadding(0, dp(12), 0, 0)
    v.addView(t)
    return v
}

/** A password box with an eye at its end: tap to see what was typed, tap again to hide it. */
fun Context.withEye(e: android.widget.EditText): android.view.View {
    val f = android.widget.FrameLayout(this)
    e.setPaddingRelative(dp(14), dp(12), dp(48), dp(12))
    f.addView(e, android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
    val b = android.widget.FrameLayout(this)
    var on = false
    fun draw() { b.removeAllViews(); b.addView(sym(if (on) "▣" else "👁", 20, C.muted), android.widget.FrameLayout.LayoutParams(dp(44), dp(44), android.view.Gravity.CENTER)) }
    draw()
    b.setOnClickListener {
        on = !on
        val at = e.selectionEnd
        e.transformationMethod = if (on) null else android.text.method.PasswordTransformationMethod.getInstance()
        e.setSelection(at.coerceIn(0, e.text.length))
        draw()
    }
    f.addView(b, android.widget.FrameLayout.LayoutParams(dp(44), dp(44), android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END))
    return f
}


/** A small tag in a colour of [Hue]: deep letters on a light tint, or light letters on a dark one. */
fun Context.tagChip(text: String, p: Pair<Int, Int>?): android.widget.TextView {
    val t = label(text, 11f, C.muted, true)
    t.setPadding(dp(8), dp(2), dp(8), dp(2))
    t.maxLines = 1
    t.dress(p)
    return t
}
fun android.widget.TextView.dress(p: Pair<Int, Int>?) {
    val c = if (p == null) C.muted else if (C.light) p.second else p.first
    setTextColor(c)
    background = box(if (p == null) C.card2 else mix(C.card, c, if (C.light) 0.13f else 0.18f), context.dp(8).toFloat())
}

/** "↓ 1.4 Mbps  ↑ 1.6 Mbps" with each part in its own colour. */
fun flows(down: Double, up: Double, gap: String = "  ", tail: String = ""): CharSequence {
    val a = "↓ " + speed(down); val b = "↑ " + speed(up)
    val s = android.text.SpannableStringBuilder(a + gap + b + tail)
    s.setSpan(android.text.style.ForegroundColorSpan(C.down), 0, a.length, 0)
    s.setSpan(android.text.style.ForegroundColorSpan(C.up), a.length + gap.length, a.length + gap.length + b.length, 0)
    return s
}
