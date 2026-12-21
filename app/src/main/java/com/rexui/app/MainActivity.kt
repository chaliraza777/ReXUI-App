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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Servers tab: summary on top, one card per server. Tap = server screen, ⋮ / long press = actions. */
class MainActivity : Base() {
    private class St(var text: String, var color: Int, var stats: Net.Stats? = null, var hint: String = "", var ping: Int = -1)

    private var list = mutableListOf<Server>()
    private val st = HashMap<String, St>()
    /** last speeds (rx + tx) of each server, for the small line on the card. */
    private val spark = HashMap<String, ArrayList<Double>>()
    private val lastLogin = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(4)
    private val pending = AtomicInteger(0)
    private lateinit var lv: ListView
    private lateinit var empty: View
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var sum: LinearLayout
    private val ad = Ad()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Crash.install(this)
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
        sum.orientation = LinearLayout.HORIZONTAL
        sum.setPadding(0, 0, 0, dp(4))
        lv.addHeaderView(sum, null, false)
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

        if (Store.alertsOn(this) || Sharing.on(this)) Alerts.schedule(this)
        if (Store.expiryOn(this)) Alerts.scheduleExpiry(this)
        if (Report.on(this)) Report.schedule(this)
        if (PhoneBackup.on(this)) PhoneBackup.schedule(this)
        Crash.showLast(this)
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
            if (!swipe.isRefreshing) for (s in list) {
                val x = st[s.id] ?: continue
                if (x.stats == null) continue
                val id = s.id; val url = s.url; val pin = s.pin
                val ck = try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }
                pool.execute {
                    val n = try { Net.stats(url, pin, ck) } catch (e: Exception) { null }
                    if (n != null) runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        st[id]?.stats = n
                        addSpark(id, n)
                        draw()
                    }
                }
            }
            live.postDelayed(this, 3000)
        }
    }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick) }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 3000) }

    private fun addSpark(id: String, n: Net.Stats) {
        val a = spark.getOrPut(id) { ArrayList() }
        a.add(n.rx + n.tx)
        while (a.size > 30) a.removeAt(0)
    }

    private fun draw() { summary(); ad.notifyDataSetChanged() }

    private fun reload(check: Boolean, quiet: Boolean = false) {
        list = Store.load(this)
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        sum.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        if (check && list.isNotEmpty()) {
            pending.set(list.size)
            if (!quiet) swipe.isRefreshing = true
            for (s in list) status(s)
        } else swipe.isRefreshing = false
        draw()
    }

    /** Top strip: servers online, users online, today's traffic, average ping. */
    private fun summary() {
        sum.removeAllViews()
        val on = list.count { st[it.id]?.color == C.green }
        val ss = list.mapNotNull { st[it.id]?.stats }
        val pings = list.mapNotNull { st[it.id]?.ping?.takeIf { p -> p >= 0 } }
        tile(getString(R.string.tab_servers), "$on/${list.size}", if (on == list.size) C.green else C.amber)
        tile(getString(R.string.online), ss.sumOf { it.online }.toString(), C.accent)
        if (ss.isNotEmpty()) Nav.setOnline(ss.sumOf { it.online })
        tile(getString(R.string.today), size(ss.sumOf { it.today }), C.purple)
        tile(getString(R.string.ping), if (pings.isEmpty()) "–" else getString(R.string.ms, pings.average().toInt()), C.teal)
    }

    private fun tile(k: String, v: String, col: Int) {
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.background = box(C.card, dp(14).toFloat(), C.line, 1)
        t.setPadding(dp(10), dp(10), dp(6), dp(10))
        val vv = label(v, 15f, col, true)
        vv.maxLines = 1
        t.addView(vv)
        val kk = label(k, 11f, C.muted)
        kk.maxLines = 1
        kk.ellipsize = TextUtils.TruncateAt.END
        t.addView(kk)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginEnd = dp(6)
        sum.addView(t, lp)
    }

    private fun status(s: Server) {
        val old = st[s.id]
        if (old == null) {
            // last numbers from the previous visit at once (muted), fresh ones replace them in a moment
            val k = cardCache(s.id)
            st[s.id] = if (k != null) St(getString(R.string.checking), C.muted, k.first, ping = k.second) else St(getString(R.string.checking), C.muted)
        }
        val id = s.id; val url = s.url; val pin = s.pin; val user = s.user; val pass = s.pass
        val needGeo = s.cc.isEmpty()
        val cookie = try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }
        val mayLogin = System.currentTimeMillis() - (lastLogin[id] ?: 0L) > 30 * 60_000L
        pool.execute {
            var res = St(getString(R.string.offline), C.red)
            var sid = ""
            try {
                val t0 = System.currentTimeMillis()
                // one request when the session is still good: the stats answer itself proves the panel is up
                val first = try { Net.stats(url, pin, cookie) } catch (e: Net.PinError) { throw e } catch (e: Exception) { null }
                if (first != null || Net.alive(url, pin, timeout = 7000)) {
                    val png = Net.ping(url) ?: (System.currentTimeMillis() - t0)
                    res = St(getString(R.string.online), C.green, ping = png.toInt())
                    Pings.record(this, s.id, png.toInt())
                    res.stats = first
                    if (res.stats == null && mayLogin) {
                        lastLogin[id] = System.currentTimeMillis()
                        try {
                            sid = Net.login(url, pin, user, pass)
                            if (sid.isNotEmpty()) res.stats = try { Net.stats(url, pin, sid) } catch (e: Exception) { null }
                        } catch (e: Net.Msg) {
                            res.hint = getString(R.string.login_bad)
                        } catch (e: Exception) { }
                    }
                    if (res.stats == null && res.hint.isEmpty()) res.hint = getString(R.string.open_once)
                }
            } catch (e: Net.PinError) {
                res = St(getString(R.string.cert_changed), C.amber)
            } catch (e: Exception) { }
            val g = if (needGeo) Net.geo(host(url)) else null
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (sid.isNotEmpty()) {
                    val path = try { URL(url).path.ifEmpty { "/" } } catch (e: Exception) { "/" }
                    CookieManager.getInstance().setCookie(url, "$sid; Path=$path; Secure; HttpOnly")
                    CookieManager.getInstance().flush()
                }
                st[id] = res
                res.stats?.let { addSpark(id, it); saveCardCache(id, it, res.ping) }
                if (g != null) list.firstOrNull { it.id == id }?.let { it.cc = g.first; it.loc = g.second; Store.save(this, list) }
                if (pending.decrementAndGet() <= 0) swipe.isRefreshing = false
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
            SheetItem("＋", getString(R.string.add_user_here)) { startActivity(Intent(this, AddUserActivity::class.java).putExtra("server", s.id)) },
            SheetItem("👥", getString(R.string.users_here)) { startActivity(Intent(this, UsersActivity::class.java).putExtra("server", s.id)) },
            SheetItem("⚡", getString(R.string.speed_test)) { ooklaTest(s) },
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
        val e = EditText(this)
        e.setHint(hint)
        e.inputType = type
        e.setSingleLine()
        e.setText(v)
        box.addView(e)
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
                        if (!allowChanged && old != null && old.pin.isNotEmpty() && host(old.url) == h && r.pin != old.pin) {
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
                            lastLogin[s.id] = System.currentTimeMillis()
                        }
                        Store.put(this, s)
                        d.dismiss()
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
        if (Build.VERSION.SDK_INT >= 33 && Store.alertsOn(this) && list.isNotEmpty() && !Alerts.allowed(this) && !Store.flag(this, "asked_notify")) {
            Store.setFlag(this, "asked_notify")
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9)
        }
    }

    // ---- Updates ----
    private fun autoUpdate() {
        if (System.currentTimeMillis() - Store.getLong(this, "upd") < 12 * 3600_000L) return
        Store.setLong(this, "upd", System.currentTimeMillis())
        checkUpdate(false)
    }

    // ---- Server cards ----
    private fun bar(name: String, p: Int, col: Int): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(label(name, 11f, C.muted), LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(pbar(p / 100.0, if (p >= 90) C.red else col), LinearLayout.LayoutParams(0, dp(5), 1f))
        val t = label("$p%", 11f, C.text)
        t.gravity = Gravity.END
        r.addView(t, LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT))
        return r
    }

    inner class Ad : BaseAdapter() {
        override fun getCount() = list.size
        override fun getItem(position: Int): Any = list[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val c = this@MainActivity
            val s = list[position]
            val x = st[s.id]
            val card = LinearLayout(c)
            card.orientation = LinearLayout.VERTICAL
            card.background = press(C.card, dp(16).toFloat(), C.line, 1)
            card.setPadding(dp(14), dp(12), dp(6), dp(12))

            val top = LinearLayout(c)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(flagBox(s.cc, 40))
            val nm = LinearLayout(c)
            nm.orientation = LinearLayout.VERTICAL
            nm.setPadding(dp(12), 0, dp(8), 0)
            val n = label(s.name, 16f, C.text, true)
            n.maxLines = 1
            n.ellipsize = TextUtils.TruncateAt.END
            nm.addView(n)
            val sub = label(s.loc.ifEmpty { host(s.url) }, 12f, C.muted)
            sub.maxLines = 1
            sub.ellipsize = TextUtils.TruncateAt.END
            nm.addView(sub)
            top.addView(nm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (x != null) {
                val pl = pill("● " + x.text, x.color)
                top.addView(pl)
            }
            // a newer ReXUI on GitHub: small badge, tap opens the server screen (Update there)
            x?.stats?.rxNew?.takeIf { it.isNotEmpty() }?.let { nv ->
                val ub = pill("⬆ v$nv", C.amber)
                ub.setOnClickListener { startActivity(Intent(c, ServerActivity::class.java).putExtra("id", s.id)) }
                top.addView(ub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.marginStart = dp(6) })
            }
            val more = label("⋮", 20f, C.muted)
            more.gravity = Gravity.CENTER
            more.setOnClickListener { menu(position) }
            top.addView(more, LinearLayout.LayoutParams(dp(34), dp(40)))
            card.addView(top)

            val stt = x?.stats
            if (stt != null) {
                val body = LinearLayout(c)
                body.orientation = LinearLayout.VERTICAL
                body.setPadding(0, dp(12), dp(8), 0)
                val r1 = LinearLayout(c)
                r1.orientation = LinearLayout.HORIZONTAL
                r1.gravity = Gravity.CENTER_VERTICAL
                val sp = android.text.SpannableStringBuilder()
                fun add(t: String, col: Int) { val a = sp.length; sp.append(t); sp.setSpan(android.text.style.ForegroundColorSpan(col), a, sp.length, 0) }
                if (x.ping >= 0) add("◉ " + getString(R.string.ms, x.ping) + "     ", if (x.ping < 150) C.green else if (x.ping < 300) C.amber else C.red)
                add("↓ " + speed(stt.rx) + "     ", C.green)
                add("↑ " + speed(stt.tx), C.accent)
                r1.addView(label(sp, 13f, C.text, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (stt.uptime > 0) r1.addView(label("⏱ " + getString(R.string.up_for, uptime(stt.uptime)), 11f, C.muted))
                body.addView(r1)
                val bars = LinearLayout(c)
                bars.orientation = LinearLayout.HORIZONTAL
                bars.setPadding(0, dp(10), 0, 0)
                val l1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                l1.marginEnd = dp(12)
                bars.addView(bar(getString(R.string.cpu), stt.cpu, C.accent), l1)
                bars.addView(bar(getString(R.string.ram), stt.ram, C.purple), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                body.addView(bars)
                val r3 = LinearLayout(c)
                r3.orientation = LinearLayout.HORIZONTAL
                r3.gravity = Gravity.CENTER_VERTICAL
                r3.setPadding(0, dp(10), 0, 0)
                val us = label("👥 ", 13f, C.muted)
                us.append(stt.online.toString())
                us.append("/" + stt.users)
                r3.addView(us)
                val ln = Line(c)
                ln.values = (spark[s.id] ?: arrayListOf()).toDoubleArray()
                ln.color = C.green
                val ll = LinearLayout.LayoutParams(0, dp(24), 1f)
                ll.setMargins(dp(12), 0, dp(12), 0)
                r3.addView(ln, ll)
                val td = LinearLayout(c)
                td.orientation = LinearLayout.VERTICAL
                td.gravity = Gravity.END
                td.addView(label(size(stt.today), 13f, C.text, true))
                td.addView(label(getString(R.string.month) + " " + size(stt.month), 10f, C.muted))
                r3.addView(td)
                body.addView(r3)
                card.addView(body)
            } else if (x != null && x.hint.isNotEmpty()) {
                val t = label(x.hint, 12f, if (x.hint == getString(R.string.login_bad)) C.amber else C.muted)
                t.setPadding(0, dp(8), dp(8), 0)
                card.addView(t)
            }
            return card
        }
    }
}
