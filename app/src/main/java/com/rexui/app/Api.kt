package com.rexui.app

import android.webkit.CookieManager
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Talks to a panel with its own API, using the panel's session cookie (shared with the panel screen).
 * Logs in by itself when there is no session (a panel forgets them when it restarts). After a wrong password it waits 30 minutes,
 * so this phone is never blocked by the panel; new login data of the server is tried at once.
 */
object Api {
    class TwoFa : Exception("2FA")
    /** login data -> (not before this time, what to say until then) */
    private val wait = ConcurrentHashMap<String, Pair<Long, Exception>>()
    private val locks = ConcurrentHashMap<String, Any>()

    private fun cookie(s: Server): String? = try { CookieManager.getInstance().getCookie(s.url) } catch (e: Exception) { null }

    fun saveSid(s: Server, sid: String) {
        try {
            val path = try { URL(s.url).path.ifEmpty { "/" } } catch (e: Exception) { "/" }
            val cm = CookieManager.getInstance()
            cm.setCookie(s.url, "$sid; Path=$path; Secure; HttpOnly")
            cm.flush()
        } catch (e: Exception) { }
    }

    /** A new session. [dead] = the cookie that did not work any more. Many screens and threads ask at the same moment: only one logs in, the others take its session. */
    fun login(s: Server, dead: String? = null): String = synchronized(locks.getOrPut(s.id) { Any() }) {
        cookie(s)?.takeIf { it.isNotEmpty() && it != dead }?.let { return it }
        val k = listOf(s.url, s.user, s.pass).joinToString("\u0001")
        wait[k]?.let { (t, e) -> if (System.currentTimeMillis() < t) throw e }
        fun hold(min: Double, e: Exception): Exception { wait[k] = System.currentTimeMillis() + (min * 60_000).toLong() to e; return e }
        val sid = try { Net.login(s.url, s.pin, s.user, s.pass) } catch (e: Net.Msg) {
            throw when (e.code) { 401, 403 -> hold(30.0, Net.Msg("login")); 429 -> hold(10.0, e); else -> hold(0.3, e) }   // anything else: the panel is just starting
        }
        if (sid.isEmpty()) throw hold(1.0, TwoFa())
        wait.remove(k)
        saveSid(s, sid)
        return sid
    }

    /** GET or POST an api path; on 401 log in once and try again. Throws Net.Msg with the panel's error text. */
    fun call(s: Server, path: String, body: JSONObject? = null, timeout: Int = 15000): Net.Res {
        var ck = cookie(s); var dead: String? = null
        for (i in 0..1) {
            if (ck.isNullOrEmpty()) ck = login(s, dead)
            val r = Net.req(s.url + path, s.pin, if (body != null) "POST" else "GET", body?.toString(), timeout, cookie = ck)
            if (r.code == 401 && i == 0) { dead = ck; ck = null; continue }
            if (r.code >= 400) {
                val e = try { JSONObject(r.body).optString("e") } catch (x: Exception) { "" }
                throw Net.Msg(e.ifEmpty { "HTTP " + r.code })
            }
            return r
        }
        throw Net.Msg("login")
    }

    fun json(s: Server, path: String, body: JSONObject? = null, timeout: Int = 15000): JSONObject = JSONObject(call(s, path, body, timeout).body)
}
