package com.rexui.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.net.URL
import java.util.Locale
import java.util.UUID

/** Servers tab: summary on top, one card per server. Tap = server screen, ⋮ / long press = actions. */
class MainActivity : Base() {
    private class St(var text: String, var color: Int, var stats: Net.Stats? = null, var hint: String = "", var ping: Int = -1)

    private var list = mutableListOf<Server>()
    private val st = HashMap<String, St>()
    /** last speeds (rx + tx) of each server, for the small line on the card. */
    private val spark = HashMap<String, ArrayList<Pair<Double, Double>>>()
    /** all servers together for the big card, one number per tick */
    private var total = listOf<Double>()
    private val pool = newPool(12)
    private val turns = Turns()
    /** servers in a full check now, and when each was last checked */
    private val checking = HashSet<String>()
    private val checkedAt = HashMap<String, Long>()
    /** the server data its last check was made with */
    private val asked = HashMap<String, String>()
    private lateinit var lv: ListView
    private lateinit var empty: View
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var sum: LinearLayout
    private val ad = Ad()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(header(getString(R.string.tab_servers), true,
            "◐" to { Themes.next(this); Toast.makeText(this, Themes.name(this, Themes.get(this)), Toast.LENGTH_SHORT).show(); recreate() },
            "⚡" to { startActivity(Intent(this, SpeedActivity::class.java)) },
            "↻" to { reload(true) }))

        lv = ListView(this)
        lv.divider = ColorDrawable(Color.TRANSPARENT)
        lv.dividerHeight = dp(10)
        lv.setPadding(dp(12), dp(4), dp(12), dp(90))
        lv.clipToPadding = false
        lv.setSelector(android.R.color.transparent)
        sum = LinearLayout(this)
        sum.orientation = LinearLayout.VERTICAL
        lv.addHeaderView(sum, null, false)
        lv.addHeaderView(golu(), null, false)
        lv.adapter = ad

        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(lv)
        swipe.setOnRefreshListener { reload(true) }

