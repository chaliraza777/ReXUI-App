package com.rexui.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The faces of the assistant. [o] eye open (below 0 = laughing), [lx] [ly] where it looks, [br] [ba] brows: angle and how much one sees them, [ch] cheeks, [sh] shaking, [bob] [bs] up and down: how far, how fast, [arm] hands up, [red] [pale] colour, [tilt] leaning. */
enum class Look(val o: Float, val lx: Float, val ly: Float, val br: Float, val ba: Float, val ch: Float, val sh: Float, val bob: Float, val bs: Float, val arm: Float, val red: Float, val pale: Float, val tilt: Float) {
    IDLE(1f, 0f, 0f, 0f, 0f, 1f, 0f, 6f, 2f, 0f, 0f, 0f, 0f),
    THINK(0.95f, 9f, -10f, -0.18f, 0.8f, 0.6f, 0f, 4f, 1.3f, 0.35f, 0f, 0f, 0.09f),
    YAWN(0.05f, 0f, 0f, 0.1f, 0.5f, 1f, 0f, 3f, 1f, 0.7f, 0f, 0f, -0.05f),
    SLEEP(0f, 0f, 0f, 0f, 0f, 1f, 0f, 9f, 0.75f, -0.35f, 0f, 0f, 0.13f),
    WAKE(1.25f, 0f, -3f, -0.12f, 0.9f, 0.8f, 2.2f, 3f, 5f, 0.9f, 0f, 0.15f, 0f),
    PANIC(1.3f, 0f, 0f, -0.42f, 1f, 0f, 4.2f, 4f, 9f, 1f, 0f, 0.6f, 0f),
    ANGRY(0.72f, 0f, 2f, 0.5f, 1f, 1.5f, 1.6f, 2f, 6f, -0.6f, 0.55f, 0f, 0f),
    DIZZY(1.15f, 0f, 0f, -0.25f, 0.9f, 0.5f, 0f, 5f, 3.2f, 0.55f, 0f, 0.35f, 0f),
    LOVE(-1f, 0f, 0f, 0f, 0f, 1.7f, 0f, 8f, 3f, 0.5f, 0.08f, 0f, -0.08f),
    PARTY(-1f, 0f, 0f, 0f, 0f, 1.2f, 0f, 17f, 6.5f, 1f, 0f, 0f, 0f),
}

/** What the assistant feels now, the same on every screen. Times are SystemClock.uptimeMillis(). */
object Mood {
    private var since = 0L      // nothing to do since then
    private var ev: Look? = null; private var evFor = 0L; private var evEnd = 0L; private var evAt = 0L
    private var next: Look? = null; private var nextFor = 0L   // the feeling that follows
    private var alarm = false
    /** The app was just opened: it waits at the + button. When it gets tired it flies to its bed. */
    var fresh = true
    private var front = 0; private var left = 0L; private var again = true   // screens in front; when the app was left (elapsedRealtime)

    /** A screen comes to the front. The app was closed, or away for more than a minute: a new day begins. */
    fun open(t: Long = SystemClock.uptimeMillis(), real: Long = SystemClock.elapsedRealtime()) {
        if (front++ == 0 && (again || real - left > 60_000)) { again = false; fresh = true; since = t }
    }
    fun close(real: Long = SystemClock.elapsedRealtime()) { front = max(0, front - 1); if (front == 0) left = real }
    /** The last screen is gone for good: the next start is a new one. */
    fun over() { if (front == 0) again = true }

    /** A short feeling. It begins when somebody can see it, and is forgotten when that takes more than a minute. */
    fun show(l: Look, ms: Long, t: Long = SystemClock.uptimeMillis()) { ev = l; evFor = ms; evEnd = 0; evAt = t; next = null }
    /** Somebody touched it. Who wakes it up gets a fright and then a quarrel. */
    fun touch(t: Long = SystemClock.uptimeMillis()) {
        val a = now(t, false); since = t
        if (a == Look.SLEEP) { show(Look.WAKE, 1100, t); next = Look.ANGRY; nextFor = 3400 } else if (a == Look.YAWN) show(Look.WAKE, 1700, t)
    }
    /** Somebody shook it: everything turns, and then it is angry. */
    fun shaken(t: Long = SystemClock.uptimeMillis()) { if (ev == Look.DIZZY) return; show(Look.DIZZY, 2700, t); next = Look.ANGRY; nextFor = 3600 }
    /** A server does not answer / all of them answer again. */
    fun alarm(on: Boolean, t: Long = SystemClock.uptimeMillis()) { if (on == alarm) return; alarm = on; if (on) { ev = null; next = null } else show(Look.PARTY, 3200, t) }
    /** Something happens in the talk: it is awake. Another tab does not wake it. */
    fun seen(t: Long = SystemClock.uptimeMillis()) { since = t }

