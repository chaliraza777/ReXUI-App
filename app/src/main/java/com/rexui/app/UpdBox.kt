package com.rexui.app

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog

/** Rounded progress bar (0..1). */
class Bar(a: Activity) : View(a) {
    var f = 0f; set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.card2 }
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.accent }
    private val r = RectF()
    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); val rad = h / 2
        r.set(0f, 0f, width.toFloat(), h); c.drawRoundRect(r, rad, rad, bg)
        if (f > 0f) { r.set(0f, 0f, maxOf(h, width * f), h); c.drawRoundRect(r, rad, rad, fg) }
    }
}

/**
 * Update window with a big percentage, a bar, the current step and the time.
 * The caller sets phases (from %, up to %); inside a phase the bar keeps moving
 * slowly towards its ceiling so it never looks stuck, and never goes back.
 */
class UpdBox(private val a: Activity, title: String) {
    private val pct = a.label("0%", 34f, C.accent, true)
    private val bar = Bar(a)
    private val step = a.label(a.getString(R.string.upd_start), 13f, C.text)
    private val time = a.label("", 11f, C.muted)
    private val h = Handler(Looper.getMainLooper())
    private val t0 = System.currentTimeMillis()
    private var shown = 0f; private var goal = 0f; private var ceil = 3f
    private var stopped = false
    val dialog: AlertDialog

    init {
        val box = LinearLayout(a); box.orientation = LinearLayout.VERTICAL
        box.setPadding(a.dp(22), a.dp(10), a.dp(22), a.dp(4))
        pct.gravity = Gravity.CENTER
        box.addView(pct)
        box.addView(bar, LinearLayout.LayoutParams(-1, a.dp(10)).also { it.topMargin = a.dp(8); it.bottomMargin = a.dp(12) })
        box.addView(step)
        box.addView(time.also { it.setPadding(0, a.dp(6), 0, 0) })
        dialog = AlertDialog.Builder(a).setTitle(title).setView(box).setCancelable(false)
            .setNegativeButton(R.string.upd_hide, null).create()
        dialog.setOnDismissListener { stopped = true }
        dialog.show()
        tick()
    }

    private fun tick() {
        if (stopped || a.isDestroyed) return
        goal = minOf(ceil, goal + (ceil - goal) * 0.012f + 0.004f)
        shown += (goal - shown) * 0.18f
        pct.text = "${shown.toInt()}%"
        bar.f = shown / 100f
        val s = (System.currentTimeMillis() - t0) / 1000
        time.text = a.getString(R.string.upd_elapsed, String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60))
        h.postDelayed({ tick() }, 100)
    }

    /** Call from any thread. [from] is reached at once, then it creeps up to [to]. */
    fun phase(from: Float, to: Float, text: String? = null) = h.post {
        if (from > goal) goal = from
        if (to > ceil) ceil = to
        if (text != null) step.text = text
    }

    fun done(cb: () -> Unit) = h.post {
        goal = 100f; ceil = 100f; shown = 100f
        pct.text = "100%"; bar.f = 1f
        h.postDelayed({ stopped = true; try { dialog.dismiss() } catch (e: Exception) { }; cb() }, 500)
    }

    fun close() = h.post { stopped = true; try { dialog.dismiss() } catch (e: Exception) { } }
}
