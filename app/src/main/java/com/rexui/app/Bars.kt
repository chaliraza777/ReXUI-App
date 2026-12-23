package com.rexui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/**
 * Bar chart: one bar per day (or hour). Tap / slide on a bar to see its date and amount on top.
 * labels = date of each bar, shown under the chart (first, middle, last) and on top for the picked bar.
 */
class Bars(ctx: Context) : View(ctx) {
    var values = DoubleArray(0)
        set(v) { field = v; sel = v.size - 1; invalidate() }
    /** how much of each bar is upload (shown on top of the download part); null = one colour */
    var ups: DoubleArray? = null
        set(v) { field = v; invalidate() }
    var labels: Array<String> = arrayOf()
        set(v) { field = v; invalidate() }
    var fmt: (Double) -> String = { size(it) }
    private var sel = -1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val d = ctx.resources.displayMetrics.density
    private val top = 22 * d
    private val bottom = 16 * d

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val n = values.size
        if (n == 0) return false
        if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            val i = (e.x / (width.toFloat() / n)).toInt().coerceIn(0, n - 1)
            if (i != sel) { sel = i; invalidate() }
            return true
        }
        if (e.action == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = values.size
        if (n == 0) return
        val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val w = width.toFloat() / n
        val gap = w * 0.2f
        val ch = height - top - bottom
        val rad = minOf(w * 0.3f, 4 * d)
        for (i in 0 until n) {
            val v = values[i]
            r.set(i * w + gap, top, (i + 1) * w - gap, top + ch)
            p.color = C.track
            canvas.drawRoundRect(r, rad, rad, p)
            if (v > 0) {
                val bh = maxOf(3 * d, (v / max * ch).toFloat())
                val u = ups?.getOrNull(i)?.let { (it / v).coerceIn(0.0, 1.0).toFloat() }
                val soft = sel in 0 until n && i != sel
                r.set(i * w + gap, top + ch - bh, (i + 1) * w - gap, top + ch)
                p.color = if (u == null) C.accent else C.downLine
                if (soft) p.alpha = 0xA6   // the picked bar is the strong one
                canvas.drawRoundRect(r, rad, rad, p)
                if (u != null && u > 0f) {
                    val at = r.top + maxOf(1.5f * d, bh * u)
                    canvas.save(); canvas.clipRect(r.left, r.top, r.right, at)
                    p.color = C.card; canvas.drawRoundRect(r, rad, rad, p)
                    p.color = C.up; if (soft) p.alpha = 0xA6
                    canvas.drawRoundRect(r, rad, rad, p)
                    canvas.restore()
                }
            }
        }
        p.textSize = 11 * d
        p.isFakeBoldText = false
        p.color = C.muted
        if (labels.size == n && n > 1) {
            val y = height - 3 * d
            p.textAlign = Paint.Align.LEFT
            canvas.drawText(labels[0], 0f, y, p)
            p.textAlign = Paint.Align.CENTER
            canvas.drawText(labels[n / 2], (n / 2 + 0.5f) * w, y, p)
            p.textAlign = Paint.Align.RIGHT
            canvas.drawText(labels[n - 1], width.toFloat(), y, p)
        }
        if (sel in 0 until n) {
            val t = (if (labels.size == n) labels[sel] + "  ·  " else "") + fmt(values[sel])
            p.textSize = 12 * d
            p.isFakeBoldText = true
            p.color = C.text
            val x = ((sel + 0.5f) * w).coerceAtMost(width - p.measureText(t) / 2).coerceAtLeast(p.measureText(t) / 2)
            p.textAlign = Paint.Align.CENTER
            canvas.drawText(t, x, 14 * d, p)
        }
    }
}