    fun now(t: Long, busy: Boolean): Look {
        ev?.let { e ->
            if (evEnd == 0L) { if (t - evAt > 60_000) ev = null else evEnd = t + evFor }
            if (ev != null) {
                if (t < evEnd) return e
                ev = null; since = max(since, t)
                next?.let { n -> show(n, nextFor, t); evEnd = t + nextFor; return n }
            }
        }
        if (busy) { since = t; return Look.THINK }
        if (alarm) { since = t; return Look.PANIC }
        val d = t - since
        return if (d < 4_500) Look.IDLE else if (d < 7_000) Look.THINK else if (d < 9_200) Look.YAWN else Look.SLEEP
    }
}

/** Feels a shake: the finger turns round four times within 1.4 seconds, each time after a real way of [way] pixels. */
class Shake(private val way: Float) {
    private val at = FloatArray(2); private val dir = IntArray(2); private val turns = ArrayList<Long>()
    fun start(x: Float, y: Float) { at[0] = x; at[1] = y; dir.fill(0); turns.clear() }
    fun move(x: Float, y: Float, t: Long): Boolean {
        for (i in 0..1) {
            val d = (if (i == 0) x else y) - at[i]
            if (d < way && d > -way) continue
            val g = if (d > 0) 1 else -1
            if (dir[i] != 0 && g != dir[i]) turns.add(t)
            dir[i] = g; at[i] += d
        }
        turns.removeAll { t - it > 1400 }
        if (turns.size < 4) return false
        turns.clear(); return true
    }
}

/** The assistant itself. It is drawn, not a picture, so its face can change; it moves only while one can see it. */
class GoluView(c: Context) : View(c) {
    private val face = GoluFace()
    private var last = 0L
    private val tick = Runnable { invalidate() }
    var onShown: (() -> Unit)? = null   // the screen came to the front
    var onTired: (() -> Unit)? = null   // time for bed
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); removeCallbacks(tick); if (v == VISIBLE) { last = 0; onShown?.invoke(); invalidate() } }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(tick) }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val t = SystemClock.uptimeMillis()
        val still = !ValueAnimator.areAnimatorsEnabled()   // the phone is set to no animations: only the face changes
        val look = Mood.now(t, Chat.busy)
        if (Mood.fresh && (look == Look.YAWN || look == Look.SLEEP)) onTired?.let { post(it) }
        face.step(if (last == 0L) 0f else min(0.1f, (t - last) / 1000f), look, still)
        last = t
        c.save(); c.scale(width / 320f, height / 320f); face.draw(c); c.restore()
        removeCallbacks(tick)
        postDelayed(tick, if (still) 600L else if (look == Look.SLEEP) 50L else 25L)
    }
}

/** Draws it on a field of 320 x 320. */
class GoluFace {
    private class Bit(val k: Char, var x: Float, var y: Float, val vx: Float, var vy: Float, val life: Float, val s: Float = 1f, val col: Int = 0) { var a = 0f }
    private val bits = ArrayList<Bit>()
    private var look = Look.IDLE; private var t = 0f; private var t0 = 0f; private var ph = 0f; private var still = false; private var q = 1f
    private var o = 1f; private var lx = 0f; private var ly = 0f; private var br = 0f; private var ba = 0f; private var ch = 1f; private var sh = 0f; private var bob = 6f; private var arm = 0f; private var red = 0f; private var pale = 0f; private var tilt = 0f

    private fun rnd() = Math.random().toFloat()
    private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun sn(x: Float) = sin(x.toDouble()).toFloat()

