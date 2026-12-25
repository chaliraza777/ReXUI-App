package com.rexui.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

/** Rex Assistant for all servers: what needs a look on each one, its chat, and the update of all of them one after another. */
class GoluActivity : Base() {
    companion object {
        /** the screen is in front: it shows the end of an update itself, no notification then */
        @Volatile var open = false
        fun intent(c: Context): Intent = Intent(c, GoluActivity::class.java)
    }

    private class Look(val notes: List<Golu.Note>, val cur: String, val new: String, val err: String?)

    private var list = listOf<Server>()
    private val got = HashMap<String, Look>()
    private var asking = 0
    private var ask = false
    private val pool = newPool(6)
    private val h = Handler(Looper.getMainLooper())
    private lateinit var pane: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    // the update card, moved by the timer
    private var bar: Bar? = null
    private var pct: TextView? = null
    private var step: TextView? = null
    private var shown = 0f
    private var goal = 0f
    private var at = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.golu)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ask = intent.getBooleanExtra("all", false)
        intent.removeExtra("all")   // turning the phone does not ask again
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(12), dp(2), dp(12), dp(30))
        val sc = ScrollView(this)
        sc.addView(pane)
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(sc)
        swipe.setOnRefreshListener { load() }
        setContentView(swipe)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.getBooleanExtra("all", false)) ask = true }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); open = true; Lock.check(this) { load() } }
    override fun onPause() { super.onPause(); open = false; h.removeCallbacks(tick) }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private var round = 0
    private fun load() {
        list = Store.load(this)
        got.keys.retainAll(list.map { it.id }.toSet())
        asking = list.size
        val r = ++round
        swipe.isRefreshing = false
        draw()
        for (s in list) pool.execute {
            var err: String? = null; var st: JSONObject? = null
            try { st = steady { States.get(s) } } catch (e: Throwable) { err = loadErr(e) }
            val x = if (st == null) Look(listOf(), "", "", err) else Look(Golu.find(st), st.optJSONObject("rxup")?.optString("cur") ?: "", RxUp.offered(st), null)
            runOnUiThread {
                if (isFinishing || isDestroyed || r != round) return@runOnUiThread
                got[s.id] = x; asking--
                draw()
                if (asking == 0 && ask) { ask = false; if (open) askAll() }
            }
        }
    }

    private fun ups() = list.mapNotNull { s -> got[s.id]?.new?.takeIf { it.isNotEmpty() }?.let { s to it } }

    private fun draw() {
        pane.removeAllViews()
        bar = null; pct = null; step = null
        val j = RxUp.job
        val up = ups()
        val n = got.values.sumOf { it.notes.size } + got.values.count { it.err != null }
        // ---- the assistant itself ----
        val top = card(pane)
        top.background = grad(C.hero1, C.hero2, dp(24).toFloat())
        top.setPadding(dp(16), dp(16), dp(16), dp(16))
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        val iv = ImageView(this)
        iv.setImageResource(R.drawable.golu)
        r.addView(iv, LinearLayout.LayoutParams(dp(64), dp(64)))
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.setPadding(dp(14), 0, 0, 0)
        t.addView(label(getString(R.string.golu), 20f, -1, true))
        t.addView(label(when {
            list.isEmpty() -> getString(R.string.empty)
            asking > 0 && got.size < list.size -> getString(R.string.checking)
            n > 0 -> getString(R.string.golu_look, n)
            else -> getString(R.string.golu_fine)
        }, 14f, 0xE6FFFFFF.toInt()))
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(r)
        // ---- update ----
        if (j != null) progress(j)
        else if (up.isNotEmpty()) {
            val c = card(pane)
            val v = up.map { it.second }.reduce { a, b -> if (RxUp.atLeast(a, b)) a else b }
            c.addView(label("⬆  " + getString(R.string.golu_up, v), 16f, C.text, true))
            c.addView(label(up.joinToString(", ") { it.first.name }, 13f, C.muted).also { it.setPadding(0, dp(4), 0, dp(10)) })
            c.addView(button(getString(if (up.size > 1) R.string.golu_upall else R.string.upd_now), true).also { it.setOnClickListener { askAll() } }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
        }
        // ---- every server ----
        for (s in list) server(s, got[s.id])
        if (j?.over == false) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        h.removeCallbacks(tick)
        if (j?.over == false) { move(j); h.postDelayed(tick, 100) }
    }

    private fun server(s: Server, x: Look?) {
        val c = card(pane)
        c.background = press(C.card, dp(20).toFloat(), C.line, 1)
        c.setOnClickListener { startActivity(Intent(this, ServerActivity::class.java).putExtra("id", s.id)) }
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(flagBox(s.cc, 38))
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.setPadding(dp(11), 0, dp(8), 0)
        t.addView(label(s.name, 16f, C.text, true))
        if (x != null && x.cur.isNotEmpty()) t.addView(label("ReXUI v" + x.cur, 12f, C.muted))
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // the assistant came with panel 2.1.22
        if (x != null && RxUp.atLeast(x.cur, "2.1.22")) {
            val b = label(getString(R.string.golu_ask), 13f, C.accent, true)
            b.background = press(C.card2, dp(12).toFloat())
            b.setPadding(dp(13), dp(8), dp(13), dp(8))
            b.setOnClickListener { startActivity(Intent(this, PanelActivity::class.java).putExtra("id", s.id).putExtra("golu", true)) }
            r.addView(b)
        }
        c.addView(r)
        fun line(text: String, col: Int) = c.addView(label(text, 14f, col).also { it.setPadding(0, dp(9), 0, 0) })
        when {
            x == null -> line(getString(R.string.checking), C.muted)
            x.err != null -> line("●  " + x.err, C.red)
            x.notes.isEmpty() -> line("✓  " + getString(R.string.golu_fine), C.green)
            else -> for (n in x.notes.take(8)) line("●  " + Golu.text(this, n), if (n.key.startsWith("new:")) C.accent else if (n.key.startsWith("svc:")) C.red else C.amber)
        }
    }

    // ---- update of all servers ----
    private fun askAll() {
        if (RxUp.running) return
        val up = ups()
        if (up.isEmpty()) return
        AlertDialog.Builder(this).setTitle("⬆  ReXUI")
            .setMessage(getString(R.string.golu_upall_q, up.joinToString("\n") { "•  " + it.first.name + "  →  v" + it.second }))
            .setPositiveButton(R.string.upd_now) { _, _ -> RxUp.clear(); at = -1; if (RxUp.all(this, up)) draw() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun progress(j: RxUp.Job) {
        val c = card(pane)
        val (s, v) = j.list[j.at.coerceIn(j.list.indices)]
        if (j.over) {
            val ok = j.fail == null
            c.addView(label(if (ok) "✅  " + getString(R.string.golu_up_ok) else "⚠  " + getString(R.string.golu_up_stop, s.name), 16f, if (ok) C.green else C.amber, true))
            if (!ok) c.addView(label(j.fail ?: "", 13f, C.text).also { it.setPadding(0, dp(6), 0, 0) })
            for ((x, w) in j.list) if (x.id in j.done) c.addView(label("✓  " + x.name + "  ·  v" + w, 13f, C.muted).also { it.setPadding(0, dp(5), 0, 0) })
            c.addView(button(getString(android.R.string.ok), false).also { it.setOnClickListener { RxUp.clear(); load() } }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).also { it.topMargin = dp(10) })
            return
        }
        c.addView(label(getString(R.string.golu_up_at, j.at + 1, j.list.size, s.name) + "  ·  v" + v, 15f, C.text, true))
        pct = label("0%", 28f, C.accent, true).also { it.gravity = Gravity.CENTER; c.addView(it) }
        bar = Bar(this).also { c.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).also { l -> l.topMargin = dp(4); l.bottomMargin = dp(10) }) }
        step = label(j.text, 13f, C.text).also { c.addView(it) }
        c.addView(label(getString(R.string.golu_keep), 12f, C.muted).also { it.setPadding(0, dp(6), 0, 0) })
    }

    private fun move(j: RxUp.Job) {
        if (at != j.at) { at = j.at; shown = j.from; goal = j.from }
        if (j.from > goal) goal = j.from
        goal = minOf(j.to, goal + (j.to - goal) * 0.012f + 0.004f)
        shown += (goal - shown) * 0.18f
        pct?.text = "${shown.toInt()}%"
        bar?.f = shown / 100f
        step?.text = j.text
    }

    private val tick = object : Runnable {
        override fun run() {
            val j = RxUp.job ?: return
            if (j.over) { buzz(); load(); return }
            if (at != j.at) draw() else { move(j); h.postDelayed(this, 100) }
        }
    }
}
