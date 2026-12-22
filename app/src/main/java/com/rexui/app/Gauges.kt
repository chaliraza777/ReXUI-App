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

/**
 * Live traffic line. It keeps flowing at the speed of time, a little behind the newest number, so a late answer never makes it
 * stop or jump. The height is a fixed scale (small, middle and big traffic look different), not "the biggest number fills the box".
 * [period] = seconds between two numbers, [seen] = how many of them fit in the width.
 */
class Wave(c: Context, private val period: Float = 5f, private val seen: Int = 13) : View(c) {
    var color = C.accent
    var fillAlpha = 0x38
    private var who = ""
    private var v = listOf<Double>()
    private var base = 0          // running number of v[0]
    private var head = 0f         // running number shown at the right edge now
    private var top = TOP
    private var at = 0L
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val area = Path()

    /** The newest numbers of [key], oldest first. The same list again, or the list moved on by some numbers. */
    fun show(key: String, now: List<Double>) {
        if (key == who && now == v) return
        val step = if (key != who || v.isEmpty()) -1 else (0 until v.size).firstOrNull { k -> now.size >= v.size - k && (0 until v.size - k).all { v[k + it] == now[it] } } ?: -1
        if (step < 0) { base = 0; head = (now.size - 1).toFloat(); at = 0L }
        else base += step
        who = key; v = now
        val last = base + v.size - 1
        if (last - head > 4f) head = last - 1.2f   // back after a while: go on from now
        invalidate()
    }

    private fun part(x: Double) = (Math.log(1 + maxOf(0.0, x) / LOW) / Math.log(1 + top / LOW)).coerceIn(0.0, 1.0).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = System.nanoTime()
        val dt = if (at == 0L) 0f else ((t - at) / 1e9f).coerceIn(0f, 0.1f)
        at = t
        val last = (base + v.size - 1).toFloat()
        val lag = last - head
        if (lag > 0f) head = minOf(last, head + dt / period * (1f + 0.8f * (lag - 1.2f)).coerceIn(0f, 2.5f))
        val want = maxOf(TOP, v.takeLast(seen + 3).maxOrNull() ?: 0.0)
        top += (want - top) * minOf(1.0, dt * 2.0)

        val hi = 3 * d; val lo = h - 3 * d
        val step = w / (seen - 1)
        fun y(i: Int) = lo - part(v[i]) * (lo - hi)
        path.reset()
        var fx = 0f; var px = 0f; var py = lo
        if (v.isEmpty()) { path.moveTo(0f, lo); path.lineTo(w, lo); px = w }
        else {
            val from = maxOf(0, Math.floor((head - base - seen).toDouble()).toInt())
            px = w - (head - base - from) * step; py = y(from)
            if (px > 0f) { path.moveTo(0f, py); path.lineTo(px, py) } else { fx = px; path.moveTo(px, py) }
            for (i in from + 1 until v.size) {
                val nx = px + step; val ny = y(i); val mid = (px + nx) / 2
                path.cubicTo(mid, py, mid, ny, nx, ny)
                px = nx; py = ny
                if (px > w) break
            }
        }
        area.reset()
        area.addPath(path)
        area.lineTo(px, h); area.lineTo(fx, h); area.close()
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h, (color and 0x00FFFFFF) or (fillAlpha shl 24), color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawPath(area, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2 * d
        p.strokeJoin = Paint.Join.ROUND
        p.color = color
        canvas.drawPath(path, p)
        if (last - head > 0.005f || Math.abs(want - top) > want * 0.01) postInvalidateOnAnimation() else at = 0L
    }

    private companion object { const val TOP = 30.0 * 1024 * 1024; const val LOW = 4096.0 }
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
