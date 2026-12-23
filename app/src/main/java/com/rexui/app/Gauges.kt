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

/** The colours of the three gauges. Amber and red stay free: they mean "high". */
fun gaugeColors() = listOf(C.accent, 0xFF3B82F6.toInt(), C.downLine)

/**
 * Live traffic: one line, or two (download and upload). It keeps flowing at the speed of time, a little behind the newest number,
 * so a late answer never makes it stop or jump. With [scaled] a server has its own scale, written in the corner, so a quiet server is read as easily as a busy one.
 * [period] = seconds between two numbers, [seen] = how many of them fit in the width.
 */
class Wave(c: Context, private val period: Float = 5f, private val seen: Int = 13, private val alone: Boolean = false) : View(c) {
    /** colour of the first and the second line */
    var color = C.accent
    var color2 = C.accent
    var fillAlpha = 0x38
    /** a dot at the newest number, and a thin line at zero */
    var dots = false
    /** own scale of this line; with [dots] also its top as text ("500 Mbps") and two thin lines */
    var scaled = false
    private var who = ""
    private var v = listOf<Pair<Double, Double>>()
    private var two = false
    private var base = 0          // running number of v[0]
    private var head = 0f         // running number shown at the right edge now
    private var top = TOP
    private var fresh = true
    private var at = 0L
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val area = Path()

    /** The newest numbers of [key], oldest first. The same list again, or the list moved on by some numbers. */
    fun show(key: String, one: List<Double>, second: List<Double>? = null) {
        two = second != null
        val now = one.mapIndexed { i, x -> x to (second?.getOrNull(i) ?: 0.0) }
        if (key == who && now == v) return
        val step = if (key != who || v.isEmpty()) -1 else (0 until v.size).firstOrNull { k -> now.size >= v.size - k && (0 until v.size - k).all { v[k + it] == now[it] } } ?: -1
        if (step < 0) { base = 0; head = (now.size - 1).toFloat(); at = 0L; if (key != who) fresh = true }
        else base += step
        who = key; v = now
        val last = base + v.size - 1
        if (last - head > 4f) head = last - 1.2f   // back after a while: go on from now
        if (!alone) peaks[key] = v.takeLast(seen + 3).maxOfOrNull { maxOf(it.first, it.second) } ?: 0.0
        invalidate()
    }

    /** 0.05 ... 1, 1.5, 2, 3, 5, 7.5, 10 ... Mbps: the first round number above [bps] (bytes per second). */
    private fun round(bps: Double): Double {
        val m = maxOf(bps * 8 / 1e6 * 1.12, 0.05)
        var k = Math.pow(10.0, Math.floor(Math.log10(m)))
        for (f in doubleArrayOf(1.0, 1.5, 2.0, 3.0, 5.0, 7.5, 10.0)) if (m <= k * f) { k *= f; break }
        return k * 1e6 / 8
    }

    private fun part(x: Double) = if (scaled) (maxOf(0.0, x) / top).coerceIn(0.0, 1.0).toFloat() else (Math.log(1 + maxOf(0.0, x) / LOW) / Math.log(1 + top / LOW)).coerceIn(0.0, 1.0).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val w = width - (if (dots) 4 * d else 0f)
        if (w <= 0f || h <= 0f) return
        val t = System.nanoTime()
        val dt = if (at == 0L) 0f else ((t - at) / 1e9f).coerceIn(0f, 0.1f)
        at = t
        val last = (base + v.size - 1).toFloat()
        val lag = last - head
        if (lag > 0f) head = minOf(last, head + dt / period * (1f + 0.8f * (lag - 1.2f)).coerceIn(0f, 2.5f))
        val mine = v.takeLast(seen + 3).maxOfOrNull { maxOf(it.first, it.second) } ?: 0.0
        val want = if (scaled) round(mine) else maxOf(TOP, mine, if (alone) 0.0 else peaks.values.maxOrNull() ?: 0.0)
        if (scaled && fresh) { top = want; fresh = false }   // a new server starts on its own scale
        top += (want - top) * minOf(1.0, dt * 2.0)

