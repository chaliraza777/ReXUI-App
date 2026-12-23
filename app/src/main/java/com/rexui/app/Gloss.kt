package com.rexui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

fun mix(a: Int, b: Int, part: Float): Int {
    fun c(s: Int) = (((a shr s) and 255) * (1 - part) + ((b shr s) and 255) * part).toInt() shl s
    return c(24) or c(16) or c(8) or c(0)
}
fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/**
 * Solid 3D tile: deeper towards the lower right, a soft light from the upper left, a bright upper edge and a dark lower edge.
 */
class Solid(private val hi: Int, private val low: Int, private val radius: Float, private val d: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private fun edge(canvas: Canvas, l: Float, t: Float, w: Float, h: Float, width: Float, a: Int, b: Int) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        val k = width / 2
        r.set(l + k, t + k, l + w - k, t + h - k)
        p.shader = LinearGradient(0f, t, 0f, t + h, a, b, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, radius - k, radius - k, p)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val l = b.left.toFloat(); val t = b.top.toFloat(); val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        p.style = Paint.Style.FILL
        r.set(l, t, l + w, t + h)
        p.shader = LinearGradient(l, t, l + w * 0.75f, t + h, hi, low, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, radius, radius, p)
        p.shader = RadialGradient(l + w * 0.28f, t + h * 0.12f, maxOf(w, h) * 0.75f, 0x2BFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, radius, radius, p)
        edge(canvas, l, t, w, h, 1.6f * d, 0x00000000, 0x33000000)
        edge(canvas, l, t, w, h, 1.1f * d, 0x80FFFFFF.toInt(), 0x0AFFFFFF)
        p.shader = null
    }

    override fun getOutline(outline: Outline) { outline.setRoundRect(bounds, radius) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The 3D tile in a colour of the theme (accent, amber, red, ...). */
fun Context.solid(col: Int, radiusDp: Int): Drawable {
    val (hi, low) = when (col) {   // clear, full colours: mixing with white or grey made them look washed out
        C.accent -> 0xFF9D6EFF.toInt() to 0xFF5423D2.toInt()
        C.red -> 0xFFFF6F7D.toInt() to 0xFFC81F3E.toInt()
        C.amber -> 0xFFF7A02E.toInt() to 0xFFBF6200.toInt()
        C.green -> 0xFF2CC58C.toInt() to 0xFF08784F.toInt()
        else -> mix(col, -1, 0.15f) to mix(col, 0xFF000000.toInt(), 0.25f)
    }
    return Solid(hi, low, dp(radiusDp).toFloat(), resources.displayMetrics.density)
}

/** The 3D tile in the icon's own colour. */
fun Context.solid(p: Pair<Int, Int>, radiusDp: Int): Drawable = Solid(p.first, p.second, dp(radiusDp).toFloat(), resources.displayMetrics.density)

/** One row of a card that goes on over several rows: round corners only at its first and last row, a thin line between two rows. */
class Slab(private val fill: Int, private val line: Int, private val radius: Float, private val first: Boolean, private val last: Boolean, private val inset: Float, private val d: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        canvas.save()
        canvas.clipRect(b)
        val k = d / 2
        val over = radius * 2 + d   // what is beyond the row is cut off, so only the straight sides stay
        r.set(b.left + k, b.top + (if (first) k else -over), b.right - k, b.bottom - (if (last) k else -over))
        p.style = Paint.Style.FILL; p.color = fill
        canvas.drawRoundRect(r, radius, radius, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = line
        canvas.drawRoundRect(r, radius, radius, p)
        if (!last) canvas.drawLine(b.left + inset, b.bottom - k, b.right - inset, b.bottom - k, p)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
fun Context.slab(fill: Int, first: Boolean, last: Boolean): Drawable {
    val d = resources.displayMetrics.density
    fun s(c: Int) = Slab(c, C.line, dp(20).toFloat(), first, last, dp(14).toFloat(), d)
    return android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C.ripple), s(fill), s(-1))
}

/** Lift a tile a little, with a shadow in its own colour. */
fun android.view.View.lift(col: Int, h: Int = 4) {
    elevation = context.dp(h).toFloat()
    if (android.os.Build.VERSION.SDK_INT >= 28) { outlineSpotShadowColor = col; outlineAmbientShadowColor = col }
    // the boxes around it must not cut the shadow (it showed as a square corner)
    addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: android.view.View) {
            var p = v.parent
            for (i in 0..2) {
                val g = p as? android.view.ViewGroup ?: return
                if (g is android.widget.ScrollView || g is android.widget.AbsListView) return
                g.clipChildren = false; g.clipToPadding = false
                p = g.parent
            }
        }
        override fun onViewDetachedFromWindow(v: android.view.View) {}
    })
}

/** An icon on its tile. Flags and text signs, which are not our line icons, stay on a quiet box. */
fun Context.tile(ic: String, sizeDp: Int, col: Int, radiusDp: Int): android.view.View {
    if (!hasSym(ic) && ic != "Aa") return sym(ic, sizeDp, col).also { it.background = box(C.card2, dp(radiusDp).toFloat()) }
    val own = if (col == C.accent) Hue.of(ic) else null   // accent = no meaning of its own here
    if (own != null) return sym(ic, sizeDp, android.graphics.Color.WHITE).also { it.background = solid(own, radiusDp); it.lift(own.second) }
    return sym(ic, sizeDp, android.graphics.Color.WHITE).also { it.background = solid(col, radiusDp); it.lift(if (col == C.accent) C.fill else col) }
}

/** Icon lines run from a lighter to a deeper tone. */
fun toneTop(c: Int) = if (c == -1) c else mix(c, -1, if (C.light) 0.30f else 0.45f)
fun toneLow(c: Int) = if (c == -1) c else mix(c, 0xFF000000.toInt(), if (C.light) 0.12f else 0.10f)
