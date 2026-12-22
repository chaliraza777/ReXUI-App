package com.rexui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

fun mix(a: Int, b: Int, part: Float): Int {
    fun c(s: Int) = (((a shr s) and 255) * (1 - part) + ((b shr s) and 255) * part).toInt() shl s
    return c(24) or c(16) or c(8) or c(0)
}
fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/** Glass look: a soft gradient, a light shine over the upper half and a thin bright edge. */
class Gloss(private val top: Int, private val bottom: Int, private val radius: Float, private val shine: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val l = b.left.toFloat(); val t = b.top.toFloat(); val w = b.width().toFloat(); val h = b.height().toFloat()
        p.style = Paint.Style.FILL
        r.set(l, t, l + w, t + h)
        p.shader = LinearGradient(0f, t, 0f, t + h, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, radius, radius, p)
        canvas.save()
        path.reset(); path.addRoundRect(r, radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        // the shine ends in a gentle curve
        path.reset()
        path.moveTo(l, t); path.lineTo(l + w, t); path.lineTo(l + w, t + h * 0.38f)
        path.quadTo(l + w / 2, t + h * 0.62f, l, t + h * 0.38f); path.close()
        p.shader = LinearGradient(0f, t, 0f, t + h * 0.55f, alpha(-1, shine), alpha(-1, shine / 6), Shader.TileMode.CLAMP)
        canvas.drawPath(path, p)
        canvas.restore()
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f
        r.set(l + 0.75f, t + 0.75f, l + w - 0.75f, t + h - 0.75f)
        p.shader = LinearGradient(0f, t, 0f, t + h, alpha(-1, minOf(255, shine + 50)), alpha(top, 0x30), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, radius, radius, p)
        p.shader = null
    }

    override fun getOutline(outline: Outline) { outline.setRoundRect(bounds, radius) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Glossy box behind an icon, tinted with the icon's colour. */
fun Context.glass(col: Int, radiusDp: Int): Drawable = if (C.light) Gloss(alpha(col, 0x1E), alpha(col, 0x3A), dp(radiusDp).toFloat(), 0xB0)
    else Gloss(alpha(col, 0x4A), alpha(col, 0x20), dp(radiusDp).toFloat(), 0x2E)

/** The same for something to press. */
fun Context.glassPress(col: Int, radiusDp: Int): Drawable = android.graphics.drawable.RippleDrawable(
    android.content.res.ColorStateList.valueOf(C.ripple), glass(col, radiusDp), box(-1, dp(radiusDp).toFloat()))

/** Icon lines run from a lighter to a deeper tone. */
fun toneTop(c: Int) = mix(c, -1, if (C.light) 0.30f else 0.45f)
fun toneLow(c: Int) = mix(c, 0xFF000000.toInt(), if (C.light) 0.12f else 0.10f)
