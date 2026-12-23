package com.rexui.app

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.util.Locale

/** All servers ranked by speed: ping, live traffic, last speed test, and a button to test them all. */
class SpeedActivity : Base() {
    private class Row(val s: Server) {
        var ping: Long? = null
        var rx = 0.0
        var tx = 0.0
        var down = 0.0
        var up = 0.0
        var tping = -1.0
        var t = 0L
        var testing = false
        var err = ""
        var off = false
        var phase = ""
        var live = 0.0
        var srv = ""
        /** the numbers of the test that runs now */
        var dl = 0.0
        var ul = 0.0
        val meter = MeterAt()
    }

    private val pool = newPool(12)
    private var rows = listOf<Row>()
    private lateinit var lv: ListView
    private lateinit var go: Button
    private val ad = Ad()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.speed_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        lv = ListView(this)
        lv.adapter = ad
        lv.divider = ColorDrawable(Color.TRANSPARENT)
        lv.dividerHeight = dp(8)
        lv.setPadding(dp(12), dp(12), dp(12), dp(8))
        lv.clipToPadding = false
        lv.setSelector(android.R.color.transparent)
        lv.setOnItemClickListener { _, _, i, _ ->
            // a card asks first: a test uses real data of the server
            sorted().getOrNull(i)?.takeIf { !it.testing }?.let { r ->
                androidx.appcompat.app.AlertDialog.Builder(this).setTitle(getString(R.string.speed_test) + " · " + r.s.name).setMessage(R.string.speed_data)
                    .setPositiveButton(R.string.speed_test) { _, _ -> test(listOf(r)) }.setNegativeButton(R.string.cancel, null).show()
            }
        }
        root.addView(lv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        go = button(getString(R.string.test_all), true)
        go.setOnClickListener { test(rows) }
        val info = label(getString(R.string.speed_data), 12f, C.muted)
        info.gravity = Gravity.CENTER
        info.setPadding(dp(24), dp(4), dp(24), dp(6))
        root.addView(info)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
        lp.setMargins(dp(16), dp(4), dp(16), dp(16))
        root.addView(go, lp)
        setContentView(root)
        val one = intent.getStringExtra("id")
        rows = Store.load(this).filter { one == null || it.id == one }.map { Row(it) }
        if (one != null) rows.firstOrNull()?.let { title = Net.flag(it.s.cc) + " " + it.s.name; go.text = getString(R.string.speed_test) }
        for (r in rows) refresh(r)
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    /** Fastest first: by the last test's download, then by ping; offline at the end. */
    private fun sorted() = rows.sortedWith(compareBy<Row> { it.off }.thenByDescending { it.down }.thenBy { it.ping ?: 99999L })

    /** One result of the panel's Speedtest by Ookla (Mbps). */
    private fun take(r: Row, x: JSONObject?) {
        if (x == null || !x.has("t")) return
        r.t = x.optLong("t")
        r.err = ""
        r.down = x.optDouble("down", 0.0).let { if (it.isNaN()) 0.0 else it }
        r.up = x.optDouble("up", 0.0).let { if (it.isNaN()) 0.0 else it }
        r.tping = if (x.isNull("ping")) -1.0 else x.optDouble("ping", -1.0)
        r.meter.goal = r.down
        r.srv = listOf(x.optString("sname"), x.optString("sloc")).filter { it.isNotEmpty() }.joinToString(", ")
    }

    private fun refresh(r: Row) {
        pool.execute {
            val p = try { Net.ping(r.s.url, r.s.pin) } catch (e: Throwable) { null }
            val j = try { Api.json(r.s, "api/state") } catch (e: Exception) { null }
            val h = try { Api.json(r.s, "api/st-status", JSONObject()).optJSONArray("hist")?.optJSONObject(0) } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                r.ping = p
                r.off = p == null && j == null
                if (j != null) { r.rx = j.optDouble("rx", 0.0); r.tx = j.optDouble("tx", 0.0) }
                take(r, h)
                ad.notifyDataSetChanged()
            }
        }
    }

