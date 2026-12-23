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

/** Online tab: everyone connected now on every server, where from (country, city, provider), how, live speed; kick one device. */
class OnlineActivity : Base() {
    private class Conn(val ip: String, val how: String, val cc: String, val place: String, val isp: String)
    private class U(val s: Server, val name: String, val kind: String, val conns: List<Conn>, val down: Double, val up: Double, val km: Int)

    private val pool = newPool(12)
    private lateinit var pane: LinearLayout
    private lateinit var chipsBox: LinearLayout
    private lateinit var sumBox: LinearLayout
    private lateinit var listBox: LinearLayout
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
        sb.background = box(C.card, dp(16).toFloat(), C.line, 1)
        val sl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        sl.setMargins(dp(14), 0, dp(14), dp(6))
        root.addView(sb, sl)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(14), 0, dp(14), dp(24))
        fun part(): LinearLayout { val p = LinearLayout(this); p.orientation = LinearLayout.VERTICAL; pane.addView(p, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); return p }
        chipsBox = part(); sumBox = part(); listBox = part()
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
    override fun onResume() { super.onResume(); turns.back(); Lock.check(this) { load(all.isNotEmpty()) } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }

    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { load(true, true); live.postDelayed(this, 6000) } }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick) }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 6000) }

    /** last answer of each server: who is online, or why it could not say */
    private class Got(val us: List<U>, val note: String, val silent: Boolean = false)
    private val data = HashMap<String, Got>()
    private val turns = Turns()

    private fun load(quiet: Boolean, live: Boolean = false) {
        servers = Store.load(this)
        data.keys.retainAll(servers.map { it.id }.toSet())
        if (servers.isEmpty()) { swipe.isRefreshing = false; collect(); return }
        if (!quiet) swipe.isRefreshing = true
        for (s in servers) if (turns.start(s.id, live)) ask(s)
    }

    private fun collect() {
        all = servers.flatMap { data[it.id]?.us ?: listOf() }.sortedWith(compareByDescending<U> { it.down + it.up }.thenBy { it.name.lowercase() })
        notes = netNotes(servers.mapNotNull { data[it.id]?.note?.ifEmpty { null } }, servers.count { data[it.id]?.silent == true }, servers.size)
        Nav.setOnline(all.size)
        draw()
    }

    private fun ask(s: Server) {
        val visit = turns.visit
        pool.execute {
            val got = mutableListOf<U>()
            var bad = ""; var miss = false
            try {
                val st = States.get(s)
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
                            listOf(c.optString("city"), c.optString("country")).filter { it.isNotEmpty() }.joinToString(", "), provider(c.optString("isp")))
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
                got.clear()
                miss = e is java.io.IOException && e !is Net.PinError
                bad = Net.flag(s.cc) + " " + s.name + ": " + loadErr(e) + (if (miss) " (" + why(e) + ")" else "")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val more = turns.done(s.id, bad.isEmpty(), visit)
                if (miss && visit != turns.visit) return@runOnUiThread   // cut when the screen was left: says nothing
                if (turns.idle() && !more && (!miss || turns.down(s.id))) swipe.isRefreshing = false
                // no answer yet is no news: keep what is shown and ask again
                if (servers.any { it.id == s.id } && (!miss || turns.down(s.id))) { data[s.id] = Got(got, bad, miss); collect() }
                if (more) load(true)
            }
        }
    }

    private fun tile(row: LinearLayout, v: String, k: String, col: Int) {
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.background = box(C.card, dp(20).toFloat(), C.line, 1)
        t.setPadding(dp(10), dp(10), dp(6), dp(10))
        t.addView(label(v, 16f, col, true))
        val kk = label(k, 11f, C.muted)
        kk.maxLines = 1
        t.addView(kk)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        if (row.childCount > 0) lp.marginStart = dp(6)
        row.addView(t, lp)
    }

    /** what is on the screen now, so a refresh only touches what changed (no jump, no flicker, less battery) */
    private var chipsSig = ""
    private var sumSig = ""
    private var listSig = ""
    private inner class Card(val sig: String, val view: LinearLayout, val down: android.widget.TextView, val up: android.widget.TextView)
    private val cards = HashMap<String, Card>()

    private fun draw() {
        if (srv != null && servers.none { it.id == srv }) srv = null
        val cs = servers.joinToString("\n") { s -> s.sig + all.count { it.s.id == s.id } } + "\n" + srv
        if (cs != chipsSig) { chipsSig = cs; drawChips() }
        val all = this.all.filter { (srv == null || it.s.id == srv) && (q.isEmpty() || it.name.lowercase().contains(q) || it.conns.any { c -> c.ip.lowercase().contains(q) }) }
        val none = q.isNotEmpty() && all.isEmpty()
        val now = speed(all.sumOf { it.down + it.up })
        val codes = all.flatMap { u -> u.conns.map { it.cc } }.filter { it.isNotEmpty() }
        val devs = all.sumOf { it.conns.size.coerceAtLeast(1) }
        val ss = listOf(none, all.size, devs, now, codes.sorted(), notes).joinToString("\n")
        if (ss != sumSig) { sumSig = ss; drawSum(none, all.size, devs, now, codes) }

        val msg = when {
            none -> "🔍" to getString(R.string.ip_not_found, q)
            all.isNotEmpty() || swipe.isRefreshing -> null
            else -> "📡" to getString(if (servers.isEmpty()) R.string.empty_servers else R.string.nobody_online)
        }
        val show = all.map { u -> (u.s.id + "/" + u.name).let { k -> k to userCard(k, u) } }
        cards.keys.retainAll(show.map { it.first }.toSet())
        // the same cards in the same order: they are already up to date
        val ls = show.joinToString("\n") { it.first + "\u0001" + System.identityHashCode(it.second) } + "\n" + msg
        if (ls == listSig) return
        listSig = ls
        listBox.removeAllViews()
        if (msg != null) listBox.addView(emptyBox(msg.first, msg.second), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        for ((_, v) in show) listBox.addView(v)
    }

    private fun drawChips() {
        chipsBox.removeAllViews()
        if (servers.size < 2) return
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
        chipsBox.addView(hs)
    }

    private fun drawSum(none: Boolean, users: Int, devs: Int, now: String, codes: List<String>) {
        sumBox.removeAllViews()
        if (none) return
        val sum = LinearLayout(this)
        sum.orientation = LinearLayout.HORIZONTAL
        tile(sum, users.toString(), getString(R.string.users), C.green)
        tile(sum, devs.toString(), getString(R.string.devices), C.accent)
        tile(sum, codes.toSet().size.toString(), getString(R.string.countries), C.amber)
        tile(sum, now, getString(R.string.now_speed), C.down)
        sumBox.addView(sum)
        if (codes.isNotEmpty()) {
            val fr = FlowRow(this)
            fr.setPadding(0, dp(10), 0, 0)
            for ((cc, n) in codes.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(8)) fr.addView(pill(Net.flag(cc) + " " + cc + "  " + n, C.text))
            sumBox.addView(fr)
        }
        for (n in notes) sumBox.addView(label(n, 12f, C.amber).also { it.setPadding(dp(2), dp(8), 0, 0) })
    }

    /** The card of one user: the one already made, with new speeds, unless something else of him changed. */
    private fun userCard(k: String, u: U): LinearLayout {
        val sig = listOf(u.s.sig, u.kind, u.km, q, u.conns.joinToString("\n") { listOf(it.ip, it.how, it.cc, it.place, it.isp).joinToString("\t") }).joinToString("\u0001")
        val old = cards[k]
        if (old != null && old.sig == sig) {
            old.down.put("↓ " + speed(u.down)); old.up.put("↑ " + speed(u.up))
            return old.view
        }
        val c = card(LinearLayout(this))
        (c.parent as? ViewGroup)?.removeView(c)
        c.background = press(C.card, dp(20).toFloat(), if (u.km > 0) C.amber else C.line, 1)
        c.setOnClickListener { startActivity(Intent(this, UserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) }
        val down = label("↓ " + speed(u.down), 12f, C.down, true)
        val up = label("↑ " + speed(u.up), 12f, C.up, true)
        fillCard(c, u, down, up)
        cards[k] = Card(sig, c, down, up)
        return c
    }

    private fun fillCard(c: LinearLayout, u: U, down: android.widget.TextView, up: android.widget.TextView) {
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(avatar(u.name, 0, 38).also { it.background = solid(Hue.kind(u.kind), 19) })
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
        sp.addView(down, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sp.addView(up, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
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
            val pl = tagChip(x.how, Hue.how(x.how))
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

    private fun kick(u: U, ip: String) {
        AlertDialog.Builder(this).setMessage(getString(R.string.kick_ip_q, ip, u.name))
            .setPositiveButton(R.string.kick) { _, _ ->
                Work.act(u.s.id) {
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
