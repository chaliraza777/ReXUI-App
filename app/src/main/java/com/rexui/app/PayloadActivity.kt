package com.rexui.app

import android.os.Bundle
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView

/** "How to set up payloads", the same guide as in the panel: ready payloads to copy and what to write in the app. */
class PayloadActivity : Base() {
    private lateinit var pane: LinearLayout
    private lateinit var sv: ScrollView
    private var kind = "v2ray"
    private fun t(en: String) = PayText.t(this, en)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = t("How to set up payloads")
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        kind = savedInstanceState?.getString("kind") ?: kind
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(14), dp(6), dp(14), dp(28))
        sv = ScrollView(this)
        sv.addView(pane)
        setContentView(sv)
        draw()
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("kind", kind) }
    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun note(c: LinearLayout, text: String) { c.addView(label(text, 13f, C.muted).also { it.setPadding(0, dp(6), 0, dp(2)) }) }

    /** left a word, right what it means */
    private fun table(c: LinearLayout, rows: List<Pair<String, String>>, code: Boolean = false) {
        for ((i, r) in rows.withIndex()) {
            if (i > 0) c.addView(View(this).also { it.setBackgroundColor(C.line) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            val l = LinearLayout(this)
            l.setPadding(0, dp(8), 0, dp(8))
            val k = label(r.first, 13f, C.text, true)
            if (code) { k.typeface = android.graphics.Typeface.MONOSPACE; k.textDirection = View.TEXT_DIRECTION_LTR }
            l.addView(k, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.36f))
            l.addView(label(r.second, 13f, C.text).also { it.setPaddingRelative(dp(10), 0, 0, 0) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.64f))
            c.addView(l)
        }
    }

    private fun code(c: LinearLayout, name: String, text: String) {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.VERTICAL
        b.background = box(C.card2, dp(12).toFloat())
        b.setPadding(dp(12), dp(8), dp(8), dp(10))
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(label(name, 13f, C.text, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val cp = label(t("Copy"), 13f, 0xFFFFFFFF.toInt(), true)
        cp.background = press(C.fill, dp(10).toFloat())
        cp.setPadding(dp(14), dp(7), dp(14), dp(7))
        cp.setOnClickListener {
            getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("payload", text))
            if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(this, R.string.copied, android.widget.Toast.LENGTH_SHORT).show()
            buzz()
        }
        top.addView(cp)
        b.addView(top)
        val x = label(text, 12f, C.text)
        x.typeface = android.graphics.Typeface.MONOSPACE
        x.textDirection = View.TEXT_DIRECTION_LTR
        x.gravity = Gravity.LEFT
        x.setTextIsSelectable(true)
        x.setPadding(0, dp(6), dp(4), 0)
        b.addView(x)
        c.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.topMargin = dp(8) })
    }

    private fun draw() {
        pane.removeAllViews()
        val p = pathOf(kind)
        val l = payloads(p)
        val c0 = card(pane)
        note(c0, t("A payload is a short text that the app sends first, so that the network takes the connection for a normal website. Use it only where a direct connection does not work, because it makes everything a little slower."))
        val c1 = card(pane, "1.  " + t("Before you start"))
        for (x in listOf("Turn on 443 mode in Settings → Network ports.", "First make the config work without a payload. Then add the payload.", "The app must be able to send a payload. For V2Ray only some apps can do that."))
            c1.addView(label("•  " + t(x), 13f, C.text).also { it.setPadding(0, dp(5), 0, dp(3)) })
        val c2 = card(pane, "2.  " + t("What do you connect with?"))
        val seg = LinearLayout(this)
        for ((k, n) in listOf("v2ray" to "V2Ray", "ssh" to "SSH", "ovpn" to "OpenVPN")) {
            val b = chip(n, kind == k)
            b.gravity = Gravity.CENTER
            b.setOnClickListener { if (kind != k) { kind = k; val y = sv.scrollY; draw(); sv.post { sv.scrollTo(0, y) } } }
            seg.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.marginEnd = dp(6) })
        }
        c2.addView(seg)
        note(c2, t("The path") + ":  \u2066" + p + "\u2069")
        note(c2, t("The path tells the server what comes after the payload. With the wrong path it does not connect."))
        val c3 = card(pane, "3.  " + t("Copy a payload"))
        note(c3, t("Start with Simple. When the network does not let it through, try the next one."))
        for (i in 0..3) code(c3, t(l[i].first), l[i].second)
        val c4 = card(pane, "4.  " + t("What to write in the app"))
        c4.addView(label(t("Without the CDN"), 13f, C.muted, true))
        table(c4, listOf(t("Address") to t("Your server, port 443 or 80"), "TLS, SNI" to t("V2Ray: leave TLS and SNI as in the link. SSH: no TLS on port 80, with or without TLS on port 443.")))
        val c5 = card(pane, "5.  " + t("With the CDN"))
        table(c5, listOf(t("Address") to t("Your CDN domain, port 80"), "TLS, SNI" to t("V2Ray: TLS stays on, and the SNI is the domain of your server, not the CDN domain. SSH and OpenVPN: no TLS."), "Cloudflare" to t("In Cloudflare: Always Use HTTPS off, WebSockets on, SSL/TLS mode Full.")))
        code(c5, t(l[4].first), l[4].second)
        note(c5, t(if (kind == "v2ray") "V2Ray through the CDN on port 443 needs no payload. Use the CDN link of the user." else "SSH and OpenVPN also work on port 443 with TLS. There the SNI is the CDN domain."))
        val c6 = card(pane, "6.  " + t("With an HTTP proxy"))
        table(c6, listOf(t("Address") to t("Your server, port 443, with TLS"), t("HTTP proxy") to t("Write the address and port of the proxy into the proxy fields of the app. These two payloads have no path.")))
        code(c6, t(l[5].first), l[5].second); code(c6, t(l[6].first), l[6].second)
        note(c6, t("The proxy of this server runs together with OpenVPN. The panel can not see the real address of a V2Ray user who comes through it, so his device limit and IP bans do not work there."))
        val c7 = card(pane, "7.  " + t("Words in a payload"))
        table(c7, listOf("[host]" to t("The address in the config"), "[host_port]" to t("The address with the port"), "[crlf]" to t("A new line. A payload ends with two of them."), "[ua]" to t("The name of a browser"), "[split]" to t("The rest is sent a moment later")), true)
        val c8 = card(pane, "8.  " + t("When it does not connect"))
        table(c8, listOf(t("101 comes, then it stops") to t("The path is wrong, or 443 mode is off."), "301" to t("Turn off Always Use HTTPS in Cloudflare."), "400" to t("The payload is not complete. Copy it again."),
            "403" to t("The proxy does not allow this address. For the proxy of this server the payload must say 127.0.0.1:443."), "407" to t("The proxy wants a username and password."), t("Certificate error") to t("The SNI must be the domain of your server."),
            t("Nothing works") to t("Try the config without payload and proxy. When that fails too, the payload is not the reason.")))
    }

    companion object {
        fun pathOf(kind: String) = when (kind) { "ssh" -> "/"; "ovpn" -> "/ovpn"; else -> "/v2" }
        /** name -> payload, in the order of the panel */
        fun payloads(p: String): List<Pair<String, String>> {
            val e = "[crlf][crlf]"; val h = "[crlf]Host: [host]"; val u = "[crlf]Upgrade: websocket"; val c = "[crlf]Connection: Upgrade"
            val w = "[crlf]Sec-WebSocket-Version: 13[crlf]Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ=="; val g = "GET $p HTTP/1.1"; val b = "[crlf]User-Agent: [ua]"
            return listOf("Simple" to g + h + u + e, "Browser-like" to g + h + u + c + b + e, "Full WebSocket" to g + h + u + c + w + e, "In two parts" to g + h + "[crlf][split]" + u.drop(6) + e,
                "For the CDN (Cloudflare)" to g + h + u + c + w + b + e, "Proxy of your network or company" to "CONNECT [host_port] HTTP/1.1[crlf]Host: [host_port]$e", "Proxy of this server" to "CONNECT 127.0.0.1:443 HTTP/1.1[crlf]Host: 127.0.0.1:443$e")
        }
    }
}
