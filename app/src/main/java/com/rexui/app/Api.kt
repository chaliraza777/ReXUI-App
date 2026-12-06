package com.rexui.app

import android.webkit.CookieManager
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Talks to a panel with its own API, using the panel's session cookie (shared with the panel screen).
 * Logs in by itself when there is no session, at most once per 30 minutes after a failed login.
 */
object Api {
    class TwoFa : Exception("2FA")
    private val badLogin = ConcurrentHashMap<String, Long>()

    private fun cookie(s: Server): String? = try { CookieManager.getInstance().getCookie(s.url) } catch (e: Exception) { null }

    fun saveSid(s: Server, sid: String) {
        try {
            val path = try { URL(s.url).path.ifEmpty { "/" } } catch (e: Exception) { "/" }
            val cm = CookieManager.getInstance()
            cm.setCookie(s.url, "$sid; Path=$path; Secure; HttpOnly")
            cm.flush()
        } catch (e: Exception) { }
    }

    private fun login(s: Server): String {
        val t = badLogin[s.id]
        if (t != null && System.currentTimeMillis() - t < 30 * 60_000L) throw Net.Msg("login")
        val sid = try { Net.login(s.url, s.pin, s.user, s.pass) } catch (e: Net.Msg) {
            badLogin[s.id] = System.currentTimeMillis(); throw e
        }
        if (sid.isEmpty()) throw TwoFa()
        badLogin.remove(s.id)
        saveSid(s, sid)
        return sid
    }

    /** GET or POST an api path; on 401 log in once and try again. Throws Net.Msg with the panel's error text. */
    fun call(s: Server, path: String, body: JSONObject? = null, timeout: Int = 15000): Net.Res {
        var ck = cookie(s)
        for (i in 0..1) {
            if (ck.isNullOrEmpty()) ck = login(s)
            val r = Net.req(s.url + path, s.pin, if (body != null) "POST" else "GET", body?.toString(), timeout, cookie = ck)
            if (r.code == 401 && i == 0) { ck = null; continue }
            if (r.code >= 400) {
                val e = try { JSONObject(r.body).optString("e") } catch (x: Exception) { "" }
                throw Net.Msg(e.ifEmpty { "HTTP " + r.code })
            }
            return r
        }
        throw Net.Msg("login")
    }

    fun json(s: Server, path: String, body: JSONObject? = null): JSONObject = JSONObject(call(s, path, body).body)
}