    private fun test(list: List<Row>) {
        for (r in list) {
            if (r.testing) continue
            r.testing = true
            r.phase = ""; r.live = 0.0; r.dl = 0.0; r.ul = 0.0; r.meter.goal = 0.0
            pool.execute {
                try {
                    try { Api.json(r.s, "api/st-run", JSONObject()) } catch (e: Net.Msg) { if (e.message?.contains("already") != true) throw e }
                    for (i in 0 until 280) {
                        Thread.sleep(800)
                        val now = steady { Api.json(r.s, "api/st-status", JSONObject()) }.optJSONObject("now") ?: continue
                        if (now.optInt("run") == 1) {
                            val ph = now.optString("phase"); val lv = now.optDouble("live", 0.0); val sn = now.optString("sname")
                            runOnUiThread { r.phase = ph; r.live = lv; if (ph == "download") r.dl = lv; if (ph == "upload") r.ul = lv; r.meter.goal = if (ph == "download" || ph == "upload") lv else 0.0; if (sn.isNotEmpty()) r.srv = sn; ad.notifyDataSetChanged() }
                            continue
                        }
                        val res = now.optJSONObject("res")
                        val er = now.optString("err")
                        runOnUiThread { if (res != null) take(r, res) else { r.err = er.ifEmpty { getString(R.string.offline) }; r.meter.goal = 0.0 } }
                        break
                    }
                } catch (e: Net.Msg) { runOnUiThread { r.err = e.message ?: "" } } catch (e: Throwable) { runOnUiThread { if (!isFinishing && !isDestroyed) r.err = getString(R.string.offline) } }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    r.testing = false
                    ad.notifyDataSetChanged()
                }
            }
        }
        ad.notifyDataSetChanged()
    }

    private fun mbps(v: Double) = String.format(Locale.US, if (v < 10) "%.1f" else "%.0f", v)

    private fun ago(t: Long): String {
        val m = ((System.currentTimeMillis() / 1000 - t) / 60).toInt()
        return when {
            m < 1 -> getString(R.string.just_now)
            m < 60 -> getString(R.string.ago_m, m)
            m < 1440 -> getString(R.string.ago_h, m / 60)
            else -> getString(R.string.ago_d, m / 1440)
        }
    }

    inner class Ad : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int): Any = sorted()[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val r = sorted()[position]
            val c = this@SpeedActivity
            val card = LinearLayout(c)
            card.orientation = LinearLayout.VERTICAL
            // a place only among several servers, and only for a tested one
            val many = rows.size > 1; val place = if (many && r.down > 0) position else -1
            card.background = box(C.card, dp(20).toFloat(), if (place == 0) C.green else C.line, if (place == 0) 2 else 1)
            card.setPadding(dp(14), dp(12), dp(14), dp(12))

            val top = LinearLayout(c)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            val rank = label(if (place >= 0) "#" + (place + 1) else "–", 14f, if (place in 0..2) 0xFF111111.toInt() else C.muted, true)
            rank.gravity = Gravity.CENTER
            rank.background = box(when (place) { 0 -> 0xFFF0B44C.toInt(); 1 -> 0xFFB8C0CC.toInt(); 2 -> 0xFFC98B5B.toInt(); else -> C.card2 }, dp(10).toFloat())
            if (many) top.addView(rank, LinearLayout.LayoutParams(dp(40), dp(32)))
            val nm = label(Net.flag(r.s.cc) + "  " + r.s.name, 16f, C.text, true)
            nm.setPadding(if (many) dp(10) else 0, 0, dp(6), 0)
            top.addView(nm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val pg = r.ping
            top.addView(label(if (r.off) getString(R.string.offline) else if (pg == null) "…" else "$pg ms", 13f,
                if (r.off) C.red else if (pg != null && pg < 150) C.green else if (pg != null && pg < 300) C.amber else C.muted))
            card.addView(top)

            val upl = r.testing && r.phase == "upload"
            val has = r.t > 0 && r.err.isEmpty()
            val dl = if (r.testing) (if (r.dl > 0) mbps(r.dl) else "–") else if (has) mbps(r.down) else "–"
            val ul = if (r.testing) (if (r.ul > 0) mbps(r.ul) else "–") else if (has) mbps(r.up) else "–"
            val pn = if (has && !r.testing && r.tping >= 0) String.format(Locale.US, if (r.tping < 10) "%.1f" else "%.0f", r.tping) else "–"
            val big = LinearLayout(c)
            big.orientation = LinearLayout.HORIZONTAL
            big.gravity = Gravity.CENTER_VERTICAL
            big.setPadding(0, dp(10), 0, 0)
            if (rows.size == 1) {
                // one server: a big meter, the numbers below it
                val way = if (upl) "↑ " + getString(R.string.upload_s) else "↓ " + getString(R.string.download_s)
                card.addView(Meter(c, r.meter, "Mbps  $way"), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(184)).also { it.topMargin = dp(8) })
                fun cell(k: String, v: String, unit: String, kc: Int) {
                    val m = LinearLayout(c)
                    m.orientation = LinearLayout.VERTICAL
                    m.gravity = Gravity.CENTER_HORIZONTAL
                    m.background = box(C.card2, dp(10).toFloat())
                    m.setPadding(dp(4), dp(8), dp(4), dp(8))
                    for (t in listOf(label(v, 20f, C.text, true), label(unit, 11f, C.muted), label(k, 12f, kc, kc != C.muted))) m.addView(t, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    big.addView(m, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.setMargins(dp(3), 0, dp(3), 0) })
                }
                cell("↓ " + getString(R.string.download_s), dl, "Mbps", C.down)
                cell("↑ " + getString(R.string.upload_s), ul, "Mbps", C.up)
                cell(getString(R.string.ping), pn, "ms", C.muted)
            } else {
                // all servers: a small meter with the numbers beside it
                big.addView(Meter(c, r.meter, if (upl) "Mbps ↑" else "Mbps ↓", true), LinearLayout.LayoutParams(dp(124), dp(98)))
                val col = LinearLayout(c)
                col.orientation = LinearLayout.VERTICAL
                fun line(k: String, v: String, unit: String, kc: Int) {
                    val w = LinearLayout(c)
                    w.orientation = LinearLayout.HORIZONTAL
                    w.gravity = Gravity.CENTER_VERTICAL
                    w.background = box(C.card2, dp(9).toFloat())
                    w.setPadding(dp(10), dp(5), dp(10), dp(5))
                    val n = label(k, 12f, kc)
                    n.maxLines = 1
                    w.addView(n, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    w.addView(label(v, 15f, C.text, true))
                    w.addView(label(" $unit", 11f, C.muted))
                    col.addView(w, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { if (col.childCount > 0) it.topMargin = dp(4) })
                }
                line("↓ " + getString(R.string.download_s), dl, "Mbps", C.down)
                line("↑ " + getString(R.string.upload_s), ul, "Mbps", C.accent)
                line(getString(R.string.ping), pn, "ms", C.muted)
                big.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.marginStart = dp(12) })
            }
            card.addView(big)

            val st: TextView = when {
                r.testing -> label("⏳ " + when (r.phase) {
                    "ping" -> getString(R.string.ping) + "  " + r.live.toInt() + " ms"
                    "download" -> "↓ " + getString(R.string.download_s) + "  " + mbps(r.live) + " Mbps"
                    "upload" -> "↑ " + getString(R.string.upload_s) + "  " + mbps(r.live) + " Mbps"
                    else -> getString(R.string.testing)
                } + (if (r.srv.isNotEmpty()) "   ·   " + r.srv else ""), 12f, C.amber)
                r.err.isNotEmpty() -> label(r.err, 12f, C.red)
                r.t > 0 -> label("Speedtest by Ookla" + (if (r.srv.isNotEmpty()) " · " + r.srv else "") + "\n" + getString(R.string.last_test) + ": " + ago(r.t) + "   ·   " + getString(R.string.now_speed) + " ↓ " + speed(r.rx) + "  ↑ " + speed(r.tx), 12f, C.muted)
                else -> label(getString(R.string.never_tested) + "   ·   " + getString(R.string.now_speed) + " ↓ " + speed(r.rx) + "  ↑ " + speed(r.tx), 12f, C.muted)
            }
            st.setPadding(dp(2), dp(10), 0, 0)
            card.addView(st)
            return card
        }
    }
}
