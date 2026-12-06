package com.rexui.app

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** One user: status, 30-day usage chart, connected IPs, and every action. */
class UserActivity : AppCompatActivity() {
    private val pool = Executors.newSingleThreadExecutor()
    private lateinit var s: Server
    private lateinit var uname: String
    private lateinit var pane: LinearLayout
    private var d: JSONObject? = null
    private var liveTv: TextView? = null
    private var uh = ""
    private val live = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            pool.execute {
                try {
                    val j = Api.json(s, "api/state" + (if (uh.isNotEmpty()) "?uh=$uh" else ""))
                    uh = j.optString("uh")
                    val a = j.optJSONArray("users")
                    if (a != null) for (i in 0 until a.length()) {
                        val o = a.optJSONObject(i) ?: continue
                        if (o.optString("name") != uname) continue
                        val u = PUser(s, o)
                        runOnUiThread { liveTv?.let { setLive(it, u.on, u.down, u.up, u.today, u.used) } }
                    }
                } catch (e: Exception) { }
            }
            live.postDelayed(this, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv0 = Store.get(this, intent.getStringExtra("server") ?: "")
        if (sv0 == null) { finish(); return }
        s = sv0
        uname = intent.getStringExtra("name") ?: ""
        title = uname
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(16), dp(12), dp(16), dp(24))
        val sv = ScrollView(this)
        sv.addView(pane)
        setContentView(sv)
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { load() } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onPause() { super.onPause(); live.removeCallbacks(tick) }
    override fun onPostResume() { super.onPostResume(); live.removeCallbacks(tick); live.postDelayed(tick, 1500) }

