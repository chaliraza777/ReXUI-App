package com.rexui.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** Settings tab: alerts, app lock, servers backup, updates. */
class SettingsActivity : Base() {
    private val pool = newPool(1)
    private lateinit var pane: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(header(getString(R.string.tab_settings), false))
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(14), 0, dp(14), dp(24))
        val sv = ScrollView(this)
        sv.addView(pane)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        Nav.screen(this, root, 4)
        draw()
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { draw() } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }

    private fun item(c: LinearLayout, icon: String, title: String, sub: String, on: Boolean?, go: () -> Unit) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(0, dp(10), 0, dp(10))
        val ic = tile(icon, 23, C.accent, 12)
        r.addView(ic, LinearLayout.LayoutParams(dp(38), dp(38)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, dp(8), 0)
        col.addView(label(title, 15f, C.text))
        if (sub.isNotEmpty()) col.addView(label(sub, 12f, C.muted))
        r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (on != null) {
            val sw = LinearLayout(this)
            sw.gravity = if (on) Gravity.END else Gravity.START
            sw.background = box(if (on) C.fill else C.off, dp(14).toFloat())
            sw.setPadding(dp(3), dp(3), dp(3), dp(3))
            val knob = TextView(this)
            knob.background = box(android.graphics.Color.WHITE, dp(11).toFloat())
            sw.addView(knob, LinearLayout.LayoutParams(dp(22), dp(22)))
            r.addView(sw, LinearLayout.LayoutParams(dp(50), dp(28)))
        } else r.addView(label("›", 20f, C.muted))
        r.background = press(C.card, dp(10).toFloat())
        r.setOnClickListener { go() }
        c.addView(r)
    }

    private fun draw() {
        pane.removeAllViews()
        val c1 = card(pane, getString(R.string.notifications))
        item(c1, "🔔", getString(R.string.alerts), getString(R.string.alerts_sub), Store.alertsOn(this)) {
            val on = !Store.alertsOn(this)
            Store.setAlerts(this, on)
            if (on) { Alerts.schedule(this); askPerm() } else if (!Sharing.on(this) && !Golu.on(this)) Alerts.cancel(this)
            draw()
        }
        item(c1, "⚠", getString(R.string.sharing_alert), getString(R.string.sharing_sub), Sharing.on(this)) {
            val on = !Sharing.on(this)
            Sharing.setOn(this, on)
            if (on) { Alerts.schedule(this); askPerm() } else if (!Store.alertsOn(this) && !Golu.on(this)) Alerts.cancel(this)
            draw()
        }
        item(c1, "👻", getString(R.string.golu), getString(R.string.golu_sub), Golu.on(this)) {
            val on = !Golu.on(this)
            Golu.setOn(this, on)
            if (on) { Alerts.schedule(this); askPerm() } else if (!Store.alertsOn(this) && !Sharing.on(this)) Alerts.cancel(this)
            draw()
        }
        item(c1, "👻", getString(R.string.gc_btn), getString(R.string.gc_btn_sub), Chat.shown(this)) { Chat.setShown(this, !Chat.shown(this)); recreate() }
        item(c1, "📅", getString(R.string.expiry_reminder), getString(R.string.expiry_sub), Store.expiryOn(this)) {
            val on = !Store.expiryOn(this)
            Store.setExpiry(this, on)
            if (on) { Alerts.scheduleExpiry(this); askPerm() } else Alerts.cancelExpiry(this)
            draw()
        }
        item(c1, "📊", getString(R.string.daily_report), getString(R.string.rep_sub, Report.timeText(Report.time(this))), Report.on(this)) {
            val on = !Report.on(this)
            Report.setOn(this, on)
            if (on) { Report.schedule(this); askPerm() } else Report.cancel(this)
            draw()
        }
        if (Report.on(this)) item(c1, "🕛", getString(R.string.rep_time), Report.timeText(Report.time(this)), null) {
            val opts = listOf(21 * 60, 22 * 60, 23 * 60, 0)
            sheet("🕛 " + getString(R.string.rep_time), "", opts.map { m -> SheetItem(if (m == Report.time(this)) "●" else "○", Report.timeText(m), if (m == Report.time(this)) C.accent else C.text) {
                Report.setTime(this, m); Report.schedule(this, true); draw()
            } })
        }
        battery()
        val c2 = card(pane, getString(R.string.security))
        item(c2, "🔒", getString(R.string.app_lock), getString(R.string.lock_sub), Store.lockOn(this)) {
            val on = !Store.lockOn(this)
            if (on && !Lock.can(this)) { Toast.makeText(this, R.string.lock_none, Toast.LENGTH_LONG).show(); return@item }
            Store.setLock(this, on)
            if (on) Lock.markUnlocked()
            draw()
        }
        item(c2, "▣", getString(R.string.hide_screen), getString(R.string.hide_screen_sub), Store.flag(this, "secure")) {
            Store.setFlagTo(this, "secure", !Store.flag(this, "secure"))
            recreate()
        }
        val ct = card(pane, getString(R.string.theme))
        val t = Themes.get(this)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for (i in listOf(3, 1, 0)) {
            val b = LinearLayout(this)
            b.orientation = LinearLayout.VERTICAL
            b.gravity = Gravity.CENTER_HORIZONTAL
            val v = object : android.view.View(this) {
                val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(cv: android.graphics.Canvas) {
                    val w = width.toFloat(); val h = height.toFloat(); val rad = dp(15).toFloat(); val k = dp(1).toFloat()
                    val round = android.graphics.Path().also { it.addRoundRect(android.graphics.RectF(k, k, w - k, h - k), rad, rad, android.graphics.Path.Direction.CW) }
                    cv.save(); cv.clipPath(round)
                    cv.drawColor(if (i == 0) android.graphics.Color.BLACK else 0xFFF6F6F7.toInt())
                    if (i == 3) { val half = android.graphics.Path(); half.moveTo(w * 0.58f, 0f); half.lineTo(w, 0f); half.lineTo(w, h); half.lineTo(w * 0.42f, h); half.close(); pt.style = android.graphics.Paint.Style.FILL; pt.color = android.graphics.Color.BLACK; cv.drawPath(half, pt) }
                    cv.restore()
                    pt.style = android.graphics.Paint.Style.FILL; pt.color = 0xFF7C52F7.toInt(); cv.drawCircle(w / 2, h / 2, dp(10).toFloat(), pt)
                    pt.style = android.graphics.Paint.Style.STROKE; pt.strokeWidth = (if (i == t) dp(2) else dp(1)).toFloat(); pt.color = if (i == t) C.accent else C.line; cv.drawPath(round, pt)
                }
            }
            b.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)))
            val n = label(Themes.name(this, i), 13f, if (i == t) C.accent else C.muted, true)
            n.maxLines = 1
            n.gravity = Gravity.CENTER
            n.setPadding(0, dp(6), 0, 0)
            b.addView(n)
            b.setOnClickListener {
                if (i != Themes.get(this)) {
                    getSharedPreferences("rexui", MODE_PRIVATE).edit().putInt("theme", i).apply()
                    C.set(Themes.effective(this))
                    buzz()
                    recreate()
                }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(4), dp(2), dp(4), dp(2))
            row.addView(b, lp)
        }
        ct.addView(row)
        val cur = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-')
        val langs = listOf("" to getString(R.string.lang_system), "en" to "English", "fa" to "فارسی", "ru" to "Русский", "zh" to "中文", "ar" to "العربية")
        item(ct, "🌐", getString(R.string.language), langs.firstOrNull { it.first == cur }?.second ?: langs[0].second, null) {
            sheet("🌐 " + getString(R.string.language), "", langs.map { (k, n) -> SheetItem(if (k == cur) "●" else "○", n, if (k == cur) C.accent else C.text) {
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(k))
            } })
        }
        val fonts = listOf(0.9f to R.string.font_small, 1f to R.string.font_normal, 1.15f to R.string.font_large)
        val fc = getSharedPreferences("rexui", MODE_PRIVATE).getFloat("font", 1f)
        item(ct, "Aa", getString(R.string.font_size), getString(fonts.firstOrNull { it.first == fc }?.second ?: R.string.font_normal), null) {
            sheet("Aa " + getString(R.string.font_size), "", fonts.map { (v, n) -> SheetItem(if (v == fc) "●" else "○", getString(n), if (v == fc) C.accent else C.text) {
                getSharedPreferences("rexui", MODE_PRIVATE).edit().putFloat("font", v).apply()
                Fonts.load(this)
                recreate()
            } })
        }
        val c3 = card(pane, getString(R.string.servers_backup))
        item(c3, "🔄", getString(R.string.pb_weekly), getString(R.string.pb_sub, PhoneBackup.where(this)) + PhoneBackup.lastAll(this).let { t -> if (!PhoneBackup.on(this) || t <= 0) "" else "\n" + getString(R.string.pb_last, java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))) }, PhoneBackup.on(this)) {
            val on = !PhoneBackup.on(this)
            PhoneBackup.setOn(this, on)
            if (on) backupNow()
            draw()
        }
        if (PhoneBackup.hasAny(this)) item(c3, "⤴", getString(R.string.pb_share), getString(R.string.pb_share_sub), null) { shareBackup() }
        item(c3, "⬆", getString(R.string.export), getString(R.string.export_sub), null) { exportStart() }
        item(c3, "⬇", getString(R.string.import_), getString(R.string.import_sub), null) { importStart() }
        val c4 = card(pane, getString(R.string.about))
        val v = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
        val nv = Updater.pending(this)
        item(c4, if (nv != null) "●" else "⟳", if (nv != null) getString(R.string.update_ready, nv) else getString(R.string.check_update), "ReXUI App v$v", null) { checkUpdate(true) }
        item(c4, "🧪", getString(R.string.test_upd), getString(R.string.test_upd_sub), Updater.testOn(this)) {
            val on = !Updater.testOn(this)
            Store.setFlagTo(this, "test_upd", on)
            Store.setNewVer(this, 0, "")   // what was found belongs to the other choice
            draw()
            if (on) checkUpdate(true)
        }
        item(c4, "✨", getString(R.string.whats_new), "v$v", null) { showWhatsNew() }
        item(c4, "📄", PayText.t(this, "How to set up payloads"), "V2Ray · SSH · OpenVPN", null) { startActivity(Intent(this, PayloadActivity::class.java)) }
        item(c4, "★", "GitHub", "© 2026 Ali (chaliraza777) · GPL-3.0\ngithub.com/chaliraza777/ReXUI-App", null) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/chaliraza777/ReXUI-App"))) } catch (e: Exception) { }
        }
        for ((e, n, u) in listOf(Triple("🖥", "ReXUI Panel", "github.com/chaliraza777/ReXUI"), Triple("🛡", "ReX VPN", "github.com/chaliraza777/ReXVPN/releases/latest"), Triple("💬", "Telegram", "t.me/ReXUI_Support")))
            item(c4, e, n, u.removeSuffix("/releases/latest"), null) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://$u"))) } catch (x: Exception) { } }
        // the credit line of the owner, like in the panel
        val by = android.text.SpannableStringBuilder(PayText.t(this, "Made by") + " Ali 🤝 Claude")
        for (n in listOf("Ali", "Claude")) { val at = by.indexOf(n); by.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + n.length, 0); by.setSpan(android.text.style.ForegroundColorSpan(C.accent), at, at + n.length, 0) }
        pane.addView(label(by, 13f, C.muted).also { it.gravity = Gravity.CENTER; it.setPadding(0, dp(14), 0, dp(6)) })
    }

    private fun awake() = getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) != false

    /** The phone may put the app to sleep: alerts and reports come late then. One tap asks Android to let it work. */
    private fun battery() {
        val c = card(pane, "")
        if (awake()) {
            item(c, "🔋", getString(R.string.bat_title), getString(R.string.bat_ok) + "\n" + getString(R.string.bat_more), null) { appPage() }
            return
        }
        c.background = box(C.card, dp(20).toFloat(), C.accent, maxOf(2, dp(1)))
        val r = LinearLayout(this)
        r.addView(tile("🔋", 23, C.accent, 12), LinearLayout.LayoutParams(dp(38), dp(38)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, 0, 0)
        col.addView(label(getString(R.string.bat_title), 15f, C.text, true))
        col.addView(label(getString(R.string.bat_sub), 13f, C.muted).also { it.setPadding(0, dp(3), 0, 0) })
        r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c.addView(r)
        val b = button(getString(R.string.bat_allow), true)
        b.setOnClickListener {
            try { startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (e: Exception) { try { startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (x: Exception) { appPage() } }
        }
        c.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).also { it.topMargin = dp(12) })
    }

    private fun appPage() { try { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } catch (e: Exception) { } }

    /** The newest backup of one server (asks which one when there are more). */
    private fun shareBackup() {
        val l = Store.load(this).filter { PhoneBackup.newest(this, it) != null }
        if (l.size < 2) shareLatestBackup(l.firstOrNull())
        else sheet("⤴ " + getString(R.string.pb_share), getString(R.string.server), l.map { s -> SheetItem(Net.flag(s.cc), s.name) { shareLatestBackup(s) } })
    }

    private fun shareLatestBackup(s: Server?) {
        pool.execute {
            val f = if (s == null) null else PhoneBackup.latestPlain(applicationContext, s)
            runOnUiThread {
                if (f == null) { Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                try {
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "com.rexui.app.files", f)
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json")
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                } catch (e: Exception) { Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun askPerm() {
        if (Alerts.allowed(this)) return
        val p = Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(p), 9) else notOn()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 9 && !Alerts.allowed(this)) notOn()
    }

    /** The switch is on, but the phone lets nothing through: say it and show the way. */
    private fun notOn() {
        AlertDialog.Builder(this).setTitle("🔔 " + getString(R.string.notifications)).setMessage(R.string.notif_off)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                try { startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)) } catch (e: Exception) { appPage() } }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun form(): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        return box
    }

    private fun field(box: LinearLayout, hint: Int, type: Int, v: String): EditText {
        val e = input(getString(hint), type, v)
        box.addView(withEye(e))
        return e
    }

    private fun note(box: LinearLayout, text: Int): TextView {
        val t = TextView(this)
        t.textSize = 13f
        t.setTextColor(C.muted)
        t.setPadding(0, dp(8), 0, dp(4))
        t.setText(text)
        box.addView(t)
        return t
    }

    // ---- Backup ----
    private fun askPw(onOk: (String) -> Unit) {
        val box = form()
        val pw = field(box, R.string.backup_pw, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, "")
        val msg = note(box, R.string.backup_hint)
        val d = AlertDialog.Builder(this).setTitle(R.string.backup_pw).setView(box)
            .setPositiveButton(android.R.string.ok, null).setNegativeButton(R.string.cancel, null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p = pw.text.toString()
                if (p.length < 6) { msg.setTextColor(C.red); msg.setText(R.string.err_pw); return@setOnClickListener }
                d.dismiss(); onOk(p)
            }
        }
        d.show()
    }

    private fun exportStart() {
        askPw { p ->
            pendingPw = p
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "rexui-servers.json")
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(i, 21)
            } catch (e: Exception) { }
        }
    }

    private fun importStart() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, 22)
        } catch (e: Exception) { }
    }

    /** Backup of every server to this phone now (in the background). */
    private fun backupNow() {
        Toast.makeText(this, R.string.pb_working, Toast.LENGTH_SHORT).show()
        val c = applicationContext
        pool.execute {
            val servers = Store.load(c)
            val bad = servers.mapNotNull { s -> PhoneBackup.take(c, s)?.let { s.name } }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                Toast.makeText(this, if (bad.isEmpty()) getString(R.string.pb_done, servers.size, PhoneBackup.where(c)) else getString(R.string.pb_some_failed, bad.joinToString(", ")), Toast.LENGTH_LONG).show()
                draw()
            }
        }
    }

    private companion object {
        /** export password while the file picker is open (kept when the phone rebuilds this screen) */
        var pendingPw = ""
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        if (requestCode == 21) {
            val pw = pendingPw
            pendingPw = ""
            // the app was closed behind the file picker: never write a file with an empty password
            if (pw.isEmpty()) {
                try { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) } catch (e: Exception) { }
                Toast.makeText(this, R.string.export_again, Toast.LENGTH_LONG).show()
                return
            }
            val servers = Store.load(this)
            pool.execute {
                val ok = try {
                    val text = Backup.export(servers, pw)
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                } catch (e: Exception) { false }
                runOnUiThread { Toast.makeText(this, if (ok) R.string.exported else R.string.download_fail, Toast.LENGTH_LONG).show() }
            }
        } else if (requestCode == 22) {
            val text = try { contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } } catch (e: Exception) { null }
            if (text == null) { Toast.makeText(this, R.string.import_fail, Toast.LENGTH_LONG).show(); return }
            askPw { p ->
                pool.execute {
                    val got = try { Backup.import(text, p) } catch (e: Exception) { null }
                    runOnUiThread {
                        if (got == null) { Toast.makeText(this, R.string.import_fail, Toast.LENGTH_LONG).show(); return@runOnUiThread }
                        fun same(l: List<Server>, s: Server) = l.indexOfFirst { it.url == s.url && it.user == s.user }
                        fun take(over: Boolean) {
                            val l = Store.load(this); var n = 0
                            for (s in got) {
                                val i = same(l, s)
                                if (i < 0) { l.add(s); n++ } else if (over) { s.id = l[i].id; l[i] = s; n++ }
                            }
                            Store.save(this, l)
                            Toast.makeText(this, getString(R.string.imported, n), Toast.LENGTH_LONG).show()
                        }
                        // a file may bring another login or certificate for a server that is here already: never without a word
                        val now = Store.load(this)
                        val other = got.filter { s -> val i = same(now, s); i >= 0 && (now[i].pass != s.pass || now[i].pin != s.pin) }
                        if (other.isEmpty() || isFinishing || isDestroyed) { take(false); return@runOnUiThread }
                        AlertDialog.Builder(this).setTitle(R.string.imp_t).setCancelable(false)
                            .setMessage(getString(R.string.imp_q) + "\n\n" + other.take(20).joinToString("\n") { "• " + it.name + " (" + it.url.substringAfter("//").substringBefore('/') + ")" })
                            .setPositiveButton(R.string.imp_keep) { _, _ -> take(false) }
                            .setNegativeButton(R.string.imp_over) { _, _ -> take(true) }.show()
                    }
                }
            }
        }
    }

}
