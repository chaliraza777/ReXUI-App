package com.rexui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator

/** Round gauge (CPU, RAM, disk). A new number glides to its place instead of jumping. */
class Ring(c: Context) : View(c) {
    var color = C.accent
    private var goal = -1
    private var shown = 0f
    private var key = ""
    private var anim: ValueAnimator? = null
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    /** key = whose number this is: a row used again for another server does not glide between two servers. */
    fun set(who: String, v: Int) {
        val x = v.coerceIn(0, 100)
        if (who == key && x == goal) return
        val same = who == key || key.isEmpty()
        key = who; goal = x
        anim?.cancel()
        if (!same) { shown = x.toFloat(); invalidate(); return }
        anim = ValueAnimator.ofFloat(shown, x.toFloat()).also { a ->
            a.duration = 1100
            a.interpolator = DecelerateInterpolator(1.6f)
            a.addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            a.start()
        }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); anim?.cancel(); if (goal >= 0) shown = goal.toFloat() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val sw = 5 * d
        val s = minOf(width, height).toFloat() - sw
        val l = (width - s) / 2; val t = (height - s) / 2
        r.set(l, t, l + s, t + s)
        p.style = Paint.Style.STROKE
        p.strokeWidth = sw
        p.strokeCap = Paint.Cap.ROUND
        p.color = C.card2
        canvas.drawArc(r, 135f, 270f, false, p)
        p.color = if (shown >= 90) C.red else if (shown >= 75) C.amber else color
        if (shown > 0.4f) canvas.drawArc(r, 135f, 270f * shown / 100f, false, p)
        p.style = Paint.Style.FILL
        p.color = C.text
        p.textSize = 13 * d
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = true
        canvas.drawText("${Math.round(shown)}%", width / 2f, height / 2f + 4.5f * d, p)
    }
}

/** Live traffic line: it flows to the left all the time, from one answer of the server to the next. */
class Wave(c: Context) : View(c) {
    var color = C.accent
    var fillAlpha = 0x30
    private var vals = listOf<Double>()
    private var key = ""
    private var count = -1
    private var t = 1f
    private var max = 1.0; private var maxFrom = 1.0
    private var lastAt = 0L
    private var anim: ValueAnimator? = null
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val area = Path()
    private val seen = 22   // points across the width

    /** n = how many numbers came for [who] since the screen opened (one more = one new point at the end). */
    fun show(who: String, n: Int, v: List<Double>) {
        if (who == key && n == count) return
        val flow = who == key && n == count + 1 && v.size > 1
        val now = android.os.SystemClock.elapsedRealtime()
        val gap = (now - lastAt).coerceIn(1500, 6000)
        key = who; count = n; lastAt = now
        vals = v.takeLast(seen + 2)
        maxFrom = max
        max = maxOf(vals.maxOrNull() ?: 0.0, 1.0)
        anim?.cancel()
        if (!flow) { maxFrom = max; t = 1f; invalidate(); return }
        t = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).also { a ->
            a.duration = gap
            a.interpolator = LinearInterpolator()
            a.addUpdateListener { t = it.animatedValue as Float; invalidate() }
            a.start()
        }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); anim?.cancel(); t = 1f }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val top = 3 * d; val base = h - 3 * d
        val m = maxFrom + (max - maxFrom) * minOf(1f, t * 2.5f)
        fun y(v: Double) = base - ((v / m).coerceIn(0.0, 1.0) * (base - top)).toFloat()
        val n = vals.size
        path.reset()
        if (n == 0) { path.moveTo(0f, base); path.lineTo(w, base) }
        else {
            val step = w / (seen - 1)
            fun x(i: Int) = w - (n - 1 - i) * step + (1f - t) * step
            var px = x(0); var py = y(vals[0])
            // not enough numbers yet: a quiet line up to the first one
            if (px > 0f) { path.moveTo(0f, py); path.lineTo(px, py) } else path.moveTo(px, py)
            for (i in 1 until n) {
                val nx = x(i); val ny = y(vals[i]); val mid = (px + nx) / 2
                path.cubicTo(mid, py, mid, ny, nx, ny)
                px = nx; py = ny
            }
            if (px < w) path.lineTo(w, py)
        }
        area.reset()
        area.addPath(path)
        area.lineTo(w + w / seen, h); area.lineTo(0f, h); area.close()
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h, (color and 0x00FFFFFF) or (fillAlpha shl 24), color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawPath(area, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2 * d
        p.strokeJoin = Paint.Join.ROUND
        p.color = color
        canvas.drawPath(path, p)
    }
}

/** First letter of a user with his data use as a ring around it. */
class UserBadge(c: Context) : View(c) {
    private var letter = ""; private var color = 0; private var part = -1f; private var ring = 0
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    fun set(l: String, col: Int, share: Float, ringCol: Int) {
        if (l == letter && col == color && share == part && ringCol == ring) return
        letter = l; color = col; part = share; ring = ringCol
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f; val cy = height / 2f
        val rad = minOf(cx, cy) - 1.5f * d
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 3 * d
        p.color = C.card2
        canvas.drawCircle(cx, cy, rad, p)
        if (part > 0f) { p.color = ring; r.set(cx - rad, cy - rad, cx + rad, cy + rad); canvas.drawArc(r, -90f, 360f * part.coerceIn(0.02f, 1f), false, p) }
        p.style = Paint.Style.FILL
        p.color = color
        canvas.drawCircle(cx, cy, rad - 4.5f * d, p)
        p.color = android.graphics.Color.WHITE
        p.textSize = 14 * d
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = true
        canvas.drawText(letter, cx, cy + 5 * d, p)
    }
}
