package com.rexui.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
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
class UsersActivity : AppCompatActivity() {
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
    private lateinit var empty: TextView
    private val ad = Ad()
    private var servers = listOf<Server>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.users_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        filter = intent.getStringExtra("filter") ?: "all"
        srv = intent.getStringExtra("server")

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(12), dp(10), dp(12), 0)

        val search = input(getString(R.string.search_users), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { q = s?.toString()?.trim()?.lowercase() ?: ""; apply() }
        })
        root.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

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
        lv.setPadding(0, dp(4), 0, dp(8))
        lv.clipToPadding = false
        lv.setSelector(android.R.color.transparent)
        lv.setOnItemClickListener { _, _, i, _ -> startActivity(Intent(this, UserActivity::class.java).putExtra("server", shown[i].s.id).putExtra("name", shown[i].name)) }
        lv.setOnItemLongClickListener { _, _, i, _ -> actions(shown[i]); true }
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(lv)
        swipe.setOnRefreshListener { load() }
        empty = label("", 14f, C.muted)
        empty.gravity = Gravity.CENTER
        empty.setPadding(dp(24), dp(40), dp(24), 0)
        val mid = FrameLayout(this)
        mid.addView(swipe)
        mid.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(mid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val add = button("+ " + getString(R.string.add_user), true)
        add.setOnClickListener {
            val i = Intent(this, AddUserActivity::class.java)
            if (srv != null) i.putExtra("server", srv)
            startActivity(i)
        }
        val trial = button("⏱ " + getString(R.string.trial), false)
        trial.setOnClickListener { trialStart() }
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(4), dp(4), dp(4), dp(14))
        val tl = LinearLayout.LayoutParams(0, dp(52), 1f)
        tl.marginEnd = dp(8)
        bar.addView(trial, tl)
        bar.addView(add, LinearLayout.LayoutParams(0, dp(52), 1.4f))
        root.addView(bar)
        setContentView(root)
        drawChips()
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { load() } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun drawChips() {
        chips.removeAllViews()
        val f = listOf("all" to R.string.f_all, "expiring" to R.string.f_expiring, "low" to R.string.f_low,
            "online" to R.string.online, "fast" to R.string.f_fast, "disabled" to R.string.f_disabled)
        for ((k, t) in f) {
            val c = chip(getString(t), filter == k)
            c.setOnClickListener { filter = k; drawChips(); apply() }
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
        val names = arrayOf(getString(R.string.all_servers)) + servers.map { Net.flag(it.cc) + " " + it.name }
        AlertDialog.Builder(this).setItems(names) { _, w ->
            srv = if (w == 0) null else servers[w - 1].id
            drawChips(); apply()
        }.show()
    }

    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { if (!swipe.isRefreshing) load(true); live.postDelayed(this, 3000) }
    }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick) }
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
                val a = Api.json(s, "api/state").optJSONArray("users")
                if (a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let { got.add(PUser(s, it)) }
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
            else -> l.sortedBy { it.name.lowercase() }
        }
        shown = l
        empty.text = if (swipe.isRefreshing) "" else getString(R.string.no_users)
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        ad.notifyDataSetChanged()
    }

    // ---- trial (the panel's own trial: 24 hours, 2 GB, deleted by itself at the end) ----
    private fun trialStart() {
        val list = Store.load(this)
        if (list.isEmpty()) return
        val one = list.firstOrNull { it.id == srv }
        if (one != null || list.size == 1) trialType(one ?: list[0])
        else AlertDialog.Builder(this).setTitle(R.string.server)
            .setItems(list.map { Net.flag(it.cc) + " " + it.name }.toTypedArray()) { _, w -> trialType(list[w]) }.show()
    }

    private fun trialType(s: Server) {
        val ks = PUser.KINDS
        AlertDialog.Builder(this).setTitle(getString(R.string.trial) + " · " + Net.flag(s.cc) + " " + s.name)
            .setItems(ks.map { PUser.kindName(it) }.toTypedArray()) { _, w ->
                Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
                pool.execute {
                    var name = ""
                    val err = try { name = Api.json(s, "api/trial", JSONObject().put("kind", ks[w])).optString("name"); null }
                        catch (e: Net.Msg) { e.message } catch (e: Exception) { getString(R.string.offline) }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        if (err != null || name.isEmpty()) Toast.makeText(this, err ?: getString(R.string.offline), Toast.LENGTH_LONG).show()
                        else startActivity(Intent(this, ShareActivity::class.java).putExtra("server", s.id).putExtra("name", name).putExtra("new", true))
                    }
                }
            }.show()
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
                    .setPositiveButton(R.string.delete) { _, _ -> run(u, "api/user/del", JSONObject().put("name", u.name)) }
                    .setNegativeButton(R.string.cancel, null).show()
            },
        ))
    }

    /** Add days and / or GB, keeping everything else of the user as it is. */
    private fun edit(u: PUser, days: Int, addGb: Double) {
        work(u) {
            val d = Api.json(u.s, "api/user/detail", JSONObject().put("name", u.name))
            val b = JSONObject().put("name", u.name).put("pw", "").put("expmode", "add").put("days", days)
                .put("lim", d.optDouble("lim", 0.0) + addGb).put("dev", d.optInt("dev")).put("rday", d.optInt("rday"))
                .put("sni", d.optString("sni")).put("host", d.optString("host"))
            Api.json(u.s, "api/user/edit", b)
        }
    }

    private fun run(u: PUser, path: String, body: JSONObject) { work(u) { Api.json(u.s, path, body) } }

    private fun work(u: PUser, job: () -> Unit) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            val err = try { job(); null } catch (e: Net.Msg) { e.message } catch (e: Api.TwoFa) { getString(R.string.open_once) } catch (e: Exception) { getString(R.string.offline) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, err ?: getString(R.string.done_ok), Toast.LENGTH_SHORT).show()
                load()
            }
        }
    }

    // ---- rows ----
    inner class Ad : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val u = shown[position]
            val c = this@UsersActivity
            val card = LinearLayout(c)
            card.orientation = LinearLayout.VERTICAL
            card.background = box(C.card, dp(14).toFloat(), C.line, 1)
            card.setPadding(dp(14), dp(10), dp(14), dp(10))

            val top = LinearLayout(c)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            val dot = View(c)
            dot.background = box(if (u.on > 0) C.green else C.line, dp(5).toFloat())
            top.addView(dot, LinearLayout.LayoutParams(dp(9), dp(9)))
            val n = label(u.name, 15f, if (u.disabled) C.muted else C.text, true)
            n.setPadding(dp(8), 0, dp(6), 0)
            n.maxLines = 1
            top.addView(n, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (u.trial) {
                val tg = label(getString(R.string.trial), 10f, C.amber)
                tg.background = box(C.card2, dp(8).toFloat(), C.amber, 1)
                tg.setPadding(dp(6), dp(1), dp(6), dp(1))
                val tl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                tl.marginEnd = dp(6)
                top.addView(tg, tl)
            }
            top.addView(label(Net.flag(u.s.cc) + " " + u.s.name, 12f, C.muted))
            card.addView(top)

            val (st, col) = when {
                u.disabled -> getString(R.string.f_disabled) to C.muted
                u.st == "expired" || (u.days != null && u.days < 0) -> getString(R.string.expired) to C.red
                u.st == "limit" -> getString(R.string.no_data_left) to C.red
                u.trial && u.expts > 0 -> getString(R.string.hours_left, maxOf(0, ((u.expts - System.currentTimeMillis() / 1000.0) / 3600).toInt())) to C.amber
                u.fdays > 0 -> getString(R.string.first_use, u.fdays) to C.muted
                u.days == null -> getString(R.string.never_exp) to C.muted
                u.days == 0 -> getString(R.string.ends_today) to C.amber
                else -> getString(R.string.days_left, u.days) to (if (u.days <= 3) C.amber else C.muted)
            }
            val dat = if (u.lim > 0) gb(u.used) + " / " + fmtLim(u.lim) + " GB" else gb(u.used) + " GB · " + getString(R.string.unlimited)
            val line = label("", 12f, C.muted)
            line.text = PUser.kindName(u.kind) + "  ·  " + dat + (if (u.on > 0) "  ·  " + getString(R.string.online) + " " + u.on else "")
            val stl = label(st, 12f, col)
            stl.setPadding(0, dp(6), 0, 0)
            card.addView(stl)
            card.addView(line)
            if (u.on > 0 || u.today > 0) {
                val lv2 = label((if (u.on > 0) "↓ " + speed(u.down) + "   ↑ " + speed(u.up) + "   ·   " else "") + getString(R.string.today) + " " + size(u.today), 12f, if (u.on > 0) C.green else C.muted)
                lv2.setPadding(0, dp(3), 0, 0)
                card.addView(lv2)
            }
            if (u.lim > 0) {
                val bar = LinearLayout(c)
                bar.background = box(C.card2, dp(3).toFloat())
                val fill = View(c)
                fill.background = box(if (u.usedPart >= 0.9) C.red else C.accent, dp(3).toFloat())
                val p = u.usedPart.coerceIn(0.0, 1.0).toFloat()
                bar.addView(fill, LinearLayout.LayoutParams(0, dp(5), p))
                bar.addView(View(c), LinearLayout.LayoutParams(0, dp(5), 1f - p))
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5))
                lp.topMargin = dp(6)
                card.addView(bar, lp)
            }
            return card
        }
    }

    private fun fmtLim(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()
}