    fun step(dt: Float, l: Look, still: Boolean) {
        this.still = still; q = if (still) 0f else 1f
        t += dt
        if (l != look) {
            look = l; t0 = t; bits.clear()
            if (l == Look.PARTY && !still) for (i in 0 until 26) bits.add(Bit('c', 160f + (rnd() - 0.5f) * 60, 120f, (rnd() - 0.5f) * 230, -120f - rnd() * 170, 1.9f, rnd() * 360, CONF[i % CONF.size]))
        }
        val k = if (still) 1f else 1f - exp(-dt * 9.0).toFloat()
        o = mix(o, l.o, k); lx = mix(lx, l.lx, k); ly = mix(ly, l.ly, k); br = mix(br, l.br, k); ba = mix(ba, l.ba, k); ch = mix(ch, l.ch, k); sh = mix(sh, l.sh, k)
        bob = mix(bob, l.bob, k); arm = mix(arm, l.arm, k); red = mix(red, l.red, k); pale = mix(pale, l.pale, k); tilt = mix(tilt, l.tilt, k)
        ph += dt * l.bs
        if (still) return
        fun now(perSecond: Float) = rnd() < dt * perSecond && bits.size < 40
        when (l) {
            Look.SLEEP -> if (now(1f)) bits.add(Bit('z', 240f, 88f, 16f, -26f, 2.8f, 0.6f + rnd() * 0.6f))
            Look.PANIC -> if (now(7f)) bits.add(Bit('d', if (rnd() < 0.5f) 96f else 254f, 98f, (rnd() - 0.5f) * 90, -60f, 0.9f))
            Look.ANGRY -> if (now(6f)) { val r = rnd() < 0.5f; bits.add(Bit('s', if (r) 98f else 252f, 104f, if (r) -22f else 22f, -34f, 1.1f)) }
            Look.LOVE -> if (now(3f)) bits.add(Bit('h', 110f + rnd() * 130, 100f, (rnd() - 0.5f) * 20, -42f, 1.9f, 0.6f + rnd() * 0.7f))
            else -> { }
        }
        for (p in bits) { p.a += dt; p.x += p.vx * dt; p.y += p.vy * dt; if (p.k == 'c') p.vy += 330 * dt else if (p.k == 'd') p.vy += 260 * dt }
        bits.removeAll { it.a >= it.life }
    }

    private val f = Paint(Paint.ANTI_ALIAS_FLAG)
    private val l = Paint(Paint.ANTI_ALIAS_FLAG).also { it.style = Paint.Style.STROKE; it.strokeCap = Paint.Cap.ROUND; it.strokeJoin = Paint.Join.ROUND }
    private val w = Path(); private val r = RectF()

