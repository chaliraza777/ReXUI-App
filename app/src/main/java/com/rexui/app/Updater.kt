package com.rexui.app

import android.content.Context
import android.os.Build
import org.json.JSONObject

/** Looks for a newer APK in the GitHub releases of this app. */
object Updater {
    /** a newer version was found earlier (shown as a dot on the Settings tab) */
    fun pending(c: Context): String? {
        val (code, name) = Store.newVer(c)
        val cur = try { current(c) } catch (e: Exception) { return null }
        return if (code > cur && name.isNotEmpty()) name else null
    }

    private const val API = "https://api.github.com/repos/chaliraza777/ReXUI-App/releases/latest"

    class Rel(val code: Long, val name: String, val url: String, val notes: String = "")

    /** Release text (markdown) as plain lines: "- x" -> "• x", no #, ** or links. */
    fun clean(md: String): String = md.lines().map { l ->
        var t = l.trim().replace("**", "").replace("`", "")
        t = Regex("\\[([^\\]]+)\\]\\([^)]*\\)").replace(t) { it.groupValues[1] }
        when {
            t.startsWith("#") -> t.trimStart('#').trim()
            t.startsWith("- ") || t.startsWith("* ") -> "• " + t.substring(2)
            else -> t
        }
    }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()

    /** notes of one version (for "What's new" in Settings). */
    fun notes(tag: String): String? = try {
        val r = Net.req("https://api.github.com/repos/chaliraza777/ReXUI-App/releases/tags/$tag", "", timeout = 8000)
        if (r.code != 200) null else clean(JSONObject(r.body).optString("body"))
    } catch (e: Exception) { null }

    fun current(c: Context): Long {
        val p = c.packageManager.getPackageInfo(c.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) return p.longVersionCode
        @Suppress("DEPRECATION") val v = p.versionCode
        return v.toLong()
    }

