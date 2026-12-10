package com.rexui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** Line chart with a soft fill under it. Used small (sparkline) and big (24 h speed). */
class Line(ctx: Context) : View(ctx) {
    var values = DoubleArray(0)
        set(v) { field = v; invalidate() }
    var second: DoubleArray? = null
        set(v) { field = v; invalidate() }
    var color = C.accent
    var color2 = C.purple
    var fill = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun draw(canvas: Canvas, v: DoubleArray, max: Double, col: Int, withFill: Boolean) {
        val n = v.size
        if (n < 2) return
        val w = width.toFloat(); val h = height.toFloat()
        val pad = h * 0.08f
        path.reset()
        for (i in 0 until n) {
            val x = i * w / (n - 1)
            val y = h - pad - (v[i] / max * (h - 2 * pad)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (withFill) {
            val f = Path(path)
            f.lineTo(w, h); f.lineTo(0f, h); f.close()
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, 0f, h, (col and 0x00FFFFFF) or 0x55000000, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawPath(f, p)
            p.shader = null
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = context.resources.displayMetrics.density * 1.8f
        p.strokeJoin = Paint.Join.ROUND
        p.color = col
        canvas.drawPath(path, p)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = second
        val max = maxOf(values.maxOrNull() ?: 0.0, s?.maxOrNull() ?: 0.0).takeIf { it > 0 } ?: 1.0
        draw(canvas, values, max, color, fill)
        if (s != null) draw(canvas, s, max, color2, fill)
    }
}

/** Ring chart: one slice per value. */
class Donut(ctx: Context) : View(ctx) {
    var values = DoubleArray(0)
        set(v) { field = v; invalidate() }
    var center = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = context.resources.displayMetrics.density
        val sw = 14 * d
        val size = minOf(width, height).toFloat()
        val l = (width - size) / 2 + sw / 2
        val t = (height - size) / 2 + sw / 2
        r.set(l, t, l + size - sw, t + size - sw)
        p.style = Paint.Style.STROKE
        p.strokeWidth = sw
        val sum = values.sum()
        if (sum <= 0) { p.color = C.card2; canvas.drawArc(r, 0f, 360f, false, p) }
        else {
            var a = -90f
            values.forEachIndexed { i, v ->
                val sweep = (v / sum * 360).toFloat()
                p.color = PAL[i % PAL.size]
                canvas.drawArc(r, a, maxOf(0f, sweep - 1.5f), false, p)
                a += sweep
            }
        }
        if (center.isNotEmpty()) {
            p.style = Paint.Style.FILL
            p.color = C.text
            p.textSize = 15 * d
            p.textAlign = Paint.Align.CENTER
            p.isFakeBoldText = true
            canvas.drawText(center, width / 2f, height / 2f + 5 * d, p)
        }
    }
}
