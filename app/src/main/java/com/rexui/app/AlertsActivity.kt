package com.rexui.app

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/** Alerts tab: problems and recent activity of every server in one list. */
class AlertsActivity : Base() {
    private class A(val s: Server, val t: Long, val text: String, val color: Int, val kind: String, val user: String = "")

    private val pool = newPool(12)
    private lateinit var pane: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private var all = listOf<A>()
    private var filter = "all"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(header(getString(R.string.tab_alerts), false, "↻" to { load() }))
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        chips = LinearLayout(this)
        chips.setPadding(dp(14), dp(2), dp(14), dp(6))
        hs.addView(chips)
        root.addView(hs)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(14), 0, dp(14), dp(24))
        val sv = ScrollView(this)
        sv.addView(pane)
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(sv)
        swipe.setOnRefreshListener { load() }
        root.addView(swipe, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        Nav.screen(this, root, 3)
        intent.getStringExtra("filter")?.let { filter = it }
        drawChips()
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { load(all.isNotEmpty()) } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        i.getStringExtra("filter")?.let { filter = it; drawChips(); draw() }
    }

    private fun drawChips() {
        chips.removeAllViews()
        for ((k, t) in listOf("all" to R.string.f_all, "report" to R.string.reports, "problem" to R.string.problems, "sharing" to R.string.sharing_f, "expiring" to R.string.f_expiring, "activity" to R.string.activity)) {
            val c = chip(getString(t), filter == k)
            c.setOnClickListener { filter = k; drawChips(); draw() }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = dp(6)
            chips.addView(c, lp)
        }
    }

    private fun load(quiet: Boolean = false) {
        val servers = Store.load(this)
        if (servers.isEmpty()) { all = listOf(); draw(); return }
        if (!quiet) swipe.isRefreshing = true
        val got = Collections.synchronizedList(mutableListOf<A>())
        val left = AtomicInteger(servers.size)
        for (s in servers) pool.execute {
            val now = System.currentTimeMillis() / 1000
            try {
                val st = steady { States.get(s) }
                val cpu = st.optDouble("cpu", 0.0)
                if (cpu >= 90) got.add(A(s, now, getString(R.string.high_cpu, cpu.toInt()), C.amber, "problem"))
                st.optJSONArray("ram")?.let { if (it.optDouble(1) > 0 && it.optDouble(0) / it.optDouble(1) >= 0.9) got.add(A(s, now, getString(R.string.high_ram, (it.optDouble(0) * 100 / it.optDouble(1)).toInt()), C.amber, "problem")) }
                st.optJSONArray("disk")?.let { if (it.optDouble(1) > 0 && it.optDouble(0) / it.optDouble(1) >= 0.9) got.add(A(s, now, getString(R.string.high_disk, (it.optDouble(0) * 100 / it.optDouble(1)).toInt()), C.red, "problem")) }
                val svc = st.optJSONArray("svc") ?: JSONArray()
                for (i in 0 until svc.length()) {
                    val o = svc.optJSONObject(i) ?: continue
                    val x = o.optString("st")
                    if (x == "FAILED" || x == "IDLE") got.add(A(s, now, getString(R.string.svc_down, o.optString("name")), C.red, "problem"))
                }
                val ua = st.optJSONArray("users") ?: JSONArray()
                for (i in 0 until ua.length()) {
                    val u = PUser(s, ua.optJSONObject(i) ?: continue)
                    if (u.disabled || u.trial) continue
                    val d = u.days
                    when {
                        u.st == "expired" || (d != null && d < 0) -> got.add(A(s, now - 1, getString(R.string.user_expired, u.name), C.red, "expiring", u.name))
                        d != null && d <= 3 -> got.add(A(s, now - 2, if (d == 0) u.name + ": " + getString(R.string.ends_today) else getString(R.string.user_expiring, u.name, d), C.amber, "expiring", u.name))
                        u.lowData -> got.add(A(s, now - 3, getString(R.string.user_low, u.name, (u.usedPart * 100).toInt()), C.amber, "expiring", u.name))
                    }
                }
                for (h in Sharing.find(this, s, st)) got.add(A(s, now - 4, h.text, C.amber, "sharing", h.user))
                try {
                    val act = Api.json(s, "api/logs", JSONObject()).optJSONArray("activity") ?: JSONArray()
                    for (i in 0 until minOf(30, act.length())) {
                        val o = act.optJSONObject(i) ?: continue
                        if (blankLog(o.optString("a"))) continue
                        got.add(A(s, o.optLong("t"), o.optString("a"), C.text, "activity"))
                    }
                } catch (e: Exception) { }
            } catch (e: Api.TwoFa) {
                got.add(A(s, now, getString(R.string.open_once), C.muted, "problem"))
            } catch (e: Net.PinError) {
                got.add(A(s, now, loadErr(e), C.amber, "problem"))
            } catch (e: Net.Msg) {
                got.add(A(s, now, loadErr(e), C.amber, "problem"))
            } catch (e: Exception) {
                got.add(A(s, now, getString(R.string.server_offline), C.red, "problem"))
            }
            val done = left.decrementAndGet() == 0
            // the servers that answered are shown at once, a silent one keeps nobody waiting
            if (done || !quiet) runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                all = synchronized(got) { got.toList() }
                if (done) swipe.isRefreshing = false
                draw()
            }
        }
    }

    /** 📊 one daily report as a card. */
    private fun reportCard(r: JSONObject) {
        val c = card(pane)
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(label("📊 " + Report.title(this, r), 15f, C.text, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val t = r.optLong("t")
        top.addView(label(java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm")), 11f, C.muted))
        c.addView(top)
        for (ln in Report.lines(this, r)) c.addView(label(ln, 13f, C.text).also { it.setPadding(0, dp(6), 0, 0) })
        val sv = r.optJSONArray("srv") ?: JSONArray()
        if (sv.length() > 1) {
            val fr = FlowRow(this)
            fr.setPadding(0, dp(8), 0, 0)
            for (i in 0 until sv.length()) sv.optJSONObject(i)?.let { o -> fr.addView(pill(Net.flag(o.optString("cc")) + " " + o.optString("n") + "  " + size(o.optDouble("d")) + " · " + o.optInt("c"), C.text)) }
            c.addView(fr)
        }
    }

    private fun reportNow() {
        android.widget.Toast.makeText(this, R.string.working, android.widget.Toast.LENGTH_SHORT).show()
        pool.execute {
            Report.make(this)
            runOnUiThread { if (!isFinishing && !isDestroyed) { buzz(); draw() } }
        }
    }

    private fun draw() {
        pane.removeAllViews()
        if (filter == "report" || filter == "all") {
            val b = button("📊  " + getString(R.string.rep_now), false)
            b.setOnClickListener { reportNow() }
            pane.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        }
        if (filter == "report") {
            val rs = Report.list(this)
            if (rs.isEmpty()) pane.addView(emptyBox("📊", getString(R.string.rep_none, Report.timeText(Report.time(this)))))
            for (r in rs) reportCard(r)
            return
        }
        if (filter == "all") Report.list(this).firstOrNull()?.takeIf { System.currentTimeMillis() / 1000 - it.optLong("t") < 36 * 3600 }?.let { reportCard(it) }
        val l = all.filter { filter == "all" || it.kind == filter }
            .sortedWith(compareBy<A> { if (it.kind == "activity") 1 else 0 }.thenByDescending { it.t })
        if (l.isEmpty() && !swipe.isRefreshing) {
            val none = Store.load(this).isEmpty()
            val e = emptyBox(if (none) "🔔" else "✅", if (none) getString(R.string.empty) else getString(R.string.all_good))
            pane.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        for (a in l.take(150)) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.background = press(C.card, dp(20).toFloat(), C.line, 1)
            r.setPadding(dp(10), dp(10), dp(12), dp(10))
            r.addView(flagBox(a.s.cc, 36))
            val bar = View(this)
            bar.background = box(if (a.kind == "activity") C.accent else a.color, dp(2).toFloat())
            val bl = LinearLayout.LayoutParams(dp(3), dp(30))
            bl.setMargins(dp(10), 0, dp(10), 0)
            r.addView(bar, bl)
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.addView(label(a.text, 14f, a.color))
            col.addView(label(a.s.name + "  ·  " + ago(a.t), 11f, C.muted))
            r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.setOnClickListener {
                if (a.user.isNotEmpty()) startActivity(Intent(this, UserActivity::class.java).putExtra("server", a.s.id).putExtra("name", a.user))
                else startActivity(Intent(this, ServerActivity::class.java).putExtra("id", a.s.id))
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            pane.addView(r, lp)
        }
    }
}
