package com.rexui.app

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Make a user of any type on any server, then show what to send him. */
class AddUserActivity : Base() {
    private val pool = newPool(1)
    private var servers = listOf<Server>()
    private var srv: Server? = null
    private var kind = "v2ray"
    private var ibs = listOf<Pair<String, String>>()   // id, name
    private val picked = mutableSetOf<String>()
    private var ibLoading = false
    private var ibError = ""

    private lateinit var srvRow: FlowRow
    private lateinit var kindRow: FlowRow
    private lateinit var tplRow: FlowRow
    private lateinit var ibBox: LinearLayout
    private lateinit var ibAll: android.widget.FrameLayout
    private lateinit var ibRow: FlowRow
    private lateinit var ibNote: TextView
    private lateinit var name: android.widget.EditText
    private lateinit var pw: android.widget.EditText
    private lateinit var pwBox: LinearLayout
    private lateinit var pwHead: TextView
    private lateinit var days: android.widget.EditText
    private lateinit var gbs: android.widget.EditText
    private lateinit var dev: android.widget.EditText
    private lateinit var first: CheckBox
    private lateinit var slimWrap: LinearLayout
    private lateinit var slim: android.widget.EditText
    private var lastKind = ""
    private lateinit var msg: TextView
    private lateinit var make: android.widget.Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.add_user)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        servers = Store.load(this)
        srv = servers.firstOrNull { it.id == intent.getStringExtra("server") } ?: servers.firstOrNull()
        if (srv == null) { android.widget.Toast.makeText(this, R.string.empty_servers, android.widget.Toast.LENGTH_LONG).show(); finish(); return }

        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.setPadding(dp(16), dp(12), dp(16), dp(24))

        f.addView(head(R.string.server))
        srvRow = FlowRow(this); f.addView(srvRow)

        f.addView(head(R.string.user_type))
        kindRow = FlowRow(this); f.addView(kindRow)

        ibBox = LinearLayout(this)
        ibBox.orientation = LinearLayout.VERTICAL
        ibBox.addView(head(R.string.inbounds))
        ibAll = android.widget.FrameLayout(this); ibBox.addView(ibAll)
        ibRow = FlowRow(this); ibBox.addView(ibRow)
        ibNote = label("", 12f, C.muted); ibBox.addView(ibNote)
        f.addView(ibBox)

        f.addView(head(R.string.template))
        tplRow = FlowRow(this); f.addView(tplRow)

        f.addView(head(R.string.username))
        name = input("ali123", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        f.addView(name)

        pwBox = LinearLayout(this)
        pwBox.orientation = LinearLayout.VERTICAL
        pwHead = head(R.string.password)
        pwBox.addView(pwHead)
        val pr = LinearLayout(this)
        pr.orientation = LinearLayout.HORIZONTAL
        pw = input("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, randPw())
        pr.addView(pw, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val rnd = button("↻", false)
        rnd.setOnClickListener { pw.setText(randPw()) }
        val rlp = LinearLayout.LayoutParams(dp(52), dp(46))
        rlp.marginStart = dp(8)
        pr.addView(rnd, rlp)
        pwBox.addView(pr)
        f.addView(pwBox)

        val nums = LinearLayout(this)
        nums.orientation = LinearLayout.HORIZONTAL
        days = numBox(nums, R.string.days_0, "30")
        gbs = numBox(nums, R.string.gb_0, "")
        dev = numBox(nums, R.string.devices_0, "2")
        f.addView(nums)
        val sb = slimBox(0)
        slimWrap = sb.first; slim = sb.second
        f.addView(slimWrap)

        first = CheckBox(this)
        first.setText(R.string.start_first)
        first.setTextColor(C.text)
        first.setPadding(dp(4), dp(8), 0, dp(8))
        f.addView(first)

        msg = label("", 13f, C.red)
        msg.setPadding(0, dp(6), 0, dp(6))
        f.addView(msg)
        make = button(getString(R.string.make_user), true)
        make.setOnClickListener { submit() }
        f.addView(make, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))

        val sv = ScrollView(this)
        sv.addView(f)
        setContentView(sv)
        draw()
        loadIbs()
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun head(t: Int): TextView {
        val h = label(getString(t), 13f, C.muted)
        h.setPadding(dp(2), dp(14), 0, dp(6))
        return h
    }

    private fun numBox(row: LinearLayout, t: Int, v: String): android.widget.EditText {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(head(t))
        val e = input("∞", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, v)
        e.gravity = Gravity.CENTER
        col.addView(e)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginEnd = dp(6)
        row.addView(col, lp)
        return e
    }

    private fun randPw(): String {
        val a = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"
        val r = SecureRandom()
        return (1..10).map { a[r.nextInt(a.length)] }.joinToString("")
    }

    private fun draw() {
        srvRow.removeAllViews()
        for (s in servers) {
            val c = chip(Net.flag(s.cc) + " " + s.name, s.id == srv?.id)
            c.setOnClickListener { if (srv?.id != s.id || ibError.isNotEmpty()) { srv = s; draw(); loadIbs() } }
            srvRow.addView(c)
        }
        kindRow.removeAllViews()
        for (k in PUser.KINDS) {
            val c = chip(PUser.kindName(k), k == kind)
            c.setOnClickListener { kind = k; draw() }
            kindRow.addView(c)
        }
        tplRow.removeAllViews()
        for ((d, g) in listOf(30 to 50, 30 to 0, 7 to 10, 0 to 0)) {
            val t = (if (d == 0) getString(R.string.never_exp) else getString(R.string.n_days, d)) + " · " +
                (if (g == 0) getString(R.string.unlimited) else "$g GB")
            val c = chip(t, false)
            c.setOnClickListener { days.setText(limText(d.toDouble())); gbs.setText(limText(g.toDouble())) }
            tplRow.addView(c)
        }
        ibBox.visibility = if (PUser.hasX(kind)) View.VISIBLE else View.GONE
        pwBox.visibility = if (PUser.hasPw(kind)) View.VISIBLE else View.GONE
        dev.isEnabled = kind != "wg"
        if (kind != lastKind) {
            // WireGuard is always 1 device; every other type starts at 2
            if (kind == "wg") dev.setText("1") else if (lastKind == "wg" || lastKind.isEmpty()) dev.setText("2")
            lastKind = kind
        }
        slimWrap.visibility = if (slimKind(kind)) View.VISIBLE else View.GONE
        ibAll.removeAllViews()
        if (ibs.size > 1) ibAll.addView(pickAll(ibs.map { it.first }, picked) { draw() })
        ibRow.removeAllViews()
        for ((id, n) in ibs) {
            val c = chip((if (id in picked) "✓ " else "") + n, id in picked)
            c.setOnClickListener { if (id in picked) picked.remove(id) else picked.add(id); draw() }
            ibRow.addView(c)
        }
        ibNote.text = when {
            ibLoading -> getString(R.string.checking)
            ibError.isNotEmpty() -> ibError
            else -> ""
        }
        ibNote.visibility = if (ibNote.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun loadIbs() {
        val s = srv ?: return
        ibs = listOf(); picked.clear(); ibLoading = true; ibError = ""; draw()
        pool.execute {
            var list = listOf<Pair<String, String>>()
            var err = ""
            try {
                val a = steady { Api.json(s, "api/state") }.optJSONArray("ibs")
                val l = mutableListOf<Pair<String, String>>()
                if (a != null) for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    if (o.optBoolean("on", true)) l.add(o.optString("id") to o.optString("name"))
                }
                list = l
            } catch (e: Exception) { err = loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed || srv?.id != s.id) return@runOnUiThread
                ibs = list; picked.clear(); ibLoading = false
                if (list.size == 1) picked.add(list[0].first)   // like the panel: nothing is picked, unless there is no choice
                ibError = err; draw()
            }
        }
    }

    private fun submit() {
        val s = srv
        msg.text = ""
        if (s == null) { msg.text = getString(R.string.add_server); return }
        val n = name.text.toString().trim()
        if (!Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,31}").matches(n) || n.all { it.isDigit() }) { msg.text = getString(R.string.err_name); return }
        val p = pw.text.toString()
        if (PUser.hasPw(kind) && p.isEmpty()) { msg.text = getString(R.string.err_user); return }
        // without the list the panel would give him every inbound
        if (PUser.hasX(kind) && (ibLoading || ibError.isNotEmpty())) { msg.text = if (ibLoading) getString(R.string.checking) else ibError; if (!ibLoading) loadIbs(); return }
        if (PUser.hasX(kind) && ibs.isNotEmpty() && picked.isEmpty()) { msg.text = getString(R.string.err_ibs); return }
        val d = intOf(days.text); val g = numOf(gbs.text); val dv = intOf(dev.text)
        val sl = if (slimKind(kind)) intOf(slim.text) else 0
        if (d == null || g == null || dv == null || sl == null) { msg.text = getString(R.string.err_num); return }
        val b = JSONObject().put("name", n).put("kind", kind).put("pw", if (PUser.hasPw(kind)) p else "").put("days", d).put("lim", g).put("dev", dv)
            .put("rday", 0).put("first", first.isChecked && d > 0)
        if (slimKind(kind)) b.put("slim", sl)
        if (PUser.hasX(kind)) b.put("ibs", JSONArray(ibs.map { it.first }.filter { it in picked }))
        make.isEnabled = false
        make.setText(R.string.working)
        pool.execute {
            val err = try { Api.json(s, "api/user/add", b); null } catch (e: Net.PinError) { loadErr(e) } catch (e: java.io.IOException) {
                // the connection broke: was he made all the same?
                val there = try { Thread.sleep(1500); val a = steady { Api.json(s, "api/state") }.optJSONArray("users"); (0 until (a?.length() ?: 0)).any { a?.optJSONObject(it)?.optString("name") == n } } catch (x: Exception) { false }
                if (there) null else loadErr(e)
            } catch (e: Exception) { loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                make.isEnabled = true
                make.setText(R.string.make_user)
                if (err != null) { msg.text = err; return@runOnUiThread }
                Mood.show(Look.PARTY, 3200)
                startActivity(Intent(this, ShareActivity::class.java).putExtra("server", s.id).putExtra("name", n).putExtra("new", true))
                finish()
            }
        }
    }
}
