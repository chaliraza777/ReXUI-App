package com.rexui.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.BaseAdapter
import android.widget.Button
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
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {
    private class St(var text: String, var color: Int, var stats: Net.Stats? = null, var hint: String = "")

    private var list = mutableListOf<Server>()
    private val st = HashMap<String, St>()
    private val lastLogin = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val pool = Executors.newFixedThreadPool(4)
    private val pending = AtomicInteger(0)
    private lateinit var lv: ListView
    private lateinit var empty: View
    private lateinit var swipe: SwipeRefreshLayout
    private val ad = Ad()
    private var pendingPw = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_RX)
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL

        lv = ListView(this)
        lv.adapter = ad
        lv.divider = ColorDrawable(Color.TRANSPARENT)
        lv.dividerHeight = dp(10)
        lv.setPadding(dp(12), dp(12), dp(12), dp(12))
        lv.clipToPadding = false
        lv.setSelector(android.R.color.transparent)

        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(lv)
        swipe.setOnRefreshListener { reload(true) }

        empty = emptyView()
        val mid = FrameLayout(this)
        mid.addView(swipe, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        mid.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(mid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(16), dp(4), dp(16), dp(16))
        val users = button("👥 " + getString(R.string.users_title), false)
        users.setOnClickListener { startActivity(Intent(this, UsersActivity::class.java)) }
        val add = button("+ " + getString(R.string.add_server), true)
        add.setOnClickListener { edit(null) }
        val ul = LinearLayout.LayoutParams(0, dp(52), 1f)
        ul.marginEnd = dp(8)
        bar.addView(users, ul)
        bar.addView(add, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(bar)
        setContentView(root)

        lv.setOnItemClickListener { _, _, i, _ ->
            startActivity(Intent(this, PanelActivity::class.java).putExtra("id", list[i].id))
        }
        lv.setOnItemLongClickListener { _, _, i, _ -> menu(i); true }

        if (Store.alertsOn(this)) Alerts.schedule(this)
        if (Store.expiryOn(this)) Alerts.scheduleExpiry(this)
    }

    private fun emptyView(): View {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER_HORIZONTAL
        v.setPadding(dp(32), 0, dp(32), 0)
        val img = ImageView(this)
        img.setImageResource(R.drawable.logo)
        v.addView(img, LinearLayout.LayoutParams(dp(72), dp(72)))
        val t = TextView(this)
        t.setText(R.string.empty)
        t.setTextColor(C.muted)
        t.textSize = 15f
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
            reload(true)
            askNotify()
            autoUpdate()
        }
    }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }

    // ---- live numbers: server speed and the rest every 5 seconds while this screen is open ----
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
                        ad.notifyDataSetChanged()
                    }
                }
            }
            live.postDelayed(this, 3000)
        }
    }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick) }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 3000) }

    private fun reload(check: Boolean) {
        list = Store.load(this)
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        if (check && list.isNotEmpty()) {
            pending.set(list.size)
            swipe.isRefreshing = true
            for (s in list) status(s)
        } else swipe.isRefreshing = false
        ad.notifyDataSetChanged()
    }

    private fun status(s: Server) {
        val old = st[s.id]
        st[s.id] = St(getString(R.string.checking), C.muted, old?.stats, old?.hint ?: "")
        val id = s.id; val url = s.url; val pin = s.pin; val user = s.user; val pass = s.pass
        val needGeo = s.cc.isEmpty()
        val cookie = try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }
        val mayLogin = System.currentTimeMillis() - (lastLogin[id] ?: 0L) > 30 * 60_000L
        pool.execute {
            var res = St(getString(R.string.offline), C.red)
            var sid = ""
            try {
                val r = Net.req(url, pin, timeout = 6000)
                if (r.code in 200..499) {
                    val png = Net.ping(url) ?: r.ms
                    res = St(getString(R.string.online) + " · " + getString(R.string.ms, png.toInt()), C.green)
                    res.stats = try { Net.stats(url, pin, cookie) } catch (e: Exception) { null }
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
                if (g != null) list.firstOrNull { it.id == id }?.let { it.cc = g.first; it.loc = g.second; Store.save(this, list) }
                if (pending.decrementAndGet() <= 0) swipe.isRefreshing = false
                ad.notifyDataSetChanged()
            }
        }
    }

    private fun host(u: String) = try { URL(u).host } catch (e: Exception) { u }

    private fun menu(i: Int) {
        val s = list[i]
        val h = host(s.url)
        sheet(Net.flag(s.cc) + "  " + s.name, if (s.loc.isEmpty()) h else "$h · ${s.loc}", listOf(
            SheetItem("＋", getString(R.string.add_user_here), C.accent) { startActivity(Intent(this, AddUserActivity::class.java).putExtra("server", s.id)) },
            SheetItem("👥", getString(R.string.users_here)) { startActivity(Intent(this, UsersActivity::class.java).putExtra("server", s.id)) },
            SheetItem("⚡", getString(R.string.speed_test)) { speedTest(s) },
            SheetItem("↻", getString(R.string.restart_xray), C.amber) {
                AlertDialog.Builder(this).setMessage(getString(R.string.restart_q, s.name))
                    .setPositiveButton(R.string.restart_xray) { _, _ -> restartXray(s) }.setNegativeButton(R.string.cancel, null).show()
            },
            SheetItem("✎", getString(R.string.edit)) { edit(s) },
            SheetItem("⧉", getString(R.string.copy_link)) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("ReXUI", s.url))
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
            },
            SheetItem("🌐", getString(R.string.open_browser)) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } catch (e: Exception) { } },
            SheetItem("↑", getString(R.string.move_up)) { if (i > 0) { list.add(i - 1, list.removeAt(i)); Store.save(this, list); reload(false) } },
            SheetItem("🗑", getString(R.string.delete), C.red) {
                AlertDialog.Builder(this).setMessage(getString(R.string.delete_q, s.name))
                    .setPositiveButton(R.string.delete) { _, _ -> list.removeAll { it.id == s.id }; Store.save(this, list); st.remove(s.id); reload(false) }
                    .setNegativeButton(R.string.cancel, null).show()
            },
        ))
    }

    private fun restartXray(s: Server) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            val err = try { Api.json(s, "api/svc", org.json.JSONObject().put("unit", "xray")); null } catch (e: Net.Msg) { e.message } catch (e: Exception) { getString(R.string.offline) }
            runOnUiThread { if (!isFinishing) Toast.makeText(this, err ?: getString(R.string.xray_restarted), Toast.LENGTH_LONG).show() }
        }
    }

    /** The panel's Speedtest by Ookla, with live progress. */
    private fun speedTest(s: Server) {
        val d = AlertDialog.Builder(this).setTitle("Speedtest by Ookla · " + Net.flag(s.cc) + " " + s.name)
            .setMessage(R.string.speed_running).setPositiveButton(android.R.string.ok, null).create()
        d.show()
        pool.execute {
            var msg: String
            try {
                try { Api.json(s, "api/st-run", org.json.JSONObject()) } catch (e: Net.Msg) { if (e.message?.contains("already") != true) throw e }
                msg = getString(R.string.offline)
                for (i in 0 until 150) {
                    Thread.sleep(1500)
                    val now = Api.json(s, "api/st-status", org.json.JSONObject()).optJSONObject("now") ?: continue
                    if (now.optInt("run") == 1) {
                        val lv = now.optDouble("live", 0.0)
                        val p = when (now.optString("phase")) {
                            "ping" -> getString(R.string.ping) + ": " + lv.toInt() + " ms"
                            "download" -> "↓ " + String.format(java.util.Locale.US, "%.0f Mbps", lv)
                            "upload" -> "↑ " + String.format(java.util.Locale.US, "%.0f Mbps", lv)
                            else -> getString(R.string.speed_running)
                        } + now.optString("sname").let { if (it.isNotEmpty()) "\n$it" else "" }
                        runOnUiThread { if (d.isShowing) d.setMessage(p) }
                        continue
                    }
                    val r = now.optJSONObject("res")
                    msg = if (r == null) now.optString("err").ifEmpty { getString(R.string.offline) } else
                        "↓ " + String.format(java.util.Locale.US, "%.1f Mbps", r.optDouble("down", 0.0)) +
                        "\n↑ " + String.format(java.util.Locale.US, "%.1f Mbps", r.optDouble("up", 0.0)) +
                        (if (!r.isNull("ping")) "\n" + getString(R.string.ping) + ": " + r.optDouble("ping").toInt() + " ms" else "") +
                        listOf(r.optString("sname"), r.optString("sloc")).filter { it.isNotEmpty() }.joinToString(", ").let { if (it.isNotEmpty()) "\n$it" else "" }
                    break
                }
            } catch (e: Net.Msg) { msg = e.message ?: "" } catch (e: Exception) { msg = getString(R.string.offline) }
            runOnUiThread { if (d.isShowing) d.setMessage(msg) }
        }
    }


    private fun normalize(raw: String): String? {
        var u = raw.trim()
        if (u.isEmpty()) return null
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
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
            .setTitle(if (old == null) R.string.add_server else R.string.edit_server)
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
                Thread {
                    var pin = ""
                    var note = ""
                    var sid = ""
                    var geo: Pair<String, String>? = null
                    val error: String? = try {
                        val r = Net.req(u, "", timeout = 10000, tofu = true)
                        if (r.code != 200 || !r.body.contains("ReXUI")) throw Net.Msg(getString(R.string.err_notpanel))
                        if (r.pinned) pin = r.pin
                        sid = try { Net.login(u, pin, us, pw) } catch (e: Net.Msg) { throw Net.Msg(getString(R.string.err_login, e.message ?: "")) }
                        if (sid.isEmpty()) note = getString(R.string.note_2fa)
                        geo = Net.geo(h)
                        null
                    } catch (e: Net.Msg) {
                        e.message
                    } catch (e: Exception) {
                        getString(R.string.err_conn, e.message ?: e.javaClass.simpleName)
                    }
                    runOnUiThread {
                        ok.isEnabled = true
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
        }
        d.show()
    }

    // ---- Offline alerts ----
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

    private fun checkUpdate(manual: Boolean) {
        pool.execute {
            val r = Updater.latest()
            val cur = try { Updater.current(this) } catch (e: Exception) { 0L }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (r != null && r.code > cur) {
                    AlertDialog.Builder(this).setTitle(R.string.update_title)
                        .setMessage(getString(R.string.update_msg, r.name))
                        .setPositiveButton(R.string.download) { _, _ ->
                            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url))) } catch (e: Exception) { }
                        }
                        .setNegativeButton(R.string.later, null).show()
                } else if (manual) Toast.makeText(this, R.string.latest, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---- Backup ----
    private fun askPw(onOk: (String) -> Unit) {
        val box = form()
        val pw = field(box, R.string.backup_pw, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, "")
        val msg = note(box, R.string.backup_hint)
        val d = AlertDialog.Builder(this).setTitle(R.string.backup_pw).setView(box)
            .setPositiveButton(android.R.string.ok, null).setNegativeButton(R.string.cancel, null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p = pw.text.toString()
                if (p.length < 6) { msg.setTextColor(C.red); msg.setText(R.string.err_pw); return@setOnClickListener }
                d.dismiss(); onOk(p)
            }
        }
        d.show()
    }

    private fun exportStart() {
        askPw { p ->
            pendingPw = p
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "rexui-servers.json")
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(i, 21)
            } catch (e: Exception) { }
        }
    }

    private fun importStart() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, 22)
        } catch (e: Exception) { }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        if (requestCode == 21) {
            val pw = pendingPw
            pendingPw = ""
            val servers = Store.load(this)
            pool.execute {
                val ok = try {
                    val text = Backup.export(servers, pw)
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                } catch (e: Exception) { false }
                runOnUiThread { Toast.makeText(this, if (ok) R.string.exported else R.string.download_fail, Toast.LENGTH_LONG).show() }
            }
        } else if (requestCode == 22) {
            val text = try { contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } } catch (e: Exception) { null }
            if (text == null) { Toast.makeText(this, R.string.import_fail, Toast.LENGTH_LONG).show(); return }
            askPw { p ->
                pool.execute {
                    val got = try { Backup.import(text, p) } catch (e: Exception) { null }
                    runOnUiThread {
                        if (got == null) { Toast.makeText(this, R.string.import_fail, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                        val l = Store.load(this)
                        for (s in got) {
                            val i = l.indexOfFirst { it.url == s.url && it.user == s.user }
                            if (i >= 0) { s.id = l[i].id; l[i] = s } else l.add(s)
                        }
                        Store.save(this, l)
                        Toast.makeText(this, getString(R.string.imported, got.size), Toast.LENGTH_LONG).show()
                        reload(true)
                    }
                }
            }
        }
    }

    // ---- Menu ----
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 8, 0, "⚡").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(0, 1, 0, R.string.refresh)
        menu.add(0, 2, 1, R.string.alerts).setCheckable(true).setChecked(Store.alertsOn(this))
        menu.add(0, 7, 2, R.string.expiry_reminder).setCheckable(true).setChecked(Store.expiryOn(this))
        menu.add(0, 3, 2, R.string.app_lock).setCheckable(true).setChecked(Store.lockOn(this))
        menu.add(0, 4, 3, R.string.export)
        menu.add(0, 5, 4, R.string.import_)
        menu.add(0, 6, 5, R.string.check_update)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> reload(true)
            8 -> startActivity(Intent(this, SpeedActivity::class.java))
            2 -> {
                val on = !item.isChecked
                Store.setAlerts(this, on)
                item.isChecked = on
                if (on) {
                    Alerts.schedule(this)
                    if (Build.VERSION.SDK_INT >= 33 && !Alerts.allowed(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9)
                } else Alerts.cancel(this)
            }
            3 -> {
                val on = !item.isChecked
                if (on && !Lock.can(this)) { Toast.makeText(this, R.string.lock_none, Toast.LENGTH_LONG).show(); return true }
                Store.setLock(this, on)
                item.isChecked = on
                if (on) Lock.markUnlocked()
            }
            7 -> {
                val on = !item.isChecked
                Store.setExpiry(this, on)
                item.isChecked = on
                if (on) {
                    Alerts.scheduleExpiry(this)
                    if (Build.VERSION.SDK_INT >= 33 && !Alerts.allowed(this)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9)
                } else Alerts.cancelExpiry(this)
            }
            4 -> exportStart()
            5 -> importStart()
            6 -> checkUpdate(true)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    // ---- Server cards ----
    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    private fun metric(row: LinearLayout, label: String, value: String) {
        val m = LinearLayout(this)
        m.orientation = LinearLayout.VERTICAL
        m.gravity = Gravity.CENTER_HORIZONTAL
        m.background = box(C.card2, dp(10).toFloat())
        m.setPadding(dp(4), dp(8), dp(4), dp(8))
        m.addView(tv(value, 15f, C.text, true))
        m.addView(tv(label, 11f, C.muted))
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.setMargins(dp(3), 0, dp(3), 0)
        row.addView(m, lp)
    }

    inner class Ad : BaseAdapter() {
        override fun getCount() = list.size
        override fun getItem(position: Int): Any = list[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val s = list[position]
            val x = st[s.id]
            val card = LinearLayout(this@MainActivity)
            card.orientation = LinearLayout.VERTICAL
            card.background = box(C.card, dp(14).toFloat(), C.line, 1)
            card.setPadding(dp(14), dp(12), dp(14), dp(12))

            val top = LinearLayout(this@MainActivity)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(tv(Net.flag(s.cc), 26f, C.text))
            val mid = LinearLayout(this@MainActivity)
            mid.orientation = LinearLayout.VERTICAL
            mid.setPadding(dp(12), 0, dp(8), 0)
            mid.addView(tv(s.name, 16f, C.text, true))
            val h = host(s.url)
            val sub = tv(if (s.loc.isEmpty()) h else "$h · ${s.loc}", 12f, C.muted)
            sub.maxLines = 1
            sub.ellipsize = TextUtils.TruncateAt.END
            mid.addView(sub)
            top.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val col = x?.color ?: C.muted
            val pill = tv("● " + (x?.text ?: ""), 12f, col)
            pill.background = box((col and 0x00FFFFFF) or 0x22000000, dp(20).toFloat())
            pill.setPadding(dp(10), dp(4), dp(10), dp(4))
            if (x != null) top.addView(pill)
            card.addView(top)

            val stt = x?.stats
            if (stt != null) {
                val row = LinearLayout(this@MainActivity)
                row.orientation = LinearLayout.HORIZONTAL
                row.setPadding(0, dp(12), 0, 0)
                metric(row, getString(R.string.users), stt.users.toString())
                metric(row, getString(R.string.online), stt.online.toString())
                metric(row, getString(R.string.cpu), "${stt.cpu}%")
                metric(row, getString(R.string.ram), "${stt.ram}%")
                card.addView(row)
                val sp = LinearLayout(this@MainActivity)
                sp.orientation = LinearLayout.HORIZONTAL
                sp.setPadding(0, dp(6), 0, 0)
                metric(sp, "↓ " + getString(R.string.download_s), speed(stt.rx))
                metric(sp, "↑ " + getString(R.string.upload_s), speed(stt.tx))
                metric(sp, getString(R.string.month), size(stt.month))
                card.addView(sp)
                val t = tv(getString(R.string.today) + " ⇅ " + size(stt.today), 12f, C.muted)
                t.setPadding(dp(3), dp(8), 0, 0)
                card.addView(t)
            } else if (x != null && x.hint.isNotEmpty()) {
                val t = tv(x.hint, 12f, if (x.hint == getString(R.string.login_bad)) C.amber else C.muted)
                t.setPadding(0, dp(8), 0, 0)
                card.addView(t)
            }
            return card
        }
    }
}
