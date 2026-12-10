package com.rexui.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.appcompat.app.AlertDialog
import java.io.File

/** If the app ever crashes, keep the error and show it on the next start (so it can be sent and fixed). */
object Crash {
    private var on = false

    fun install(c: Context) {
        if (on) return
        on = true
        val f = File(c.applicationContext.filesDir, "crash.txt")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val v = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName } catch (x: Exception) { "" }
                f.writeText("ReXUI App $v · Android ${android.os.Build.VERSION.RELEASE}\n" + android.util.Log.getStackTraceString(e).take(4000))
            } catch (x: Throwable) { }
            prev?.uncaughtException(t, e)
        }
    }

    fun showLast(a: Activity) {
        val f = File(a.filesDir, "crash.txt")
        if (!f.exists()) return
        val text = try { f.readText() } catch (e: Exception) { "" }
        f.delete()
        if (text.isEmpty()) return
        val tv = a.label(text, 11f, C.text)
        tv.typeface = android.graphics.Typeface.MONOSPACE
        tv.setTextIsSelectable(true)
        tv.setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(8))
        val sv = android.widget.ScrollView(a)
        sv.addView(tv)
        AlertDialog.Builder(a).setTitle(R.string.crash_title).setView(sv)
            .setPositiveButton(R.string.copy) { _, _ ->
                (a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ReXUI crash", text))
            }
            .setNegativeButton(android.R.string.ok, null).show()
    }
}
