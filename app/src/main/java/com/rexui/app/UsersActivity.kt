package com.rexui.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Users of all servers in one list: search, filters, renew, +GB, enable / disable, delete, share. */
class UsersActivity : Base() {
    private val pool = Executors.newFixedThreadPool(4)
    private var all = listOf<PUser>()
    private var shown = listOf<PUser>()
    private var filter = "all"
    private var srv: String? = null
    private var q = ""
    private lateinit var lv: ListView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var chips: LinearLayout
    private lateinit var note: TextView
    private lateinit var empty: View
    private lateinit var emptyT: TextView
    private lateinit var recentRow: LinearLayout
    private lateinit var search: android.widget.EditText
    private var sort = "name"
    private val ad = Ad()
    private var servers = listOf<Server>()
    /** a list row: a server header (u == null) or a user. */
    private class Row(val s: Server, val u: PUser?, val n: Int = 0, val on: Int = 0)
    private var rows = listOf<Row>()
    private val closed = HashSet<String>()
    private var bulk = false
    private val picked = LinkedHashSet<String>()
    private lateinit var bulkBar: LinearLayout
    private lateinit var snack: Snack
    private fun key(u: PUser) = u.s.id + "/" + u.name

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        filter = intent.getStringExtra("filter") ?: "all"
        srv = intent.getStringExtra("server")