    private fun setLive(t: TextView, on: Int, down: Double, up: Double, today: Double, total: Double) {
        t.text = (if (on > 0) "● " + getString(R.string.online) + "   ↓ " + speed(down) + "   ↑ " + speed(up) + "\n" else "○ " + getString(R.string.offline_user) + "\n") +
            getString(R.string.today) + " " + size(today) + "   ·   " + getString(R.string.total) + " " + size(total)
        t.setTextColor(if (on > 0) C.green else C.muted)
    }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun load() {
        if (d == null) { pane.removeAllViews(); pane.addView(label(getString(R.string.checking), 14f, C.muted)) }
        pool.execute {
            val r = try { Api.json(s, "api/user/detail", JSONObject().put("name", uname)) } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (r == null) { pane.removeAllViews(); pane.addView(label(getString(R.string.offline), 14f, C.red)); return@runOnUiThread }
                d = r
                show(r)
            }
        }
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = box(C.card, dp(14).toFloat(), C.line, 1)
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10)
        pane.addView(c, lp)
        return c
    }

    private fun kv(c: LinearLayout, k: String, v: String, col: Int = C.text) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.setPadding(0, dp(4), 0, dp(4))
        r.addView(label(k, 13f, C.muted), LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT))
        val t = label(v, 14f, col)
        t.setTextIsSelectable(true)
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c.addView(r)
    }

    private fun show(d: JSONObject) {
        pane.removeAllViews()
        val kind = d.optString("kind", "both")
        val trial = d.optBoolean("trial")
        val st = d.optString("st")
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.addView(label(Net.flag(s.cc) + " " + s.name + "  ·  " + PUser.kindName(kind), 13f, C.muted), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (trial) head.addView(tag(getString(R.string.trial), C.amber))
        if (st == "disabled") head.addView(tag(getString(R.string.f_disabled), C.muted))
        pane.addView(head)

        // usage
        val c1 = card()
        val lim = d.optDouble("lim", 0.0)
        val used = d.optDouble("used", 0.0)
        c1.addView(label(gb(used) + " GB" + (if (lim > 0) " / " + fmt(lim) + " GB" else "  ·  " + getString(R.string.unlimited)), 20f, C.text, true))
        if (lim > 0) {
            val part = (used / (lim * GIB)).coerceIn(0.0, 1.0).toFloat()
            val bar = LinearLayout(this)
            bar.background = box(C.card2, dp(4).toFloat())
            val fill = View(this)
            fill.background = box(if (part >= 0.9f) C.red else C.accent, dp(4).toFloat())
            bar.addView(fill, LinearLayout.LayoutParams(0, dp(8), part))
            bar.addView(View(this), LinearLayout.LayoutParams(0, dp(8), 1f - part))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8))
            lp.topMargin = dp(8)
            c1.addView(bar, lp)
        }
        val lt = label("", 13f, C.muted)
        lt.setPadding(0, dp(10), 0, 0)
        c1.addView(lt)
        liveTv = lt
        val h0 = d.optJSONArray("hist")
        val td0 = h0?.optJSONArray(h0.length() - 1)?.let { it.optDouble(1) + it.optDouble(2) } ?: 0.0
        setLive(lt, (d.optJSONArray("ips")?.length() ?: 0) + (d.optJSONArray("sips")?.length() ?: 0) + d.optInt("ssh"), 0.0, 0.0, td0, used)
        val hist = d.optJSONArray("hist") ?: JSONArray()
        val vals = DoubleArray(hist.length()) { i -> hist.optJSONArray(i)?.let { it.optDouble(1) + it.optDouble(2) } ?: 0.0 }
        if (vals.isNotEmpty()) {
            val t = label(getString(R.string.usage_30) + "  ·  " + getString(R.string.today) + " " + gb(vals.last()) + " GB", 12f, C.muted)
            t.setPadding(0, dp(12), 0, dp(6))
            c1.addView(t)
            val ch = Bars(this)
            ch.values = vals
            c1.addView(ch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(90)))
        }

        // account
        val c2 = card()
        kv(c2, getString(R.string.expires), expText(d), if (st == "expired") C.red else C.text)
        kv(c2, getString(R.string.devices), d.optInt("dev").let { if (it == 0) getString(R.string.unlimited) else it.toString() })
        if (PUser.hasPw(kind)) kv(c2, getString(R.string.password), d.optString("pw"))
        if (PUser.hasX(kind) && d.optString("uuid").isNotEmpty()) kv(c2, "UUID", d.optString("uuid"))
        val ips = mutableListOf<String>()
        for (k in listOf("sips", "ips")) {
            val a = d.optJSONArray(k) ?: continue
            for (i in 0 until a.length()) {
                val ip: String = a.optJSONObject(i)?.optString("ip") ?: a.optString(i)
                if (ip.isNotEmpty() && ip !in ips) ips.add(ip)
            }
        }
        kv(c2, getString(R.string.connected), if (ips.isEmpty()) getString(R.string.none) else ips.joinToString("\n"), if (ips.isEmpty()) C.muted else C.green)
        if (d.optString("note").isNotEmpty()) kv(c2, getString(R.string.note), d.optString("note"))

        // actions
        btn(getString(R.string.share_qr), true) { startActivity(Intent(this, ShareActivity::class.java).putExtra("server", s.id).putExtra("name", uname)) }
        row2(getString(R.string.edit_user), { startActivity(Intent(this, EditUserActivity::class.java).putExtra("server", s.id).putExtra("name", uname)) },
            getString(R.string.add_30), { quickEdit(30, 0.0) })
        row2(getString(R.string.add_10gb), { quickEdit(0, 10.0) }, getString(R.string.kick), { act("api/user/kick", JSONObject().put("name", uname)) })
        row2(getString(R.string.reset_usage), { confirm(getString(R.string.reset_q, uname)) { act("api/user/reset", JSONObject().put("name", uname)) } },
            getString(if (st == "disabled") R.string.enable else R.string.disable), { act("api/user/toggle", JSONObject().put("name", uname).put("reason", "")) })
        val del = button(getString(R.string.delete), false)
        del.setTextColor(C.red)
        del.setOnClickListener { confirm(getString(R.string.del_user_q, uname)) { act("api/user/del", JSONObject().put("name", uname), true) } }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        lp.topMargin = dp(8)
        pane.addView(del, lp)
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

    private fun confirm(q: String, go: () -> Unit) {
        AlertDialog.Builder(this).setMessage(q).setPositiveButton(android.R.string.ok) { _, _ -> go() }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun quickEdit(days: Int, addGb: Double) {
        val x = d ?: return
        val b = JSONObject().put("name", uname).put("pw", "").put("expmode", "add").put("days", days)
            .put("lim", x.optDouble("lim", 0.0) + addGb).put("dev", x.optInt("dev")).put("rday", x.optInt("rday"))
            .put("sni", x.optString("sni")).put("host", x.optString("host"))
        act("api/user/edit", b)
    }

    private fun act(path: String, body: JSONObject, close: Boolean = false) {
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        pool.execute {
            val err = try { Api.json(s, path, body); null } catch (e: Net.Msg) { e.message } catch (e: Exception) { getString(R.string.offline) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, err ?: getString(R.string.done_ok), Toast.LENGTH_SHORT).show()
                if (err == null && close) finish() else load()
            }
        }
    }

    private fun fmt(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    private fun expText(d: JSONObject): String {
        val fd = d.optInt("fdays")
        val e = d.optString("exp", "never")
        val ts = d.optDouble("expts", 0.0)
        return when {
            fd > 0 -> getString(R.string.first_use, fd)
            ts > 0 && d.optBoolean("trial") -> {
                val h = ((ts - System.currentTimeMillis() / 1000.0) / 3600).toInt()
                if (h <= 0) getString(R.string.expired) else getString(R.string.hours_left, h)
            }
            e == "never" -> getString(R.string.never_exp)
            else -> e
        }
    }
}
