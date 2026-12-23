package com.rexui.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder

/** Everything to send a user: his page link + QR, password, SSH details, WireGuard / OpenVPN files. */
class ShareActivity : Base() {
    private val pool = newPool(1)
    private lateinit var s: Server
    private lateinit var uname: String
    private lateinit var pane: LinearLayout
    private var qr: Bitmap? = null
    private var cardExp = ""
    private var cardData = ""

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
        pane.addView(label(getString(R.string.checking), 14f, C.muted))
        val sv = ScrollView(this)
        sv.addView(pane)
        setContentView(sv)
        pool.execute {
            var err = ""
            val r = try { steady { Api.json(s, "api/user/detail", JSONObject().put("name", uname)) } } catch (e: Exception) { err = loadErr(e); null }
            val q = r?.optString("sub")?.let { if (it.isNotEmpty()) try { Qr.make(it, 720) } catch (e: Exception) { null } else null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (r == null) { pane.removeAllViews(); pane.addView(label(err, 14f, C.red)); return@runOnUiThread }
                qr = q
                show(r)
            }
        }
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun row(k: String, v: String) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.setPadding(0, dp(5), 0, dp(5))
        r.addView(label(k, 13f, C.muted), LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT))
        val t = label(v, 14f, C.text)
        t.setTextIsSelectable(true)
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pane.addView(r)
    }

    private fun btn(text: String, primary: Boolean, go: () -> Unit) {
        val b = button(text, primary)
        b.setOnClickListener { go() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
        lp.topMargin = dp(8)
        pane.addView(b, lp)
    }

    private fun show(d: JSONObject) {
        pane.removeAllViews()
        val kind = d.optString("kind", "both")
        val sub = d.optString("sub")
        if (intent.getBooleanExtra("new", false)) {
            val ok = label("✓ " + getString(R.string.user_ready, uname), 16f, C.green, true)
            ok.setPadding(0, 0, 0, dp(8))
            pane.addView(ok)
        }
        pane.addView(label(Net.flag(s.cc) + " " + s.name + "  ·  " + PUser.kindName(kind), 13f, C.muted))

        if (qr != null) {
            val iv = ImageView(this)
            iv.setImageBitmap(qr)
            iv.background = box(-0x1, dp(12).toFloat())
            iv.setPadding(dp(10), dp(10), dp(10), dp(10))
            val lp = LinearLayout.LayoutParams(dp(240), dp(240))
            lp.gravity = Gravity.CENTER_HORIZONTAL
            lp.setMargins(0, dp(14), 0, dp(4))
            pane.addView(iv, lp)
            val cap = label(getString(R.string.qr_page), 12f, C.muted)
            cap.gravity = Gravity.CENTER
            pane.addView(cap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        val exp = expText(d)
        val lim = d.optDouble("lim", 0.0)
        val data = if (lim > 0) "${fmt(lim)} GB" else getString(R.string.unlimited)
        cardExp = exp
        cardData = data
        val old = pane
        pane = card
        row(getString(R.string.username), uname)
        if (PUser.hasPw(kind)) row(getString(R.string.password), d.optString("pw"))
        if (PUser.hasX(kind) && d.optString("uuid").isNotEmpty()) row("UUID", d.optString("uuid"))
        row(getString(R.string.expires), exp)
        row(getString(R.string.data), data)
        val host = d.optString("whost").ifEmpty { d.optString("addr") }
        val ports = d.optJSONObject("ports")
        if ((kind == "ssh" || kind == "both") && ports != null) {
            row(getString(R.string.host), host)
            val p = listOf("SSH" to "SSH_PORT", "SSL" to "SSL_PORT", "WS" to "WS_PORT", "WS TLS" to "WSTLS_PORT", "UDPGW" to "UDPGW_PORT")
                .mapNotNull { (k, v) -> ports.optString(v).takeIf { it.isNotEmpty() }?.let { "$k $it" } }
            row(getString(R.string.ports), p.joinToString(" · "))
        }
        val uc = d.optJSONObject("uc")?.optString("line") ?: ""
        if (uc.isNotEmpty()) row("UDP Custom", uc)
        pane = old
        card.background = box(C.card, dp(20).toFloat(), C.line, 1)
        card.setPadding(dp(14), dp(8), dp(14), dp(8))
        val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        clp.topMargin = dp(12)
        pane.addView(card, clp)

        val text = buildString {
            append("👤 ").append(getString(R.string.username)).append(": ").append(uname).append('\n')
            if (PUser.hasPw(kind)) append("🔑 ").append(getString(R.string.password)).append(": ").append(d.optString("pw")).append('\n')
            append("📅 ").append(getString(R.string.expires)).append(": ").append(exp).append('\n')
            append("📦 ").append(getString(R.string.data)).append(": ").append(data).append('\n')
            if (uc.isNotEmpty()) append("📱 UDP Custom: ").append(uc).append('\n')
            if (sub.isNotEmpty()) append("🔗 ").append(sub)
        }
        btn(getString(R.string.share), true) { shareText(text) }
        if (sub.isNotEmpty()) {
            btn(getString(R.string.copy_user_link), false) { copy(sub) }
            if (qr != null) btn(getString(R.string.share_qr_img), false) { shareQr() }
            btn(getString(R.string.open_page), false) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sub))) } catch (e: Exception) { } }
        }
        val wg = d.optJSONObject("wg")?.optString("conf") ?: ""
        if (wg.isNotEmpty()) btn(getString(R.string.share_file, "WireGuard"), false) { shareFile("$uname.conf", "text/plain", wg.toByteArray()) }
        if (d.optJSONObject("ovpn") != null) btn(getString(R.string.share_file, "OpenVPN"), false) { ovpn() }
    }

    private fun fmt(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    private fun expText(d: JSONObject): String {
        val fd = d.optInt("fdays")
        val e = d.optString("exp", "never")
        return when {
            fd > 0 -> getString(R.string.first_use, fd)
            e == "never" -> getString(R.string.never_exp)
            else -> e
        }
    }

    private fun copy(t: String) {
        copySecret(t)
    }

    private fun shareText(t: String) {
        try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) } catch (e: Exception) { }
    }

    private fun shareFile(name: String, mime: String, data: ByteArray) {
        try {
            val dir = File(cacheDir, "share")
            dir.mkdirs()
            val f = File(dir, name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
            f.writeBytes(data)
            val uri = FileProvider.getUriForFile(this, "com.rexui.app.files", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show()
        }
    }

    private fun shareQr() {
        val b = qrCard(qr ?: return)
        val dir = File(cacheDir, "share")
        dir.mkdirs()
        val f = File(dir, "$uname.png")
        try {
            FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            shareFile("$uname.png", "image/png", f.readBytes())
        } catch (e: Exception) { }
    }

    /** 7: the QR with the user name, server, expiry and data written under it. */
    private fun qrCard(q: Bitmap): Bitmap {
        val w = 840
        val pad = 60
        val lines = listOf(
            Triple(uname, 52f, true),
            Triple(Net.flag(s.cc) + "  " + s.name, 34f, false),
            Triple("📅 " + getString(R.string.expires) + ": " + cardExp + "     📦 " + cardData, 30f, false),
        )
        val h = pad + q.height + 40 + lines.sumOf { (it.second * 1.5f).toInt() } + 70
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(out)
        cv.drawColor(android.graphics.Color.WHITE)
        cv.drawBitmap(q, ((w - q.width) / 2).toFloat(), pad.toFloat(), null)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.textAlign = android.graphics.Paint.Align.CENTER
        var y = (pad + q.height + 40).toFloat()
        for ((t, size, bold) in lines) {
            p.textSize = size
            p.color = if (bold) 0xFF0F172A.toInt() else 0xFF475569.toInt()
            p.typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            y += size
            cv.drawText(android.text.TextUtils.ellipsize(t, android.text.TextPaint(p), (w - 40).toFloat(), android.text.TextUtils.TruncateAt.END).toString(), w / 2f, y, p)
            y += size * 0.5f
        }
        p.textSize = 24f
        p.color = 0xFF7C3AED.toInt()
        p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        cv.drawText("ReXUI", w / 2f, h - 28f, p)
        return out
    }

    private fun ovpn() {
        pool.execute {
            val body = try { Api.call(s, "api/ovpn?name=" + URLEncoder.encode(uname, "UTF-8")).body } catch (e: Exception) { null }
            runOnUiThread {
                if (body == null || !body.contains("client")) Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show()
                else shareFile("$uname.ovpn", "application/x-openvpn-profile", body.toByteArray())
            }
        }
    }
}
