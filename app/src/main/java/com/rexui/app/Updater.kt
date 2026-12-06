package com.rexui.app

import android.content.Context
import android.os.Build
import org.json.JSONObject

/** Looks for a newer APK in the GitHub releases of this app. */
object Updater {
    private const val API = "https://api.github.com/repos/chaliraza777/ReXUI-App/releases/latest"

    class Rel(val code: Long, val name: String, val url: String)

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
            if (n == null) null else Rel(n, tag.removePrefix("v"), url)
        }
    } catch (e: Exception) {
        null
    }
}