        val outer = LinearLayout(this)
        outer.orientation = LinearLayout.VERTICAL
        outer.addView(header(getString(R.string.users_title), false,
            "⇅" to { pickSort() },
            "☑" to { setBulk(!bulk) },
            "⏱ " + getString(R.string.trial) to { trialStart() }))
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(12), 0, dp(12), 0)
        outer.addView(root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        outer.isFocusableInTouchMode = true
        outer.requestFocus()

        sort = getSharedPreferences("rexui", MODE_PRIVATE).getString("sort", "name") ?: "name"
        search = input(getString(R.string.search_users), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        search.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        search.setOnEditorActionListener { _, _, _ -> remember(q); false }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { q = s?.toString()?.trim()?.lowercase() ?: ""; drawRecent(); apply() }
        })
        root.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val rs = HorizontalScrollView(this)
        rs.isHorizontalScrollBarEnabled = false
        recentRow = LinearLayout(this)
        recentRow.orientation = LinearLayout.HORIZONTAL
        recentRow.gravity = Gravity.CENTER_VERTICAL
        recentRow.setPadding(0, dp(6), 0, 0)
        rs.addView(recentRow)
        root.addView(rs)
        drawRecent()

        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.setPadding(0, dp(8), 0, dp(4))
        hs.addView(chips)
        root.addView(hs)

        note = label("", 12f, C.amber)
        note.visibility = View.GONE
        note.setPadding(dp(2), dp(2), dp(2), dp(4))
        root.addView(note)

        lv = ListView(this)
        lv.adapter = ad
        lv.divider = ColorDrawable(Color.TRANSPARENT)
        lv.dividerHeight = dp(8)
        lv.setPadding(0, dp(4), 0, dp(90))
        lv.clipToPadding = false
        lv.setSelector(android.R.color.transparent)
        lv.setOnItemClickListener { _, _, i, _ ->
            val r = rows.getOrNull(i) ?: return@setOnItemClickListener
            val u = r.u
            if (u == null) { if (!closed.remove(r.s.id)) closed.add(r.s.id); apply() }
            else if (bulk) { if (!picked.remove(key(u))) picked.add(key(u)); drawBulk(); ad.notifyDataSetChanged() }
            else { remember(q); startActivity(Intent(this, UserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) }
        }
        lv.setOnItemLongClickListener { _, _, i, _ -> rows.getOrNull(i)?.u?.let { actions(it) }; true }
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(lv)
        swipe.setOnRefreshListener { load() }
        val eb = emptyBox("👤", "")
        empty = eb
        emptyT = eb.getChildAt(1) as TextView
        val mid = FrameLayout(this)
        mid.addView(swipe)
        mid.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(mid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        bulkBar = LinearLayout(this)
        bulkBar.orientation = LinearLayout.HORIZONTAL
        bulkBar.gravity = Gravity.CENTER_VERTICAL
        bulkBar.background = box(C.card2, dp(14).toFloat(), C.line, 1)
        bulkBar.setPadding(dp(10), dp(6), dp(6), dp(6))
        bulkBar.visibility = View.GONE
        val bl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bl.setMargins(0, dp(2), 0, dp(4))
        root.addView(bulkBar, 4, bl)
        val frame = Nav.screen(this, outer, 1) {
            val i = Intent(this, AddUserActivity::class.java)
            if (srv != null) i.putExtra("server", srv)
            startActivity(i)
        }
        snack = Snack(this, frame)
        drawChips()
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { load(all.isNotEmpty()) } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        srv = i.getStringExtra("server")
        i.getStringExtra("filter")?.let { filter = it }
        drawChips(); apply()
    }

    private fun drawChips() {
        chips.removeAllViews()
        val f = listOf("all" to R.string.f_all, "expiring" to R.string.f_expiring, "low" to R.string.f_low,
            "online" to R.string.online, "fast" to R.string.f_fast, "disabled" to R.string.f_disabled)
        for ((k, t) in f) {
            val c = chip(getString(t), filter == k)
            c.setOnClickListener { filter = k; if (k == "all") srv = null; drawChips(); apply() }
            addChip(c)
        }
        val sname = servers.firstOrNull { it.id == srv }?.let { Net.flag(it.cc) + " " + it.name } ?: getString(R.string.all_servers)
        val c = chip("$sname ▾", srv != null)
        c.setOnClickListener { pickServer() }
        addChip(c)
    }

    private fun addChip(c: View) {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginEnd = dp(6)
        chips.addView(c, lp)
    }

    private fun pickServer() {
        sheet(getString(R.string.server), "", listOf(SheetItem("🌐", getString(R.string.all_servers), if (srv == null) C.accent else C.text) { srv = null; drawChips(); apply() }) +
            servers.map { sv -> SheetItem(Net.flag(sv.cc), sv.name, if (srv == sv.id) C.accent else C.text) { srv = sv.id; drawChips(); apply() } })
    }

    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        // no live refresh while a ⋮ menu is open: the list redraw moved the menu to another row
        override fun run() { if (!swipe.isRefreshing && menu == null) load(true); live.postDelayed(this, 3000) }
    }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick); snack.flush(); menu?.dismiss(); menu = null }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 3000) }

    private fun load(quiet: Boolean = false) {
        servers = Store.load(this)
        drawChips()
        if (servers.isEmpty()) { all = listOf(); apply(); return }
        if (!quiet) swipe.isRefreshing = true
        val got = Collections.synchronizedList(mutableListOf<PUser>())
        val notes = Collections.synchronizedList(mutableListOf<String>())
        val left = AtomicInteger(servers.size)
        for (s in servers) pool.execute {
            try {
                val st = stateOf(s)
                val a = st.optJSONArray("users")
                if (a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let { got.add(PUser(s, it)) }
                val ct = st.optLong("_cached", 0L)
                if (ct > 0) notes.add(Net.flag(s.cc) + " " + s.name + ": " + getString(R.string.cached_note, ago(ct)))
            } catch (e: Api.TwoFa) {
                notes.add(Net.flag(s.cc) + " " + s.name + ": " + getString(R.string.open_once))
            } catch (e: Net.Msg) {
                notes.add(Net.flag(s.cc) + " " + s.name + ": " + getString(R.string.login_bad))
            } catch (e: Exception) {
                notes.add(Net.flag(s.cc) + " " + s.name + ": " + getString(R.string.offline))
            }
            if (left.decrementAndGet() == 0) runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                all = got.toList()
                note.text = notes.joinToString("\n")
                note.visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
                swipe.isRefreshing = false
                apply()
            }
        }
    }

    private fun apply() {
        var l = all.filter { (srv == null || it.s.id == srv) && (q.isEmpty() || it.name.lowercase().contains(q)) }
        l = when (filter) {
            "expiring" -> l.filter { it.expiring }.sortedBy { it.days ?: -9999 }
            "low" -> l.filter { it.lowData }.sortedByDescending { it.usedPart }
            "online" -> l.filter { it.on > 0 }.sortedByDescending { it.on }
            "fast" -> l.filter { it.on > 0 }.sortedByDescending { it.up + it.down }
            "disabled" -> l.filter { it.disabled }
            else -> sorted(l)
        }
        shown = l
        val groups = srv == null
        val out = mutableListOf<Row>()
        if (groups) for (sv in servers) {
            val us = l.filter { it.s.id == sv.id }
            if (us.isEmpty()) continue
            out.add(Row(sv, null, us.size, us.count { it.on > 0 }))
            if (sv.id !in closed) us.forEach { out.add(Row(sv, it)) }
        } else l.forEach { out.add(Row(it.s, it)) }
        rows = out
        emptyT.text = when {
            servers.isEmpty() -> getString(R.string.empty_servers)
            q.isNotEmpty() -> getString(R.string.empty_search)
            else -> getString(R.string.no_users)
        }
        empty.visibility = if (shown.isEmpty() && !swipe.isRefreshing) View.VISIBLE else View.GONE
        Nav.setOnline(all.count { it.on > 0 })
        ad.notifyDataSetChanged()
    }

    // ---- trial (the panel's own trial: 24 hours, 2 GB, deleted by itself at the end) ----
    private fun trialStart() {
        val list = Store.load(this)
        if (list.isEmpty()) return
        val one = list.firstOrNull { it.id == srv }
        if (one != null || list.size == 1) trialType(one ?: list[0])
        else sheet("⏱ " + getString(R.string.trial), getString(R.string.server), list.map { sv -> SheetItem(Net.flag(sv.cc), sv.name) { trialType(sv) } })
    }

    private fun trialType(s: Server) {
        val ks = PUser.KINDS
        val icons = mapOf("v2ray" to "◈", "ssh" to "⌁", "ovpn" to "◎", "hy2" to "⚡", "wg" to "◆", "dns" to "◉")
        sheet("⏱ " + getString(R.string.trial) + " · " + Net.flag(s.cc) + " " + s.name, "24 h · 2 GB", ks.map { k -> SheetItem(icons[k] ?: "•", PUser.kindName(k), C.amber) { trialMake(s, k) } })
    }

    private fun trialMake(s: Server, kind: String) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            var name = ""
            val err = try { name = Api.json(s, "api/trial", JSONObject().put("kind", kind)).optString("name"); null }
                catch (e: Net.Msg) { e.message } catch (e: Throwable) { getString(R.string.offline) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (err != null || name.isEmpty()) Toast.makeText(this, err ?: getString(R.string.offline), Toast.LENGTH_LONG).show()
                else startActivity(Intent(this, ShareActivity::class.java).putExtra("server", s.id).putExtra("name", name).putExtra("new", true))
            }
        }
    }

    // ---- actions ----
    private fun actions(u: PUser) {
        sheet(u.name, Net.flag(u.s.cc) + " " + u.s.name + "  ·  " + PUser.kindName(u.kind), listOfNotNull(
            SheetItem("▦", getString(R.string.share_qr), C.accent) { startActivity(Intent(this, ShareActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) },
            SheetItem("✎", getString(R.string.edit_user)) { startActivity(Intent(this, EditUserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) },
            SheetItem("📅", getString(R.string.add_30)) { edit(u, 30, 0.0) },
            if (u.lim > 0) SheetItem("📦", getString(R.string.add_10gb)) { edit(u, 0, 10.0) } else null,
            if (u.on > 0) SheetItem("⏏", getString(R.string.kick), C.amber) { run(u, "api/user/kick", JSONObject().put("name", u.name)) } else null,
            SheetItem(if (u.disabled) "▶" else "⏸", getString(if (u.disabled) R.string.enable else R.string.disable)) { run(u, "api/user/toggle", JSONObject().put("name", u.name).put("reason", "")) },
            SheetItem("🗑", getString(R.string.delete), C.red) {
                AlertDialog.Builder(this).setMessage(getString(R.string.del_user_q, u.name))
                    .setPositiveButton(R.string.delete) { _, _ -> later(listOf(u), getString(R.string.done_del, u.name)) { Api.json(it.s, "api/user/del", JSONObject().put("name", it.name)) } }
                    .setNegativeButton(R.string.cancel, null).show()
            },
        ))
    }

    /** Add days and / or GB, keeping everything else of the user as it is. */
    private fun edit(u: PUser, days: Int, addGb: Double, now: Boolean = false) {
        val job = {
            val d = Api.json(u.s, "api/user/detail", JSONObject().put("name", u.name))
            val b = JSONObject().put("name", u.name).put("pw", "").put("expmode", "add").put("days", days)
                .put("lim", d.optDouble("lim", 0.0) + addGb).put("dev", d.optInt("dev")).put("rday", d.optInt("rday"))
                .put("sni", d.optString("sni")).put("host", d.optString("host"))
            Api.json(u.s, "api/user/edit", b)
            Unit
        }
        if (now) job() else work(u) { job() }
    }

    private fun run(u: PUser, path: String, body: JSONObject) { work(u) { Api.json(u.s, path, body) } }

    private fun work(u: PUser, job: () -> Unit) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            val err = try { job(); null } catch (e: Net.Msg) { e.message } catch (e: Api.TwoFa) { getString(R.string.open_once) } catch (e: Exception) { getString(R.string.offline) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, err ?: getString(R.string.done_ok), Toast.LENGTH_SHORT).show()
                if (err == null) buzz()
                load()
            }
        }
    }

    // ---- quick menu (⋮), undo and bulk ----
    private var menu: PopupWindow? = null
    private fun quick(anchor: View, u: PUser) {
        menu?.dismiss()
        val pb = LinearLayout(this)
        pb.orientation = LinearLayout.VERTICAL
        pb.setPadding(dp(6), dp(6), dp(6), dp(6))
        val pw = PopupWindow(pb, dp(210), ViewGroup.LayoutParams.WRAP_CONTENT, true)
        fun add(ic: String, t: String, col: Int, go: () -> Unit) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(dp(10), dp(10), dp(10), dp(10))
            val icv = label(ic, 15f, col)
            r.addView(icv, LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(label(t, 14f, col))
            r.setOnClickListener { pw.dismiss(); go() }
            pb.addView(r)
        }
        add("✎", getString(R.string.edit_user), C.text) { startActivity(Intent(this, EditUserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) }
        add("📅", getString(R.string.add_30), C.text) { later(listOf(u), getString(R.string.done_30, u.name)) { edit(it, 30, 0.0, true) } }
        add(if (u.disabled) "▶" else "⏸", getString(if (u.disabled) R.string.enable else R.string.disable), if (u.disabled) C.green else C.amber) {
            later(listOf(u), getString(if (u.disabled) R.string.done_enabled else R.string.done_disabled, u.name)) { toggle(it) }
        }
        add("⋯", getString(R.string.more), C.muted) { actions(u) }
        // rounded card with its shadow on the window itself (no grey square around the menu)
        pw.setBackgroundDrawable(box(C.card2, dp(14).toFloat(), C.line, 1))
        pw.elevation = dp(10).toFloat()
        pw.isOutsideTouchable = true
        pw.setOnDismissListener { if (menu === pw) menu = null }
        menu = pw
        // fixed place from the ⋮ position now (a redrawn list row must not drag the menu), above it when there is no room below
        pb.measure(View.MeasureSpec.makeMeasureSpec(dp(210), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val h = pb.measuredHeight
        val loc = IntArray(2); anchor.getLocationInWindow(loc)
        val root = window.decorView
        val x = (loc[0] + anchor.width - dp(210)).coerceIn(dp(8), maxOf(dp(8), root.width - dp(218)))
        val below = loc[1] + anchor.height
        val y = if (below + h > root.height - dp(16)) maxOf(dp(24), loc[1] - h) else below
        try { pw.showAtLocation(root, Gravity.NO_GRAVITY, x, y) } catch (e: Exception) { menu = null }
    }

    /** Run a change after the UNDO message goes away (4 s), unless UNDO is tapped. */
    private fun later(us: List<PUser>, text: String, job: (PUser) -> Unit) {
        snack.show(text, onUndo = { }, onCommit = {
            pool.execute {
                var err: String? = null
                for (u in us) try { job(u) } catch (e: Net.Msg) { err = e.message } catch (e: Api.TwoFa) { err = getString(R.string.open_once) } catch (e: Exception) { err = getString(R.string.offline) }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show() else buzz()
                    load(true)
                }
            }
        })
    }

    private fun toggle(u: PUser) { Api.json(u.s, "api/user/toggle", JSONObject().put("name", u.name).put("reason", "")) }

    private fun setBulk(on: Boolean) {
        bulk = on
        picked.clear()
        drawBulk()
        ad.notifyDataSetChanged()
    }

    private fun drawBulk() {
        bulkBar.removeAllViews()
        bulkBar.visibility = if (bulk) View.VISIBLE else View.GONE
        if (!bulk) return
        val n = label(getString(R.string.n_selected, picked.size), 13f, C.text, true)
        n.setOnClickListener {
            val vis = rows.mapNotNull { it.u }.map { key(it) }
            if (picked.containsAll(vis)) picked.clear() else picked.addAll(vis)
            drawBulk(); ad.notifyDataSetChanged()
        }
        bulkBar.addView(n, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun b(t: String, col: Int, go: (List<PUser>) -> Unit) {
            val x = label(t, 13f, col, true)
            x.background = box(C.card, dp(10).toFloat(), C.line, 1)
            x.setPadding(dp(10), dp(7), dp(10), dp(7))
            x.setOnClickListener {
                val us = all.filter { key(it) in picked }
                if (us.isNotEmpty()) { go(us); setBulk(false) }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(5)
            bulkBar.addView(x, lp)
        }
        b("+30d", C.accent) { us -> later(us, getString(R.string.bulk_30, us.size)) { edit(it, 30, 0.0, true) } }
        b("+10GB", C.purple) { us -> later(us, getString(R.string.bulk_10, us.size)) { if (it.lim > 0) edit(it, 0, 10.0, true) } }
        b("⏸", C.amber) { us -> later(us, getString(R.string.bulk_off, us.size)) { if (!it.disabled) toggle(it) } }
        val x = label("✕", 16f, C.muted)
        x.setPadding(dp(10), dp(4), dp(6), dp(4))
        x.setOnClickListener { setBulk(false) }
        bulkBar.addView(x)
    }

    // ---- sort and recent search ----
    private fun sorted(l: List<PUser>) = when (sort) {
        "exp" -> l.sortedBy { it.endTs ?: Long.MAX_VALUE }
        "data" -> l.sortedByDescending { it.used }
        "online" -> l.sortedWith(compareByDescending<PUser> { it.on }.thenByDescending { it.seen })
        else -> l.sortedBy { it.name.lowercase() }
    }

    private fun pickSort() {
        val o = listOf("name" to R.string.sort_name, "exp" to R.string.sort_exp, "data" to R.string.sort_data, "online" to R.string.sort_online)
        sheet("⇅ " + getString(R.string.sort_by), "", o.map { (k, t) -> SheetItem(if (k == sort) "●" else "○", getString(t), if (k == sort) C.accent else C.text) {
            sort = k
            getSharedPreferences("rexui", MODE_PRIVATE).edit().putString("sort", k).apply()
            if (filter != "all") { filter = "all"; drawChips() }
            apply()
        } })
    }

    private fun recent(): List<String> = (getSharedPreferences("rexui", MODE_PRIVATE).getString("recent", "") ?: "").split("\n").filter { it.isNotEmpty() }

    private fun remember(t: String) {
        if (t.length < 2) return
        val l = (listOf(t) + recent().filter { it != t }).take(5)
        getSharedPreferences("rexui", MODE_PRIVATE).edit().putString("recent", l.joinToString("\n")).apply()
    }

    private fun drawRecent() {
        recentRow.removeAllViews()
        val l = recent()
        recentRow.visibility = if (q.isEmpty() && l.isNotEmpty()) View.VISIBLE else View.GONE
        if (q.isNotEmpty()) return
        recentRow.addView(label("🕘", 13f, C.muted))
        for (t in l) {
            val c = chip(t, false)
            c.setOnClickListener { search.setText(t); search.setSelection(t.length) }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(6)
            recentRow.addView(c, lp)
        }
        val x = label("✕", 14f, C.muted)
        x.setPadding(dp(10), dp(4), dp(10), dp(4))
        x.setOnClickListener { getSharedPreferences("rexui", MODE_PRIVATE).edit().remove("recent").apply(); drawRecent() }
        recentRow.addView(x)
    }

    // ---- rows ----
    private fun status(u: PUser): Pair<String, Int> = when {
        u.disabled -> getString(R.string.f_disabled) to C.muted
        u.st == "expired" || (u.days != null && u.days < 0) -> getString(R.string.expired) to C.red
        u.st == "limit" -> getString(R.string.no_data_left) to C.red
        u.on > 0 -> getString(R.string.online) to C.green
        u.expiring -> getString(R.string.expiring) to C.amber
        else -> getString(R.string.offline_user) to C.muted
    }

    private fun daysText(u: PUser): Pair<String, Int> = when {
        u.trial && u.expts > 0 -> getString(R.string.hours_left, maxOf(0, ((u.expts - System.currentTimeMillis() / 1000.0) / 3600).toInt())) to C.amber
        u.fdays > 0 -> getString(R.string.first_use, u.fdays) to C.muted
        u.days == null -> getString(R.string.never_exp) to C.muted
        u.days < 0 -> getString(R.string.expired) to C.red
        u.days <= 7 && u.endTs != null -> leftText(u.endTs!!) to (if (u.endTs!! - System.currentTimeMillis() / 1000 < 86400) C.red else C.amber)
        else -> getString(R.string.days_left, u.days) to C.muted
    }

    inner class Ad : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val c = this@UsersActivity
            val row = rows[position]
            val u = row.u
            if (u == null) {
                val h = LinearLayout(c)
                h.orientation = LinearLayout.HORIZONTAL
                h.gravity = Gravity.CENTER_VERTICAL
                h.setPadding(dp(4), dp(8), dp(4), 0)
                h.addView(label(Net.flag(row.s.cc) + "  " + row.s.name, 14f, C.text, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                h.addView(pill("● " + row.on + "/" + row.n, if (row.on > 0) C.green else C.muted))
                h.addView(label("  " + (if (row.s.id in closed) "▸" else "▾"), 14f, C.muted))
                return h
            }
            val card = LinearLayout(c)
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            val sel = bulk && key(u) in picked
            card.background = press(if (sel) C.sel else C.card, dp(16).toFloat(), if (sel) C.accent else C.line, 1)
            card.setPadding(dp(12), dp(10), dp(4), dp(10))
            if (bulk) {
                val cb = label(if (sel) "☑" else "☐", 20f, if (sel) C.accent else C.muted)
                cb.setPadding(0, 0, dp(10), 0)
                card.addView(cb)
            }
            val av = avatar(u.name, if (u.disabled) C.card2 else PAL[Math.floorMod(u.name.hashCode(), PAL.size)], 38)
            card.addView(av)
            val col = LinearLayout(c)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(12), 0, dp(6), 0)
            val top = LinearLayout(c)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            val n = label(u.name, 15f, if (u.disabled) C.muted else C.text, true)
            n.maxLines = 1
            top.addView(n, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (u.trial) { val t = pill(getString(R.string.trial), C.amber); top.addView(t); (t.layoutParams as? LinearLayout.LayoutParams)?.marginEnd = dp(4) }
            val (stt, stc) = status(u)
            top.addView(pill("● $stt", stc))
            col.addView(top)
            val (dt, dc) = daysText(u)
            val l2 = LinearLayout(c)
            l2.orientation = LinearLayout.HORIZONTAL
            l2.gravity = Gravity.CENTER_VERTICAL
            l2.setPadding(0, dp(3), 0, 0)
            val seen = if (u.on == 0 && u.seen > 0) "  ·  " + getString(R.string.seen_ago, ago(u.seen)) else ""
            val sk = label((if (srv == null) "" else u.s.name + "  ·  ") + PUser.kindName(u.kind) + seen, 12f, C.muted)
            sk.maxLines = 1
            l2.addView(sk, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            l2.addView(label(dt, 12f, dc, dc != C.muted))
            col.addView(l2)
            val l3 = LinearLayout(c)
            l3.orientation = LinearLayout.HORIZONTAL
            l3.gravity = Gravity.CENTER_VERTICAL
            l3.setPadding(0, dp(6), 0, 0)
            if (u.lim > 0) {
                l3.addView(pbar(u.usedPart, barColor(u.usedPart)), LinearLayout.LayoutParams(0, dp(5), 1f))
                val pt = label("  " + gb(u.used) + "/" + fmtLim(u.lim) + " GB · " + (u.usedPart * 100).toInt() + "%", 11f, C.muted)
                l3.addView(pt)
            } else {
                l3.addView(pbar(0.0, C.accent), LinearLayout.LayoutParams(0, dp(5), 1f))
                l3.addView(label("  " + gb(u.used) + " GB · ∞", 11f, C.muted))
            }
            col.addView(l3)
            if (u.on > 0) {
                val sp = label("↓ " + speed(u.down) + "   ↑ " + speed(u.up) + "   ·   " + getString(R.string.today) + " " + size(u.today), 11f, C.green)
                sp.setPadding(0, dp(4), 0, 0)
                col.addView(sp)
            }
            card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (!bulk) {
                val more = label("⋮", 20f, C.muted)
                more.gravity = Gravity.CENTER
                more.setOnClickListener { quick(more, u) }
                card.addView(more, LinearLayout.LayoutParams(dp(34), dp(44)))
            }
            return card
        }
    }

    private fun fmtLim(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()
}
