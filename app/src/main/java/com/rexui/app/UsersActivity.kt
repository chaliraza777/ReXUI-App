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
import org.json.JSONArray
import org.json.JSONObject

/** Users of all servers in one list: search, filters, renew, +GB, enable / disable, delete, share. */
class UsersActivity : Base() {
    private val pool = newPool(12)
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
        search.background = box(C.card, dp(16).toFloat(), C.line, 1)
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
        lv.dividerHeight = 0
        lv.setPadding(0, dp(4), 0, dp(90))
        lv.clipToPadding = false
        lv.setSelector(android.R.color.transparent)
        lv.setOnItemClickListener { _, v, i, _ ->
            val r = rows.getOrNull(i) ?: return@setOnItemClickListener
            val u = (v.tag as? UserRow)?.now ?: r.u   // the user written on the row that was touched
            if (u == null) { if (!closed.remove(r.s.id)) closed.add(r.s.id); apply() }
            else if (bulk) { if (!picked.remove(key(u))) picked.add(key(u)); drawBulk(); ad.notifyDataSetChanged() }
            else { remember(q); startActivity(Intent(this, UserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) }
        }
        lv.setOnItemLongClickListener { _, v, i, _ -> ((v.tag as? UserRow)?.now ?: rows.getOrNull(i)?.u)?.let { actions(it) }; true }
        lv.isVerticalScrollBarEnabled = false   // it was drawn over the cards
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
    override fun onResume() { super.onResume(); turns.back(); Lock.check(this) { load(all.isNotEmpty()) } }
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
        override fun run() { if (menu == null) load(true, true); live.postDelayed(this, 3000) }
    }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick); snack.flush(); menu?.dismiss(); menu = null }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 3000) }

    /** what one server answered last: its list as sent (the same object while nothing changed), the users made from it, and a note */
    private class Got(val raw: JSONArray?, val sig: String, val day: java.time.LocalDate, val users: List<PUser>, val note: String, val silent: Boolean = false)
    private val data = HashMap<String, Got>()
    private val turns = Turns()
    private var srvSig = ""
    private var drawnAt = 0L

    /** Every server on its own: its users are shown as soon as it answers, a slow or dead one does not hold the others. */
    private fun load(quiet: Boolean = false, live: Boolean = false) {
        servers = Store.load(this)
        val sig = servers.joinToString("\n") { it.sig }
        if (sig != srvSig) {
            srvSig = sig
            data.keys.retainAll(servers.map { it.id }.toSet())
            drawChips(); collect()
        }
        if (servers.isEmpty()) { swipe.isRefreshing = false; collect(); return }
        if (!quiet) swipe.isRefreshing = true
        for (s in servers) if (turns.start(s.id, live)) ask(s, data[s.id])
        // nothing new: only the "5 min ago" texts move on
        if (live && System.currentTimeMillis() - drawnAt > 30_000) { drawnAt = System.currentTimeMillis(); ad.notifyDataSetChanged() }
    }

    private fun ask(s: Server, old: Got?) {
        val visit = turns.visit
        pool.execute { answer(s, old, visit) }
    }

    private fun answer(s: Server, old: Got?, visit: Int) {
        // first look: the users of the last visit at once, the fresh ones a moment later
        if (old == null) Cache.load(this, s.id)?.first?.optJSONArray("users")?.let { a ->
            val g = try { Got(a, s.sig, java.time.LocalDate.now(), (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { PUser(s, it) }, "") } catch (e: Exception) { null }
            if (g != null) runOnUiThread { if (!isFinishing && !isDestroyed && data[s.id] == null && servers.any { it.id == s.id }) { data[s.id] = g; collect() } }
        }
        val day = java.time.LocalDate.now()
        val who = Net.flag(s.cc) + " " + s.name + ": "
        var ok = false; var miss = false
        val now = try {
            val st = stateOf(s, false)
            val ct = st.optLong("_cached", 0L)
            ok = ct == 0L; miss = !ok
            val note = if (ct > 0) who + getString(R.string.cached_note, ago(ct)) + " (" + st.optString("_why") + ")" else ""
            val a = st.optJSONArray("users")
            if (old != null && a != null && a === old.raw && old.sig == s.sig && old.day == day) (if (old.note == note) old else Got(a, s.sig, day, old.users, note, miss))
            else Got(a, s.sig, day, if (a == null) listOf() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { PUser(s, it) }, note, miss)
        } catch (e: Net.Msg) {
            Got(null, s.sig, day, listOf(), who + loadErr(e))
        } catch (e: Exception) {
            miss = e is java.io.IOException
            Got(null, s.sig, day, listOf(), who + loadErr(e) + (if (miss) " (" + why(e) + ")" else ""), miss)
        }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            val more = turns.done(s.id, ok, visit)
            if (miss && visit != turns.visit) return@runOnUiThread   // cut when the screen was left: says nothing
            val ended = swipe.isRefreshing && turns.idle() && !more && (!miss || turns.down(s.id))
            if (ended) swipe.isRefreshing = false
            if (servers.any { it.id == s.id }) {
                val was = data[s.id]
                // no answer yet is no news: keep what is shown and ask again
                if (miss && !turns.down(s.id)) { if (was == null && now.users.isNotEmpty()) { data[s.id] = Got(now.raw, now.sig, now.day, now.users, ""); collect() }; if (more) load(true); return@runOnUiThread }
                data[s.id] = now
                if (ended || was == null || now.users !== was.users && !(now.users.isEmpty() && was.users.isEmpty()) || now.note != was.note) collect()
            }
            if (more) load(true)
        }
    }

    private var finger = false
    private var held = false

    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> finger = true
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> lv.postDelayed({ finger = false; if (held) { held = false; if (!isDestroyed) collect() } }, 150)
        }
        return super.dispatchTouchEvent(e)
    }

    private fun collect() {
        // the list must not move under a finger: a tap could open the user next to it
        if (finger) { held = true; return }
        all = servers.flatMap { data[it.id]?.users ?: listOf() }
        val notes = netNotes(servers.mapNotNull { data[it.id]?.note?.ifEmpty { null } }, servers.count { data[it.id]?.silent == true }, servers.size)
        note.text = notes.joinToString("\n")
        note.visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
        apply()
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
        drawnAt = System.currentTimeMillis()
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
        val icons = mapOf("v2ray" to "◈", "ssh" to "⌁", "ovpn" to "◎", "hy2" to "⚡", "wg" to "◆", "dns" to "◉")   // drawn in Sym.kt
        sheet("⏱ " + getString(R.string.trial) + " · " + Net.flag(s.cc) + " " + s.name, "24 h · 2 GB", ks.map { k -> SheetItem(icons[k] ?: "•", PUser.kindName(k)) { if (PUser.hasX(k) && k != "dns") trialIbs(s, k) else trialMake(s, k, null) } })
    }

    /** A V2Ray trial: ask which inbounds it gets. With one inbound (or none) there is nothing to ask. */
    private fun trialIbs(s: Server, kind: String) {
        Toast.makeText(this, R.string.checking, Toast.LENGTH_SHORT).show()
        pool.execute {
            var list = listOf<Pair<String, String>>()
            val err = try { list = onInbounds(steady { Api.json(s, "api/state") }); null } catch (e: Throwable) { loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                else if (list.size < 2) trialMake(s, kind, list.map { it.first }.ifEmpty { null })
                else pickSheet("⏱ " + getString(R.string.trial) + " · " + Net.flag(s.cc) + " " + s.name, getString(R.string.trial_ibs), list, getString(R.string.trial_make)) { trialMake(s, kind, it) }
            }
        }
    }

    private fun trialMake(s: Server, kind: String, ids: List<String>?) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            var name = ""
            var err = try { name = trialAsk(s, kind, ids); null }
                catch (e: Throwable) { loadErr(e) }
            // the trial is there, but it may still have inbounds that were not picked: better none than the wrong one
            if (name.isNotEmpty() && ids != null) try { steady { setInbounds(s, name, ids) } } catch (e: Throwable) {
                err = loadErr(e)
                try { steady { Api.json(s, "api/user/del", JSONObject().put("name", name)) } } catch (x: Throwable) { }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (err != null || name.isEmpty()) Toast.makeText(this, err ?: getString(R.string.offline), Toast.LENGTH_LONG).show()
                else startActivity(Intent(this, ShareActivity::class.java).putExtra("server", s.id).putExtra("name", name).putExtra("new", true))
            }
        }
    }

    /** Ask for a trial. When the connection broke, look first if the panel made it already, so there are never two. */
    private fun trialAsk(s: Server, kind: String, ids: List<String>?): String {
        fun trials() = States.get(s).optJSONArray("users").let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }.filter { it.optBoolean("trial") && it.optString("kind") == kind }.map { it.optString("name") } }
        fun ask() = Api.json(s, "api/trial", JSONObject().put("kind", kind).also { if (ids != null) it.put("ibs", org.json.JSONArray(ids)) }).optString("name")
        val had = steady { trials() }.toSet()
        return try { ask() } catch (e: Net.PinError) { throw e } catch (e: java.io.IOException) {
            Thread.sleep(1500)
            steady { trials() }.firstOrNull { it !in had } ?: if (e is java.net.SocketTimeoutException) throw e else ask()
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
            SheetItem(if (u.disabled) "▶" else "⏸", getString(if (u.disabled) R.string.enable else R.string.disable)) { run(u, "api/user/toggle", JSONObject().put("name", u.name).put("reason", "").put("en", u.disabled)) },
            SheetItem("🗑", getString(R.string.delete), C.red) {
                AlertDialog.Builder(this).setMessage(getString(R.string.del_user_q, u.name))
                    .setPositiveButton(R.string.delete) { _, _ -> later(listOf(u), getString(R.string.done_del, u.name)) { Api.json(it.s, "api/user/del", JSONObject().put("name", it.name)) } }
                    .setNegativeButton(R.string.cancel, null).show()
            },
        ))
    }

    /** Add days and / or GB, keeping everything else of the user as it is. */
    private fun edit(u: PUser, days: Int, addGb: Double, now: Boolean = false) {
        if (now) renew(u.s, u.name, days, addGb) else work(u) { renew(u.s, u.name, days, addGb) }
    }

    private fun run(u: PUser, path: String, body: JSONObject) { work(u) { Api.json(u.s, path, body) } }

    private fun work(u: PUser, job: () -> Unit) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        Work.act(u.s.id) {
            val err = try { job(); null } catch (e: Exception) { loadErr(e) }
            runOnUiThread {
                if (gone(err)) return@runOnUiThread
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
            r.addView(sym(ic, 17, if (col == C.text) Hue.line(ic, col) else col), LinearLayout.LayoutParams(dp(24), dp(22)).also { it.marginEnd = dp(8) })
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
            // one queue per server; it goes on even when this screen is closed right after the tap
            for ((id, l) in us.groupBy { it.s.id }) Work.act(id) {
                var err: String? = null
                for (u in l) try { job(u) } catch (e: Exception) { err = u.name + ": " + loadErr(e) }
                runOnUiThread {
                    if (gone(err)) return@runOnUiThread
                    if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show() else buzz()
                    load(true)
                }
            }
        })
    }

    /** Screen closed? Then an error is still told, without touching the old screen. */
    private fun gone(err: String?): Boolean {
        if (!isFinishing && !isDestroyed) return false
        if (err != null) Toast.makeText(applicationContext, err, Toast.LENGTH_LONG).show()
        return true
    }

    private fun toggle(u: PUser) { Api.json(u.s, "api/user/toggle", JSONObject().put("name", u.name).put("reason", "").put("en", u.disabled)) }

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
            val x: View = if (hasSym(t)) sym(t, 18, col) else label(t, 13f, col, true)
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
        b("+10GB", C.accent) { us -> later(us, getString(R.string.bulk_10, us.size)) { if (it.lim > 0) edit(it, 0, 10.0, true) } }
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
        u.st == "expired" || (u.days != null && u.days < 0) || (u.trial && u.expts > 0 && u.expts <= System.currentTimeMillis() / 1000.0) -> getString(R.string.expired) to C.red
        u.st == "limit" -> getString(R.string.no_data_left) to C.red
        u.on > 0 -> getString(R.string.online) to C.green
        u.expiring -> getString(R.string.expiring) to C.amber
        else -> getString(R.string.offline_user) to C.muted
    }

    private fun daysText(u: PUser): Pair<String, Int> = when {
        u.trial && u.expts > 0 -> u.expts.toLong().let { leftText(it) to (if (it <= System.currentTimeMillis() / 1000) C.red else C.amber) }
        u.fdays > 0 -> getString(R.string.first_use, u.fdays) to C.muted
        u.days == null -> getString(R.string.never_exp) to C.muted
        u.days < 0 -> getString(R.string.expired) to C.red
        u.days <= 7 && u.endTs != null -> leftText(u.endTs!!) to (if (u.endTs!! - System.currentTimeMillis() / 1000 < 86400) C.red else C.amber)
        else -> getString(R.string.days_left, u.days) to C.muted
    }

    /** Server title row. Made once, then only its texts change. */
    private inner class HeadRow {
        val name = label("", 14f, C.text, true)
        val count = pill("", C.muted)
        val arrow = label("", 14f, C.muted)
        val view = LinearLayout(this@UsersActivity).also { h ->
            h.orientation = LinearLayout.HORIZONTAL
            h.gravity = Gravity.CENTER_VERTICAL
            h.setPadding(dp(4), dp(14), dp(4), dp(8))
            h.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            h.addView(count)
            h.addView(arrow)
            h.tag = this
        }
        private var pc = 0
        fun bind(r: Row) {
            name.put(Net.flag(r.s.cc) + "  " + r.s.name)
            count.put("● " + r.on + "/" + r.n)
            val c = if (r.on > 0) C.green else C.muted
            if (c != pc) { pc = c; tint(count, c) }
            arrow.put("  " + (if (r.s.id in closed) "▸" else "▾"))
        }
    }

    private fun tint(p: TextView, c: Int) {
        p.setTextColor(c)
        p.background = box((c and 0x00FFFFFF) or 0x24000000, dp(20).toFloat())
    }

    /** User row. Made once and used again while scrolling and on every live update. */
    private inner class UserRow {
        private val cb = label("☐", 20f, C.muted)
        private val av = UserBadge(this@UsersActivity)
        private val n = label("", 15f, C.text, true)
        private val kd = tagChip("", null)
        private val tr = pill(getString(R.string.trial), C.amber)
        private val st = label("", 12f, C.muted, true)
        private val dt = label("", 12f, C.muted)
        private val pt = label("", 12f, C.muted)
        private val sp = label("", 12f, C.muted, true)
        private val more = label("⋮", 20f, C.muted)
        private var u: PUser? = null
        private var look = -1
        private var kind = ""
        private var flow = ""
        private val card = LinearLayout(this@UsersActivity)
        val view: View get() = card
        val now: PUser? get() = u

        init {
            val c = this@UsersActivity
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.setPadding(dp(12), dp(11), dp(2), dp(11))
            cb.setPadding(0, 0, dp(10), 0)
            card.addView(cb)
            card.addView(av, LinearLayout.LayoutParams(dp(48), dp(48)))
            fun one(t: TextView) { t.maxLines = 1; t.ellipsize = android.text.TextUtils.TruncateAt.END }
            val col = LinearLayout(c)
            col.orientation = LinearLayout.VERTICAL
            col.setPadding(dp(12), 0, dp(8), 0)
            // the name gives way when there is no room, its tag stays whole
            val nr = LinearLayout(c)
            nr.gravity = Gravity.CENTER_VERTICAL
            one(n)
            nr.addView(n, LinearLayout.LayoutParams(wrap, wrap, 1f))
            nr.addView(kd, LinearLayout.LayoutParams(wrap, wrap).also { it.marginStart = dp(7) })
            col.addView(nr, LinearLayout.LayoutParams(wrap, wrap))
            for (t in listOf(sp, pt)) { one(t); col.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrap).also { it.topMargin = dp(2) }) }
            card.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
            val end = LinearLayout(c)
            end.orientation = LinearLayout.VERTICAL
            end.gravity = Gravity.END
            end.addView(st, LinearLayout.LayoutParams(wrap, wrap))
            end.addView(dt, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(4) })
            end.addView(tr, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(4) })
            card.addView(end)
            more.gravity = Gravity.CENTER
            more.setOnClickListener { u?.let { x -> quick(more, x) } }
            card.addView(more, LinearLayout.LayoutParams(dp(34), dp(44)))
            card.tag = this
        }

        private fun show(v: View, on: Boolean) { val x = if (on) View.VISIBLE else View.GONE; if (v.visibility != x) v.visibility = x }

        /** [first], [last]: where this row is in the card of its server. */
        fun bind(u: PUser, first: Boolean, last: Boolean) {
            this.u = u
            val s = bulk && key(u) in picked
            val k = (if (s) 1 else 0) + (if (first) 2 else 0) + (if (last) 4 else 0)
            if (look != k) {
                look = k
                card.background = slab(if (s) C.sel else C.card, first, last)
                cb.put(if (s) "☑" else "☐"); cb.setTextColor(if (s) C.accent else C.muted)
            }
            card.setPadding(dp(12), dp(10), dp(if (bulk) 14 else 2), dp(10))
            show(cb, bulk); show(more, !bulk); show(tr, u.trial)
            val kc = if (u.disabled) null else Hue.kind(u.kind)
            val kk = u.kind + u.disabled
            if (kind != kk) { kind = kk; kd.text = PUser.kindTag(u.kind); kd.dress(kc) }
            val p = (if (u.lim > 0) u.usedPart else 0.0).coerceIn(0.0, 1.0).toFloat()
            av.set(u.name.take(1).uppercase(), if (kc == null) 0xFF6E6E7A.toInt() else mix(kc.first, kc.second, 0.62f), p, barColor(p.toDouble(), kc?.first ?: C.muted))
            n.put(u.name); n.setTextColor(if (u.disabled) C.muted else C.text)
            val (stt, sc) = status(u)
            st.put("● $stt")
            st.setTextColor(sc)
            val (t, dc) = daysText(u)
            dt.put(t); dt.setTextColor(dc)
            dt.setTypeface(null, if (dc != C.muted) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            pt.put((if (u.lim > 0 && u.used >= GIB) gb(u.used) else data(u.used)) + (if (u.lim > 0) " / " + fmtLim(u.lim) + " GB · " + (u.usedPart * 100).toInt() + "%" else " · ∞") + (if (u.today > 0) "  ·  " + getString(R.string.today) + " " + size(u.today) else ""))
            val f = if (u.on > 0) speed(u.down) + "/" + speed(u.up) else if (u.seen > 0) getString(R.string.seen_ago, ago(u.seen)) else ""
            show(sp, f.isNotEmpty())
            if (f != flow) { flow = f; sp.text = if (u.on > 0) flows(u.down, u.up) else f; sp.setTypeface(null, if (u.on > 0) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL) }
        }
    }

    private inner class Ad : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position].u == null) 0 else 1
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            val u = row.u
            if (u == null) {
                val h = convertView?.tag as? HeadRow ?: HeadRow()
                h.bind(row)
                return h.view
            }
            val r = convertView?.tag as? UserRow ?: UserRow()
            r.bind(u, position == 0 || rows[position - 1].u == null, position == rows.size - 1 || rows[position + 1].u == null)
            return r.view
        }
    }

    private fun fmtLim(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()
}
