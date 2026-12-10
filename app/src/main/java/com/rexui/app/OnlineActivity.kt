package com.rexui.app

import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Online tab: everyone connected now on every server, where from (country, city, provider), how, live speed; kick one device. */
class OnlineActivity : Base() {
    private class Conn(val ip: String, val how: String, val cc: String, val place: String, val isp: String)
    private class U(val s: Server, val name: String, val kind: String, val conns: List<Conn>, val down: Double, val up: Double, val km: Int)

    private val pool = Executors.newFixedThreadPool(4)
    private lateinit var pane: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private var all = listOf<U>()
    private var notes = listOf<String>()
    private var servers = listOf<Server>()
    private var srv: String? = null
    private var q = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(header(getString(R.string.tab_online), false, "↻" to { load(false) }))
        val sb = input(getString(R.string.search_ip), android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        sb.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { q = s?.toString()?.trim()?.lowercase() ?: ""; draw() }
        })
        val sl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        sl.setMargins(dp(14), 0, dp(14), dp(6))
        root.addView(sb, sl)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(14), 0, dp(14), dp(24))
        val sv = ScrollView(this)
        sv.addView(pane)
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(sv)
        swipe.setOnRefreshListener { load(false) }
        root.addView(swipe, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        Nav.screen(this, root, 2)
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { load(all.isNotEmpty()) } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }

    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { if (!swipe.isRefreshing) load(true); live.postDelayed(this, 6000) } }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick) }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 6000) }

    private fun load(quiet: Boolean) {
        servers = Store.load(this)
        if (servers.isEmpty()) { all = listOf(); draw(); return }
        if (!quiet) swipe.isRefreshing = true
        val got = Collections.synchronizedList(mutableListOf<U>())
        val bad = Collections.synchronizedList(mutableListOf<String>())
        val left = AtomicInteger(servers.size)
        for (s in servers) pool.execute {
            try {
                val st = Api.json(s, "api/state")
                val spd = HashMap<String, Pair<Double, Double>>()
                st.optJSONArray("users")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { o -> o.optJSONArray("spd")?.let { spd[o.optString("name")] = it.optDouble(1, 0.0) to it.optDouble(0, 0.0) } } }
                val g = try { Api.json(s, "api/geo", JSONObject()) } catch (e: Throwable) { null }
                val seen = HashSet<String>()
                val ga = g?.optJSONArray("users") ?: JSONArray()
                for (i in 0 until ga.length()) {
                    val o = ga.optJSONObject(i) ?: continue
                    val n = o.optString("name")
                    val cs = o.optJSONArray("conns") ?: JSONArray()
                    val l = (0 until cs.length()).mapNotNull { k -> cs.optJSONObject(k) }.map { c ->
                        Conn(c.optString("ip"), c.optString("how"), c.optString("cc"),
                            listOf(c.optString("city"), c.optString("country")).filter { it.isNotEmpty() }.joinToString(", "), c.optString("isp"))
                    }
                    seen.add(n)
                    val sp = spd[n]
                    got.add(U(s, n, o.optString("kind"), l, sp?.first ?: 0.0, sp?.second ?: 0.0, o.optInt("share")))
                }
                // older panels without the map: the plain online list
                val on = st.optJSONArray("online") ?: JSONArray()
                for (i in 0 until on.length()) {
                    val o = on.optJSONObject(i) ?: continue
                    val n = o.optString("name")
                    if (n in seen) continue
                    val l = mutableListOf<Conn>()
                    o.optJSONArray("ips")?.let { a -> for (k in 0 until a.length()) l.add(Conn(a.optJSONObject(k)?.optString("ip") ?: "", "V2Ray", "", "", "")) }
                    o.optJSONArray("sips")?.let { a -> for (k in 0 until a.length()) l.add(Conn(a.optString(k), "SSH", "", "", "")) }
                    o.optJSONArray("ov")?.let { a -> for (k in 0 until a.length()) l.add(Conn(a.optJSONObject(k)?.optString("ip") ?: "", "OpenVPN", "", "", "")) }
                    if (o.optString("wg").isNotEmpty()) l.add(Conn(o.optString("wg"), "WireGuard", "", "", ""))
                    if (l.isEmpty() && o.optInt("hy") > 0) l.add(Conn("", "UDP", "", "", ""))
                    val sp = spd[n]
                    got.add(U(s, n, o.optString("kind"), l, sp?.first ?: 0.0, sp?.second ?: 0.0, 0))
                }
            } catch (e: Throwable) {
                bad.add(Net.flag(s.cc) + " " + s.name + ": " + getString(if (e is Api.TwoFa) R.string.open_once else R.string.offline))
            }
            if (left.decrementAndGet() == 0) runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                all = got.sortedWith(compareByDescending<U> { it.down + it.up }.thenBy { it.name.lowercase() })
                notes = bad.toList()
                Nav.setOnline(all.size)
                swipe.isRefreshing = false
                draw()
            }
        }
    }

    private fun tile(row: LinearLayout, v: String, k: String, col: Int) {
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.background = box(C.card, dp(14).toFloat(), C.line, 1)
        t.setPadding(dp(10), dp(10), dp(6), dp(10))
        t.addView(label(v, 16f, col, true))
        val kk = label(k, 11f, C.muted)
        kk.maxLines = 1
        t.addView(kk)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginEnd = dp(6)
        row.addView(t, lp)
    }

    private fun draw() {
        pane.removeAllViews()
        if (servers.size > 1) {
            val hs = android.widget.HorizontalScrollView(this)
            hs.isHorizontalScrollBarEnabled = false
            val ch = LinearLayout(this)
            ch.setPadding(0, dp(2), 0, dp(8))
            fun add(t: String, id: String?) {
                val n = all.count { id == null || it.s.id == id }
                val c = chip("$t  $n", srv == id)
                c.setOnClickListener { srv = id; draw() }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = dp(6)
                ch.addView(c, lp)
            }
            add(getString(R.string.all_servers), null)
            for (s in servers) add(Net.flag(s.cc) + " " + s.name, s.id)
            hs.addView(ch)
            pane.addView(hs)
        }
        if (srv != null && servers.none { it.id == srv }) srv = null
        val all = this.all.filter { (srv == null || it.s.id == srv) && (q.isEmpty() || it.name.lowercase().contains(q) || it.conns.any { c -> c.ip.lowercase().contains(q) }) }
        if (q.isNotEmpty() && all.isEmpty()) {
            pane.addView(emptyBox("🔍", getString(R.string.ip_not_found, q)), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        val sum = LinearLayout(this)
        sum.orientation = LinearLayout.HORIZONTAL
        val devs = all.sumOf { it.conns.size.coerceAtLeast(1) }
        val ccs = all.flatMap { u -> u.conns.map { it.cc } }.filter { it.isNotEmpty() }.toSet()
        tile(sum, all.size.toString(), getString(R.string.users), C.green)
        tile(sum, devs.toString(), getString(R.string.devices), C.accent)
        tile(sum, ccs.size.toString(), getString(R.string.countries), C.purple)
        tile(sum, speed(all.sumOf { it.down + it.up }), getString(R.string.now_speed), C.teal)
        pane.addView(sum)
        if (ccs.isNotEmpty()) {
            val top = all.flatMap { u -> u.conns.map { it.cc } }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(8)
            val fr = FlowRow(this)
            fr.setPadding(0, dp(10), 0, 0)
            for ((cc, n) in top) fr.addView(pill(Net.flag(cc) + " " + cc + "  " + n, C.text))
            pane.addView(fr)
        }
        for (n in notes) pane.addView(label(n, 12f, C.amber).also { it.setPadding(dp(2), dp(8), 0, 0) })
        if (all.isEmpty()) {
            if (!swipe.isRefreshing) pane.addView(emptyBox("📡", getString(if (servers.isEmpty()) R.string.empty_servers else R.string.nobody_online)), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        for (u in all) {
            val c = card(pane)
            c.background = press(C.card, dp(16).toFloat(), if (u.km > 0) C.amber else C.line, 1)
            c.setOnClickListener { startActivity(Intent(this, UserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) }
            val top = LinearLayout(this)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(avatar(u.name, PAL[Math.floorMod(u.name.hashCode(), PAL.size)], 38))
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(10), 0, dp(6), 0)
            val nm = label(u.name, 15f, C.text, true)
            nm.maxLines = 1
            col.addView(nm)
            col.addView(label(Net.flag(u.s.cc) + " " + u.s.name + "  ·  " + PUser.kindName(u.kind), 12f, C.muted))
            top.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val sp = LinearLayout(this)
            sp.orientation = LinearLayout.VERTICAL
            sp.gravity = Gravity.END
            sp.addView(label("↓ " + speed(u.down), 12f, C.green, true))
            sp.addView(label("↑ " + speed(u.up), 12f, C.accent, true))
            top.addView(sp)
            c.addView(top)
            if (u.km > 0) c.addView(label("⚠  " + getString(R.string.sharing, u.km), 12f, C.amber, true).also { it.setPadding(0, dp(8), 0, 0) })
            for (x in u.conns) {
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                val hit = q.isNotEmpty() && x.ip.lowercase().contains(q)
                r.background = box(C.card2, dp(12).toFloat(), if (hit) C.accent else C.card2, if (hit) dp(2) else 0)
                r.setPadding(dp(8), dp(8), dp(6), dp(8))
                r.addView(flagBox(x.cc, 34))
                val cc = LinearLayout(this)
                cc.orientation = LinearLayout.VERTICAL
                cc.setPadding(dp(10), 0, dp(6), 0)
                val l1 = LinearLayout(this)
                l1.gravity = Gravity.CENTER_VERTICAL
                l1.addView(label(x.ip.ifEmpty { "UDP" }, 13f, C.text, true))
                val pl = pill(x.how, C.green)
                val pll = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                pll.marginStart = dp(6)
                l1.addView(pl, pll)
                cc.addView(l1)
                val place = listOf(x.place, x.isp).filter { it.isNotEmpty() }.joinToString("  ·  ").ifEmpty {
                    if (x.ip.isEmpty() || x.ip == "SSL" || x.ip.startsWith("127.") || x.ip.startsWith("10.")) getString(R.string.local_conn) else "…"
                }
                val pv = label(place, 11f, C.muted)
                pv.maxLines = 1
                pv.ellipsize = TextUtils.TruncateAt.END
                cc.addView(pv)
                r.addView(cc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (x.ip.isNotEmpty()) {
                    r.addView(roundBtn("✕", C.amber) { kick(u, x.ip) })
                    if (x.ip != "SSL" && !x.ip.startsWith("127.") && !x.ip.startsWith("10.")) r.addView(roundBtn("⛔", C.red) { banSheet(u.s, u.name, x.ip) { load(true) } })
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.topMargin = dp(8)
                c.addView(r, lp)
            }
        }
    }

    private fun kick(u: U, ip: String) {
        AlertDialog.Builder(this).setMessage(getString(R.string.kick_ip_q, ip, u.name))
            .setPositiveButton(R.string.kick) { _, _ ->
                pool.execute {
                    val err = try { Api.json(u.s, "api/user/kickip", JSONObject().put("name", u.name).put("ip", ip)); null }
                        catch (e: Throwable) { panelErr(e, R.string.need_216) }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        Toast.makeText(this, err ?: getString(R.string.kicked_ip, ip), Toast.LENGTH_LONG).show()
                        if (err == null) buzz()
                        load(true)
                    }
                }
            }.setNegativeButton(R.string.cancel, null).show()
    }
}