    private fun argb(a: Float, cr: Float, g: Float, b: Float) = (a.toInt().coerceIn(0, 255) shl 24) or (cr.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or b.toInt().coerceIn(0, 255)
    /** A colour of the body: redder when angry, paler when afraid. */
    private fun tint(c: Int): Int {
        var x = (c shr 16 and 255).toFloat(); var y = (c shr 8 and 255).toFloat(); var z = (c and 255).toFloat()
        x = mix(mix(x, 255f, red * 0.62f), 214f, pale * 0.5f); y = mix(mix(y, 120f, red * 0.62f), 226f, pale * 0.5f); z = mix(mix(z, 140f, red * 0.62f), 255f, pale * 0.5f)
        return argb(255f, x, y, z)
    }
    private fun fill(c: Int): Paint { f.shader = null; f.color = c; return f }
    private fun line(c: Int, s: Float): Paint { l.color = c; l.strokeWidth = s; return l }
    private fun grad(s: Shader): Paint { f.color = -1; f.shader = s; return f }
    private fun lin(x0: Float, y0: Float, x1: Float, y1: Float, a: Int, b: Int) = LinearGradient(x0, y0, x1, y1, a, b, Shader.TileMode.CLAMP)
    private fun oval(c: Canvas, x: Float, y: Float, a: Float, b: Float, p: Paint) { r.set(x - a, y - b, x + a, y + b); c.drawOval(r, p) }
    private fun arc(c: Canvas, x: Float, y: Float, a: Float, from: Float, to: Float, p: Paint) { r.set(x - a, y - a, x + a, y + a); c.drawArc(r, from, to - from, false, p) }
    private fun deg(x: Float) = (x * 180 / PI).toFloat()

    private fun hand(c: Canvas, x: Float, y: Float, side: Float, up: Float) {
        c.save(); c.translate(x, y); c.scale(side, 1f); c.rotate(deg(-up * 0.75f))
        w.reset(); w.moveTo(-6f, 20f); w.cubicTo(14f, 26f, 38f, 14f, 44f, -14f); w.cubicTo(46f, -30f, 30f, -30f, 26f, -18f); w.cubicTo(24f, -30f, 10f, -28f, 12f, -14f); w.cubicTo(4f, -20f, -4f, -14f, -6f, -8f); w.close()
        c.drawPath(w, grad(lin(0f, -26f, 34f, 22f, tint(0xFAF7FF), tint(0xB09BF6)))); c.drawPath(w, line(tint(0xBEACFA), 2.5f)); c.restore()
    }

    fun draw(c: Canvas) {
        val sx = sn(t * 47) * sh * q; val up = sn(ph) * bob * q; val breath = sn(ph) * 0.012f * (if (bob > 7) 1.8f else 1f) * q
        c.save(); c.translate(160 + sx, 262f); c.rotate(deg(tilt + sn(ph * 0.5f) * 0.025f * q + (if (look == Look.DIZZY) sn(t * 3.4f) * 0.15f * q else 0f))); c.scale(1 + breath, 1 - breath); c.translate(-160f, -256f - up)
        // ---- tail ----
        c.save(); c.translate(100f, 230f); c.rotate(deg(sn(ph * 1.2f) * 0.072f * (if (look == Look.ANGRY) 1.8f else 1f) * q)); c.translate(-100f, -230f)
        w.reset(); w.moveTo(28f, 198f); w.cubicTo(12f, 238f, 42f, 268f, 78f, 264f); w.cubicTo(104f, 262f, 124f, 250f, 132f, 234f); w.lineTo(98f, 204f); w.cubicTo(88f, 226f, 42f, 236f, 28f, 198f); w.close()
        c.drawPath(w, grad(lin(20f, 200f, 130f, 250f, tint(0xCEBEFF), tint(0x764EE8))))
        w.reset(); w.moveTo(49f, 200f); w.lineTo(70f, 214f); w.lineTo(48f, 226f); w.close(); w.moveTo(80f, 192f); w.lineTo(98f, 196f); w.lineTo(75f, 209f); w.close(); c.drawPath(w, fill(tint(0x7C4DFF)))
        w.reset(); w.moveTo(33f, 216f); w.quadTo(40f, 243f, 68f, 244f); c.drawPath(w, line(0x99FFFFFF.toInt(), 5f)); c.restore()
        // ---- the ball on its head ----
        val hx = (sn(ph * 1.6f) * 3 + (if (look == Look.PANIC) sn(t * 30) * 4 else 0f)) * q + (if (look == Look.SLEEP) 9f else 0f)
        w.reset(); w.moveTo(175f, 80f); w.quadTo(177f, 62f, 190f + hx * 0.5f, 58f); c.drawPath(w, line(tint(0x9E80FA), 9f))
        val red1 = look == Look.PANIC && sn(t * 11) >= 0
        c.drawCircle(194 + hx, 55f, 15f, grad(RadialGradient(190 + hx, 50f, 18f, if (red1) 0xFFFF9AA8.toInt() else 0xFFA98BFF.toInt(), if (red1) 0xFFE11D48.toInt() else 0xFF6A35EA.toInt(), Shader.TileMode.CLAMP)))
        c.drawCircle(189 + hx, 49f, 4.6f, fill(0xBFFFFFFF.toInt()))
        // ---- hands, body ----
        val wave = if (arm > 0.8f) 0.3f * q else 0f
        hand(c, 93f, 176f, -1f, arm + sn(t * 13) * wave); hand(c, 255f, 172f, 1f, arm + sn(t * 13 + 1.6f) * wave)
        oval(c, 175f, 232f, 64f, 13f, fill(tint(0x6846CD)))
        val h = sn(ph * 1.4f) * 3 * q
        w.reset(); w.moveTo(95f, 156f); w.cubicTo(95f, 104f, 130f, 76f, 175f, 76f); w.cubicTo(220f, 76f, 255f, 104f, 255f, 156f); w.lineTo(255f, 236f)
        w.cubicTo(246f, 256f, 232f, 250f, 222f, 234 + h); w.cubicTo(212f, 221 - h, 204f, 226f, 196f, 240f); w.cubicTo(184f, 257f, 166f, 257f, 154f, 240 + h); w.cubicTo(146f, 226f, 138f, 221 + h, 128f, 234 - h); w.cubicTo(118f, 250f, 104f, 256f, 95f, 236f); w.close()
        c.drawPath(w, fill(tint(0xF6F1FF)))
        c.drawPath(w, grad(RadialGradient(158f, 130f, 138f, intArrayOf(0x00FFFFFF, tint(0xEEE7FF) and 0xFFFFFF or 0x66000000, tint(0x8E6CF2)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)))
        c.drawPath(w, line(tint(0xBAA6FA), 3.5f))
        // ---- cheeks ----
        val pf = if (look == Look.ANGRY) 1.25f else 1f
        if (ch > 0.03f) for (x in floatArrayOf(121f, 227f)) { c.save(); c.translate(x, 182f); c.scale(1f, 0.7f); c.drawCircle(0f, 0f, 19 * pf, grad(RadialGradient(0f, 0f, 19 * pf, argb(min(0.85f, 0.52f * ch) * 255, 255f, 105f, 150f), 0x00FF6996, Shader.TileMode.CLAMP))); c.restore() }
        // ---- eyes ----
        val blink = !still && (look == Look.IDLE || look == Look.THINK) && t % 3.4f < 0.13f
        val gx = lx + (if (look == Look.IDLE) Math.round(sn(t * 0.9f) * 1.4f) * 4 * q else 0f); val open = if (blink) 0.09f else o
        for (x in floatArrayOf(145f, 204f)) {
            if (look == Look.LOVE || look == Look.PARTY) { arc(c, x, 160f, 13f, 202f, 338f, line(INK, 5.5f)); continue }
            if (open < 0.1f && !blink) { arc(c, x, 148f, 13f, 27f, 153f, line(INK, 5.5f)); continue }
            if (look == Look.DIZZY) {
                val s = if (x < 170) 1f else -1f
                oval(c, x, 153f, 17.5f, 20f, fill(-1)); oval(c, x, 153f, 17.5f, 20f, line(INK, 3f))
                w.reset(); for (i in 0..34) { val a = (i * 0.42f + t * 8 * q) * s; val d = 1 + i * 0.4f; val px = x + sn(a + 1.5708f) * d; val py = 153 + sn(a) * d * 1.12f; if (i == 0) w.moveTo(px, py) else w.lineTo(px, py) }
                c.drawPath(w, line(INK, 3.4f)); continue
            }
            val eh = 20 * open.coerceIn(0.08f, 1.25f); val ew = if (open > 1.1f) 16.7f else 15.5f
            if (look == Look.PANIC || look == Look.WAKE) {
                oval(c, x, 153f, ew, eh, fill(-1)); oval(c, x, 153f, ew, eh, line(INK, 3f))
                c.drawCircle(x + sn(t * 23) * 2 * q, 153f, if (look == Look.PANIC) 6f else 8.5f, fill(INK)); c.drawCircle(x + 2, 150f, 2.2f, fill(-1))
            } else {
                oval(c, x, 153f, ew, eh, grad(RadialGradient(x + gx * 0.3f, 150f, 22f, 0xFF4A2FA0.toInt(), 0xFF1A0D45.toInt(), Shader.TileMode.CLAMP)))
                if (open > 0.5f) { c.drawCircle(x + 4.5f + gx * 0.42f, 145.5f + ly * 0.3f + (1 - min(1f, open)) * 9, 6f, fill(-1)); c.drawCircle(x - 5 + gx * 0.42f, 161f + ly * 0.4f - (1 - min(1f, open)) * 8, 3f, fill(0xE6B096FF.toInt())) }
            }
        }
        if (ba > 0.05f) for (s in intArrayOf(-1, 1)) {
            c.save(); c.translate(174.5f + s * 29.5f, 125f - (if (look == Look.THINK && s > 0) 8f else 0f) + (if (look == Look.ANGRY) 8f else 0f) - (if (look == Look.PANIC) 4f else 0f)); c.rotate(deg(-s * br))
            c.drawLine(-12f, 0f, 12f, 0f, line(argb(min(1f, ba) * 255, 58f, 35f, 128f), 6f)); c.restore()
        }
        mouth(c)
        c.restore()
        extras(c)
    }

    private fun smile(c: Canvas, a: Float, h: Float) {
        w.reset(); w.moveTo(174 - a, 181f); w.quadTo(174f, 186f, 174 + a, 181f); w.cubicTo(174 + a, 181 + h, 174 + a * 0.5f, 181 + h * 1.25f, 174f, 181 + h * 1.25f); w.cubicTo(174 - a * 0.5f, 181 + h * 1.25f, 174 - a, 181 + h, 174 - a, 181f); w.close()
        c.drawPath(w, fill(0xFF4A1259.toInt())); oval(c, 174f, 181 + h * 0.95f, a * 0.52f, h * 0.26f, fill(TONGUE))
    }

    private fun mouth(c: Canvas) {
        val m = line(0xFF3A1560.toInt(), 5f); val dark = 0xFF4A1259.toInt()
        when (look) {
            Look.IDLE, Look.LOVE -> smile(c, 17f, 18f)
            Look.PARTY -> smile(c, 22f, 26f)
            Look.THINK -> { w.reset(); w.moveTo(168f, 190f); w.quadTo(178f, 184f, 188f, 187f); c.drawPath(w, m) }
            Look.YAWN -> { val y = 0.55f + 0.45f * sn((min(1f, (t - t0) / 1.9f) * PI).toFloat()); oval(c, 174f, 194f, 13 * y + 3, 19 * y, fill(dark)); oval(c, 174f, 194 + 10 * y, 8 * y, 6 * y, fill(TONGUE)) }
            Look.SLEEP -> { val b = 8 + 7 * (0.5f + 0.5f * sn(ph)); val a = 4.5f + sn(ph) * 1.8f * q; c.drawCircle(174f, 190f, a, fill(dark)); c.drawCircle(181 + b * 0.7f, 190 - b * 0.7f, b, fill(0x8C96CDFF.toInt())); c.drawCircle(181 + b * 0.7f, 190 - b * 0.7f, b, line(0xE66EAAF5.toInt(), 2f)) }
            Look.WAKE -> oval(c, 174f, 193f, 8f, 10f, fill(dark))
            Look.PANIC -> { w.reset(); w.moveTo(152f, 194f); for (i in 0..8) w.lineTo(152 + i * 5.5f, 193 + (if (i % 2 == 1) -5f else 5f) + sn(t * 21 + i) * 1.2f * q); c.drawPath(w, m) }
            Look.DIZZY -> {
                w.reset(); w.moveTo(155f, 190f); w.cubicTo(162f, 181f, 168f, 199f, 175f, 190f); w.cubicTo(182f, 181f, 188f, 199f, 195f, 190f); c.drawPath(w, m)
                w.reset(); w.moveTo(178f, 192f); w.quadTo(180f, 206f, 188f, 205f); w.quadTo(195f, 203f, 192f, 192f); w.close(); c.drawPath(w, fill(TONGUE))
            }
            Look.ANGRY -> { w.reset(); w.moveTo(160f, 196f); w.quadTo(174f, 183f, 188f, 196f); c.drawPath(w, m) }
        }
    }

    /** What is around it: the cloud of a thought, the warning, Z Z Z, drops, smoke, hearts, paper. */
    private fun extras(c: Canvas) {
        if (look == Look.THINK) {
            for (i in 0..1) { val x = if (i == 0) 244f else 256f; val y = if (i == 0) 92f else 76f; c.drawCircle(x, y, 5f + 3 * i, fill(-1)); c.drawCircle(x, y, 5f + 3 * i, line(0xFFCDBCFB.toInt(), 2.5f)) }
            r.set(236f, 20f, 312f, 62f); c.drawRoundRect(r, 21f, 21f, fill(-1)); c.drawRoundRect(r, 21f, 21f, line(0xFFCDBCFB.toInt(), 2.5f))
            for (i in 0..2) c.drawCircle(256f + i * 18, 41 - max(0f, sn(t * 4.2f - i * 0.75f)) * 7 * q, 5f, fill(0xFF6D3DF0.toInt()))
        }
        if (look == Look.DIZZY) for (i in 0..3) {
            val a = t * 4.2f * q + i * 1.5708f; val z = 0.75f + 0.3f * sn(a)
            c.save(); c.translate(178 + sn(a + 1.5708f) * 76, 84 + sn(a) * 17); c.rotate(deg(a)); c.scale(z, z)
            w.reset(); for (j in 0..9) { val d = if (j % 2 == 1) 5.5f else 13f; val b = j * 0.62832f; if (j == 0) w.moveTo(0f, -d) else w.lineTo(sn(b) * d, -sn(b + 1.5708f) * d) }; w.close()
            c.drawPath(w, line(-1, 2.5f)); c.drawPath(w, fill(0xFFFFB300.toInt())); c.restore()
        }
        if (look == Look.PANIC) {
            val k = 1 + 0.12f * sn(t * 11) * q
            c.save(); c.translate(272f, 62f); c.scale(k, k); w.reset(); w.moveTo(0f, -27f); w.lineTo(29f, 23f); w.lineTo(-29f, 23f); w.close(); c.drawPath(w, line(0xFFE11D48.toInt(), 8f)); c.drawPath(w, fill(0xFFE11D48.toInt()))
            c.drawRect(-3.5f, -13f, 3.5f, 7f, fill(-1)); c.drawCircle(0f, 15f, 4f, fill(-1)); c.restore()
        }
        if (look == Look.ANGRY) {
            val k = 1 + 0.1f * sn(t * 9) * q
            c.save(); c.translate(240f, 92f); c.scale(k, k); for (i in 0..3) { c.rotate(90f); w.reset(); w.moveTo(4f, 13f); w.quadTo(4f, 4f, 13f, 4f); c.drawPath(w, line(0xFFE11D48.toInt(), 5f)) }; c.restore()
        }
        for (p in bits) {
            val k = p.a / p.life; val a = (if (k < 0.12f) k / 0.12f else 1 - k * k) * 255
            when (p.k) {
                'z' -> { val s = ((16 + k * 22) * p.s + 6) * 0.72f; val x = p.x + sn(p.a * 3) * 5; w.reset(); w.moveTo(x, p.y - s); w.lineTo(x + s * 0.85f, p.y - s); w.lineTo(x, p.y); w.lineTo(x + s * 0.85f, p.y); c.drawPath(w, line(argb(a * 0.9f, 255f, 255f, 255f), max(3f, s * 0.2f) + 5f)); c.drawPath(w, line(argb(a, 109f, 61f, 240f), max(3f, s * 0.2f))) }
                'd' -> { w.reset(); w.moveTo(p.x, p.y - 9); w.quadTo(p.x + 8, p.y + 3, p.x, p.y + 7); w.quadTo(p.x - 8, p.y + 3, p.x, p.y - 9); w.close(); c.drawPath(w, fill(argb(a, 74f, 168f, 255f))) }
                's' -> c.drawCircle(p.x, p.y, 5 + k * 11, fill(argb(a, 185f, 174f, 224f)))
                'h' -> { val s = p.s; w.reset(); w.moveTo(p.x, p.y + 7 * s); w.cubicTo(p.x - 13 * s, p.y - 3 * s, p.x - 6 * s, p.y - 12 * s, p.x, p.y - 4 * s); w.cubicTo(p.x + 6 * s, p.y - 12 * s, p.x + 13 * s, p.y - 3 * s, p.x, p.y + 7 * s); w.close(); c.drawPath(w, fill(argb(a, 255f, 92f, 141f))) }
                else -> { c.save(); c.translate(p.x, p.y); c.rotate(p.s + p.a * 280); c.drawRect(-6f, -3.5f, 6f, 3.5f, fill(p.col and 0xFFFFFF or (a.toInt().coerceIn(0, 255) shl 24))); c.restore() }
            }
        }
    }

    companion object {
        private const val INK = 0xFF2A1763.toInt()
        private const val TONGUE = 0xFFFF7FA3.toInt()
        private val CONF = intArrayOf(0xFF7C4DFF.toInt(), 0xFFFF6F9C.toInt(), 0xFFFFB300.toInt(), 0xFF19C39C.toInt(), 0xFF4AA8FF.toInt())
    }
}