    fun latest(): Rel? = try {
        val r = Net.req(API, "", timeout = 8000)
        if (r.code != 200) null
        else {
            val j = JSONObject(r.body)
            val tag = j.optString("tag_name")
            val n = tag.substringAfterLast('.').toLongOrNull()
            var url = j.optString("html_url")
            val a = j.optJSONArray("assets")
            if (a != null) for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val u = o.optString("browser_download_url")
                if (o.optString("name").endsWith(".apk") && u.startsWith(DL)) { url = u; break }   // only this repo's own files
            }
            if (n == null) null else Rel(n, tag.removePrefix("v"), url, clean(j.optString("body")))
        }
    } catch (e: Exception) {
        null
    } ?: fromPage()

    private const val DL = "https://github.com/chaliraza777/ReXUI-App/releases/download/"
    /** GitHub's API allows few checks per IP: the releases page tells the latest tag too. */
    fun fromPage(): Rel? = try {
        val c = java.net.URL("https://github.com/chaliraza777/ReXUI-App/releases/latest").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.instanceFollowRedirects = false; c.setRequestProperty("User-Agent", "ReXUI-App")
        val loc = try { c.responseCode; c.getHeaderField("Location") ?: "" } finally { c.disconnect() }
        val tag = loc.substringAfter("/releases/tag/", "").substringBefore('?')
        val n = tag.substringAfterLast('.').toLongOrNull()
        if (n == null || !tag.matches(Regex("v\\d+\\.\\d+\\.\\d+"))) null
        else Rel(n, tag.removePrefix("v"), DL + tag + "/ReXUI-App-" + tag.removePrefix("v") + ".apk")
    } catch (e: Exception) { null }

    /** Download the APK (progress 0..100, -1 unknown), hand it to the installer, delete the file. */
    /** Same package, newer version, and signed by the same key as the installed app. */
    private fun verifyApk(a: android.app.Activity, f: java.io.File) {
        val pm = a.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            else @Suppress("DEPRECATION") android.content.pm.PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(f.absolutePath, flags) ?: throw Exception("bad update file")
        if (info.packageName != a.packageName) throw Exception("wrong app in update")
        val newCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        if (newCode <= current(a)) throw Exception("update is not newer")
        fun certs(pi: android.content.pm.PackageInfo): Set<String> =
            if (Build.VERSION.SDK_INT >= 28) pi.signingInfo?.apkContentsSigners?.map { Net.sha256(it.toByteArray()) }?.toSet() ?: emptySet()
            else @Suppress("DEPRECATION") pi.signatures?.map { Net.sha256(it.toByteArray()) }?.toSet() ?: emptySet()
        val mine = certs(pm.getPackageInfo(a.packageName, flags))
        val theirs = certs(info)
        if (mine.isEmpty() || theirs.isEmpty() || mine.intersect(theirs).isEmpty()) throw Exception("update signature does not match")
    }

    private val installing = java.util.concurrent.atomic.AtomicBoolean(false)

    fun install(a: android.app.Activity, apk: String, cancel: () -> Boolean, progress: (Int, Long) -> Unit, done: (String?) -> Unit) {
        if (!installing.compareAndSet(false, true)) { done("Update already downloading"); return }
        Thread {
            val f = java.io.File(a.cacheDir, "update.apk")
            var sessionId = -1
            var err: String? = null
            try {
                if (!apk.startsWith(DL)) throw Exception("untrusted update address")
                var url = apk; var h: java.net.HttpURLConnection? = null
                for (hop in 0 until 6) {   // GitHub sends the file from another address
                    val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = false
                    c.setRequestProperty("User-Agent", "ReXUI-App")
                    val code = c.responseCode
                    if (code in 300..399) {
                        val next = java.net.URL(java.net.URL(url), c.getHeaderField("Location"))
                        val hosts = setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
                        if (next.protocol != "https" || next.host !in hosts) { c.disconnect(); throw Exception("untrusted redirect") }
                        url = next.toString(); c.disconnect(); continue
                    }
                    if (code != 200) throw Exception("HTTP $code")
                    h = c; break
                }
                val c = h ?: throw Exception("too many redirects")
                val total = c.contentLengthLong
                if (total > 100L * 1024 * 1024) { c.disconnect(); throw Exception("update too large") }
                try {
                    c.inputStream.use { inp -> f.outputStream().use { out ->
                        val b = ByteArray(65536); var got = 0L; var last = -2
                        while (true) {
                            if (cancel()) throw Exception("cancelled")
                            val k = inp.read(b); if (k < 0) break
                            out.write(b, 0, k); got += k
                            if (got > 100L * 1024 * 1024) throw Exception("update too large")
                            val pct = if (total > 0) (got * 100 / total).toInt() else -1
                            if (pct != last) { last = pct; val g = got; a.runOnUiThread { progress(pct, g) } }
                        }
                        if (total > 0 && got < total) throw Exception("download cut off")
                    } }
                } finally { c.disconnect() }
                verifyApk(a, f)
                val pi = a.packageManager.packageInstaller
                val sp = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                sp.setAppPackageName(a.packageName)
                if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val sid = pi.createSession(sp)
                sessionId = sid
                pi.openSession(sid).use { s ->
                    s.openWrite("base.apk", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out, 65536) }; s.fsync(out) }
                    val fl = android.app.PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
                    s.commit(android.app.PendingIntent.getBroadcast(a, sid, android.content.Intent(a, InstallReceiver::class.java), fl).intentSender)
                }
            } catch (e: Throwable) {
                err = if (e.message == "cancelled") "" else "Update failed: " + (e.message ?: "download error")
                if (sessionId >= 0) try { a.packageManager.packageInstaller.abandonSession(sessionId) } catch (x: Exception) { }
            } finally { f.delete(); installing.set(false) }   // the downloaded APK never stays on the phone
            a.runOnUiThread { done(err) }
        }.start()
    }
}

