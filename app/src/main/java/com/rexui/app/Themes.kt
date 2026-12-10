package com.rexui.app

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity

/** 0 dark, 1 light, 2 purple. One tap on the header button goes to the next one. */
object Themes {
    fun get(c: Context) = c.getSharedPreferences("rexui", Context.MODE_PRIVATE).getInt("theme", 0)
    fun style(t: Int) = when (t) { 1 -> R.style.Theme_RX_Light; 2 -> R.style.Theme_RX_Purple; else -> R.style.Theme_RX }
    fun next(c: Context) {
        val t = (get(c) + 1) % 3
        c.getSharedPreferences("rexui", Context.MODE_PRIVATE).edit().putInt("theme", t).apply()
        C.set(t)
    }
    fun name(c: Context, t: Int) = c.getString(when (t) { 1 -> R.string.theme_light; 2 -> R.string.theme_purple; else -> R.string.theme_dark })
}

/** Every screen: the chosen theme, and no screenshots / recent-apps preview when "Hide screen" is on. */
open class Base : AppCompatActivity() {
    private var shown = -1
    private var secure = false

    override fun onCreate(savedInstanceState: Bundle?) {
        shown = Themes.get(this)
        C.set(shown)
        setTheme(Themes.style(shown))
        super.onCreate(savedInstanceState)
        applySecure()
    }

    private fun applySecure() {
        secure = Store.flag(this, "secure")
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onResume() {
        super.onResume()
        if (Themes.get(this) != shown) { recreate(); return }
        if (Store.flag(this, "secure") != secure) applySecure()
    }
}
