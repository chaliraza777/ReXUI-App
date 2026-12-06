package com.rexui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Simple bar chart: one bar per day. */
class Bars(ctx: Context) : View(ctx) {
    var values = DoubleArray(0)
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = values.size
        if (n == 0) return
        val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val w = width.toFloat() / n
        val gap = w * 0.18f
        val h = height.toFloat()
        val rad = w * 0.25f
        for (i in 0 until n) {
            val v = values[i]
            val bh = if (v <= 0) h * 0.02f else maxOf(h * 0.04f, (v / max * h).toFloat())
            p.color = if (i == n - 1) C.green else C.accent
            r.set(i * w + gap, h - bh, (i + 1) * w - gap, h)
            canvas.drawRoundRect(r, rad, rad, p)
        }
    }
}