        empty = emptyView()
        val mid = FrameLayout(this)
        mid.addView(swipe, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        mid.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(mid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        Nav.screen(this, root, 0) { edit(null) }

        lv.setOnItemClickListener { _, _, p, _ ->
            val i = p - lv.headerViewsCount
            if (i in list.indices) startActivity(Intent(this, ServerActivity::class.java).putExtra("id", list[i].id))
        }
        lv.setOnItemLongClickListener { _, _, p, _ -> val i = p - lv.headerViewsCount; if (i in list.indices) menu(i); true }

        if (Store.alertsOn(this) || Sharing.on(this) || Golu.on(this)) Alerts.schedule(this)
        if (Store.expiryOn(this)) Alerts.scheduleExpiry(this)
        if (Report.on(this)) Report.schedule(this)
        if (PhoneBackup.on(this)) PhoneBackup.schedule(this)
        Crash.showLast(this)
        val c = applicationContext
        pool.execute { cleanShared(c); try { deleteSharedPreferences("rexui_ping") } catch (e: Exception) { } }   // old list: wrong pings
    }

    /** Rex Assistant below the big card: one line about all servers, a tap opens its screen. */
    private lateinit var goluRow: LinearLayout
    private lateinit var goluText: TextView
    private fun golu(): View {
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        r.background = press(C.card, dp(18).toFloat(), C.line, 1)
        r.setPadding(dp(12), dp(8), dp(14), dp(8))
        val iv = ImageView(this)
        iv.setImageResource(R.drawable.golu)
        r.addView(iv, LinearLayout.LayoutParams(dp(38), dp(38)))
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.setPadding(dp(11), 0, dp(8), 0)
        t.addView(label(getString(R.string.golu), 14f, C.text, true))
        goluText = label("", 13f, C.muted)
        t.addView(goluText)
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(label("›", 22f, C.muted))
        r.setOnClickListener { startActivity(GoluActivity.intent(this)) }
        r.visibility = View.GONE
        goluRow = r
        val f = FrameLayout(this)   // a hidden header view keeps its place in a list: the frame around it gets no height
        f.addView(r, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return f
    }
    private fun goluLine() {
        val ss = list.mapNotNull { st[it.id]?.stats }
        val on = Golu.on(this) && ss.isNotEmpty()
        val v = if (on) View.VISIBLE else View.GONE
        if (goluRow.visibility != v) goluRow.visibility = v
        if (!on) return
        val n = ss.sumOf { it.look }; val up = ss.map { it.rxNew }.filter { it.isNotEmpty() }
        val t = when {
            RxUp.running -> getString(R.string.upd_running)
            n > 0 -> getString(R.string.golu_look, n)
            up.isNotEmpty() -> getString(R.string.golu_up, up.reduce { a, b -> if (RxUp.atLeast(a, b)) a else b })
            else -> getString(R.string.golu_fine)
        }
        if (goluText.text.toString() != t) goluText.text = t
        goluText.setTextColor(if (n > 0 || up.isNotEmpty()) C.amber else C.green)
    }

    private fun emptyView(): View {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER_HORIZONTAL
        v.setPadding(dp(32), 0, dp(32), 0)
        val img = ImageView(this)
        img.setImageResource(R.drawable.logo)
        v.addView(img, LinearLayout.LayoutParams(dp(72), dp(72)))
        val t = label(getString(R.string.empty), 15f, C.muted)
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(16), 0, 0)
        v.addView(t)
        return v
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() {
        super.onResume()
        visit++; turns.back()
        Lock.check(this) {
            reload(true, st.isNotEmpty())
            askNotify()
            autoUpdate()
        }
    }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }

    // ---- live numbers every 3 seconds while this screen is open ----
    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val ss = list.mapNotNull { st[it.id]?.stats }
            if (ss.isNotEmpty()) {
                if (total.isEmpty()) total = past(ss)
                total = (total + ss.sumOf { it.rx + it.tx }).takeLast(30)
                heroWave?.show("all", total)
            }
            for (s in list) {
                val x = st[s.id] ?: continue
                val id = s.id; val url = s.url; val pin = s.pin
                if (x.stats == null) {
                    // offline or not logged in: look again every 30 seconds, so it comes back by itself
                    if (id !in checking && System.currentTimeMillis() - (checkedAt[id] ?: 0L) > 30_000) status(s, false)
                    continue
                }
                if (id in checking || !turns.start(id, true)) continue   // still waiting for its last answer
                val ck = try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }
                val v = visit; val tv = turns.visit
                pool.execute {
                    val n = try { Net.stats(url, pin, ck) } catch (e: Exception) { null }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        turns.done(id, n != null, tv)
                        // no answer: a full check says if it is offline or only needs a new login (before, the card stayed "Online" with old numbers)
                        if (n == null && v != visit) return@runOnUiThread   // cut when the screen was left
                        if (n == null) { list.firstOrNull { it.id == id }?.let { if (id !in checking) status(it, false) }; return@runOnUiThread }
                        st[id]?.stats = n
                        Alerts.seenUp(this@MainActivity, id)
                        addSpark(id, n)
                        draw()
                    }
                }
            }
            live.postDelayed(this, 3000)
        }
    }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick); total = listOf() }   // on return the panels' history fills the gap

    /** The last minute of all servers together, from the panels' own 5-second numbers. */
    private fun past(ss: List<Net.Stats>) = (24 downTo 1).map { i -> ss.sumOf { s -> s.flow.getOrNull(s.flow.size - 1 - i * 3 / 5) ?: s.flow.firstOrNull() ?: 0.0 } }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 3000) }

    private fun addSpark(id: String, n: Net.Stats) {
        val a = spark.getOrPut(id) { ArrayList() }
        a.add(n.rx to n.tx)
        while (a.size > 30) a.removeAt(0)
    }

    private fun draw() { summary(); goluLine(); ad.notifyDataSetChanged() }

    private fun reload(check: Boolean, quiet: Boolean = false) {
        list = Store.load(this)
        Wave.keep(list.map { it.id }.toSet())
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        sum.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        if (check && list.isNotEmpty()) {
            if (!quiet) swipe.isRefreshing = true
            for (s in list) if (s.id !in checking) status(s)
        } else swipe.isRefreshing = false
        draw()
    }

    /** Big card on top: today's traffic, live speed, servers online, users online, average ping. */
    private val tiles = ArrayList<TextView>()
    private var heroWave: Wave? = null

    private fun hero() {
        val white = Color.WHITE; val soft = 0xCCFFFFFF.toInt()
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT; val match = ViewGroup.LayoutParams.MATCH_PARENT
        fun row(): LinearLayout { val r = LinearLayout(this); r.orientation = LinearLayout.HORIZONTAL; r.setPadding(dp(20), 0, dp(20), 0); return r }
        fun text(size: Float): TextView { val t = label("", size, white, true); t.maxLines = 1; tiles.add(t); return t }
        sum.background = grad(C.hero1, C.hero2, dp(24).toFloat())
        sum.clipToOutline = true
        sum.setPadding(0, dp(18), 0, 0)
        val top = row()
        top.gravity = Gravity.BOTTOM
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.addView(label(getString(R.string.today), 13f, soft))
        left.addView(text(32f))
        top.addView(left, LinearLayout.LayoutParams(0, wrap, 1f))
        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        right.gravity = Gravity.END
        right.setPadding(0, 0, 0, dp(5))
        for (i in 0..1) right.addView(text(14f), LinearLayout.LayoutParams(wrap, wrap))
        top.addView(right)
        sum.addView(top, LinearLayout.LayoutParams(match, wrap))
        val low = row()
        low.setPadding(dp(16), dp(13), dp(16), dp(4))
        for (k in listOf(R.string.tab_servers, R.string.online, R.string.ping)) {
            val b = LinearLayout(this)
            b.orientation = LinearLayout.VERTICAL
            b.background = box(0x24FFFFFF, dp(14).toFloat())
            b.setPadding(dp(11), dp(8), dp(8), dp(8))
            val kk = label(getString(k), 12f, soft)
            kk.maxLines = 1
            b.addView(kk)
            b.addView(text(16f))
            low.addView(b, LinearLayout.LayoutParams(0, wrap, 1f).also { if (low.childCount > 0) it.marginStart = dp(8) })
        }
        sum.addView(low, LinearLayout.LayoutParams(match, wrap))
        val w = Wave(this, 3f, 20, true)
        w.color = white; w.fillAlpha = 0x38; w.scaled = true
        heroWave = w
        sum.addView(w, LinearLayout.LayoutParams(match, dp(46)))
    }

    private fun summary() {
        if (tiles.isEmpty()) hero()
        val on = list.count { st[it.id]?.color == C.green }
        val ss = list.mapNotNull { st[it.id]?.stats }
        val pings = list.mapNotNull { st[it.id]?.ping?.takeIf { p -> p >= 0 } }
        tiles[0].put(size(ss.sumOf { it.today }))
        tiles[1].put("↓ " + speed(ss.sumOf { it.rx })); tiles[2].put("↑ " + speed(ss.sumOf { it.tx }))
        tiles[3].put("$on/${list.size}")
        tiles[4].put(ss.sumOf { it.online }.toString())
        tiles[5].put(if (pings.isEmpty()) "–" else getString(R.string.ms, pings.average().toInt()))
        if (ss.isNotEmpty()) Nav.setOnline(ss.sumOf { it.online })
    }

    /** One visit of the screen: a check that was running when the screen was left says nothing when it fails. */
    private var visit = 0

    private fun status(s: Server, first: Boolean = true) {
        val v = visit
        checking.add(s.id)
        checkedAt[s.id] = System.currentTimeMillis()
        asked[s.id] = s.sig
        val old = st[s.id]
        if (old == null) {
            // last numbers from the previous visit at once (muted), fresh ones replace them in a moment
            val k = cardCache(s.id)
            st[s.id] = if (k != null) St(getString(R.string.checking), C.muted, k.first, ping = k.second) else St(getString(R.string.checking), C.muted)
        }
        val id = s.id; val url = s.url; val pin = s.pin; val user = s.user; val pass = s.pass
        val had = st[s.id]?.stats
        val needGeo = first && s.cc.isEmpty()
        val cookie = try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }
        val me = s.copy(); val sig = listOf(url, pin, user, pass)   // edited or deleted meanwhile = this check does not count
        pool.execute {
            var res = St(getString(R.string.offline), C.red)
            try {
                val t0 = System.currentTimeMillis()
                // one request when the session is still good: the stats answer itself proves the panel is up
                var out = cookie.isNullOrEmpty()   // no session, or the panel forgot it (it does when it restarts)
                val now = try { Net.stats(url, pin, cookie) } catch (e: Net.PinError) { throw e } catch (e: Net.Msg) { out = true; null } catch (e: Exception) { null }
                if (now != null || Net.alive(url, pin, timeout = 7000)) {
                    val real = Net.ping(url, pin)
                    val png = real ?: (System.currentTimeMillis() - t0)
                    res = St(getString(R.string.online), C.green, ping = png.toInt())
                    if (real != null) Pings.record(this, id, real.toInt())
                    res.stats = now
                    if (res.stats == null && !out) { res.stats = had; if (had == null) res.hint = getString(R.string.checking) }   // it is up but slow: the last numbers stay
                    else if (res.stats == null) {
                        try {
                            val sid = Api.login(me, cookie)
                            res.stats = try { Net.stats(url, pin, sid) } catch (e: Exception) { null }
                        } catch (e: Net.Msg) { res.hint = loadErr(e) } catch (e: Exception) { }
                    }
                    if (res.stats == null && res.hint.isEmpty()) res.hint = getString(R.string.open_once)
                }
            } catch (e: Net.PinError) {
                res = St(getString(R.string.cert_changed), C.amber)
            } catch (e: Exception) { }
            val g = if (needGeo) Net.geo(host(url)) else null
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val cur = list.firstOrNull { it.id == id }
                if (cur == null) { checking.remove(id); if (checking.isEmpty()) swipe.isRefreshing = false; return@runOnUiThread }
                if (listOf(cur.url, cur.pin, cur.user, cur.pass) != sig) {   // new data: check that one, once
                    if (asked[id] != cur.sig) status(cur, first)
                    return@runOnUiThread
                }
                if (v != visit && res.color == C.red) {   // the phone cut it while the app was away: ask again
                    status(cur, first)
                    return@runOnUiThread
                }
                st[id] = res
                if (res.color == C.green) Alerts.seenUp(this, id)
                res.stats?.let { addSpark(id, it); saveCardCache(id, it, res.ping) }
                if (g != null) { cur.cc = g.first; cur.loc = g.second; Store.get(this, id)?.let { it.cc = g.first; it.loc = g.second; Store.put(this, it) } }   // only this server: the list may have changed in Settings
                checking.remove(id)
                if (checking.isEmpty()) swipe.isRefreshing = false
                draw()
            }
        }
    }

    private fun host(u: String) = try { URL(u).host } catch (e: Exception) { u }

    /** Card numbers of the last visit (kept 2 days), shown at once when the app opens. */
    private fun cardCache(id: String): Pair<Net.Stats, Int>? = try {
        val j = org.json.JSONObject(Store.secretStr(this, "card_$id"))
        if (System.currentTimeMillis() - j.optLong("t") > 2 * 86400_000L) null
        else Net.Stats.fromJson(j.getJSONObject("s")) to j.optInt("ping", -1)
    } catch (e: Exception) { null }

    private fun saveCardCache(id: String, x: Net.Stats, ping: Int) {
        try { Store.setSecretStr(this, "card_$id", org.json.JSONObject().put("t", System.currentTimeMillis()).put("ping", ping).put("s", x.toJson()).toString()) } catch (e: Exception) { }
    }

    private fun menu(i: Int) {
        val s = list[i]
        val h = host(s.url)
        sheet(Net.flag(s.cc) + "  " + s.name, if (s.loc.isEmpty()) h else "$h · ${s.loc}", listOf(
            SheetItem("🖥", getString(R.string.open_panel), C.accent) { startActivity(Intent(this, PanelActivity::class.java).putExtra("id", s.id)) },
            SheetItem("👻", getString(R.string.golu), C.accent) { startActivity(Intent(this, PanelActivity::class.java).putExtra("id", s.id).putExtra("golu", true)) },
            SheetItem("＋", getString(R.string.add_user_here)) { startActivity(Intent(this, AddUserActivity::class.java).putExtra("server", s.id)) },
            SheetItem("👥", getString(R.string.users_here)) { startActivity(Intent(this, UsersActivity::class.java).putExtra("server", s.id)) },
            SheetItem("🔗", getString(R.string.inbounds)) { startActivity(Intent(this, InboundsActivity::class.java).putExtra("server", s.id)) },
            SheetItem("⚡", getString(R.string.speed_test)) { startActivity(Intent(this, SpeedActivity::class.java).putExtra("id", s.id)) },
            SheetItem("↻", getString(R.string.restart_xray), C.amber) {
                AlertDialog.Builder(this).setMessage(getString(R.string.restart_q, s.name))
                    .setPositiveButton(R.string.restart_xray) { _, _ -> restartXray(s) }.setNegativeButton(R.string.cancel, null).show()
            },
            SheetItem("✎", getString(R.string.edit)) { edit(s) },
            SheetItem("⧉", getString(R.string.copy_link)) { copySecret(s.url) },
            SheetItem("🌐", getString(R.string.open_browser)) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } catch (e: Exception) { } },
            SheetItem("📋", getString(R.string.copy_users)) { copyUsers(s) },
            SheetItem("↑", getString(R.string.move_up)) { if (i > 0) { list.add(i - 1, list.removeAt(i)); Store.save(this, list); buzz(); reload(false) } },
            SheetItem("↓", getString(R.string.move_down)) { if (i < list.size - 1) { list.add(i + 1, list.removeAt(i)); Store.save(this, list); buzz(); reload(false) } },
            SheetItem("🗑", getString(R.string.delete), C.red) {
                AlertDialog.Builder(this).setMessage(getString(R.string.delete_q, s.name))
                    .setPositiveButton(R.string.delete) { _, _ -> list.removeAll { it.id == s.id }; Store.save(this, list); Store.removeServerData(this, s); st.remove(s.id); reload(false) }
                    .setNegativeButton(R.string.cancel, null).show()
            },
        ))
    }

    private fun normalize(raw: String): String? {
        var u = raw.trim()
        if (u.isEmpty()) return null
        if (u.startsWith("http://")) u = "https://" + u.substring(7)
        if (!u.startsWith("https://")) u = "https://$u"
        u = u.substringBefore('#').substringBefore('?')
        if (!u.endsWith("/")) u += "/"
        return try { if (URL(u).host.isNullOrEmpty()) null else u } catch (e: Exception) { null }
    }

    private fun form(): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        return box
    }

    private fun field(box: LinearLayout, hint: Int, type: Int, v: String): EditText {
        val e = input(getString(hint), type, v)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        if (type and 0xFFF == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) box.addView(withEye(e), lp) else box.addView(e, lp)
        return e
    }

    private fun note(box: LinearLayout, text: Int): TextView {
        val t = TextView(this)
        t.textSize = 13f
        t.setTextColor(C.muted)
        t.setPadding(0, dp(8), 0, dp(4))
        t.setText(text)
        box.addView(t)
        return t
    }

    private fun edit(old: Server?) {
        val box = form()
        val link = field(box, R.string.panel_link, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, old?.url ?: "")
        val user = field(box, R.string.username, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, old?.user ?: "")
        val pass = field(box, if (old == null) R.string.password else R.string.password_keep,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, "")
        val name = field(box, R.string.name_opt, InputType.TYPE_CLASS_TEXT, old?.name ?: "")
        val msg = note(box, R.string.hint_add)
        val sv = ScrollView(this)
        sv.addView(box)
        val d = AlertDialog.Builder(this)
            .setCustomTitle(dlgTitle(getString(if (old == null) R.string.add_server else R.string.edit_server)))
            .setView(sv)
            .setPositiveButton(R.string.check_save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        d.setOnShowListener {
            val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
            ok.setOnClickListener {
                fun err(t: String) { msg.setTextColor(C.red); msg.text = t }
                val u = normalize(link.text.toString())
                if (u == null) { err(getString(R.string.err_link)); return@setOnClickListener }
                val us = user.text.toString().trim()
                val pw = pass.text.toString().ifEmpty { old?.pass ?: "" }
                if (us.isEmpty() || pw.isEmpty()) { err(getString(R.string.err_user)); return@setOnClickListener }
                val h = host(u)
                val nm = name.text.toString().trim().ifEmpty { if (h.any { it.isLetter() }) h.substringBefore('.') else h }
                msg.setTextColor(C.muted); msg.setText(R.string.checking); ok.isEnabled = false
                fun attempt(allowChanged: Boolean) {
                Thread {
                    var pin = ""
                    var note = ""
                    var sid = ""
                    var geo: Pair<String, String>? = null
                    var changed = false
                    val error: String? = try {
                        val r = Net.req(u, "", timeout = 10000, tofu = true)
                        if (r.code != 200 || !r.body.contains("ReXUI")) throw Net.Msg(getString(R.string.err_notpanel))
                        if (r.pinned) pin = r.pin
                        // same panel, different certificate: ask simply, before any password is sent
                        // (also when it had a normal certificate before and now shows a self-signed one)
                        if (!allowChanged && old != null && host(old.url) == h && (if (old.pin.isNotEmpty()) r.pin != old.pin else r.pinned)) {
                            changed = true; null
                        } else {
                            sid = try { Net.login(u, pin, us, pw) } catch (e: Net.Msg) { throw Net.Msg(getString(R.string.err_login, e.message ?: "")) }
                            if (sid.isEmpty()) note = getString(R.string.note_2fa)
                            geo = Net.geo(h)
                            null
                        }
                    } catch (e: Net.Msg) {
                        e.message
                    } catch (e: Exception) {
                        getString(R.string.err_conn, e.message ?: e.javaClass.simpleName)
                    }
                    runOnUiThread {
                        // closed or cancelled meanwhile: nothing is saved
                        if (isFinishing || isDestroyed || !d.isShowing) return@runOnUiThread
                        ok.isEnabled = true
                        if (changed) {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle(R.string.cert_title).setMessage(R.string.cert_msg).setCancelable(false)
                                .setPositiveButton(R.string.yes_continue) { _, _ -> msg.setTextColor(C.muted); msg.setText(R.string.checking); ok.isEnabled = false; attempt(true) }
                                .setNegativeButton(R.string.no_cancel, null).show()
                            return@runOnUiThread
                        }
                        if (error != null) { err(error); return@runOnUiThread }
                        val s = Server(old?.id ?: UUID.randomUUID().toString(), nm, u, us, pw, pin,
                            geo?.first ?: (old?.cc ?: ""), geo?.second ?: (old?.loc ?: ""))
                        if (sid.isNotEmpty()) {
                            val path = try { URL(u).path.ifEmpty { "/" } } catch (e: Exception) { "/" }
                            CookieManager.getInstance().setCookie(u, "$sid; Path=$path; Secure; HttpOnly")
                            CookieManager.getInstance().flush()
                        }
                        Store.put(this, s)
                        d.dismiss()
                        checking.remove(s.id)   // a check of the old link does not count
                        if (note.isNotEmpty()) Toast.makeText(this, note, Toast.LENGTH_LONG).show()
                        reload(true)
                    }
                }.start()
                }
                attempt(false)
            }
        }
        d.show()
    }

    private fun askNotify() {
        if (Build.VERSION.SDK_INT >= 33 && (Store.alertsOn(this) || Golu.on(this) || Sharing.on(this)) && list.isNotEmpty() && !Alerts.allowed(this) && !Store.flag(this, "asked_notify")) {
            Store.setFlag(this, "asked_notify")
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9)
        }
    }

    // ---- Updates ----
    private fun autoUpdate() {
        if (System.currentTimeMillis() - Store.getLong(this, "upd") < (if (Updater.testOn(this)) 2 else 12) * 3600_000L) return
        Store.setLong(this, "upd", System.currentTimeMillis())
        checkUpdate(false)
    }

    // ---- Server cards ----
    /** One server card, used again on every live update. */
    private inner class CardRow {
        private val c = this@MainActivity
        private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        private var s: Server? = null
        private val flag = flagBox("", 42)
        private val name = label("", 17f, C.text, true)
        private val sub = label("", 12f, C.muted)
        private val state = label("", 12f, C.muted, true)
        private val upd = pill("", C.amber)
        private val body = LinearLayout(c)
        private val rings = gaugeColors().map { x -> Ring(c).also { it.color = x } }
        private val now = label("", 13f, C.text, true)
        /** narrow phone or big text: the two speeds below each other, so the server name keeps its place */
        private val narrow = resources.displayMetrics.widthPixels < dp(430) * Fonts.scale
        private val today = label("", 13f, C.muted)
        private val month = label("", 13f, C.muted)
        private val wave = Wave(c)
        private val ping = label("", 12f, C.muted)
        private val us = label("", 12f, C.muted)
        private val upt = label("", 12f, C.muted)
        private val hint = label("", 12f, C.muted)
        val view = LinearLayout(c)

        init {
            fun row(top: Int): LinearLayout { val r = LinearLayout(c); r.orientation = LinearLayout.HORIZONTAL; r.gravity = Gravity.CENTER_VERTICAL; r.setPadding(0, top, 0, 0); return r }
            fun one(t: TextView) { t.maxLines = 1; t.ellipsize = TextUtils.TruncateAt.END }
            view.orientation = LinearLayout.VERTICAL
            view.background = press(C.card, dp(22).toFloat(), C.line, 1)
            view.setPadding(dp(16), dp(14), dp(16), dp(14))
            view.tag = this
            val top = row(0)
            top.addView(flag)
            val nm = LinearLayout(c)
            nm.orientation = LinearLayout.VERTICAL
            nm.setPadding(dp(12), 0, dp(8), 0)
            one(name); one(sub)
            nm.addView(name); nm.addView(sub)
            top.addView(nm, LinearLayout.LayoutParams(0, wrap, 1f))
            val end = LinearLayout(c)
            end.orientation = LinearLayout.VERTICAL
            end.gravity = Gravity.END
            end.addView(state, LinearLayout.LayoutParams(wrap, wrap))
            now.maxLines = if (narrow) 2 else 1
            now.gravity = Gravity.END
            end.addView(now, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(3) })
            // a newer ReXUI on GitHub: small badge, tap opens the server screen (Update there)
            upd.setOnClickListener { s?.let { x -> startActivity(Intent(c, ServerActivity::class.java).putExtra("id", x.id)) } }
            end.addView(upd, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(4) })
            top.addView(end)
            val more = label("⋮", 20f, C.muted)
            more.gravity = Gravity.CENTER
            more.setOnClickListener { val i = list.indexOfFirst { it.id == s?.id }; if (i >= 0) menu(i) }
            top.addView(more, LinearLayout.LayoutParams(dp(34), dp(42)).also { it.marginEnd = -dp(12) })
            view.addView(top)

            body.orientation = LinearLayout.VERTICAL
            // left half: gauges and data, right half: the lines of the last minute, from the middle of the card
            val mid = LinearLayout(c)
            mid.orientation = LinearLayout.HORIZONTAL
            mid.setPadding(0, dp(11), 0, 0)
            val left = LinearLayout(c)
            left.orientation = LinearLayout.VERTICAL
            val r1 = row(0)
            rings.forEachIndexed { i, g ->
                val b = LinearLayout(c)
                b.orientation = LinearLayout.VERTICAL
                b.gravity = Gravity.CENTER_HORIZONTAL
                b.addView(g, LinearLayout.LayoutParams(dp(54), dp(50)))
                b.addView(label(getString(listOf(R.string.cpu, R.string.ram, R.string.disk)[i]), 11f, C.muted), LinearLayout.LayoutParams(wrap, wrap))
                r1.addView(b, LinearLayout.LayoutParams(wrap, wrap).also { if (i < 2) it.marginEnd = dp(8) })
            }
            left.addView(r1, LinearLayout.LayoutParams(wrap, wrap))   // wrap: the row must not get the width of the texts below it
            left.minimumWidth = (resources.displayMetrics.widthPixels - dp(24 + 32)) / 2 - dp(6)
            one(month); one(today)
            left.addView(month, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(12) })
            left.addView(today, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(5) })
            mid.addView(left, LinearLayout.LayoutParams(wrap, wrap))
            wave.color = C.downLine; wave.color2 = C.up; wave.fillAlpha = 0x30; wave.dots = true; wave.scaled = true
            wave.minimumHeight = dp(50)
            mid.addView(wave, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).also { it.marginStart = dp(6); it.topMargin = dp(6) })
            body.addView(mid)
            val r3 = row(dp(8))
            us.gravity = Gravity.CENTER; upt.gravity = Gravity.END
            for (t in listOf(ping, us, upt)) { one(t); r3.addView(t, LinearLayout.LayoutParams(0, wrap, 1f)) }
            body.addView(r3)
            view.addView(body)
            hint.setPadding(0, dp(8), dp(8), 0)
            view.addView(hint)
        }

        private fun show(v: View, on: Boolean) { val x = if (on) View.VISIBLE else View.GONE; if (v.visibility != x) v.visibility = x }

        private var last = ""
        /** "↓ 1.4 Mbps  ↑ 1.6 Mbps" below Online. */
        private fun arrows(d: Double, u: Double) {
            val k = speed(d) + "/" + speed(u)
            if (k == last) return
            last = k
            now.text = flows(d, u, if (narrow) "\n" else "   ")
        }

        /** "Today  27.3 GB": the name quiet, the number strong. */
        private fun data(t: TextView, k: Int, v: Double) {
            val n = getString(k); val s = "$n  " + size(v)
            if (t.text.toString() == s) return
            val sp = android.text.SpannableStringBuilder()
            sp.append(s)
            sp.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), n.length, s.length, 0)
            sp.setSpan(android.text.style.ForegroundColorSpan(C.text), n.length, s.length, 0)
            t.text = sp
        }

        fun bind(s: Server, x: St?) {
            this.s = s
            flag.put(Net.flag(s.cc)); name.put(s.name); sub.put(s.loc.ifEmpty { host(s.url) })
            show(state, x != null)
            if (x != null) { state.put("● " + x.text); state.setTextColor(x.color) }
            val nv = x?.stats?.rxNew ?: ""
            show(upd, nv.isNotEmpty())
            if (nv.isNotEmpty()) upd.put("⬆ v$nv")
            val stt = x?.stats
            show(body, stt != null); show(now, stt != null)
            show(hint, stt == null && x != null && x.hint.isNotEmpty())
            if (x == null) return
            if (stt == null) {
                hint.put(x.hint)
                hint.setTextColor(if (x.hint == getString(R.string.login_bad)) C.amber else C.muted)
                return
            }
            rings[0].set(s.id, stt.cpu); rings[1].set(s.id, stt.ram); rings[2].set(s.id, stt.disk)
            arrows(stt.rx, stt.tx)
            // the panel's own history; a very old panel has none: then what was seen since the app is open
            val old = if (stt.flow.isEmpty()) spark[s.id]?.toList() ?: listOf() else listOf()
            wave.show(s.id, stt.flowDown.ifEmpty { old.map { it.first } }, stt.flowUp.ifEmpty { old.map { it.second } })
            data(today, R.string.today, stt.today); data(month, R.string.month, stt.month)
            ping.put(if (x.ping >= 0) getString(R.string.ms, x.ping) else "–")
            ping.setTextColor(if (x.ping < 0) C.muted else if (x.ping < 150) C.green else if (x.ping < 300) C.amber else C.red)
            us.put("● ${stt.online}/${stt.users} " + getString(R.string.online).lowercase()); us.setTextColor(if (stt.online > 0) C.green else C.muted)
            upt.put(if (stt.uptime > 0) getString(R.string.up_for, uptime(stt.uptime)) else "")
        }
    }

    private inner class Ad : BaseAdapter() {
        override fun getCount() = list.size
        override fun getItem(position: Int): Any = list[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val r = convertView?.tag as? CardRow ?: CardRow()
            r.bind(list[position], st[list[position].id])
            return r.view
        }
    }
}
