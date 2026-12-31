package com.rexui.app

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

/** One user: status, 30-day usage chart, connected IPs, and every action. */
class UserActivity : Base() {
    private val pool = newPool(1)
    private lateinit var s: Server
    private lateinit var uname: String
    private lateinit var pane: LinearLayout
    private var d: JSONObject? = null
    private var uh = ""
    @Volatile private var asking = false
    private var lastOn = -1
    private var lastDown = -1.0; private var lastUp = 0.0   // -1: not known yet, so no "0 Kbps" for a moment
    private var seen = 0L
    private lateinit var swipe: androidx.swiperefreshlayout.widget.SwipeRefreshLayout
    private lateinit var snack: Snack
    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (asking) { live.postDelayed(this, 2000); return }   // the last answer is not here yet: do not queue more
            asking = true
            pool.execute {
                try {
                    val j = Api.json(s, "api/state" + (if (uh.isNotEmpty()) "?uh=$uh" else ""))
                    uh = j.optString("uh")
                    val a = j.optJSONArray("users")
                    if (a != null) for (i in 0 until a.length()) {
                        val o = a.optJSONObject(i) ?: continue
                        if (o.optString("name") != uname) continue
                        val u = PUser(s, o)
                        seen = u.seen
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            lastDown = u.down; lastUp = u.up
                            hero?.let { setLive(it, u.on, u.down, u.up, u.today, u.used) }
                            if (u.on != lastOn) { val first = lastOn < 0 && d != null; lastOn = u.on; if (!first) load() }
                        }
                    }
                } catch (e: Exception) { } finally { asking = false }
            }
            live.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv0 = Store.get(this, intent.getStringExtra("server") ?: "")
        if (sv0 == null) { finish(); return }
        s = sv0
        uname = intent.getStringExtra("name") ?: ""
        title = getString(R.string.user_one)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(16), dp(12), dp(16), dp(24))
        val sv = ScrollView(this)
        sv.addView(pane)
        swipe = androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(sv)
        swipe.setOnRefreshListener { load() }
        val frame = android.widget.FrameLayout(this)
        frame.addView(swipe)
        setContentView(frame)
        snack = Snack(this, frame, dp(20))
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Store.get(this, s.id)?.let { s = it }; Lock.check(this) { load() } }   // the server may have been edited meanwhile
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick); live.removeCallbacks(geoTick); snack.flush() }
    private val geoTick = Runnable { if (!isFinishing && !isDestroyed) loadGeo() }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 800) }

    /** What changes on the big card while it is open. */
    private class Hero(val state: TextView, val flow: TextView, val used: TextView, val dev: TextView, val today: TextView, val max: Int)
    private var hero: Hero? = null

    private fun setLive(h: Hero, on: Int, down: Double, up: Double, today: Double, total: Double) {
        val stt = d?.optString("st") ?: ""
        val (t, c) = when {
            stt == "disabled" -> R.string.f_disabled to 0xFFFFD27A.toInt()
            stt == "expired" -> R.string.expired to 0xFFFFB3BB.toInt()
            stt == "limit" -> R.string.no_data_left to 0xFFFFB3BB.toInt()
            on > 0 -> R.string.online to 0xFF5EF0B0.toInt()
            else -> R.string.offline_user to 0xFFD5D2E4.toInt()
        }
        val s = android.text.SpannableString("●  " + getString(t))
        s.setSpan(android.text.style.ForegroundColorSpan(c), 0, 1, 0)
        h.state.text = s
        val sum = data(total); val dn = "↓ " + speed(down); val upl = "↑ " + speed(up)
        // a big number or big text: the two speeds below each other, so nothing is cut off
        val room = resources.displayMetrics.widthPixels - dp(80) - h.used.paint.measureText(sum)
        h.flow.put(if (on > 0 && down < 0) " " else if (on > 0) dn + (if (h.flow.paint.measureText("$dn   $upl") < room) "   " else "\n") + upl else if (seen > 0) getString(R.string.seen_ago, ago(seen)) else " ")
        h.used.put(sum)
        h.dev.put("$on / " + (if (h.max > 0) h.max.toString() else "∞"))
        h.today.put(size(today))
    }

    /** Usage, end, devices and state at a glance, in the colour of the user type. */
    private fun heroCard(d: JSONObject, kind: String): Hero {
        val white = android.graphics.Color.WHITE; val soft = 0xE0FFFFFF.toInt()
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT; val match = ViewGroup.LayoutParams.MATCH_PARENT
        fun row(top: Int): LinearLayout { val r = LinearLayout(this); r.gravity = android.view.Gravity.CENTER_VERTICAL; r.setPadding(0, dp(top), 0, 0); return r }
        fun one(t: TextView): TextView { t.maxLines = 1; t.ellipsize = android.text.TextUtils.TruncateAt.END; return t }
        val lim = d.optDouble("lim", 0.0); val part = if (lim > 0) (d.optDouble("used", 0.0) / (lim * GIB)).coerceIn(0.0, 1.0).toFloat() else 0f
        val (c1, c2) = Hue.hero(kind)
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = grad(c1, c2, dp(24).toFloat())
        c.setPadding(dp(16), dp(16), dp(16), dp(16))
        val r1 = row(0)
        val b = UserBadge(this, true)
        b.set(uname.take(1).uppercase(), 0x33FFFFFF, part, white)
        r1.addView(b, LinearLayout.LayoutParams(dp(56), dp(56)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(13), 0, dp(8), 0)
        col.addView(one(label(uname, 20f, white, true)))
        col.addView(one(label(PUser.kindName(kind) + "  ·  " + Net.flag(s.cc) + " " + s.name, 13f, soft)))
        r1.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        val end = LinearLayout(this)
        end.orientation = LinearLayout.VERTICAL
        end.gravity = android.view.Gravity.END
        fun mark(t: String): TextView { val v = label(t, 12f, white, true); v.background = box(0x2BFFFFFF, dp(11).toFloat()); v.setPadding(dp(10), dp(4), dp(10), dp(4)); v.maxLines = 1; return v }
        val state = mark("")
        end.addView(state, LinearLayout.LayoutParams(wrap, wrap))
        if (d.optBoolean("trial")) end.addView(mark(getString(R.string.trial)), LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(5) })
        r1.addView(end)
        c.addView(r1)
        val r2 = row(14)
        r2.gravity = android.view.Gravity.BOTTOM
        val used = one(label("", 28f, white, true))
        r2.addView(used, LinearLayout.LayoutParams(0, wrap, 1f))
        val rc = LinearLayout(this)
        rc.orientation = LinearLayout.VERTICAL
        rc.gravity = android.view.Gravity.END
        rc.setPadding(dp(8), 0, 0, dp(4))
        val flow = one(label(" ", 13f, white, true)); flow.maxLines = 2; flow.gravity = android.view.Gravity.END
        rc.addView(flow, LinearLayout.LayoutParams(wrap, wrap))
        rc.addView(one(label(if (lim > 0) getString(R.string.of_gb, fmt(lim)) else getString(R.string.unlimited), 13f, soft)), LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(2) })
        r2.addView(rc)
        c.addView(r2)
        if (lim > 0) {
            val bar = LinearLayout(this)
            bar.background = box(0x47FFFFFF, dp(4).toFloat())
            val fill = View(this)
            fill.background = box(if (part >= 0.9f) 0xFFFFB3BB.toInt() else white, dp(4).toFloat())
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(8), maxOf(part, 0.015f)))
            bar.addView(View(this), LinearLayout.LayoutParams(0, dp(8), maxOf(1f - part, 0.001f)))
            c.addView(bar, LinearLayout.LayoutParams(match, dp(8)).also { it.topMargin = dp(8) })
        }
        val r3 = row(13)
        fun cell(k: Int, v: String): TextView {
            val x = LinearLayout(this)
            x.orientation = LinearLayout.VERTICAL
            x.background = box(0x26FFFFFF, dp(14).toFloat())
            x.setPadding(dp(11), dp(8), dp(8), dp(8))
            x.addView(one(label(getString(k), 12f, soft)))
            val t = label(v, 15f, white, true)
            one(t); x.addView(t)
            r3.addView(x, LinearLayout.LayoutParams(0, wrap, 1f).also { if (r3.childCount > 0) it.marginStart = dp(8) })
            return t
        }
        cell(R.string.expires, endShort(d))
        val dev = cell(R.string.devices, "")
        val today = cell(R.string.today, "")
        c.addView(r3)
        pane.addView(c, LinearLayout.LayoutParams(match, wrap))
        return Hero(state, flow, used, dev, today, d.optInt("dev"))
    }

    /** The end in few letters: "∞", "88 days", "5h 20m". */
    private fun endShort(d: JSONObject): String {
        val fd = d.optInt("fdays"); val e = d.optString("exp", "never"); val ts = d.optDouble("expts", 0.0)
        if (fd > 0) return getString(R.string.n_days, fd)
        if (e == "never" && ts <= 0) return "∞"
        val end = if (ts > 0) ts.toLong() else try { java.time.LocalDate.parse(e).plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() } catch (x: Exception) { return e }
        val left = end - System.currentTimeMillis() / 1000
        // more than a week: whole days by the date, the same number as in the list of users
        val days = try { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse(e)).toInt() } catch (x: Exception) { (left / 86400).toInt() }
        return if (left <= 0) getString(R.string.expired) else if (days > 7) getString(R.string.n_days, days) else uptime(left.toDouble())
    }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun load() {
        if (d == null) { pane.removeAllViews(); pane.addView(label(getString(R.string.checking), 14f, C.muted)) }
        pool.execute {
            var err = ""
            val r = try { steady { Api.json(s, "api/user/detail", JSONObject().put("name", uname)) } } catch (e: Exception) { err = loadErr(e); null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                swipe.isRefreshing = false
                if (r == null) {
                    // keep what is on the screen when only this refresh failed
                    if (d != null) Toast.makeText(this, err, Toast.LENGTH_SHORT).show()
                    else { pane.removeAllViews(); pane.addView(label(err, 14f, C.red)) }
                    return@runOnUiThread
                }
                d = r
                show(r)
            }
        }
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = box(C.card, dp(20).toFloat(), C.line, 1)
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        pane.addView(c, lp)
        return c
    }

    private fun kv(c: LinearLayout, k: String, v: String, col: Int = C.text, tapCopy: Boolean = false) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.setPadding(0, dp(4), 0, dp(4))
        r.addView(label(k, 13f, C.muted), LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT))
        val t = label(v, 14f, col)
        if (tapCopy) {
            r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(sym("⧉", 17, C.accent), LinearLayout.LayoutParams(dp(20), dp(22)))
            r.background = press(C.card, dp(8).toFloat())
            r.setOnClickListener { copySecret(v); buzz() }
        } else {
            t.setTextIsSelectable(true)
            r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.addView(r)
    }

    private fun show(d: JSONObject) {
        pane.removeAllViews()
        val kind = d.optString("kind", "both")
        val st = d.optString("st")
        val h = heroCard(d, kind)
        hero = h
        val hist = d.optJSONArray("hist") ?: JSONArray()
        val ups = DoubleArray(hist.length()) { i -> hist.optJSONArray(i)?.optDouble(1) ?: 0.0 }
        val vals = DoubleArray(hist.length()) { i -> ups[i] + (hist.optJSONArray(i)?.optDouble(2) ?: 0.0) }
        // like the panel counts: the same phone is in the list of SSH and in the list of addresses
        setLive(h, listOf(d.optInt("ssh"), d.optJSONArray("ips")?.length() ?: 0, d.optJSONArray("ov")?.length() ?: 0, d.optInt("hy"), if (d.optString("wg").let { it.isNotEmpty() && it != "null" && it != "false" }) 1 else 0).max(), lastDown, lastUp, vals.lastOrNull() ?: 0.0, d.optDouble("used", 0.0))
        actions(st)
        if (vals.isNotEmpty()) {
            val c1 = card()
            val r = LinearLayout(this)
            r.gravity = android.view.Gravity.CENTER_VERTICAL
            r.addView(label(getString(R.string.usage_30), 13f, C.muted, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(label("↓ " + getString(R.string.download_s), 12f, C.down, true))
            r.addView(label("↑ " + getString(R.string.upload_s), 12f, C.up, true).also { it.setPaddingRelative(dp(10), 0, 0, 0) })
            c1.addView(r)
            val ch = Bars(this)
            ch.values = vals
            ch.ups = ups
            ch.labels = Array(hist.length()) { i -> dayLabel(hist.optJSONArray(i)?.optString(0) ?: "") }
            c1.addView(ch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)).also { it.topMargin = dp(8) })
        }
        conns = card(pane, getString(R.string.connected))
        drawConns(d)

        // account
        val c2 = card()
        kv(c2, getString(R.string.username), uname, tapCopy = true)
        val (et, ec) = expText(d)
        kv(c2, getString(R.string.expires), et, if (st == "expired") C.red else ec)
        kv(c2, getString(R.string.devices), d.optInt("dev").let { if (it == 0) getString(R.string.unlimited) else it.toString() })
        if (PUser.hasPw(kind)) kv(c2, getString(R.string.password), d.optString("pw"), tapCopy = true)
        if (PUser.hasX(kind) && d.optString("uuid").isNotEmpty()) kv(c2, "UUID", d.optString("uuid"), tapCopy = true)
        val keys = LinearLayout(this)
        keys.orientation = LinearLayout.HORIZONTAL
        keys.setPadding(0, dp(8), 0, 0)
        fun kb(ic: String, t: String, go: () -> Unit) {
            val b = LinearLayout(this)
            b.gravity = android.view.Gravity.CENTER
            b.addView(sym(ic, 15, C.accent), LinearLayout.LayoutParams(dp(16), dp(18)).also { it.marginEnd = dp(7) })
            b.addView(label(t, 12f, C.accent, true))
            b.background = press((C.accent and 0x00FFFFFF) or 0x1F000000, dp(16).toFloat())
            b.setPadding(dp(10), dp(9), dp(10), dp(9))
            b.setOnClickListener { go() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (keys.childCount > 0) lp.marginStart = dp(8)
            keys.addView(b, lp)
        }
        if (PUser.hasX(kind) || kind == "dns") kb("↻", getString(R.string.new_uuid)) { confirm(getString(R.string.new_uuid_q, uname)) { act("api/user/newuuid", JSONObject().put("name", uname)) } }
        kb("🔗", getString(R.string.new_sub)) { confirm(getString(R.string.new_sub_q, uname)) { act("api/user/newsub", JSONObject().put("name", uname)) } }
        c2.addView(keys)
        if (d.optString("note").isNotEmpty()) kv(c2, getString(R.string.note), d.optString("note"))

        details(d, kind)
        configs(d)
        bansCard()
        payloadsCard(d, kind)

    }

    // ---- action tiles ----
    private class Act(val ic: String, val t: String, val col: Int, val go: () -> Unit) { operator fun component1() = ic; operator fun component2() = t; operator fun component3() = col; operator fun component4() = go }

    private fun actions(st: String) {
        val c = card(pane)
        val items = listOf(
            Act("▦", getString(R.string.share_qr), C.accent) { startActivity(Intent(this, ShareActivity::class.java).putExtra("server", s.id).putExtra("name", uname)) },
            Act("✎", getString(R.string.edit), C.accent) { startActivity(Intent(this, EditUserActivity::class.java).putExtra("server", s.id).putExtra("name", uname)) },
            Act("📅", getString(R.string.add_30), C.accent) { quickEdit(30, 0.0) },
            Act("📦", getString(R.string.add_10gb), C.accent) { if ((d?.optDouble("lim", 0.0) ?: 0.0) > 0) quickEdit(0, 10.0) else Toast.makeText(this, R.string.unlimited, Toast.LENGTH_SHORT).show() },
            Act("⏏", getString(R.string.kick_all), C.accent) { confirm(getString(R.string.kick_all_q, uname)) { act("api/user/kick", JSONObject().put("name", uname)) } },
            Act("↺", getString(R.string.reset_usage), C.accent) { confirm(getString(R.string.reset_q, uname)) { act("api/user/reset", JSONObject().put("name", uname)) } },
            Act(if (st == "disabled") "▶" else "⏸", getString(if (st == "disabled") R.string.enable else R.string.disable), C.accent) { act("api/user/toggle", JSONObject().put("name", uname).put("reason", "").put("en", st == "disabled")) },
            Act("🗑", getString(R.string.delete), C.red) { confirm(getString(R.string.del_user_q, uname)) { later(getString(R.string.done_del, uname)) { act("api/user/del", JSONObject().put("name", uname), true) } } },
        )
        var r: LinearLayout? = null
        items.forEachIndexed { i, (ic, t, col, go) ->
            if (i % 4 == 0) { r = LinearLayout(this); r!!.orientation = LinearLayout.HORIZONTAL; c.addView(r) }
            val b = LinearLayout(this)
            b.orientation = LinearLayout.VERTICAL
            b.gravity = android.view.Gravity.CENTER_HORIZONTAL
            b.background = press(C.card, dp(12).toFloat())
            b.setPadding(dp(2), dp(8), dp(2), dp(8))
            val icv = tile(ic, 25, col, 15)
            b.addView(icv, LinearLayout.LayoutParams(dp(44), dp(44)))
            val tv = label(t, 11f, C.text)
            tv.gravity = android.view.Gravity.CENTER
            tv.maxLines = 2
            tv.setPadding(0, dp(5), 0, 0)
            b.addView(tv)
            b.setOnClickListener { go() }
            r!!.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    // ---- connected devices: where from, and kick one ----
    private var conns: LinearLayout? = null
    private var geo = HashMap<String, JSONObject>()
    private var geoAsked = 0L

    private fun drawConns(d: JSONObject) {
        val c = conns ?: return
        while (c.childCount > 1) c.removeViewAt(1)
        val list = mutableListOf<Pair<String, String>>()
        fun add(ip: String, how: String) { if (ip.isNotEmpty() && list.none { it.first == ip }) list.add(ip to how) }
        d.optJSONArray("ips")?.let { a -> for (i in 0 until a.length()) add(a.optJSONObject(i)?.optString("ip") ?: a.optString(i), "V2Ray") }
        d.optJSONArray("sips")?.let { a -> for (i in 0 until a.length()) add(a.optString(i), "SSH") }
        d.optJSONObject("ovpn")?.optJSONArray("sess")?.let { a -> for (i in 0 until a.length()) add(a.optJSONObject(i)?.optString("ip") ?: "", "OpenVPN") }
        for ((ip, g) in geo) add(ip, g.optString("how"))
        (c.getChildAt(0) as? TextView)?.text = getString(R.string.connected) + "  ·  " + list.size
        if (list.isEmpty()) { c.addView(label("○  " + getString(R.string.offline_user), 13f, C.muted)); return }
        for ((ip, how0) in list) {
            val g = geo[ip]
            val how = g?.optString("how")?.ifEmpty { null } ?: how0
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = android.view.Gravity.CENTER_VERTICAL
            r.background = box(C.card2, dp(12).toFloat())
            r.setPadding(dp(10), dp(10), dp(8), dp(10))
            r.addView(flagBox(g?.optString("cc") ?: "", 40))
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(10), 0, dp(6), 0)
            val top = LinearLayout(this)
            top.gravity = android.view.Gravity.CENTER_VERTICAL
            val ipv = label(ip, 14f, C.text, true)
            ipv.setTextIsSelectable(true)
            top.addView(ipv)
            val pl = tagChip(how, Hue.how(how))
            val pll = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            pll.marginStart = dp(6)
            top.addView(pl, pll)
            col.addView(top)
            val place = if (g == null) (if (ip == "SSL" || ip.startsWith("127.") || ip.startsWith("10.")) getString(R.string.local_conn) else "…")
                else listOf(listOf(g.optString("city"), g.optString("country")).filter { it.isNotEmpty() }.joinToString(", "), provider(g.optString("isp"))).filter { it.isNotEmpty() }.joinToString("  ·  ")
            val pv = label(place, 12f, C.muted)
            pv.maxLines = 2
            col.addView(pv)
            r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(roundBtn("✕", C.amber) { confirm(getString(R.string.kick_ip_q, ip, uname)) { kickIp(ip) } })
            if (ip != "SSL" && !ip.startsWith("127.") && !ip.startsWith("10.")) r.addView(roundBtn("⛔", C.red) { banSheet(s, uname, ip) { geo.remove(ip); load() } })
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            c.addView(r, lp)
        }
        if (System.currentTimeMillis() - geoAsked > 15000) loadGeo()
    }

    /** City / provider of each connected IP, from the panel's own lookup (Online map). */
    private fun loadGeo() {
        geoAsked = System.currentTimeMillis()
        pool.execute {
            val m = HashMap<String, JSONObject>()
            var pending = false
            try {
                val j = Api.json(s, "api/geo", JSONObject())
                pending = j.optBoolean("pending")
                val us = j.optJSONArray("users") ?: JSONArray()
                for (i in 0 until us.length()) {
                    val u = us.optJSONObject(i) ?: continue
                    if (u.optString("name") != uname) continue
                    val cs = u.optJSONArray("conns") ?: continue
                    for (k in 0 until cs.length()) cs.optJSONObject(k)?.let { if (it.optString("ip").isNotEmpty()) m[it.optString("ip")] = it }
                }
            } catch (e: Throwable) { }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                geo = m
                d?.let { drawConns(it) }
                if (pending) live.postDelayed(geoTick, 4000)
            }
        }
    }

    // ---- banned IPs of this user, with Unban ----
    private fun bansCard() {
        val c = card(pane, getString(R.string.banned_ips))
        c.visibility = android.view.View.GONE
        pool.execute {
            val a = try { Api.json(s, "api/bans", JSONObject().put("name", uname)).optJSONArray("bans") } catch (e: Throwable) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed || a == null || a.length() == 0) return@runOnUiThread
                c.visibility = android.view.View.VISIBLE
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    val ip = o.optString("ip")
                    val r = LinearLayout(this)
                    r.orientation = LinearLayout.HORIZONTAL
                    r.gravity = android.view.Gravity.CENTER_VERTICAL
                    r.background = box(C.card2, dp(12).toFloat())
                    r.setPadding(dp(12), dp(8), dp(8), dp(8))
                    val col = LinearLayout(this)
                    col.orientation = LinearLayout.VERTICAL
                    col.addView(label(ip, 14f, C.text, true).also { it.setTextIsSelectable(true) })
                    val left = o.optLong("left")
                    col.addView(label(if (o.optLong("until") == 0L) getString(R.string.ban_always) else getString(R.string.ban_left, uptime(left.toDouble())), 12f, C.red))
                    r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val u = label(getString(R.string.unban), 12f, C.green, true)
                    u.background = press((C.green and 0x00FFFFFF) or 0x1F000000, dp(16).toFloat())
                    u.setPadding(dp(14), dp(8), dp(14), dp(8))
                    u.setOnClickListener { act("api/unban", JSONObject().put("name", uname).put("ip", ip)) }
                    r.addView(u)
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(8)
                    c.addView(r, lp)
                }
            }
        }
    }

    private fun kickIp(ip: String) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        Work.act(s.id) {
            val err = try { Api.json(s, "api/user/kickip", JSONObject().put("name", uname).put("ip", ip)); null }
                catch (e: Throwable) { panelErr(e, R.string.need_216) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, err ?: getString(R.string.kicked_ip, ip), Toast.LENGTH_LONG).show()
                if (err == null) { geo.remove(ip); load() }
            }
        }
    }

    private fun tag(t: String, col: Int): TextView {
        val v = label(t, 11f, col)
        v.background = box(C.card2, dp(10).toFloat(), col, 1)
        v.setPadding(dp(8), dp(2), dp(8), dp(2))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginStart = dp(6)
        v.layoutParams = lp
        return v
    }

    private fun btn(t: String, primary: Boolean, go: () -> Unit) {
        val b = button(t, primary)
        b.setOnClickListener { go() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
        lp.topMargin = dp(14)
        pane.addView(b, lp)
    }

    private fun row2(a: String, ga: () -> Unit, b: String, gb_: () -> Unit) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        val x = button(a, false); x.setOnClickListener { ga() }
        val y = button(b, false); y.setOnClickListener { gb_() }
        val l1 = LinearLayout.LayoutParams(0, dp(48), 1f); l1.marginEnd = dp(8)
        r.addView(x, l1)
        r.addView(y, LinearLayout.LayoutParams(0, dp(48), 1f))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        pane.addView(r, lp)
    }

    /** 16: do it after the UNDO message goes away (4 s), unless UNDO is tapped. */
    private fun later(text: String, go: () -> Unit) { snack.show(text, onUndo = { }, onCommit = go) }

    private fun confirm(q: String, go: () -> Unit) {
        AlertDialog.Builder(this).setMessage(q).setPositiveButton(android.R.string.ok) { _, _ -> go() }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun quickEdit(days: Int, addGb: Double) {
        if (d == null) return
        act { renew(s, uname, days, addGb) }
    }

    private fun act(path: String, body: JSONObject, close: Boolean = false) = act(close) { Api.json(s, path, body) }

    private fun act(close: Boolean = false, job: () -> Unit) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        Work.act(s.id) {   // finishes even when this screen is closed
            val err = try { job(); null } catch (e: Exception) { loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    if (err != null) Toast.makeText(applicationContext, "$uname: $err", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                Toast.makeText(this, err ?: getString(R.string.done_ok), Toast.LENGTH_SHORT).show()
                if (err == null) buzz()
                if (err == null && close) finish() else load()
            }
        }
    }

    // ---- how to connect: host, ports and the rest for every type ----
    private fun details(d: JSONObject, kind: String) {
        // V2Ray users connect with their configs / QR below (one per inbound), so only the other types are listed here.
        // A row whose key starts with "#" is a section title.
        val rows = mutableListOf<Pair<String, String>>()
        val host = d.optString("whost").ifEmpty { d.optString("addr") }
        val ip = d.optString("addr")
        val p = d.optJSONObject("ports") ?: JSONObject()
        val alt = d.optJSONObject("alt") ?: JSONObject()
        fun port(k: String) = p.optString(k) + alt.optString(k).let { if (it.isNotEmpty() && it != p.optString(k)) " · $it" else "" }
        fun sec(t: String) { rows.add("#$t" to "") }
        if (kind == "ssh" || kind == "both") {
            sec("SSH")
            rows.add(getString(R.string.host) to host)
            if (ip.isNotEmpty() && ip != host) rows.add("IP" to ip)
            rows.add(getString(R.string.username) to uname)
            rows.add(getString(R.string.password) to d.optString("pw"))
            for ((n, k) in listOf("SSH" to "SSH_PORT", "SSL / TLS" to "SSL_PORT", "WebSocket" to "WS_PORT", "WebSocket TLS" to "WSTLS_PORT", "UDPGW" to "UDPGW_PORT"))
                if (p.optString(k).isNotEmpty()) rows.add(n to port(k))
        }
        d.optJSONObject("sdns")?.let { o ->
            val tun = o.optJSONArray("tun") ?: return@let
            for (i in 0 until tun.length()) {
                val t = tun.optJSONObject(i) ?: continue
                sec(t.optString("name") + (if (t.optString("apps").isNotEmpty()) "  ·  " + t.optString("apps") else ""))
                rows.add("NS" to t.optString("ns"))
                if (t.optString("pub").isNotEmpty()) rows.add(getString(R.string.pubkey) to t.optString("pub"))
                if (o.optString("res").isNotEmpty()) rows.add("DNS" to o.optString("res"))
                rows.add("SSH" to o.optString("ip") + ":" + o.optInt("port"))
                if (t.optString("link").isNotEmpty()) rows.add("SlipNet" to t.optString("link"))
            }
        }
        d.optJSONObject("dns")?.takeIf { it.optBoolean("on") }?.let { o ->
            sec("SlowDNS (DNSTT)")
            if (o.optString("ns").isNotEmpty()) rows.add("NS" to o.optString("ns"))
            if (o.optString("pub").isNotEmpty()) rows.add(getString(R.string.pubkey) to o.optString("pub"))
            if (o.optString("res").isNotEmpty()) rows.add("DNS" to o.optString("res"))
        }
        d.optJSONObject("uc")?.takeIf { it.optBoolean("on") }?.let { o ->
            sec("UDP Custom")
            rows.add(getString(R.string.host) to host)
            if (o.optString("port").isNotEmpty() && o.optString("port") != "0") rows.add(getString(R.string.ports) to o.optString("port"))
            rows.add(getString(R.string.username) to uname)
            rows.add(getString(R.string.password) to d.optString("pw"))
            if (o.optString("line").isNotEmpty()) rows.add("UDP Custom" to o.optString("line"))
        }
        d.optJSONObject("hy2")?.takeIf { it.optBoolean("on") }?.let { o ->
            sec("Hysteria2")
            rows.add("Hysteria2" to host + ":" + o.optInt("port") + (if (o.optString("hop").isNotEmpty()) "  (" + o.optString("hop") + ")" else ""))
        }
        d.optJSONObject("ovpn")?.takeIf { it.optBoolean("on") }?.let { o ->
            sec("OpenVPN")
            rows.add(getString(R.string.host) to o.optString("host").ifEmpty { host })
            o.optJSONArray("ports")?.let { a -> rows.add(getString(R.string.ports) to (0 until a.length()).joinToString(" · ") { a.optInt(it).toString() + " TCP" }) }
            if (o.optInt("proxy") > 0) rows.add("Proxy" to o.optInt("proxy").toString())
            rows.add(getString(R.string.username) to uname)
            rows.add(getString(R.string.password) to d.optString("pw"))
        }
        d.optJSONObject("wg")?.takeIf { it.optBoolean("on") }?.let { o ->
            sec("WireGuard")
            rows.add("WireGuard" to host + ":" + o.optInt("port"))
            rows.add("IP" to o.optString("ip"))
        }
        if (rows.isEmpty()) return
        val c = card(pane, getString(R.string.conn_details))
        for ((k, v) in rows) {
            if (k.startsWith("#")) {
                val h = label(k.substring(1), 13f, C.accent, true)
                h.setPadding(0, if (c.childCount > 1) dp(14) else dp(2), 0, dp(2))
                c.addView(h)
                continue
            }
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = android.view.Gravity.CENTER_VERTICAL
            r.setPadding(0, dp(7), 0, dp(7))
            r.addView(label(k, 13f, C.muted), LinearLayout.LayoutParams(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT))
            val t = label(v, 14f, C.text)
            if (v.length > 60) { t.maxLines = 2; t.ellipsize = android.text.TextUtils.TruncateAt.END } else t.setTextIsSelectable(true)
            r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(sym("⧉", 17, C.accent).also { it.setOnClickListener { _ -> copySecret(v) } }, LinearLayout.LayoutParams(dp(36), dp(28)))
            c.addView(r)
        }
        val all = rows.joinToString("\n") { if (it.first.startsWith("#")) "\n" + it.first.substring(1) else it.first + ": " + it.second }.trim()
        val b = button(getString(R.string.copy_all), false)
        b.setOnClickListener { copySecret(all) }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        lp.topMargin = dp(8)
        c.addView(b, lp)
    }

    /** Payloads of the panel whose every host is this server (its IP, its domain or a name under the same domain).
     *  When the panel shows none, the plain WebSocket handshakes for this server. */
    private fun ownPayloads(d: JSONObject, ips: Set<String>): List<Triple<String, String, String>> {
        val names = listOf(d.optString("addr"), d.optString("whost"), d.optString("plaindomain"), try { java.net.URL(s.url).host } catch (e: Exception) { "" })
            .map { it.lowercase().trim() }.filter { it.isNotEmpty() }
        fun base(h: String) = if (h.any { it.isLetter() }) h.split('.').takeLast(2).joinToString(".") else h
        val bases = names.filter { it.any { c -> c.isLetter() } }.map { base(it) }.toSet()
        fun own(h: String) = h in names || h in ips || (h.any { it.isLetter() } && base(h) in bases)
        val modes = mapOf("ws" to "WebSocket", "wstls" to "WebSocket TLS", "ssl" to "SSL / TLS", "proxy" to "HTTP proxy")
        val out = mutableListOf<Triple<String, String, String>>()
        val a = d.optJSONArray("pays") ?: JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val t = o.optString("text")
            val hosts = Regex("(?i)(?:host:\\s*|://|connect\\s+)([a-z0-9.\\-]+)").findAll(t).map { it.groupValues[1].lowercase().trimEnd('.') }.toList()
            if (hosts.any { !own(it) }) continue
            out.add(Triple(o.optString("name"), modes[o.optString("mode")] ?: o.optString("mode"), t))
        }
        if (out.isEmpty()) {
            val h = d.optString("whost").ifEmpty { d.optString("addr") }
            val p = d.optJSONObject("ports") ?: JSONObject()
            val hs = "GET / HTTP/1.1[crlf]Host: $h[crlf]Upgrade: websocket[crlf][crlf]"
            if (p.optString("WS_PORT").isNotEmpty()) out.add(Triple("WebSocket", "WebSocket · " + h + ":" + p.optString("WS_PORT"), hs))
            if (p.optString("WSTLS_PORT").isNotEmpty()) out.add(Triple("WebSocket TLS", "WebSocket TLS · " + h + ":" + p.optString("WSTLS_PORT"), hs))
        }
        return out
    }

    private fun payloadsCard(d: JSONObject, kind: String) {
        if (kind != "ssh" && kind != "both") return
        val c = card(pane, getString(R.string.payloads))
        c.addView(label(getString(R.string.checking), 12f, C.muted))
        val names = listOf(d.optString("addr"), d.optString("whost"), try { java.net.URL(s.url).host } catch (e: Exception) { "" }).filter { it.isNotEmpty() }
        pool.execute {
            val ips = HashSet<String>()
            for (n in names) try { java.net.InetAddress.getAllByName(n).forEach { ips.add(it.hostAddress ?: "") } } catch (e: Throwable) { }
            val l = ownPayloads(d, ips)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                while (c.childCount > 1) c.removeViewAt(1)
                for ((n, m, t) in l) {
                    val top = LinearLayout(this)
                    top.gravity = android.view.Gravity.CENTER_VERTICAL
                    top.setPadding(0, dp(10), 0, dp(6))
                    top.addView(label(n, 14f, C.text, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    top.addView(pill(m, C.accent))
                    c.addView(top)
                    val tv = label(t, 12f, C.text)
                    tv.typeface = android.graphics.Typeface.MONOSPACE
                    tv.setTextIsSelectable(true)
                    tv.background = box(C.bg, dp(10).toFloat(), C.line, 1)
                    tv.setPadding(dp(10), dp(8), dp(10), dp(8))
                    c.addView(tv)
                    val cp = label(getString(R.string.copy), 13f, C.accent, true)
                    cp.setPadding(dp(4), dp(8), dp(4), dp(4))
                    cp.setOnClickListener { copySecret(t) }
                    c.addView(cp)
                }
            }
        }
    }

    // ---- Config & QR: every link of the user, its QR and the raw text ----
    private var cfgPick = 0

    private fun configs(d: JSONObject) {
        val l = mutableListOf<Pair<String, String>>()
        val a = d.optJSONArray("links") ?: JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val u = o.optString("url")
            if (u.isNotEmpty()) l.add(o.optString("name").ifEmpty { u.substringBefore("://").uppercase() } to u)
        }
        d.optJSONObject("wg")?.optString("conf")?.takeIf { it.isNotEmpty() }?.let { l.add("WireGuard" to it) }
        d.optJSONObject("uc")?.optString("line")?.takeIf { it.isNotEmpty() }?.let { l.add("UDP Custom" to it) }
        d.optString("sub").takeIf { it.isNotEmpty() }?.let { l.add(getString(R.string.sub_link) to it) }
        d.optString("jsub").takeIf { it.isNotEmpty() }?.let { l.add("JSON " + getString(R.string.sub_link) to it) }
        if (l.isEmpty()) return
        if (cfgPick >= l.size) cfgPick = 0
        val c = card(pane, getString(R.string.config_qr))
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(this)
        hs.addView(chips)
        c.addView(hs)
        val iv = ImageView(this)
        iv.background = box(-0x1, dp(12).toFloat(), C.line, 1)
        iv.setPadding(dp(10), dp(10), dp(10), dp(10))
        val ilp = LinearLayout.LayoutParams(dp(230), dp(230))
        ilp.gravity = android.view.Gravity.CENTER_HORIZONTAL
        ilp.setMargins(0, dp(12), 0, dp(10))
        c.addView(iv, ilp)
        val raw = label("", 12f, C.text)
        raw.typeface = android.graphics.Typeface.MONOSPACE
        raw.background = box(C.bg, dp(10).toFloat(), C.line, 1)
        raw.setPadding(dp(10), dp(8), dp(10), dp(8))
        raw.maxLines = 4
        raw.ellipsize = android.text.TextUtils.TruncateAt.END
        raw.setOnClickListener { raw.maxLines = if (raw.maxLines == 4) 40 else 4; raw.ellipsize = if (raw.maxLines == 4) android.text.TextUtils.TruncateAt.END else null }
        raw.setOnLongClickListener { copy(l[cfgPick].second); true }
        c.addView(raw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val hint = label(getString(R.string.tap_expand), 11f, C.muted)
        hint.setPadding(dp(2), dp(4), 0, 0)
        c.addView(hint)
        val br = LinearLayout(this)
        br.orientation = LinearLayout.HORIZONTAL
        val cp = button(getString(R.string.copy), true)
        val sh = button(getString(R.string.share), false)
        val l1 = LinearLayout.LayoutParams(0, dp(46), 1f); l1.marginEnd = dp(8)
        br.addView(cp, l1)
        br.addView(sh, LinearLayout.LayoutParams(0, dp(46), 1f))
        val blp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        blp.topMargin = dp(10)
        c.addView(br, blp)
        cp.setOnClickListener { copy(l[cfgPick].second) }
        sh.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, l[cfgPick].second)
            try { startActivity(Intent.createChooser(i, l[cfgPick].first)) } catch (e: Exception) { }
        }
        fun pick(k: Int) {
            cfgPick = k
            chips.removeAllViews()
            l.forEachIndexed { i, (n, _) ->
                val ch = chip(n, i == k)
                ch.setOnClickListener { pick(i) }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = dp(6)
                chips.addView(ch, lp)
            }
            raw.text = l[k].second
            iv.setImageBitmap(try { Qr.make(l[k].second, 600) } catch (e: Exception) { null })
        }
        pick(cfgPick)
    }

    private fun copy(t: String) {
        copySecret(t)
    }

    private fun fmt(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    /** 12: date plus a live countdown in the last 7 days (red under 1 day). */
    private fun expText(d: JSONObject): Pair<String, Int> {
        val fd = d.optInt("fdays")
        val e = d.optString("exp", "never")
        val ts = d.optDouble("expts", 0.0)
        if (fd > 0) return getString(R.string.first_use, fd) to C.text
        if (e == "never" && ts <= 0) return getString(R.string.never_exp) to C.text
        val end = if (ts > 0) ts.toLong() else try { java.time.LocalDate.parse(e).plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() } catch (x: Exception) { return e to C.text }
        val left = end - System.currentTimeMillis() / 1000
        val date = if (e != "never") e else ""
        if (left > 7 * 86400) return date to C.text
        val cd = leftText(end)
        return (if (date.isNotEmpty() && !d.optBoolean("trial")) "$date  ·  $cd" else cd) to (if (left < 86400) C.red else C.amber)
    }
}
