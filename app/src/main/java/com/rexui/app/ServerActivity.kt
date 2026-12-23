package com.rexui.app

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** One server: status, today's traffic by hour, 24 h speed, protocols, quick actions, recent activity. */
/** the panel's name for all programs that are not a service */
const val CPU_REST = "System and other"
/** The services with [all] = the CPU of the whole server: what no program is counted for (kernel, network) goes to "System and other". */
fun cpuParts(svc: List<Pair<String, Double>>, all: Double): Pair<List<Pair<String, Double>>, Double> {
    val sum = svc.sumOf { it.second }
    val more = minOf(all, 100.0) - sum
    if (more < 0.05) return svc to (if (all > 0) all else sum).coerceIn(0.0, 100.0)
    val m = LinkedHashMap<String, Double>(); for ((n, v) in svc) m[n] = v
    m[CPU_REST] = (m[CPU_REST] ?: 0.0) + more
    return m.toList().sortedByDescending { it.second } to minOf(all, 100.0)
}

class ServerActivity : Base() {
    private val pool = newPool(1)
    private lateinit var s: Server
    private lateinit var pane: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private var backup: ByteArray? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv0 = Store.get(this, intent.getStringExtra("id") ?: "")
        if (sv0 == null) { finish(); return }
        s = sv0
        title = s.name
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(14), dp(4), dp(14), dp(24))
        val sv = ScrollView(this)
        sv.addView(pane)
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(sv)
        swipe.setOnRefreshListener { load() }
        setContentView(swipe)
        head(null, -1)
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    private var loaded = false
    override fun onResume() { super.onResume(); Store.get(this, s.id)?.let { s = it; title = it.name }; Lock.check(this) { load(loaded) } }   // the server may have been edited meanwhile
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow(); cpuPool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun load(quiet: Boolean = false) {
        if (!quiet) swipe.isRefreshing = true
        pool.execute {
            var err: String? = null
            var st: JSONObject? = null
            var hist: JSONObject? = null
            var logs: JSONObject? = null
            val ping = try { Net.ping(s.url, s.pin) } catch (e: Throwable) { null }
            try {
                st = stateOf(s)
                hist = try { Api.json(s, "api/hist") } catch (e: Exception) { null }
                logs = try { Api.json(s, "api/logs", JSONObject()) } catch (e: Exception) { null }
            } catch (e: Api.TwoFa) { err = getString(R.string.open_once) }
            catch (e: Throwable) { err = loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                swipe.isRefreshing = false
                if (st == null) { head(null, ping?.toInt() ?: -1); pane.addView(msg(err ?: getString(R.string.offline), C.red)) }
                else try { loaded = true; show(st, hist, logs, ping?.toInt() ?: -1) } catch (e: Exception) { pane.addView(msg(e.toString(), C.red)) }
            }
        }
    }

    private var cpuBox: LinearLayout? = null
    private var cpu: JSONObject? = null
    private var cpuTile: LinearLayout? = null   // CPU in Status: goes with the live number of the card, so the two never differ
    /** 0 not asked yet, 1 the panel answers, 2 the panel is too old for it */
    private var cpuKnown = 0
    @Volatile private var cpuAsking = false
    private var open = false
    private val beat = android.os.Handler(android.os.Looper.getMainLooper())
    private val cpuPool = newPool(1)   // its own line: it must not wait for a long update or backup
    private val cpuTick = object : Runnable {
        override fun run() {
            if (cpuKnown == 2 || cpuBox == null) return
            if (!cpuAsking) {
                cpuAsking = true
                cpuPool.execute {
                    var old = false
                    val j = try { Api.json(s, "api/cpu", JSONObject()) } catch (e: Net.Msg) { old = e.message == "bad request" || e.message == "HTTP 404"; null } catch (e: Throwable) { null }
                    // the CPU of the whole server, the number of the server list: programs alone are less, the kernel's own work is not in them
                    if (j != null) try { j.put("all", States.get(s).optDouble("cpu", 0.0)) } catch (e: Throwable) { }
                    runOnUiThread {
                        cpuAsking = false
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        if (old) cpuKnown = 2 else if (j != null && j.has("svc")) { cpuKnown = 1; cpu = j }
                        drawCpu()
                    }
                }
            }
            beat.postDelayed(this, 6000)
        }
    }
    override fun onPostResume() { super.onPostResume(); open = true; beat.removeCallbacks(cpuTick); if (cpuBox != null) beat.post(cpuTick) }
    override fun onPause() { super.onPause(); open = false; beat.removeCallbacks(cpuTick) }

    private fun drawCpu() {
        val c = cpuBox ?: return
        c.removeAllViews()
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(tile("🧠", 23, C.accent, 12), LinearLayout.LayoutParams(dp(38), dp(38)))
        val tc = LinearLayout(this)
        tc.orientation = LinearLayout.VERTICAL
        tc.setPadding(dp(11), 0, dp(8), 0)
        tc.addView(label(getString(R.string.cpu_title), 15f, C.text, true))
        tc.addView(label(getString(R.string.cpu_sub), 12f, C.muted))
        top.addView(tc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c.addView(top)
        val j = cpu
        fun note(t: Int) = c.addView(label(getString(t), 13f, C.muted).also { it.setPadding(0, dp(10), 0, 0) })
        if (cpuKnown == 2) { note(R.string.cpu_need); return }
        if (j == null) { note(R.string.checking); return }
        fun head(t: Int) = c.addView(label(getString(t), 13f, C.muted, true).also { it.setPadding(0, dp(12), 0, dp(2)) })
        fun rows(a: JSONArray?): List<JSONArray> = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONArray(it) }
        val us = rows(j.optJSONArray("users"))
        val (sv, all) = cpuParts(rows(j.optJSONArray("svc")).map { it.optString(0) to it.optDouble(1, 0.0) }, j.optDouble("all", 0.0))
        if (sv.isNotEmpty()) {
            val t = String.format(Locale.US, "%d%%", Math.round(all))
            top.addView(label(t, 19f, C.accent, true))
            cpuTile?.let { stat(it, getString(R.string.cpu), t, "", C.accent, all / 100, it) }
        }
        fun line(v: Double, max: Double, col: Pair<Int, Int>, name: String, tag: String, about: Boolean, big: Boolean, go: (() -> Unit)?) {
            val r = LinearLayout(this)
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(0, dp(7), 0, dp(7))
            if (big) r.addView(avatar(name, 0, 34).also { it.background = solid(col, 17) })
            val m = LinearLayout(this)
            m.orientation = LinearLayout.VERTICAL
            m.setPadding(if (big) dp(11) else 0, 0, dp(10), 0)
            val n = LinearLayout(this)
            n.gravity = Gravity.CENTER_VERTICAL
            n.addView(label(name, 14f, C.text, true).also { it.maxLines = 1; it.ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (tag.isNotEmpty()) n.addView(tagChip(tag, col), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.marginStart = dp(7) })
            m.addView(n, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            m.addView(pbar(if (max > 0) v / max else 0.0, mix(col.first, col.second, 0.45f), 6), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).also { it.topMargin = dp(5) })
            r.addView(m, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(label((if (about) "≈ " else "") + String.format(Locale.US, "%.1f%%", v), 14f, C.text, true).also { it.gravity = Gravity.END; it.minWidth = dp(58) })
            if (go != null) { r.background = press(C.card, dp(12).toFloat()); r.setOnClickListener { go() } }
            c.addView(r)
        }
        head(R.string.users)
        if (us.isEmpty()) c.addView(label(getString(R.string.cpu_none), 13f, C.muted).also { it.setPadding(0, dp(4), 0, 0) })
        val mu = us.maxOfOrNull { it.optDouble(2, 0.0) } ?: 0.0
        for (u in us) { val n = u.optString(0); val k = u.optString(1)
            line(u.optDouble(2, 0.0), mu, Hue.how(k), n, if (k == "UDP Custom") "UDP" else k, u.optInt(3) == 1, true) { startActivity(Intent(this, UserActivity::class.java).putExtra("server", s.id).putExtra("name", n)) } }
        head(R.string.services)
        val ms = sv.maxOfOrNull { it.second } ?: 0.0
        for ((n, v) in sv) line(v, ms, Hue.program(n), if (n == CPU_REST) getString(R.string.cpu_other) else n, "", false, false, null)
        c.addView(label(getString(R.string.cpu_note), 12f, C.muted).also { it.setPadding(0, dp(8), 0, 0) })
    }

    private fun restartSvc(unit: String, name: String) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            val err = try { Api.json(s, "api/svc", JSONObject().put("unit", unit)); null } catch (e: Throwable) { loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, err ?: getString(R.string.svc_restarted, name), Toast.LENGTH_LONG).show()
                if (err == null) { buzz(); load(true) }
            }
        }
    }

    private fun msg(t: String, col: Int): TextView {
        val v = label(t, 14f, col)
        v.setPadding(dp(4), dp(16), dp(4), 0)
        return v
    }

    private fun head(st: JSONObject?, ping: Int) {
        pane.removeAllViews()
        val c = card(pane)
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        c.background = grad(C.hero1, C.hero2, dp(24).toFloat())
        c.setPadding(dp(18), dp(20), dp(18), dp(20))
        val white = android.graphics.Color.WHITE
        r.addView(flagBox(s.cc, 48).also { it.background = box(0x2BFFFFFF, dp(14).toFloat()) })
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, dp(8), 0)
        col.addView(label(s.name, 20f, white, true))
        val h = try { java.net.URL(s.url).host } catch (e: Exception) { s.url }
        val sub = label(if (s.loc.isEmpty()) h else "$h\n${s.loc}", 12f, 0xD9FFFFFF.toInt())
        sub.ellipsize = TextUtils.TruncateAt.END
        col.addView(sub)
        r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (st != null) r.addView(pill("● " + getString(R.string.online), white).also { it.background = box(0x2BFFFFFF, dp(20).toFloat()) })
        else if (ping >= 0) r.addView(pill("● " + getString(R.string.ms, ping), white).also { it.background = box(0x2BFFFFFF, dp(20).toFloat()) })
        c.addView(r)
    }

    private fun stat(row: LinearLayout, k: String, v: String, sub: String, col: Int, part: Double? = null, old: LinearLayout? = null): LinearLayout {
        val t = old ?: LinearLayout(this)
        t.removeAllViews()
        t.orientation = LinearLayout.VERTICAL
        t.background = box(C.card2, dp(12).toFloat())
        t.setPadding(dp(12), dp(10), dp(12), dp(10))
        t.addView(label(k, 11f, C.muted))
        t.addView(label(v, 17f, col, true))
        if (sub.isNotEmpty()) t.addView(label(sub, 11f, C.muted))
        if (part != null) {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5))
            lp.topMargin = dp(6)
            t.addView(pbar(part, if (part >= 0.9) C.red else col), lp)
        }
        if (old != null) return t
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        lp.setMargins(dp(3), dp(3), dp(3), dp(3))
        row.addView(t, lp)
        return t
    }

    private fun row(c: LinearLayout): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        c.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return r
    }

    private fun show(st: JSONObject, hist: JSONObject?, logs: JSONObject?, ping: Int) {
        head(st, ping)
        if (ping >= 0) Pings.record(this, s.id, ping)
        val cached = st.optLong("_cached", 0L)
        if (cached > 0) pane.addView(label("⚠  " + getString(R.string.cached_note, ago(cached)), 13f, C.amber, true).also { it.setPadding(dp(4), dp(10), dp(4), 0) })

        // ---- quick actions ----
        val c5 = card(pane, getString(R.string.quick_actions))
        val acts = listOf(
            Triple("🖥", getString(R.string.open_panel)) { startActivity(Intent(this, PanelActivity::class.java).putExtra("id", s.id)) },
            Triple("⚡", getString(R.string.speed_test)) { startActivity(Intent(this, SpeedActivity::class.java).putExtra("id", s.id)) },
            Triple("👥", getString(R.string.users_here)) { startActivity(Intent(this, UsersActivity::class.java).putExtra("server", s.id).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) },
            Triple("＋", getString(R.string.add_user_here)) { startActivity(Intent(this, AddUserActivity::class.java).putExtra("server", s.id)) },
            Triple("🔗", getString(R.string.inbounds)) { startActivity(Intent(this, InboundsActivity::class.java).putExtra("server", s.id)) },
            Triple("↻", getString(R.string.restart_xray)) {
                AlertDialog.Builder(this).setMessage(getString(R.string.restart_q, s.name))
                    .setPositiveButton(R.string.restart_xray) { _, _ -> restartXray(s) }.setNegativeButton(R.string.cancel, null).show()
            },
            Triple("⬇", getString(R.string.backup)) { saveBackup() },
            Triple("📋", getString(R.string.copy_users)) { copyUsers(s) },
        )
        var ar: LinearLayout? = null
        acts.forEachIndexed { i, (ic, t, go) ->
            if (i % 3 == 0) ar = row(c5)
            val b = LinearLayout(this)
            b.orientation = LinearLayout.VERTICAL
            b.gravity = Gravity.CENTER
            b.background = press(C.card2, dp(12).toFloat())
            b.setPadding(dp(4), dp(12), dp(4), dp(12))
            b.addView(tile(ic, 24, C.accent, 13), LinearLayout.LayoutParams(dp(40), dp(38)).also { it.bottomMargin = dp(5) })
            val tt = label(t, 11f, C.text)
            tt.gravity = Gravity.CENTER
            tt.maxLines = 2
            b.addView(tt)
            b.setOnClickListener { go() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            lp.setMargins(dp(3), dp(3), dp(3), dp(3))
            ar?.addView(b, lp)
        }

        if (cached == 0L) updatesCard(st)

        // ---- services: small grid, tap one to restart it ----
        val svcs = st.optJSONArray("svc") ?: JSONArray()
        if (svcs.length() > 0 && cached == 0L) {
            val cs = card(pane, getString(R.string.services))
            var sr: LinearLayout? = null
            var n = 0
            for (k in 0 until svcs.length()) {
                val o = svcs.optJSONObject(k) ?: continue
                val x = o.optString("st")
                if (x == "NOT INSTALLED") continue
                if (n % 2 == 0) sr = row(cs)
                n++
                val col = when (x) { "RUNNING" -> C.green; "FAILED" -> C.red; else -> C.amber }
                val t = LinearLayout(this)
                t.orientation = LinearLayout.HORIZONTAL
                t.gravity = Gravity.CENTER_VERTICAL
                t.background = press(C.card2, dp(10).toFloat(), if (x == "RUNNING") C.card2 else col, 1)
                t.setPadding(dp(8), dp(7), dp(8), dp(7))
                t.addView(label("●", 11f, col))
                val nm = LinearLayout(this)
                nm.orientation = LinearLayout.VERTICAL
                nm.setPadding(dp(6), 0, 0, 0)
                val tn = label(o.optString("name"), 12f, C.text, true)
                tn.maxLines = 1; tn.ellipsize = TextUtils.TruncateAt.END
                nm.addView(tn)
                val port = o.optString("port").takeIf { it.isNotEmpty() && it != "0" }
                val tp = label(if (x == "RUNNING") (port ?: getString(R.string.svc_ok)) else x.lowercase(), 10f, if (x == "RUNNING") C.muted else col)
                tp.maxLines = 1; tp.ellipsize = TextUtils.TruncateAt.END
                nm.addView(tp)
                t.addView(nm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                t.addView(sym("↻", 14, if (x == "RUNNING") C.muted else col), LinearLayout.LayoutParams(dp(18), dp(18)))
                val unit = o.optString("unit")
                if (unit.isNotEmpty()) t.setOnClickListener {
                    AlertDialog.Builder(this).setMessage(getString(R.string.svc_restart_q, o.optString("name"), s.name))
                        .setPositiveButton(R.string.restart) { _, _ -> restartSvc(unit, o.optString("name")) }
                        .setNegativeButton(R.string.cancel, null).show()
                }
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.setMargins(dp(3), dp(3), dp(3), dp(3))
                sr!!.addView(t, lp)
            }
            if (n % 2 == 1) sr!!.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f).also { it.setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }

        // ---- ping from this phone, last 24 hours ----
        val pl = Pings.list(this, s.id)
        if (pl.size >= 3) {
            val cp = card(pane, getString(R.string.ping_24h))
            val ms = pl.map { it.second }
            cp.addView(label(getString(R.string.ping_sum, ms.average().toInt(), ms.minOrNull() ?: 0, ms.maxOrNull() ?: 0), 12f, C.muted))
            val ln = Line(this)
            ln.color = C.accent
            ln.values = ms.map { it.toDouble() }.toDoubleArray()
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(90))
            lp.topMargin = dp(8)
            cp.addView(ln, lp)
            val f = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
            fun at(t: Long) = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.systemDefault()).format(f)
            val tl = LinearLayout(this)
            tl.addView(label(at(pl.first().first), 10f, C.muted), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tl.addView(label(at(pl.last().first), 10f, C.muted))
            cp.addView(tl)
        }

        // ---- status ----
        val c1 = card(pane, getString(R.string.status))
        val cpu = st.optDouble("cpu", 0.0)   // of the last 5 seconds
        val ram = st.optJSONArray("ram")
        val ru = ram?.optDouble(0) ?: 0.0; val rt = ram?.optDouble(1) ?: 0.0
        val disk = st.optJSONArray("disk")
        val du = disk?.optDouble(0) ?: 0.0; val dt = disk?.optDouble(1) ?: 0.0
        val r1 = row(c1)
        stat(r1, getString(R.string.ping), if (ping >= 0) getString(R.string.ms, ping) else "–", "", if (ping in 0..150) C.green else C.amber)
        stat(r1, getString(R.string.uptime), uptime(st.optJSONObject("info")?.optDouble("uptime", 0.0) ?: 0.0), "", C.text)
        val r2 = row(c1)
        cpuTile = stat(r2, getString(R.string.cpu), String.format(Locale.US, "%.0f%%", cpu), "", C.accent, cpu / 100)
        stat(r2, getString(R.string.ram), if (rt > 0) String.format(Locale.US, "%.0f%%", ru * 100 / rt) else "–", size(ru) + " / " + size(rt), gaugeColors()[1], if (rt > 0) ru / rt else 0.0)
        val r3 = row(c1)
        stat(r3, getString(R.string.disk), if (dt > 0) String.format(Locale.US, "%.0f%%", du * 100 / dt) else "–", size(du) + " / " + size(dt), C.downLine, if (dt > 0) du / dt else 0.0)
        val ua = st.optJSONArray("users")
        stat(r3, getString(R.string.users), (st.optJSONArray("online")?.length() ?: 0).toString() + " / " + (ua?.length() ?: 0), getString(R.string.online), C.green)
        val r4 = row(c1)
        stat(r4, "↓ " + getString(R.string.download_s), speed(st.optDouble("rx", 0.0)), "", C.down)
        stat(r4, "↑ " + getString(R.string.upload_s), speed(st.optDouble("tx", 0.0)), "", C.up)

        // ---- who uses the CPU (panel 2.1.21 and newer), asked again every 6 seconds while the screen is open ----
        cpuBox = null
        if (cached == 0L) {
            val c = card(pane)
            cpuBox = c
            drawCpu()
            beat.removeCallbacks(cpuTick)
            if (open) beat.post(cpuTick)
        }

        // ---- today's traffic by hour ----
        val days = st.optJSONObject("stats")?.optJSONArray("days") ?: JSONArray()
        fun dayTotal(i: Int) = days.optJSONArray(i)?.let { it.optDouble(1) + it.optDouble(2) } ?: 0.0
        val today = if (days.length() > 0) dayTotal(days.length() - 1) else 0.0
        val yest = if (days.length() > 1) dayTotal(days.length() - 2) else 0.0
        val c2 = card(pane, getString(R.string.traffic_today))
        val tr = LinearLayout(this)
        tr.orientation = LinearLayout.HORIZONTAL
        tr.gravity = Gravity.BOTTOM
        tr.addView(label(size(today), 24f, C.text, true))
        if (yest > 0) {
            // today is not over yet: show yesterday's number instead of a percent that always looks like a fall
            val t = label(getString(R.string.yesterday_n, size(yest)), 12f, C.muted)
            t.setPadding(dp(10), 0, 0, dp(4))
            tr.addView(t)
        }
        c2.addView(tr)
        if (days.length() > 1) {
            val n30 = minOf(30, days.length())
            val off = days.length() - n30
            val b30 = Bars(this)
            b30.values = DoubleArray(n30) { dayTotal(off + it) }
            b30.ups = DoubleArray(n30) { days.optJSONArray(off + it)?.optDouble(2) ?: 0.0 }
            b30.labels = Array(n30) { dayLabel(days.optJSONArray(off + it)?.optString(0) ?: "") }
            c2.addView(label(getString(R.string.usage_30), 11f, C.muted).also { it.setPadding(0, dp(10), 0, 0) })
            c2.addView(b30, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)))
        }
        if (hist != null) {
            val t = hist.optJSONArray("t") ?: JSONArray()
            val rx = hist.optJSONArray("rx") ?: JSONArray()
            val tx = hist.optJSONArray("tx") ?: JSONArray()
            val now = System.currentTimeMillis() / 1000
            val hours = DoubleArray(24); val hup = DoubleArray(24)
            var last = 0L
            for (i in 0 until t.length()) {
                val ts = t.optLong(i)
                val k = Math.floorDiv(ts - (now - 86400), 3600L).toInt()
                val gap = if (last > 0) (ts - last).coerceIn(1, 600) else 60
                last = ts
                if (k in 0..23) { hours[k] += (rx.optDouble(i, 0.0) + tx.optDouble(i, 0.0)) * gap; hup[k] += tx.optDouble(i, 0.0) * gap }
            }
            val b = Bars(this)
            b.values = hours; b.ups = hup
            val hf = java.text.SimpleDateFormat("HH:00", Locale.US)
            b.labels = Array(24) { k -> hf.format(java.util.Date((now - 86400 + k * 3600L) * 1000)) }
            c2.addView(label(getString(R.string.last_24h), 11f, C.muted).also { it.setPadding(0, dp(10), 0, 0) })
            c2.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)))

            // ---- speed, last 24 hours ----
            val n = t.length()
            if (n > 2) {
                val step = maxOf(1, n / 120)
                val m = (n + step - 1) / step
                val dn = DoubleArray(m); val up = DoubleArray(m)
                for (j in 0 until m) {
                    var a = 0.0; var bb = 0.0; var cnt = 0
                    for (i in j * step until minOf(n, (j + 1) * step)) { a += rx.optDouble(i, 0.0); bb += tx.optDouble(i, 0.0); cnt++ }
                    dn[j] = a / maxOf(1, cnt); up[j] = bb / maxOf(1, cnt)
                }
                val c3 = card(pane, getString(R.string.speed_24h))
                val lg = label("", 12f, C.muted)
                lg.text = "● ↓ " + speed(dn.maxOrNull() ?: 0.0) + " max     "
                lg.setTextColor(C.down)
                val lg2 = label("● ↑ " + speed(up.maxOrNull() ?: 0.0) + " max", 12f, C.up)
                val lr = LinearLayout(this)
                lr.addView(lg); lr.addView(lg2)
                c3.addView(lr)
                val ln = Line(this)
                ln.values = dn
                ln.second = up
                val lp2 = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(110))
                lp2.topMargin = dp(8)
                c3.addView(ln, lp2)
            }
        }

        // ---- protocols, last 30 days ----
        val p30 = st.optJSONObject("stats")?.optJSONObject("p30")
        if (p30 != null && p30.length() > 0) {
            val items = mutableListOf<Pair<String, Double>>()
            val ks = p30.keys()
            while (ks.hasNext()) { val k = ks.next(); val a = p30.optJSONArray(k); items.add(k to ((a?.optDouble(0) ?: 0.0) + (a?.optDouble(1) ?: 0.0))) }
            items.sortByDescending { it.second }
            val top = items.take(5).toMutableList()
            val rest = items.drop(5).sumOf { it.second }
            if (rest > 0) top.add(getString(R.string.other) to rest)
            val total = top.sumOf { it.second }
            if (total > 0) {
                val c4 = card(pane, getString(R.string.protocols_30))
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                val dn = Donut(this)
                dn.values = top.map { it.second }.toDoubleArray()
                dn.center = size(total)
                r.addView(dn, LinearLayout.LayoutParams(dp(120), dp(120)))
                val lg = LinearLayout(this)
                lg.orientation = LinearLayout.VERTICAL
                lg.setPadding(dp(16), 0, 0, 0)
                top.forEachIndexed { i, (k, v) ->
                    val l = LinearLayout(this)
                    l.orientation = LinearLayout.HORIZONTAL
                    l.gravity = Gravity.CENTER_VERTICAL
                    l.setPadding(0, dp(2), 0, dp(2))
                    l.addView(label("●", 12f, PAL[i % PAL.size]))
                    val nm = label(" $k", 12f, C.text)
                    nm.maxLines = 1
                    nm.ellipsize = TextUtils.TruncateAt.END
                    l.addView(nm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    l.addView(label(String.format(Locale.US, "%.0f%%", v * 100 / total), 12f, C.muted))
                    lg.addView(l)
                }
                r.addView(lg, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                c4.addView(r)
            }
        }

        // ---- recent alerts / activity ----
        val al = mutableListOf<Pair<Long, Pair<String, Int>>>()
        val now = System.currentTimeMillis() / 1000
        val svc = st.optJSONArray("svc") ?: JSONArray()
        for (i in 0 until svc.length()) {
            val o = svc.optJSONObject(i) ?: continue
            val x = o.optString("st")
            if (x == "FAILED" || x == "IDLE") al.add(now to (getString(R.string.svc_down, o.optString("name")) to C.red))
        }
        if (cpu >= 90) al.add(now to (getString(R.string.high_cpu, cpu.toInt()) to C.amber))
        if (rt > 0 && ru / rt >= 0.9) al.add(now to (getString(R.string.high_ram, (ru * 100 / rt).toInt()) to C.amber))
        if (dt > 0 && du / dt >= 0.9) al.add(now to (getString(R.string.high_disk, (du * 100 / dt).toInt()) to C.amber))
        val act = logs?.optJSONArray("activity") ?: JSONArray()
        for (i in 0 until minOf(8, act.length())) {
            val o = act.optJSONObject(i) ?: continue
            if (blankLog(o.optString("a"))) continue
            al.add(o.optLong("t") to (o.optString("a") to C.text))
        }
        val c6 = card(pane, getString(R.string.recent_alerts))
        if (al.isEmpty()) c6.addView(label(getString(R.string.all_good), 13f, C.green))
        for ((t, p) in al) {
            val l = LinearLayout(this)
            l.orientation = LinearLayout.HORIZONTAL
            l.setPadding(0, dp(5), 0, dp(5))
            l.addView(label("●  ", 12f, if (p.second == C.text) C.accent else p.second))
            l.addView(label(p.first, 13f, p.second), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            l.addView(label("  " + ago(t), 11f, C.muted))
            c6.addView(l)
        }
    }

    // ---- backup: download from the panel, then let the user pick where to save it ----
    // ---- ReXUI and Xray updates, and the panel's own uptime (not the phone's guess) ----
    private fun updatesCard(st: JSONObject) {
        val c = card(pane, getString(R.string.upd_title))
        val rx = st.optJSONObject("rxup")
        val cur = rx?.optString("cur").orEmpty()
        val new = if (rx?.optBoolean("new") == true) rx.optString("latest") else ""
        c.addView(updRow("ReXUI", if (cur.isEmpty()) "–" else "v$cur",
            if (new.isNotEmpty()) getString(R.string.upd_new, new) else getString(R.string.upd_latest),
            if (new.isNotEmpty()) C.amber else C.green, if (new.isNotEmpty()) getString(R.string.upd_now) else null) { askRx(new) })
        val xv = st.optJSONObject("xray")?.optString("ver").orEmpty()
        val xl = st.optJSONObject("xup")?.optString("latest").orEmpty().trimStart('v')
        val xnew = xl.isNotEmpty() && xv.isNotEmpty() && xl != xv
        c.addView(updRow("Xray", if (xv.isEmpty()) "–" else "v$xv",
            if (xnew) getString(R.string.upd_new, xl) else if (xl.isEmpty()) getString(R.string.upd_unknown) else getString(R.string.upd_latest),
            if (xnew) C.amber else if (xl.isEmpty()) C.muted else C.green, getString(if (xnew) R.string.upd_now else R.string.upd_check)) {
            if (xnew) askXray(xl) else checkXray()
        })
        val up = st.optJSONObject("up") ?: return
        if (up.isNull("pct")) return
        val pct = up.optDouble("pct", -1.0)
        if (pct < 0) return
        c.addView(label(getString(R.string.up_panel), 11f, C.muted).also { it.setPadding(0, dp(12), 0, dp(2)) })
        c.addView(label(String.format(Locale.US, "%.2f%%", pct), 20f, if (pct >= 99.5) C.green else if (pct >= 97) C.amber else C.red, true))
        val last = up.optJSONArray("last") ?: JSONArray()
        if (last.length() == 0) c.addView(label("✓ " + getString(R.string.up_none), 12f, C.green))
        for (i in 0 until minOf(3, last.length())) {
            val e = last.optJSONObject(i) ?: continue
            val t = e.optString("t") + " · " + e.optString("name") + " · " + (if (e.optBoolean("open")) getString(R.string.up_now_down) else getString(R.string.up_min, e.optInt("min")))
            c.addView(label("▾ $t", 12f, if (e.optBoolean("open")) C.red else C.muted))
        }
    }

    private fun updRow(name: String, ver: String, note: String, col: Int, btn: String?, go: () -> Unit): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(0, dp(6), 0, dp(6))
        val col1 = LinearLayout(this); col1.orientation = LinearLayout.VERTICAL
        col1.addView(label("$name  $ver", 14f, C.text, true))
        col1.addView(label(note, 12f, col))
        r.addView(col1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (btn != null) {
            val b = label(btn, 13f, if (col == C.amber) 0xFFFFFFFF.toInt() else C.accent, true)
            b.gravity = Gravity.CENTER
            b.background = press(if (col == C.amber) C.fill else C.card2, dp(12).toFloat())
            b.setPadding(dp(14), dp(8), dp(14), dp(8))
            b.setOnClickListener { go() }
            r.addView(b)
        }
        return r
    }

    private fun askRx(v: String) {
        AlertDialog.Builder(this).setTitle("⬆  ReXUI v$v")
            .setMessage(getString(R.string.upd_rx_q, s.name, v))
            .setPositiveButton(R.string.upd_now) { _, _ -> runRx(v) }.setNegativeButton(R.string.cancel, null).show()
    }

    /** Start the panel's own signed update, then follow it until it is done (the panel restarts meanwhile). */
    private fun runRx(v: String) {
        val box = UpdBox(this, "⬆  ReXUI v$v")
        pool.execute {
            var err: String? = try { Api.json(s, "api/rx-update", JSONObject()); null } catch (e: Exception) { loadErr(e) }
            var ok = false
            if (err == null) {
                box.phase(3f, 8f, getString(R.string.upd_running))
                val t0 = System.currentTimeMillis()
                var seen = false
                while (System.currentTimeMillis() - t0 < 8 * 60_000L) {
                    try { Thread.sleep(2500) } catch (e: InterruptedException) { break }
                    val st = try { Api.json(s, "api/rx-upd-status", JSONObject()) } catch (e: Exception) { null }   // fails while the panel restarts
                    if (st != null) {
                        val step = st.optJSONArray("step")
                        if (step != null && step.length() >= 3) {
                            val i = step.optString(0).toFloatOrNull() ?: 0f
                            val n = (step.optString(1).toFloatOrNull() ?: 11f).coerceAtLeast(1f)
                            seen = true
                            box.phase(5f + (i - 1) / n * 80f, 5f + i / n * 80f, "[" + step.optString(0) + "/" + step.optString(1) + "] " + step.optString(2))
                        }
                        if (st.optBoolean("done")) {
                            ok = st.optBoolean("ok"); if (!ok) err = st.optString("tail").takeLast(300)
                            if (ok && st.optString("cur") != v) { box.phase(88f, 97f, getString(R.string.upd_restart)); ok = false; continue }
                            break
                        }
                        if (st.optString("cur") == v) { ok = true; break }
                    } else {
                        if (seen) box.phase(88f, 97f, getString(R.string.upd_restart))
                        // panel back with the new version?
                        val cur = try { Api.json(s, "api/state").optJSONObject("rxup")?.optString("cur") } catch (e: Exception) { null }
                        if (cur == v) { ok = true; break }
                    }
                }
                if (!ok && err == null) err = getString(R.string.upd_slow)
            }
            val fin = {
                if (!(isFinishing || isDestroyed)) {
                    AlertDialog.Builder(this).setTitle(if (ok) "✅ ReXUI v$v" else "⚠  ReXUI")
                        .setMessage(if (ok) getString(R.string.upd_done, s.name, v) else err ?: getString(R.string.offline))
                        .setPositiveButton(android.R.string.ok, null).show()
                    load(true)
                }
            }
            if (ok) box.done(fin) else { box.close(); runOnUiThread { fin() } }
        }
    }

    private fun checkXray() {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            val r = try { Api.json(s, "api/xcheck", JSONObject()) } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (r == null) { Toast.makeText(this, R.string.offline, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                val cur = r.optString("cur").trimStart('v'); val lat = r.optString("latest").trimStart('v')
                if (lat.isNotEmpty() && lat != cur) askXray(lat) else Toast.makeText(this, getString(R.string.upd_x_latest, cur), Toast.LENGTH_LONG).show()
                load(true)
            }
        }
    }

    private fun askXray(v: String) {
        AlertDialog.Builder(this).setTitle("⬆  Xray v$v")
            .setMessage(getString(R.string.upd_x_q, s.name, v))
            .setPositiveButton(R.string.upd_now) { _, _ -> runXray(v) }.setNegativeButton(R.string.cancel, null).show()
    }

    /** The panel updates Xray itself (and puts the old one back if the new one fails). */
    private fun runXray(v: String) {
        val box = UpdBox(this, "⬆  Xray v$v")
        box.phase(2f, 10f, getString(R.string.upd_running))
        pool.execute {
            var msg: String? = try { Api.json(s, "api/xupdate", JSONObject()); null } catch (e: Exception) { loadErr(e) }
            var ok = false
            if (msg == null) {
                box.phase(10f, 92f)
                val t0 = System.currentTimeMillis()
                while (System.currentTimeMillis() - t0 < 5 * 60_000L) {
                    val st = try { Api.json(s, "api/state") } catch (e: Exception) { null }
                    val xu = st?.optJSONObject("xup")
                    xu?.optString("msg")?.takeIf { it.isNotEmpty() }?.let { m -> box.phase(10f, 92f, m) }
                    if (xu != null && xu.optInt("run") == 0) {
                        ok = st!!.optJSONObject("xray")?.optString("ver")?.trimStart('v') == v
                        msg = xu.optString("msg")
                        break
                    }
                    try { Thread.sleep(2500) } catch (e: InterruptedException) { break }
                }
            }
            val fin = {
                if (!(isFinishing || isDestroyed)) {
                    AlertDialog.Builder(this).setTitle(if (ok) "✅ Xray v$v" else "⚠  Xray")
                        .setMessage(if (ok) getString(R.string.upd_x_done, s.name, v) else msg?.ifEmpty { null } ?: getString(R.string.upd_slow))
                        .setPositiveButton(android.R.string.ok, null).show()
                    load(true)
                }
            }
            if (ok) box.done(fin) else { box.close(); runOnUiThread { fin() } }
        }
    }

    private fun saveBackup() {
        AlertDialog.Builder(this).setTitle("⬇  " + getString(R.string.backup_title))
            .setMessage(getString(R.string.backup_q, s.name))
            .setPositiveButton(R.string.backup_take) { _, _ -> takeBackup() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun takeBackup() {
        val wait = AlertDialog.Builder(this).setTitle(R.string.backup_title).setMessage(R.string.backup_working).setCancelable(false).create()
        wait.show()
        pool.execute {
            val r = try { Api.call(s, "api/backup", timeout = 60000).body.toByteArray(Charsets.UTF_8) } catch (e: Throwable) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                try { wait.dismiss() } catch (e: Exception) { }
                if (r == null) { Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                backup = r
                val d = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(java.util.Date())
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, "rexui-backup-" + s.name.replace(Regex("[^A-Za-z0-9_-]"), "") + "-" + d + ".json")
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(i, 31)
                } catch (e: Exception) { }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        val b = backup
        backup = null
        if (requestCode != 31 || resultCode != RESULT_OK || uri == null || b == null) return
        val ok = try { contentResolver.openOutputStream(uri, "wt")?.use { it.write(b) } != null } catch (e: Exception) { false }
        Toast.makeText(this, if (ok) getString(R.string.backup_saved, b.size / 1024) else getString(R.string.download_fail), Toast.LENGTH_LONG).show()
    }
}
