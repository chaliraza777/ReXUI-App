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

/** Simple line icons for the bottom tabs: 0 servers, 1 users, 2 bell, 3 gear. */
class Icon(ctx: Context, private val kind: Int) : View(ctx) {
    var color = C.muted
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        val ox = (width - s) / 2; val oy = (height - s) / 2
        p.shader = LinearGradient(0f, oy, 0f, oy + s, toneTop(color), toneLow(color), Shader.TileMode.CLAMP)
        fun x(v: Float) = ox + v * s / 24f
        fun y(v: Float) = oy + v * s / 24f
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = s / 12f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        when (kind) {
            0 -> {
                r.set(x(3f), y(3.5f), x(21f), y(10.5f)); canvas.drawRoundRect(r, s / 10, s / 10, p)
                r.set(x(3f), y(13.5f), x(21f), y(20.5f)); canvas.drawRoundRect(r, s / 10, s / 10, p)
                p.style = Paint.Style.FILL
                canvas.drawCircle(x(7f), y(7f), s / 18, p); canvas.drawCircle(x(7f), y(17f), s / 18, p)
            }
            1 -> {
                canvas.drawCircle(x(9f), y(8f), s / 6.5f, p)
                r.set(x(2.5f), y(14f), x(15.5f), y(26f)); canvas.drawArc(r, 180f, 180f, false, p)
                path.reset(); path.moveTo(x(15.5f), y(4.6f)); path.quadTo(x(19.5f), y(8f), x(15.5f), y(11.4f)); canvas.drawPath(path, p)
                path.reset(); path.moveTo(x(18f), y(14.6f)); path.quadTo(x(21.5f), y(16.5f), x(21.5f), y(20f)); canvas.drawPath(path, p)
            }
            2 -> {
                path.reset()
                path.moveTo(x(4f), y(17.5f)); path.lineTo(x(20f), y(17.5f))
                path.quadTo(x(18f), y(15.5f), x(18f), y(11f))
                path.quadTo(x(18f), y(4f), x(12f), y(4f))
                path.quadTo(x(6f), y(4f), x(6f), y(11f))
                path.quadTo(x(6f), y(15.5f), x(4f), y(17.5f))
                canvas.drawPath(path, p)
                r.set(x(9.5f), y(17.5f), x(14.5f), y(22f)); canvas.drawArc(r, 0f, 180f, false, p)
            }
            4 -> {
                canvas.drawCircle(x(12f), y(12f), s * 9f / 24f, p)
                r.set(x(8f), y(3f), x(16f), y(21f)); canvas.drawOval(r, p)
                canvas.drawLine(x(3.5f), y(9f), x(20.5f), y(9f), p)
                canvas.drawLine(x(3.5f), y(15f), x(20.5f), y(15f), p)
            }
            else -> {
                canvas.drawCircle(x(12f), y(12f), s / 8f, p)
                canvas.drawCircle(x(12f), y(12f), s / 3.4f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val c = Math.cos(a).toFloat(); val sn = Math.sin(a).toFloat()
                    canvas.drawLine(x(12f + 7.2f * c), y(12f + 7.2f * sn), x(12f + 10f * c), y(12f + 10f * sn), p)
                }
            }
        }
    }
}
