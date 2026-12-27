package com.rexui.app

import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject

/** Add, change or clone an inbound, with the options of the panel's own form in five tabs. */
class InboundEditActivity : Base() {
    private val pool = newPool(2)
    private lateinit var s: Server
    private lateinit var tabs: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var pane: LinearLayout
    private lateinit var foot: LinearLayout
    private lateinit var msg: TextView
    private lateinit var save: android.widget.Button
    private var m: Ib? = null
    private var tab = 0
    private var touched = false
    private var saving = false
    private var before = setOf<String>()
    private var watchLine = ""
    /** last check of a Reality target: null = none, else (text, good) */
    private var scan: Pair<String, Boolean>? = null
    private var scanning = false

    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private val match = ViewGroup.LayoutParams.MATCH_PARENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv0 = Store.get(this, intent.getStringExtra("server") ?: "")
        if (sv0 == null) { finish(); return }
        s = sv0
        val id = intent.getStringExtra("id"); val clone = intent.getBooleanExtra("clone", false)
        title = getString(if (id == null) R.string.ib_add else if (clone) R.string.ib_clone else R.string.ib_edit) + "  ·  " + Net.flag(s.cc) + " " + s.name
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.isFocusableInTouchMode = true   // takes the focus when a box lets it go, so the form does not jump
        root.requestFocus()
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        tabs = LinearLayout(this)
        tabs.setPadding(dp(14), dp(6), dp(8), dp(8))
        hs.addView(tabs)
        root.addView(hs, LinearLayout.LayoutParams(match, wrap))
        scroll = ScrollView(this)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(16), 0, dp(16), dp(20))
        scroll.addView(pane)
        root.addView(scroll, LinearLayout.LayoutParams(match, 0, 1f))
        foot = LinearLayout(this)
        foot.orientation = LinearLayout.VERTICAL
        foot.setPadding(dp(16), dp(6), dp(16), dp(14))
        msg = label("", 13f, C.red)
        msg.visibility = View.GONE
        msg.setPadding(dp(2), 0, dp(2), dp(6))
        foot.addView(msg)
        save = button(getString(if (id != null && !clone) R.string.save else R.string.ib_create), true)
        save.setOnClickListener { submit() }
        foot.addView(save, LinearLayout.LayoutParams(match, dp(52)))
        foot.addView(label(getString(R.string.ib_restart_note), 11f, C.muted).also { it.gravity = Gravity.CENTER; it.setPadding(0, dp(6), 0, 0) }, LinearLayout.LayoutParams(match, wrap))
        foot.visibility = View.GONE
        root.addView(foot, LinearLayout.LayoutParams(match, wrap))
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) { override fun handleOnBackPressed() { leave() } })
        pane.addView(label(getString(R.string.checking), 14f, C.muted))
        pool.execute {
            var e = ""
            var ib: Ib? = null
            try {
                val st = steady { Api.json(s, "api/state") }
                val u = HashMap<Int, String>()
                try { Api.json(s, "api/inbound/ports", JSONObject()).optJSONObject("used")?.let { o -> for (k in o.keys()) k.toIntOrNull()?.let { u[it] = o.optString(k) } } } catch (x: Net.Msg) { }
                val a = st.optJSONArray("ibs")
                val all = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }
                before = all.map { it.optString("id") }.toSet()
                val x = if (id == null) null else all.firstOrNull { it.optString("id") == id } ?: throw Net.Msg(getString(R.string.ib_gone))
                ib = Ib(st, x, clone)
                if (ib.ed) opened = Ib(st, x, false).body().toString()
                ib.used = u
                if (ib.auto && ib.usedBy() != null) ib.port = ib.freePort()
                if (ib.ed && id != null) st.optJSONObject("rw")?.optJSONObject(id)?.let { w -> watchLine = (if (w.optBoolean("ok")) "✓ " else "✕ ") + w.optString("cur") }
            } catch (x: Exception) { e = loadErr(x) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (ib == null) { pane.removeAllViews(); pane.addView(label(e, 14f, C.red)); return@runOnUiThread }
                m = ib
                foot.visibility = View.VISIBLE
                draw()
            }
        }
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { leave(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun leave() {
        if (saving || !touched) { finish(); return }   // a save that runs goes on by itself
        AlertDialog.Builder(this).setMessage(R.string.ib_discard).setPositiveButton(R.string.ib_leave) { _, _ -> finish() }.setNegativeButton(R.string.cancel, null).show()
    }

    // ---- building blocks ----
    private fun redraw() { touched = true; draw(true) }

    private fun draw(keep: Boolean = false) {
        val f = m ?: return
        f.fix()
        if (f.plain && (tab == 1 || tab == 2)) tab = 0
        take()
        val y = scroll.scrollY
        tabs.removeAllViews()
        listOf(R.string.ib_t_basics, R.string.ib_t_stream, R.string.ib_t_security, R.string.ib_t_sniffing, R.string.ib_t_advanced).forEachIndexed { i, t ->
            if (f.plain && (i == 1 || i == 2) || f.proto == "tunnel" && i == 4) return@forEachIndexed
            val c = chip(getString(t), i == tab)
            c.setOnClickListener { hideKeys(); tab = i; draw() }
            tabs.addView(c, LinearLayout.LayoutParams(wrap, wrap).also { it.marginEnd = dp(6) })
        }
        pane.removeAllViews()
        when (tab) { 0 -> basics(f); 1 -> stream(f); 2 -> security(f); 3 -> sniffing(f); else -> advanced(f) }
        scroll.post { scroll.scrollTo(0, if (keep) y else 0) }
    }

    private fun hideKeys() {
        currentFocus?.let { v -> v.clearFocus(); getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0) }
    }

    private fun head(t: String, to: LinearLayout = pane) { to.addView(label(t, 13f, C.muted).also { it.setPadding(dp(2), dp(14), 0, dp(6)) }) }
    private fun tip(t: String) { pane.addView(label(t, 12f, C.muted).also { it.setPadding(dp(3), dp(6), dp(3), 0) }) }

    private fun edit(v: String, hint: String, num: Boolean = false, to: LinearLayout = pane, on: (String) -> Unit): EditText {
        val e = input(hint, if (num) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, v)
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { touched = true; on(s?.toString() ?: "") }
        })
        to.addView(e, LinearLayout.LayoutParams(match, wrap))
        return e
    }

    private fun area(v: String, hint: String, on: (String) -> Unit) {
        val e = edit(v, hint, on = on)
        e.setSingleLine(false)
        e.minLines = 3; e.maxLines = 6
        e.gravity = Gravity.TOP or Gravity.START
        e.textSize = 12f
    }

    private fun one(opts: List<Pair<String, String>>, cur: String, to: LinearLayout = pane, on: (String) -> Unit) {
        val r = FlowRow(this)
        for ((k, t) in opts) r.addView(chip(t, k == cur).also { c -> c.setOnClickListener { if (k != cur) { hideKeys(); on(k); redraw() } } })
        to.addView(r, LinearLayout.LayoutParams(match, wrap))
    }

    private fun many(opts: List<Pair<String, String>>, cur: List<String>, on: (String) -> Unit) {
        val r = FlowRow(this)
        for ((k, t) in opts) r.addView(chip((if (k in cur) "✓ " else "") + t, k in cur).also { c -> c.setOnClickListener { hideKeys(); on(k); redraw() } })
        pane.addView(r, LinearLayout.LayoutParams(match, wrap))
    }

    private fun flag(t: String, sub: String, on: Boolean, go: (Boolean) -> Unit) {
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        r.background = press(C.card, dp(14).toFloat(), C.line, 1)
        r.setPadding(dp(14), dp(10), dp(12), dp(10))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, 0, dp(10), 0)
        col.addView(label(t, 14f, C.text, true))
        if (sub.isNotEmpty()) col.addView(label(sub, 12f, C.muted).also { it.setPadding(0, dp(2), 0, 0) })
        r.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        r.addView(toggleView(on), LinearLayout.LayoutParams(dp(50), dp(28)))
        r.setOnClickListener { hideKeys(); go(!on); redraw() }
        pane.addView(r, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(9) })
    }

    private fun plus(t: String, go: () -> Unit) {
        val b = label("＋  $t", 14f, C.accent, true)
        b.gravity = Gravity.CENTER
        b.background = press(C.card, dp(14).toFloat(), C.line, 1)
        b.setPadding(dp(12), dp(11), dp(12), dp(11))
        b.setOnClickListener { hideKeys(); go() }
        pane.addView(b, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(8) })
    }

    /** Words as chips (a tap removes one) with a box to add more. */
    private fun words(l: MutableList<String>, hint: String, add: (String) -> Unit, gen: (() -> Unit)? = null) {
        if (l.isNotEmpty()) {
            val r = FlowRow(this)
            l.forEachIndexed { i, w -> r.addView(chip("$w  ✕", i == 0).also { c -> c.setOnClickListener { hideKeys(); l.removeAt(i); redraw() } }) }
            pane.addView(r, LinearLayout.LayoutParams(match, wrap).also { it.bottomMargin = dp(7) })
        }
        val line = LinearLayout(this)
        val e = edit("", hint, to = LinearLayout(this)) { }
        (e.parent as ViewGroup).removeView(e)
        line.addView(e, LinearLayout.LayoutParams(0, wrap, 1f))
        pending.add { if (e.text.isNotBlank()) { add(e.text.toString()); e.setText("") } }
        e.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        e.setOnEditorActionListener { _, _, _ -> take(); redraw(); true }
        line.addView(small("＋") { take(); redraw() })
        if (gen != null) line.addView(small("↻") { gen(); redraw() })
        pane.addView(line, LinearLayout.LayoutParams(match, wrap))
    }
    /** text typed in an "add" box but not added yet: it counts when saving or going on */
    private val pending = mutableListOf<() -> Unit>()
    private fun take() { pending.toList().forEach { it() }; pending.clear() }

    private fun small(ic: String, go: () -> Unit): View {
        val b = sym(ic, 20, C.accent)
        b.background = press(C.card2, dp(14).toFloat(), C.line, 1)
        b.setOnClickListener { hideKeys(); go() }
        b.layoutParams = LinearLayout.LayoutParams(dp(48), match).also { it.marginStart = dp(7) }
        return b
    }

    private fun two(a: (LinearLayout) -> Unit, b: (LinearLayout) -> Unit) {
        val r = LinearLayout(this)
        r.isBaselineAligned = false
        for ((i, f) in listOf(a, b).withIndex()) {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.VERTICAL
            f(c)
            r.addView(c, LinearLayout.LayoutParams(0, wrap, 1f).also { if (i == 0) it.marginEnd = dp(8) })
        }
        pane.addView(r, LinearLayout.LayoutParams(match, wrap))
    }

    private fun empty(v: String) = if (v.isEmpty()) getString(R.string.ib_empty) else getString(R.string.ib_empty_is, v)
    private fun g(k: Int) = getString(k)

    // ---- tabs ----
    private fun basics(f: Ib) {
        head(g(R.string.ib_name))
        edit(f.name, "") { f.name = it }
        head(g(R.string.ib_proto))
        one(Ib.PROTOS + (if (f.proto !in Ib.PROTOS.map { it.first }) listOf(f.proto to f.proto) else listOf()), f.proto) { f.proto = it }
        head(g(R.string.ib_port))
        val note = label("", 12f, C.green, true)
        fun say() {
            val u = f.usedBy(); val n = f.port.toIntOrNull()
            note.text = when {
                n == null || n !in 1..65535 -> g(R.string.ib_err_port)
                u == null -> "✓ " + g(R.string.ib_free)
                u.second -> getString(R.string.ib_port_shared, u.first)
                else -> getString(R.string.ib_port_used, u.first)
            }
            note.setTextColor(if (n == null || n !in 1..65535 || u != null && !u.second) C.red else if (u != null) C.amber else C.green)
        }
        val line = LinearLayout(this)
        val e = edit(f.port, "", true, LinearLayout(this)) { f.port = it; f.auto = false; say() }
        (e.parent as ViewGroup).removeView(e)
        line.addView(e, LinearLayout.LayoutParams(0, wrap, 1f))
        line.addView(small("↻") { f.auto = true; f.port = f.freePort(); redraw() })
        pane.addView(line, LinearLayout.LayoutParams(match, wrap))
        note.setPadding(dp(3), dp(5), 0, 0)
        pane.addView(note)
        say()
        if (f.cdn) tip(getString(R.string.ib_cf_ports, f.cfPorts().joinToString(", ")))

        when (f.proto) {
            "shadowsocks" -> { head(g(R.string.ib_method)); one(Ib.SSM.map { it to it }, f.ssm) { f.ssm = it }; tip(g(R.string.ib_ss_note)) }
            "mixed" -> { flag("UDP", g(R.string.ib_udp_s), f.udp) { f.udp = it }; tip(g(R.string.ib_mixed_note)) }
            "tunnel" -> {
                two({ c -> head(g(R.string.ib_taddr), c); edit(f.taddr, "1.1.1.1", to = c) { f.taddr = it } }, { c -> head(g(R.string.ib_tport), c); edit(f.tport, "53", true, c) { f.tport = it } })
                head(g(R.string.ib_network)); one(listOf("tcp" to "TCP", "udp" to "UDP", "tcp,udp" to "TCP + UDP"), f.tnet) { f.tnet = it }
                tip(g(R.string.ib_tunnel_note))
            }
        }
        if (f.canEnc) { head(g(R.string.ib_enc)); one(listOf("" to g(R.string.ib_none_w), "x25519" to "X25519", "mlkem" to "ML-KEM-768"), f.venc) { f.venc = it }; if (f.venc.isNotEmpty()) tip(g(R.string.ib_enc_note)) }
        if (f.proto != "tunnel") { head(g(R.string.ib_addr)); edit(f.addr, empty(f.addrHint())) { f.addr = it } }
        head(g(R.string.ib_listen)); edit(f.listen, getString(R.string.ib_empty_is, "0.0.0.0")) { f.listen = it }
        flag(g(R.string.ib_enabled), "", f.on) { f.on = it }
        if (f.proto != "tunnel") flag(g(R.string.ib_excl), g(R.string.ib_excl_s), f.excl) { f.excl = it }
    }

    private fun stream(f: Ib) {
        head(g(R.string.ib_trans))
        one(Ib.NETS + (if (f.net == "kcp") listOf("kcp" to "mKCP") else listOf()), f.net) { f.pickNet(it); scan = null }
        if (f.net != "tcp" && f.net != "kcp") flag(g(R.string.ib_cdn), g(R.string.ib_cdn_s), f.cdn) { f.cdn = it }
        if (f.net == "tcp" && f.sec != "reality") {
            flag(g(R.string.ib_obfs), g(R.string.ib_obfs_s), f.obfs) { f.obfs = it }
            if (f.obfs) { head("Host"); edit(f.obhost, "m.facebook.com") { f.obhost = it }; head("Path"); edit(f.obpath, "/") { f.obpath = it } }
        }
        if (f.net in listOf("xhttp", "ws", "httpupgrade", "grpc")) { head("Host"); edit(f.host, empty(f.hostHint())) { f.host = it } }
        if (f.net in listOf("xhttp", "ws", "httpupgrade")) {
            head("Path")
            val p = label(f.pathShown() + "   ·   " + g(R.string.ib_path_s), 14f, C.muted)
            p.background = box(C.card2, dp(14).toFloat())
            p.setPadding(dp(14), dp(12), dp(14), dp(12))
            pane.addView(p, LinearLayout.LayoutParams(match, wrap))
        }
        when (f.net) {
            "xhttp" -> { head(g(R.string.ib_mode)); one(Ib.XMODES.map { it to it }, f.xmode) { f.xmode = it } }
            "grpc" -> { head("Service name"); edit(f.svc, empty("rexgrpc")) { f.svc = it }; flag("Multi mode", g(R.string.ib_multi_s), f.multi) { f.multi = it } }
            "ws" -> { head(g(R.string.ib_hb)); edit(f.hb, g(R.string.ib_off_w), true) { f.hb = it } }
        }
        if (f.net == "ws" || f.net == "httpupgrade") {
            head(g(R.string.ib_headers))
            f.hdrs.forEachIndexed { i, h -> pair(h[0], "Name", { h[0] = it }, h[1], "Value", { h[1] = it }) { f.hdrs.removeAt(i) } }
            if (f.hdrs.size < 10) plus(g(R.string.ib_add_header)) { f.hdrs.add(arrayOf("", "")); redraw() }
        }
        flag("TCP Fast Open", g(R.string.ib_tfo_s), f.tfo) { f.tfo = it }
        flag("Fragment", g(R.string.ib_frag_s), f.frag) { f.frag = it }
        if (f.frag) {
            head("Packets"); edit(f.fPackets, "tlshello") { f.fPackets = it }
            two({ c -> head("Lengths", c); edit(f.fLengths, "100-200", to = c) { f.fLengths = it } }, { c -> head("Delays", c); edit(f.fDelays, "10-20", to = c) { f.fDelays = it } })
        }
    }

    /** Two boxes in a line with a remove button. */
    private fun pair(a: String, ah: String, ag: (String) -> Unit, b: String, bh: String, bg: (String) -> Unit, num: Boolean = false, del: () -> Unit) {
        val r = LinearLayout(this)
        for ((k, x) in listOf(Triple(a, ah, ag), Triple(b, bh, bg)).withIndex()) {
            val e = edit(x.first, x.second, num && k == 1, LinearLayout(this), x.third)
            (e.parent as ViewGroup).removeView(e)
            r.addView(e, LinearLayout.LayoutParams(0, wrap, if (num && k == 1) 0.6f else 1f).also { if (k == 1) it.marginStart = dp(7) })
        }
        r.addView(small("🗑") { del(); redraw() })
        pane.addView(r, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(6) })
    }

    private fun flow(f: Ib) {
        if (!f.canFlow) return
        head("Flow"); one(listOf("" to g(R.string.ib_none_w), "vision" to "xtls-rprx-vision"), if (f.vision) "vision" else "") { f.vision = it == "vision" }
    }

    private fun security(f: Ib) {
        head(g(R.string.ib_t_security))
        one(listOfNotNull("none" to g(R.string.ib_none_w), "tls" to "TLS", if (f.canReality) "reality" to "Reality" else null), f.sec) { f.sec = it; scan = null }
        if (!f.canReality) tip(g(R.string.ib_no_reality))
        if (f.sec == "tls") tls(f)
        if (f.sec == "reality") reality(f)
    }

    private fun tls(f: Ib) {
        if (f.wasReality) {
            val b = label(g(if (f.hasFlow) R.string.ib_was_real_flow else R.string.ib_was_real), 13f, C.text)
            b.background = box((C.accent and 0x00FFFFFF) or 0x1E000000, dp(12).toFloat())
            b.setPadding(dp(12), dp(10), dp(12), dp(10))
            pane.addView(b, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(12) })
            val r = FlowRow(this)
            r.setPadding(0, dp(8), 0, 0)
            r.addView(chip(g(R.string.ib_443), true).also { it.setOnClickListener { hideKeys(); f.to443(); redraw(); android.widget.Toast.makeText(this, R.string.ib_443_ok, android.widget.Toast.LENGTH_LONG).show() } })
            pane.addView(r, LinearLayout.LayoutParams(match, wrap))
        }
        head("SNI"); edit(f.sni, empty(f.sniHint())) { f.sni = it }
        val vs = listOf("" to g(R.string.ib_auto), "1.0" to "1.0", "1.1" to "1.1", "1.2" to "1.2", "1.3" to "1.3")
        head(g(R.string.ib_minv)); one(vs, f.minv) { f.minv = it }
        head(g(R.string.ib_maxv)); one(vs, f.maxv) { f.maxv = it }
        head("uTLS"); one(Ib.FPS.map { it to it } + ("none" to g(R.string.ib_none_w)), f.fp) { f.fp = it }
        head("ALPN"); many(Ib.ALPN.map { it to it }, f.alpns()) { f.flipAlpn(it) }
        flow(f)
        if (!f.cdn) {
            head(g(R.string.ib_cert)); one(listOf("panel" to g(R.string.ib_cert_panel), "path" to g(R.string.ib_cert_path), "content" to g(R.string.ib_cert_text)), f.cmode) { f.cmode = it }
            if (f.cmode == "path") { head(g(R.string.ib_pub)); edit(f.cfile, "/root/cert/fullchain.pem") { f.cfile = it }; head(g(R.string.ib_key)); edit(f.kfile, "/root/cert/privkey.pem") { f.kfile = it } }
            if (f.cmode == "content") { head(g(R.string.ib_pub)); area(f.ccrt, "-----BEGIN CERTIFICATE-----") { f.ccrt = it }; head(g(R.string.ib_key)); area(f.ckey, if (f.keySaved) g(R.string.ib_key_saved) else "-----BEGIN PRIVATE KEY-----") { f.ckey = it } }
            if (f.cmode != "panel") tip(g(R.string.ib_cert_note))
        }
        head(g(R.string.ib_pin)); one(listOf("auto" to g(R.string.ib_auto), "custom" to g(R.string.ib_custom), "off" to g(R.string.ib_off_w)), f.pin) { f.pin = it; if (it == "custom" && f.pinv.isEmpty()) f.pinv = f.certPin() }
        if (f.pin == "custom") { pane.addView(View(this), LinearLayout.LayoutParams(1, dp(8))); edit(f.pinv, "SHA-256") { f.pinv = it } }
        tip(g(R.string.ib_pin_note))
        flag(g(R.string.ib_rsni), g(R.string.ib_rsni_s), f.rsni) { f.rsni = it }
        if (!f.cdn) flag("ECH", g(R.string.ib_ech_s), f.ech) { f.ech = it; f.echNew = false }
        if (f.ech && f.ed && f.x?.optBoolean("ech") == true) flag(g(R.string.ib_ech_new), g(R.string.ib_ech_new_s), f.echNew) { f.echNew = it }
        head(g(R.string.ib_ciphers)); many(Ib.CIPHERS, f.ciphers) { if (it in f.ciphers) f.ciphers.remove(it) else f.ciphers.add(it) }
        tip(g(R.string.ib_ciphers_s))
    }

    private fun reality(f: Ib) {
        head(g(R.string.ib_target)); edit(f.target, (f.names.firstOrNull() ?: "www.microsoft.com") + ":443") { f.target = it }
        val r = FlowRow(this)
        r.setPadding(0, dp(8), 0, 0)
        r.addView(chip(g(if (scanning) R.string.ib_scanning else R.string.ib_scan), false).also { it.setOnClickListener { hideKeys(); if (!scanning) scan(f) } })
        r.addView(chip(g(R.string.ib_find), false).also { it.setOnClickListener { hideKeys(); if (!scanning) find(f, false) } })
        pane.addView(r, LinearLayout.LayoutParams(match, wrap))
        scan?.let { (t, ok) ->
            val c = if (ok) C.green else C.red
            val b = label((if (ok) "✓ " else "✕ ") + t, 12f, c, true)
            b.background = box((c and 0x00FFFFFF) or 0x1E000000, dp(12).toFloat())
            b.setPadding(dp(12), dp(9), dp(12), dp(9))
            pane.addView(b, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(8) })
        }
        head("SNI"); words(f.names, "www.microsoft.com", { f.addSni(it) })
        head("Short IDs"); words(f.sids, g(R.string.ib_sid_h), { f.addSid(it) }, { f.newSid() })
        head("uTLS"); one(Ib.FPS.map { it to it }, f.fp) { f.fp = it }
        flow(f)
        flag("Reality Watch", g(R.string.ib_watch_s), f.watch) { f.watch = it }
        if (f.watch) {
            head(g(R.string.ib_spares)); words(f.spares, "www.samsung.com", { f.addSpare(it) })
            plus(g(R.string.ib_find)) { if (!scanning) find(f, true) }
            if (watchLine.isNotEmpty()) tip(watchLine)
        }
        flag(g(R.string.ib_lfb), g(R.string.ib_lfb_s), f.lfb) { f.lfb = it }
        if (f.lfb) two({ c -> head(g(R.string.ib_after), c); edit(f.lfAfter, "1024", true, c) { f.lfAfter = it } }, { c -> head(g(R.string.ib_rate), c); edit(f.lfRate, "100", true, c) { f.lfRate = it } })
        head("SpiderX")
        val line = LinearLayout(this)
        val e = edit(f.spx, g(R.string.ib_optional), to = LinearLayout(this)) { f.spx = it }
        (e.parent as ViewGroup).removeView(e)
        line.addView(e, LinearLayout.LayoutParams(0, wrap, 1f))
        line.addView(small("↻") { f.newSpx(); redraw() })
        pane.addView(line, LinearLayout.LayoutParams(match, wrap))
    }

    private fun sniffing(f: Ib) {
        flag(g(R.string.ib_enabled), g(R.string.ib_sniff_s), f.sniff) { f.sniff = it }
        if (!f.sniff) return
        head(g(R.string.ib_t_sniffing)); many(listOf("http" to "HTTP", "tls" to "TLS", "quic" to "QUIC", "fakedns" to "FakeDNS"), f.sniffs) { if (it in f.sniffs) f.sniffs.remove(it) else f.sniffs.add(it) }
        flag(g(R.string.ib_ro), g(R.string.ib_ro_s), f.sniffRo) { f.sniffRo = it }
    }

    private fun advanced(f: Ib) {
        if (f.canFallback) {
            head("Fallbacks"); tip(g(R.string.ib_fb_s))
            f.fbs.forEachIndexed { i, b ->
                pair(b.name, "SNI", { b.name = it }, b.path, "Path", { b.path = it }) { f.fbs.removeAt(i) }
                pane.addView(View(this), LinearLayout.LayoutParams(1, dp(6)))
                edit(b.dest, "8080 / 127.0.0.1:8080") { b.dest = it }
                pane.addView(View(this), LinearLayout.LayoutParams(1, dp(6)))
                one(listOf("" to "ALPN: *", "h2" to "h2", "http/1.1" to "http/1.1"), b.alpn) { b.alpn = it }
                pane.addView(View(this), LinearLayout.LayoutParams(1, dp(6)))
                one(listOf("0" to "xver 0", "1" to "xver 1", "2" to "xver 2"), b.xver.toString()) { b.xver = it.toInt() }
                pane.addView(View(this), LinearLayout.LayoutParams(1, dp(10)))
            }
            if (f.fbs.size < 10) plus(g(R.string.ib_add_fb)) { f.fbs.add(Ib.Fb()); redraw() }
        }
        flag(g(R.string.ib_ext), g(R.string.ib_ext_s), f.extOn) { f.extOn = it; if (it && f.ext.isEmpty()) f.ext.add(Ib.Ext()) }
        if (f.extOn) {
            f.ext.forEachIndexed { i, x ->
                pair(x.addr, g(R.string.ib_addr_h), { x.addr = it }, x.port, f.port, { x.port = it }, true) { f.ext.removeAt(i); if (f.ext.isEmpty()) f.extOn = false }
                pane.addView(View(this), LinearLayout.LayoutParams(1, dp(6)))
                edit(x.remark, g(R.string.ib_name)) { x.remark = it }
                pane.addView(View(this), LinearLayout.LayoutParams(1, dp(6)))
            }
            if (f.ext.size < 20) plus(g(R.string.ib_add_ext)) { f.ext.add(Ib.Ext()); redraw() }
        }
    }

    // ---- Reality targets ----
    private fun scan(f: Ib) {
        take()
        val t = f.target.trim().ifEmpty { f.names.firstOrNull()?.let { "$it:443" } ?: "www.microsoft.com:443" }
        scanning = true; scan = null; redraw()
        pool.execute {
            val r = try { JSONObject(Api.call(s, "api/rscan", JSONObject().put("target", t).put("sni", t.substringBefore(":")), 25000).body) } catch (e: Exception) { JSONObject().put("ok", false).put("err", loadErr(e)) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                scanning = false
                scan = if (r.optBoolean("ok")) { f.scanned(r); listOf(g(R.string.ib_good), "TLS 1.3", r.optString("alpn"), r.optInt("ms").toString() + " ms").filter { it.isNotEmpty() }.joinToString(" · ") to true }
                    else (r.optString("target").ifEmpty { t } + ": " + r.optString("err")) to false
                redraw()
            }
        }
    }

    private fun find(f: Ib, spare: Boolean) {
        take()
        scanning = true; redraw()
        Toast.makeText(this, R.string.ib_scanning, Toast.LENGTH_SHORT).show()
        pool.execute {
            var err = ""
            val l = try { JSONObject(Api.call(s, "api/rtargets", JSONObject(), 60000).body).optJSONArray("res").let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) } }.filter { it.optBoolean("ok") } } catch (e: Exception) { err = loadErr(e); listOf() }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                scanning = false; redraw()
                if (l.isEmpty()) { Toast.makeText(this, err.ifEmpty { g(R.string.ib_no_target) }, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                sheet(g(R.string.ib_find), g(R.string.ib_find_s), l.take(15).map { o ->
                    val d = o.optString("d")
                    SheetItem("🌐", d + "  ·  " + o.optInt("ms") + " ms" + (if (o.optBoolean("h2")) "  ·  h2" else "")) { if (spare) { f.addSpare(d); redraw() } else { f.useTarget(d); scan(f) } }
                })
            }
        }
    }

    // ---- save ----
    private fun fail(t: String) { msg.text = t; msg.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE }

    private fun submit() {
        val f = m ?: return
        if (saving) return
        take(); hideKeys(); fail("")
        val n = f.port.toIntOrNull(); val u = f.usedBy()
        val bad = when {
            f.name.isBlank() -> g(R.string.ib_err_name)
            n == null || n !in 1..65535 -> g(R.string.ib_err_port)
            u != null && !u.second -> getString(R.string.ib_port_used, u.first)
            else -> ""
        }
        if (bad.isNotEmpty()) { tab = 0; draw(); fail(bad); return }
        val b = f.body()
        saving = true
        save.isEnabled = false; save.setText(R.string.working)
        Work.act(s.id) {
            val err = try { send(f, b); null } catch (e: Exception) { loadErr(e) }
            runOnUiThread {
                saving = false
                if (isFinishing || isDestroyed) { if (err != null) Toast.makeText(applicationContext, err, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                save.isEnabled = true; save.setText(if (f.ed) R.string.save else R.string.ib_create)
                if (err != null) { draw(true); fail(err); return@runOnUiThread }
                Toast.makeText(this, if (f.ed) R.string.ib_saved else if (f.proto == "tunnel") R.string.done_ok else R.string.ib_created, Toast.LENGTH_LONG).show()
                buzz()
                finish()
            }
        }
    }

    /** the inbound as it was when the form opened */
    private var opened = ""

    private fun send(f: Ib, b: JSONObject) {
        if (f.ed && opened.isNotEmpty()) {
            // changed in the panel meanwhile: this form would put all the old values back
            val st = steady { Api.json(s, "api/state") }; val a = st.optJSONArray("ibs")
            val x = (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }.firstOrNull { it.optString("id") == b.optString("id") } ?: throw Net.Msg(getString(R.string.ib_gone))
            if (Ib(st, x, false).body().toString() != opened) throw Net.Msg(getString(R.string.ib_moved))
        }
        try { Api.call(s, "api/inbound/" + (if (f.ed) "edit" else "add"), b, 60000) }
        catch (e: Net.PinError) { throw e }
        catch (e: java.io.IOException) {
            // the answer was lost (Xray starts again, and this phone may be connected through it): an edit can be sent again, a new one only if it is not there
            Thread.sleep(2500)
            if (f.ed) Api.call(s, "api/inbound/edit", b, 60000)
            else if (!Ib.made(steady { Api.json(s, "api/inbound/list", JSONObject()) }.optJSONArray("ibs"), b, before)) { if (e is java.net.SocketTimeoutException) throw e else Api.call(s, "api/inbound/add", b, 60000) }
        }
    }
}
