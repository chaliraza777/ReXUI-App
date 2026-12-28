package com.rexui.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject

/** Inbounds of one server: list, on / off, edit, clone, order, delete, and + for a new one. */
class InboundsActivity : Base() {
    private val pool = newPool(2)
    private lateinit var s: Server
    private lateinit var pane: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private var list = listOf<JSONObject>()
    private var err = ""
    private var loaded = false
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv0 = Store.get(this, intent.getStringExtra("server") ?: "")
        if (sv0 == null) { finish(); return }
        s = sv0
        title = getString(R.string.inbounds) + "  ·  " + Net.flag(s.cc) + " " + s.name
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(12), dp(8), dp(12), dp(96))
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(pane)
        swipe = SwipeRefreshLayout(this)
        swipe.setColorSchemeColors(C.accent)
        swipe.setProgressBackgroundColorSchemeColor(C.card2)
        swipe.addView(sv)
        swipe.setOnRefreshListener { load() }
        val frame = FrameLayout(this)
        frame.addView(swipe, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val f = sym("＋", 26, Color.WHITE)
        f.background = solid(C.accent, 20)
        f.lift(C.fill, 8)
        f.contentDescription = getString(R.string.ib_add)
        f.setOnClickListener { form(null, false) }
        val lp = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM or Gravity.END)
        lp.setMargins(0, 0, dp(18), dp(22))
        frame.addView(f, lp)
        setContentView(frame)
        draw()
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { load() } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun form(id: String?, clone: Boolean) {
        val i = Intent(this, InboundEditActivity::class.java).putExtra("server", s.id).putExtra("clone", clone)
        if (id != null) i.putExtra("id", id)
        startActivity(i)
    }

    private var asked = 0
    private fun load() {
        swipe.isRefreshing = true
        val my = ++asked
        pool.execute {
            var l: List<JSONObject>? = null
            val e = try {
                val a = steady { Api.json(s, "api/inbound/list", JSONObject()) }.optJSONArray("ibs")
                l = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
                ""
            } catch (x: Exception) { loadErr(x) }
            runOnUiThread {
                if (isFinishing || isDestroyed || my != asked) return@runOnUiThread   // a newer question is out: its answer counts
                swipe.isRefreshing = false
                err = e
                l?.let { list = it; loaded = true }
                draw()
            }
        }
    }

    private fun draw() {
        pane.removeAllViews()
        if (err.isNotEmpty()) pane.addView(label("⚠  $err", 13f, C.amber, true).also { it.setPadding(dp(4), dp(6), dp(4), dp(6)) })
        if (!loaded) { if (err.isEmpty()) pane.addView(label(getString(R.string.checking), 14f, C.muted).also { it.setPadding(dp(4), dp(10), 0, 0) }); return }
        if (list.isEmpty()) {
            pane.addView(emptyBox("🔗", getString(R.string.ib_none)))
            return
        }
        val top = LinearLayout(this)
        val on = list.count { it.optBoolean("on") }
        for ((v, k, c) in listOf(Triple(list.size, R.string.inbounds, C.accent), Triple(on, R.string.ib_on, C.green), Triple(list.size - on, R.string.ib_off, C.muted))) {
            val t = LinearLayout(this)
            t.orientation = LinearLayout.VERTICAL
            t.background = box(C.card, dp(16).toFloat(), C.line, 1)
            t.setPadding(dp(14), dp(10), dp(14), dp(10))
            t.addView(label(v.toString(), 18f, c, true))
            t.addView(label(getString(k), 12f, C.muted).also { it.maxLines = 1 })
            top.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.setMargins(dp(3), 0, dp(3), dp(4)) })
        }
        pane.addView(top)
        list.forEachIndexed { i, x -> pane.addView(row(i, x), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(8) }) }
    }

    /** Why an inbound does not work, "" = nothing wrong is known. */
    private fun trouble(x: JSONObject): Pair<String, Int> {
        if (!x.optBoolean("on")) return "" to 0
        x.optString("warn").takeIf { it.isNotEmpty() }?.let { return it to C.amber }
        val h = x.optJSONObject("hl") ?: return "" to 0
        if (h.optString("st") != "down") return "" to 0
        return getString(when (h.optString("why")) { "xray" -> R.string.ib_down_xray; "firewall" -> R.string.ib_down_fw; "cert" -> R.string.ib_down_cert; else -> R.string.ib_down_net }, x.optInt("port")) to C.red
    }

    private fun row(i: Int, x: JSONObject): View {
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val on = x.optBoolean("on")
        val (bad, badCol) = trouble(x)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = press(C.card, dp(20).toFloat(), C.line, 1)
        card.setPadding(dp(12), dp(12), dp(12), dp(12))
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        val p = label(x.optInt("port").toString(), 14f, if (on) Color.WHITE else C.muted, true)
        p.gravity = Gravity.CENTER
        p.maxLines = 1
        p.minWidth = dp(56)
        p.setPadding(dp(6), 0, dp(6), 0)
        p.background = if (on) solid(Hue.proto(x.optString("proto")), 14) else box(C.card2, dp(14).toFloat())
        r.addView(p, LinearLayout.LayoutParams(wrap, dp(44)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, dp(8), 0)
        val n = label("", 15f, if (on) C.text else C.muted, true)
        val sp = android.text.SpannableStringBuilder("●  " + x.optString("name"))
        sp.setSpan(android.text.style.ForegroundColorSpan(if (!on) C.muted else if (bad.isNotEmpty()) badCol else C.green), 0, 1, 0)
        sp.setSpan(android.text.style.RelativeSizeSpan(0.7f), 0, 1, 0)
        n.text = sp
        n.maxLines = 1; n.ellipsize = TextUtils.TruncateAt.END
        col.addView(n)
        val tags = FlowRow(this)
        tags.setPadding(0, dp(5), 0, 0)
        tags.addView(tagChip(Ib.kind(x), if (on) Hue.proto(x.optString("proto")) else null))
        Ib.secName(x).takeIf { it.isNotEmpty() }?.let { tags.addView(tagChip(it, if (on) Hue.sec(x.optString("sec")) else null)) }
        if (x.optString("proto") != "tunnel") tags.addView(tagChip(getString(R.string.ib_users, x.optInt("users")), null))
        col.addView(tags, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrap))
        r.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        val sw = toggleView(on)
        sw.contentDescription = getString(if (on) R.string.ib_turn_off else R.string.ib_turn_on)
        sw.setOnClickListener { flip(x) }
        r.addView(sw, LinearLayout.LayoutParams(dp(50), dp(28)))
        card.addView(r)
        if (bad.isNotEmpty()) card.addView(label("⚠  $bad", 12f, badCol).also { it.setPadding(dp(2), dp(9), dp(2), 0) })
        card.setOnClickListener { menu(i, x) }
        return card
    }

    private fun menu(i: Int, x: JSONObject) {
        val id = x.optString("id"); val on = x.optBoolean("on")
        val fw = x.optJSONObject("hl")?.let { on && it.optString("st") == "down" && it.optString("why") == "firewall" } == true
        sheet(x.optString("name"), listOf(getString(R.string.ib_port) + " " + x.optInt("port"), Ib.kind(x), Ib.secName(x), getString(R.string.ib_users, x.optInt("users"))).filter { it.isNotEmpty() }.joinToString("  ·  "), listOfNotNull(
            if (fw) SheetItem("⚡", getString(R.string.ib_open_port, x.optInt("port")), C.green) { act(false) { Api.json(s, "api/fw-open", JSONObject().put("port", x.optInt("port")).put("proto", if (x.optJSONObject("hl")?.optBoolean("udp") == true) "udp" else "tcp")) } } else null,
            SheetItem("✎", getString(R.string.edit)) { form(id, false) },
            SheetItem("⧉", getString(R.string.ib_clone)) { form(id, true) },
            SheetItem(if (on) "⏸" else "▶", getString(if (on) R.string.ib_turn_off else R.string.ib_turn_on)) { flip(x) },
            if (i > 0) SheetItem("↑", getString(R.string.ib_up)) { act { Api.json(s, "api/inbound/move", JSONObject().put("id", id).put("dir", "up")) } } else null,
            if (i < list.size - 1) SheetItem("↓", getString(R.string.ib_down)) { act { Api.json(s, "api/inbound/move", JSONObject().put("id", id).put("dir", "down")) } } else null,
            SheetItem("🗑", getString(R.string.delete), C.red) {
                AlertDialog.Builder(this).setTitle(getString(R.string.ib_del_q, x.optString("name"))).setMessage(getString(R.string.ib_lose, x.optInt("users")) + "\n\n" + getString(R.string.ib_restart_note))
                    .setPositiveButton(R.string.delete) { _, _ -> act { Api.json(s, "api/inbound/del", JSONObject().put("id", id)) } }
                    .setNegativeButton(R.string.cancel, null).show()
            },
        ))
    }

    private fun flip(x: JSONObject) {
        val want = !x.optBoolean("on")
        // the panel only knows "the other way round": look first, so an old list never opens what was closed
        val go = { act {
            val a = steady { Api.json(s, "api/inbound/list", JSONObject()) }.optJSONArray("ibs")
            val now = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }.firstOrNull { it.optString("id") == x.optString("id") } ?: throw Net.Msg(getString(R.string.ib_gone))
            if (now.optBoolean("on") != want) Api.json(s, "api/inbound/toggle", JSONObject().put("id", x.optString("id")))
        } }
        if (x.optBoolean("on") && x.optInt("users") > 0) AlertDialog.Builder(this).setTitle(getString(R.string.ib_off_q, x.optString("name")))
            .setMessage(getString(R.string.ib_lose, x.optInt("users")) + "\n\n" + getString(R.string.ib_restart_note))
            .setPositiveButton(R.string.ib_turn_off) { _, _ -> go() }.setNegativeButton(R.string.cancel, null).show()
        else go()
    }

    /** One change at a time: every change is about the list as it is now. */
    private fun act(xray: Boolean = true, job: () -> Unit) {
        if (busy) return
        busy = true
        swipe.isRefreshing = true
        Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
        Work.act(s.id) {
            val e = try { job(); null } catch (x: Throwable) { if (x is Exception) loadErr(x) else x.toString() }
            runOnUiThread {
                busy = false
                if (isFinishing || isDestroyed) { if (e != null) Toast.makeText(applicationContext, e, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                Toast.makeText(this, e ?: getString(R.string.done_ok), if (e == null) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                if (e == null) buzz()
                load()
            }
        }
    }
}

/** On / off switch, drawn like the ones in Settings. */
fun android.content.Context.toggleView(on: Boolean): LinearLayout {
    val sw = LinearLayout(this)
    sw.gravity = if (on) Gravity.END else Gravity.START
    sw.background = box(if (on) C.fill else C.off, dp(14).toFloat())
    sw.setPadding(dp(3), dp(3), dp(3), dp(3))
    val knob = TextView(this)
    knob.background = box(Color.WHITE, dp(11).toFloat())
    sw.addView(knob, LinearLayout.LayoutParams(dp(22), dp(22)))
    return sw
}