/** The installer answers here: ask the user to confirm, or say what went wrong. */
class InstallReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: android.content.Intent) {
        val st = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE)
        if (st == android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)
            if (confirm != null) { confirm.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK); try { c.startActivity(confirm) } catch (e: Exception) { } }
        } else if (st != android.content.pm.PackageInstaller.STATUS_SUCCESS && st != android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED) {
            android.widget.Toast.makeText(c, "Update not installed" + (i.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { ": $it" } ?: ""), android.widget.Toast.LENGTH_LONG).show()
        }
    }
}

/** Look for a new version and offer the download. manual = say so when already up to date. */
fun android.app.Activity.checkUpdate(manual: Boolean) {
    Thread {
        val r = Updater.latest()
        val cur = try { Updater.current(this) } catch (e: Exception) { 0L }
        if (r != null) Store.setNewVer(this, r.code, r.name)
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (r != null && r.code > cur) {
                androidx.appcompat.app.AlertDialog.Builder(this).setTitle(R.string.update_title)
                    .setMessage(getString(R.string.update_msg, r.name) + (if (r.notes.isNotEmpty()) "\n\n" + getString(R.string.whats_new) + "\n" + r.notes else ""))
                    .setPositiveButton(R.string.download) { _, _ -> updateInApp(r) }
                    .setNegativeButton(R.string.later, null).show()
            } else if (manual) android.widget.Toast.makeText(this, if (r == null) R.string.offline else R.string.latest, android.widget.Toast.LENGTH_SHORT).show()
        }
    }.start()
}

/** Update inside the app: progress, install, the APK is deleted after. */
fun android.app.Activity.updateInApp(r: Updater.Rel) {
    if (!r.url.endsWith(".apk")) { try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(r.url))) } catch (e: Exception) { }; return }
    if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
        android.widget.Toast.makeText(this, "Allow ReXUI App to install updates, then tap Download again", android.widget.Toast.LENGTH_LONG).show()
        try { startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName"))) } catch (e: Exception) { }
        return
    }
    val pad = (20 * resources.displayMetrics.density).toInt()
    val col = android.widget.LinearLayout(this); col.orientation = android.widget.LinearLayout.VERTICAL; col.setPadding(pad, pad / 2, pad, 0)
    val t = android.widget.TextView(this); t.text = "Downloading v" + r.name + "…"; col.addView(t)
    val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); bar.max = 100; col.addView(bar)
    var cancelled = false
    val d = androidx.appcompat.app.AlertDialog.Builder(this).setTitle(R.string.update_title).setView(col).setCancelable(false)
        .setNegativeButton(android.R.string.cancel) { _, _ -> cancelled = true }.show()
    Updater.install(this, r.url, { cancelled },
        progress = { pct, got ->
            bar.isIndeterminate = pct < 0; if (pct >= 0) bar.progress = pct
            t.text = "Downloading v" + r.name + "…  " + (if (pct >= 0) "$pct%  ·  " else "") + String.format(java.util.Locale.US, "%.1f MB", got / 1048576.0)
        },
        done = { err ->
            try { d.dismiss() } catch (e: Exception) { }
            if (err == null) android.widget.Toast.makeText(this, "Installing…", android.widget.Toast.LENGTH_SHORT).show()
            else if (err.isNotEmpty()) android.widget.Toast.makeText(this, err, android.widget.Toast.LENGTH_LONG).show()
        })
}

/** "What's new" in this version (from its GitHub release). */
fun android.app.Activity.showWhatsNew() {
    val v = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    android.widget.Toast.makeText(this, R.string.working, android.widget.Toast.LENGTH_SHORT).show()
    Thread {
        val n = Updater.notes("v$v")
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle(getString(R.string.whats_new) + " · v" + v)
                .setMessage(if (n.isNullOrEmpty()) getString(R.string.offline) else n)
                .setPositiveButton(android.R.string.ok, null).show()
        }
    }.start()
}
