package com.rexui.app

import android.app.Activity
import android.content.Intent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Bottom tabs shared by the four main screens: Servers, Users, Alerts, Settings. */
object Nav {
    private val TABS = listOf(
        R.string.tab_servers to MainActivity::class.java,
        R.string.users_title to UsersActivity::class.java,
        R.string.tab_online to OnlineActivity::class.java,
        R.string.tab_alerts to AlertsActivity::class.java,
        R.string.tab_settings to SettingsActivity::class.java,
    )

    /** 3: online users count, shown as a small green badge on the Users tab. */
    private var online = 0
    private val badges = mutableListOf<java.lang.ref.WeakReference<TextView>>()
    fun setOnline(n: Int) {
        online = n
        badges.removeAll { it.get() == null }
        for (w in badges) w.get()?.let { show(it) }
    }
    private fun show(t: TextView) {
        t.text = if (online > 99) "99+" else online.toString()
        t.visibility = if (online > 0) View.VISIBLE else View.GONE
    }

    fun bar(a: Activity, current: Int): LinearLayout {
        val b = LinearLayout(a)
        b.orientation = LinearLayout.HORIZONTAL
        b.background = box(C.nav, a.dp(24).toFloat(), C.line, 1)
        b.elevation = a.dp(3).toFloat()
        b.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(8))
        TABS.forEachIndexed { i, (t, cls) ->
            val col = LinearLayout(a)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            val on = i == current
            val tint = if (on) C.navOn else C.muted
            val pillw = FrameLayout(a)
            if (on) { pillw.background = a.solid(C.accent, 15); pillw.lift(C.fill, 3) }
            val ic = Icon(a, intArrayOf(0, 1, 4, 2, 3)[i])
            ic.color = if (on) android.graphics.Color.WHITE else Hue.tab(i)
            pillw.addView(ic, FrameLayout.LayoutParams(a.dp(24), a.dp(24), Gravity.CENTER))
            if (cls == SettingsActivity::class.java && Updater.pending(a) != null) {
                val dot = View(a)
                dot.background = box(C.red, a.dp(5).toFloat(), C.nav, a.dp(2))
                val dl = FrameLayout.LayoutParams(a.dp(10), a.dp(10), Gravity.TOP or Gravity.END)
                dl.setMargins(0, a.dp(3), a.dp(12), 0)
                pillw.addView(dot, dl)
            }
            if (cls == UsersActivity::class.java) {
                val bd = a.label("", 9f, android.graphics.Color.WHITE, true)
                bd.gravity = Gravity.CENTER
                bd.background = box(C.green, a.dp(8).toFloat(), C.nav, a.dp(2))
                bd.setPadding(a.dp(4), 0, a.dp(4), 0)
                bd.minWidth = a.dp(18)
                val bl = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(17), Gravity.TOP or Gravity.END)
                bl.setMargins(0, 0, a.dp(2), 0)
                pillw.addView(bd, bl)
                badges.add(java.lang.ref.WeakReference(bd))
                show(bd)
            }
            col.addView(pillw, LinearLayout.LayoutParams(a.dp(52), a.dp(30)))
            val tv = a.label(a.getString(t), 11f, tint, on)
            tv.gravity = Gravity.CENTER
            tv.maxLines = 1
            val tl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            tl.topMargin = a.dp(3)
            col.addView(tv, tl)
            col.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(C.ripple), null, null)
            col.setOnClickListener {
                if (i != current) {
                    a.startActivity(Intent(a, cls).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    @Suppress("DEPRECATION")
                    a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }
            }
            b.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return b
    }

    /** Screen = content + bottom tabs (+ optional round + button). Returns the frame so a snackbar can be added. */
    fun screen(a: Activity, content: View, current: Int, fab: (() -> Unit)? = null): FrameLayout {
        val root = LinearLayout(a)
        root.orientation = LinearLayout.VERTICAL
        val frame = FrameLayout(a)
        frame.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (fab != null) {
            val f = a.label("+", 28f, android.graphics.Color.WHITE)
            f.gravity = Gravity.CENTER
            f.background = a.solid(C.accent, 20)
            f.lift(C.fill, 8)
            f.setOnClickListener { fab() }
            val lp = FrameLayout.LayoutParams(a.dp(56), a.dp(56), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, a.dp(18), a.dp(18))
            frame.addView(f, lp)
        }
        Ghost.attach(a, frame, fab != null)
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val nl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        nl.setMargins(a.dp(12), a.dp(4), a.dp(12), a.dp(10))
        root.addView(bar(a, current), nl)
        a.setContentView(root)
        return frame
    }
}