        if (dots) { p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = C.line; path.reset(); path.moveTo(0f, h - d); path.lineTo(w, h - d); canvas.drawPath(path, p) }
        if (scaled && dots) {   // half and top of the scale
            for (q in floatArrayOf(0.5f, 1f)) { val y = (h - 3 * d) - q * (h - 7 * d); path.reset(); path.moveTo(0f, y); path.lineTo(w, y); canvas.drawPath(path, p) }
        }
        if (two) line(canvas, w, h, color2) { it.second }
        line(canvas, w, h, color) { it.first }
        if (scaled && dots) { p.style = Paint.Style.FILL; p.color = C.muted; p.textSize = 9.5f * d; p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; canvas.drawText(speed(want).replace(".0 ", " "), 2 * d, 14 * d, p); p.isFakeBoldText = false }
        if (last - head > 0.005f || Math.abs(want - top) > want * 0.01) postInvalidateOnAnimation() else at = 0L
    }

    private fun line(canvas: Canvas, w: Float, h: Float, col: Int, of: (Pair<Double, Double>) -> Double) {
        val hi = 4 * d; val lo = h - 3 * d
        val step = w / (seen - 1)
        fun y(i: Int) = lo - part(of(v[i])) * (lo - hi)
        path.reset()
        var fx = 0f; var px = 0f; var py = lo
        var ex = w; var ey = lo       // where the line meets the right edge
        if (v.isEmpty()) { path.moveTo(0f, lo); path.lineTo(w, lo); px = w }
        else {
            val from = maxOf(0, Math.floor((head - base - seen).toDouble()).toInt())
            px = w - (head - base - from) * step; py = y(from)
            if (px > 0f) { path.moveTo(0f, py); path.lineTo(px, py) } else { fx = px; path.moveTo(px, py) }
            ex = px; ey = py
            for (i in from + 1 until v.size) {
                val nx = px + step; val ny = y(i); val mid = (px + nx) / 2
                path.cubicTo(mid, py, mid, ny, nx, ny)
                if (px < w) {
                    // the point of this curve at the edge: x goes up all the way, so halving finds it
                    val goal = minOf(1f, (w - px) / step); var a = 0f; var b = 1f
                    if (goal < 1f) for (k in 0..11) { val m = (a + b) / 2; if (1.5f * m * (1 - m) + m * m * m < goal) a = m else b = m }
                    ex = minOf(w, nx); ey = py + (ny - py) * b * b * (3 - 2 * b)
                }
                px = nx; py = ny
                if (px > w) break
            }
        }
        area.reset()
        area.addPath(path)
        area.lineTo(px, h); area.lineTo(fx, h); area.close()
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h, (col and 0x00FFFFFF) or (fillAlpha shl 24), col and 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawPath(area, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2 * d
        p.strokeJoin = Paint.Join.ROUND
        p.color = col
        canvas.drawPath(path, p)
        canvas.restore()
        if (dots && v.isNotEmpty()) { p.style = Paint.Style.FILL; canvas.drawCircle(ex, ey, 3.2f * d, p) }
    }

    companion object {
        private const val TOP = 62.5e6    // 500 Mbps
        private const val LOW = 1.25e6    // 10 Mbps
        private val peaks = HashMap<String, Double>()
        /** a removed server must not hold the scale */
        fun keep(ids: Set<String>) { peaks.keys.retainAll(ids) }
    }
}

/** First letter of a user with his data use as a ring around it. */
class UserBadge(c: Context, private val onColour: Boolean = false) : View(c) {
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
        p.color = if (onColour) 0x40FFFFFF else C.card2
        canvas.drawCircle(cx, cy, rad, p)
        if (part >= 0.005f) { p.color = ring; r.set(cx - rad, cy - rad, cx + rad, cy + rad); canvas.drawArc(r, -90f, 360f * part.coerceIn(0.02f, 1f), false, p) }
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

/** What a speed meter shows now. Kept outside the view: a list row made again goes on from the same place. */
class MeterAt { var goal = 0.0; var shown = 0.0; var at = 0L }

/** Speedometer in Mbps, 0 to 10 Gbps. The scale is not even, so slow and fast servers can both be read. [small] = without the numbers around it. */
class Meter(c: Context, private val m: MeterAt, private val unit: String, private val small: Boolean = false) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = System.nanoTime()
        val dt = if (m.at == 0L) 0f else ((t - m.at) / 1e9f).coerceIn(0f, 0.1f)
        m.at = t
        m.shown += (m.goal - m.shown) * minOf(1f, dt * 4f)
        if (Math.abs(m.goal - m.shown) < maxOf(0.05, m.goal * 0.002)) m.shown = m.goal
        val rad = if (small) minOf(width / 2f - 5 * d, (height - 10 * d) / 1.5f) else minOf(width / 2f - 34 * d, (height - 48 * d) / 1.5f)
        if (rad <= 0f) return
        val cx = width / 2f; val cy = (if (small) 5 * d else 30 * d) + rad
        r.set(cx - rad, cy - rad, cx + rad, cy + rad)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = (if (small) 8 else 12) * d
        p.color = C.card2
        canvas.drawArc(r, FROM, SWEEP, false, p)
        p.color = if (unit.contains('↓')) C.downLine else C.accent   // the colours of download and upload
        val part = part(m.shown)
        if (part > 0.004f) canvas.drawArc(r, FROM, SWEEP * part, false, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = false
        p.color = C.muted
        p.textSize = 10 * d
        if (!small) for (v in MARKS) {
            val a = Math.toRadians((FROM + SWEEP * part(v)).toDouble()); val k = rad + 20 * d
            canvas.drawText(if (v >= 1000) (v / 1000).toInt().toString() + "G" else v.toInt().toString(), cx + (k * Math.cos(a)).toFloat(), cy + (k * Math.sin(a)).toFloat() + 4 * d, p)
        }
        p.textSize = (if (small) 10 else 12) * d
        canvas.drawText(unit, cx, cy + (if (small) 19 else 24) * d, p)
        p.color = C.text
        p.isFakeBoldText = true
        p.textSize = (if (small) 22 else 34) * d
        canvas.drawText(String.format(java.util.Locale.US, if (m.shown < 9.95) "%.1f" else "%.0f", m.shown), cx, cy + 6 * d, p)
        if (m.shown != m.goal) postInvalidateOnAnimation() else m.at = 0L
    }

    private fun part(v: Double) = (Math.log(1 + maxOf(0.0, v) / 50) / Math.log(201.0)).coerceIn(0.0, 1.0).toFloat()

    private companion object { const val FROM = 150f; const val SWEEP = 240f; val MARKS = doubleArrayOf(0.0, 100.0, 500.0, 1000.0, 5000.0, 10000.0) }
}
