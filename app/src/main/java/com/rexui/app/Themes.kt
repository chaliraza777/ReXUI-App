package com.rexui.app

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity

/** 0 dark, 1 white, 3 like the phone. One tap on the header button goes to the other one. (2 was Purple: it is Dark now.) */
object Themes {
    fun get(c: Context) = c.getSharedPreferences("rexui", Context.MODE_PRIVATE).getInt("theme", 3).let { if (it == 2) 0 else it }   // new installs follow the phone
    /** 4: theme 3 = follow the phone (dark or light). */
    fun effective(c: Context): Int {
        val t = get(c)
        if (t != 3) return t
        val night = (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        return if (night) 0 else 1
    }
    fun style(t: Int) = if (t == 1) R.style.Theme_RX_Light else R.style.Theme_RX
    fun next(c: Context) {
        val t = if (effective(c) == 1) 0 else 1
        c.getSharedPreferences("rexui", Context.MODE_PRIVATE).edit().putInt("theme", t).apply()
        C.set(t)
    }
    fun name(c: Context, t: Int) = c.getString(when (t) { 1 -> R.string.theme_light; 3 -> R.string.theme_auto; else -> R.string.theme_dark })
}

/** Every screen: the chosen theme, and no screenshots / recent-apps preview when "Hide screen" is on. */
open class Base : AppCompatActivity() {
    private var shown = -1
    private var shownEff = -1
    private var font = 1f
    private var secure = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Crash.install(applicationContext)
        Fonts.load(this)
        font = Fonts.scale
        shown = Themes.get(this)
        val eff = Themes.effective(this)
        shownEff = eff
        C.set(eff)
        setTheme(Themes.style(eff))
        super.onCreate(savedInstanceState)
        supportActionBar?.elevation = 0f
        applySecure()
    }

    private fun applySecure() {
        secure = Store.flag(this, "secure")
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** "Hide screen": a box that opens is a window of its own and needs the same mark. */
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has || !secure || android.os.Build.VERSION.SDK_INT < 29) return
        try {
            for (v in android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                val lp = v.layoutParams as? WindowManager.LayoutParams ?: continue
                if (lp.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) continue
                lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_SECURE
                windowManager.updateViewLayout(v, lp)
            }
        } catch (e: Exception) { }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        Talk.heard(requestCode, resultCode, data)
    }

    override fun onStart() { super.onStart(); Mood.open() }
    override fun onStop() { super.onStop(); Mood.close(); if (isFinishing) Mood.over() }
    override fun onDestroy() { super.onDestroy(); if (isFinishing) Mood.over() }

    override fun onResume() {
        super.onResume()
        if (Themes.get(this) != shown || Themes.effective(this) != shownEff || Fonts.scale != font) { recreate(); return }
        if (Store.flag(this, "secure") != secure) applySecure()
        // back from "Install unknown apps" with the permission: the update goes on by itself
        Updater.waiting?.let { r -> if (packageManager.canRequestPackageInstalls()) { Updater.waiting = null; updateInApp(r) } }
    }
}
