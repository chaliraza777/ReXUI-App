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
                if (o.optString("name").endsWith(".apk")) { url = o.optString("browser_download_url"); break }
            }
            if (n == null) null else Rel(n, tag.removePrefix("v"), url, clean(j.optString("body")))
        }
    } catch (e: Exception) {
        null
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
                    .setPositiveButton(R.string.download) { _, _ ->
                        try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(r.url))) } catch (e: Exception) { }
                    }
                    .setNegativeButton(R.string.later, null).show()
            } else if (manual) android.widget.Toast.makeText(this, if (r == null) R.string.offline else R.string.latest, android.widget.Toast.LENGTH_SHORT).show()
        }
    }.start()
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