/** Small message at the bottom with an optional UNDO. */
class Snack(private val a: Activity, private val frame: FrameLayout, private val bottom: Int = -1) {
    private var v: LinearLayout? = null
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private var timeout: Runnable? = null

    /** onUndo runs if UNDO is tapped; onCommit runs when the message goes away without UNDO. */
    fun show(text: String, onUndo: (() -> Unit)? = null, onCommit: (() -> Unit)? = null) {
        flush()
        val s = LinearLayout(a)
        s.orientation = LinearLayout.HORIZONTAL
        s.gravity = Gravity.CENTER_VERTICAL
        s.background = box(C.snack, a.dp(12).toFloat(), C.snack, 1)
        s.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10))
        s.elevation = a.dp(8).toFloat()
        s.addView(a.label(text, 13f, 0xFFE5E9F0.toInt()), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        var undone = false
        if (onUndo != null) {
            val u: TextView = a.label(a.getString(R.string.undo), 13f, 0xFF7AA5FF.toInt(), true)
            u.setPadding(a.dp(12), 0, 0, 0)
            u.setOnClickListener { undone = true; onUndo(); remove() }
            s.addView(u)
        }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        lp.setMargins(a.dp(12), 0, a.dp(12), if (bottom >= 0) bottom else a.dp(86))
        frame.addView(s, lp)
        v = s
        val r = Runnable { remove(); if (!undone) onCommit?.invoke() }
        timeout = r
        h.postDelayed(r, 4000)
    }

    /** Run a pending commit right away (before a new message or when leaving the screen). */
    fun flush() { timeout?.let { h.removeCallbacks(it); it.run() } }

    private fun remove() {
        timeout?.let { h.removeCallbacks(it) }
        timeout = null
        v?.let { frame.removeView(it) }
        v = null
    }
}

/** "⏱ Trial": the first sign is drawn as our icon, then the text. */
private fun Activity.wideBtn(t: String): View {
    val r = LinearLayout(this)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER
    r.addView(sym(t.substringBefore(' '), 20, android.graphics.Color.WHITE), LinearLayout.LayoutParams(dp(20), dp(20)).also { it.marginEnd = dp(6) })
    val l = label(t.substringAfter(' '), 14f, android.graphics.Color.WHITE, true)
    l.maxLines = 1
    r.addView(l)
    return r
}

/** Top bar of a tab screen: title (with the logo on Servers) and small round buttons on the right. */
fun Activity.header(title: String, logo: Boolean, vararg acts: Pair<String, () -> Unit>): LinearLayout {
    val h = LinearLayout(this)
    h.orientation = LinearLayout.HORIZONTAL
    h.gravity = Gravity.CENTER_VERTICAL
    h.setPadding(dp(16), dp(14), dp(10), dp(6))
    if (logo) {
        val iv = android.widget.ImageView(this)
        iv.setImageResource(R.drawable.logo)
        val lp = LinearLayout.LayoutParams(dp(40), dp(40))
        lp.marginEnd = dp(12)
        h.addView(iv, lp)
    }
    h.addView(label(title, 26f, C.text, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    for ((ic, go) in acts) {
        val wide = ic.length > 2
        val b: View = if (wide) wideBtn(ic) else sym(ic, 23, android.graphics.Color.WHITE)
        b.background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), (if (wide) null else Hue.of(ic))?.let { solid(it, 14) } ?: solid(if (wide) C.amber else C.accent, 14), box(-1, dp(14).toFloat()))
        b.lift(if (wide) C.amber else Hue.of(ic)?.second ?: C.fill)
        if (wide) b.setPadding(dp(12), 0, dp(14), 0)
        b.setOnClickListener { go() }
        val lp = LinearLayout.LayoutParams(if (wide) ViewGroup.LayoutParams.WRAP_CONTENT else dp(40), dp(40))
        lp.marginStart = dp(6)
        h.addView(b, lp)
    }
    return h
}
