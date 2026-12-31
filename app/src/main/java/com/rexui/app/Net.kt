package com.rexui.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

object Net {
    /** [code] = the HTTP answer it came with (0 = not from an answer). */
    class Msg(m: String, val code: Int = 0) : Exception(m)
    class PinError(val seen: String = "") : Exception("certificate changed")

    class Res(val code: Int, val body: String, val ms: Long, val pin: String, val pinned: Boolean, val sid: String = "")

    class Stats(val users: Int, val online: Int, val cpu: Int, val ram: Int, val today: Double,
                val month: Double, val rx: Double, val tx: Double, val uptime: Double = 0.0,
                /** panel's own ReXUI version / newer one on GitHub ("" = none), Xray version, panel uptime % (7 days, -1 unknown). */
                val rxCur: String = "", val rxNew: String = "", val xver: String = "", val upPct: Double = -1.0, val disk: Int = 0,
                /** traffic of the last minutes, one number every 5 seconds (the panel's own history) */
                val flow: List<Double> = listOf(), val flowDown: List<Double> = listOf(), val flowUp: List<Double> = listOf(),
                /** how many things Rex Assistant would point at */
                val look: Int = 0) {
        fun toJson(): JSONObject = JSONObject().put("users", users).put("online", online).put("cpu", cpu).put("ram", ram)
            .put("today", today).put("month", month).put("rx", rx).put("tx", tx).put("uptime", uptime)
            .put("rxCur", rxCur).put("rxNew", rxNew).put("xver", xver).put("upPct", upPct).put("disk", disk)
        companion object {
            fun fromJson(j: JSONObject) = Stats(j.optInt("users"), j.optInt("online"), j.optInt("cpu"), j.optInt("ram"),
                j.optDouble("today", 0.0), j.optDouble("month", 0.0), 0.0, 0.0, j.optDouble("uptime", 0.0),
                j.optString("rxCur"), j.optString("rxNew"), j.optString("xver"), j.optDouble("upPct", -1.0), j.optInt("disk"))
        }
    }

    /** users count per panel, so later calls can skip the big user list (?uh=). */
    private val userCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Int>>()

    /** Real ping: time of a TCP connect to the panel port (best of 2), DNS not counted. */
    fun ping(url: String, pin: String = ""): Long? {
        val t = tcp(url)
        // a VPN on this phone answers the connect itself in 0-4 ms: then time one question to the panel instead
        return if (t != null && t < 5) through(url, pin) ?: t else t
    }

    /** One question and answer on a ready, checked TLS connection = the real way to the server and back. */
    private fun through(url: String, pin: String): Long? = try {
        val u = URL(url)
        val port = if (u.port > 0) u.port else u.defaultPort
        val tm = Tm(pin, false)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(tm), null)
        val raw = java.net.Socket()
        raw.connect(java.net.InetSocketAddress(InetAddress.getByName(u.host), port), 4000)
        (ctx.socketFactory.createSocket(raw, u.host, port, true) as javax.net.ssl.SSLSocket).use { so ->
            so.soTimeout = 5000
            so.startHandshake()
            if (!tm.pinned && !HttpsURLConnection.getDefaultHostnameVerifier().verify(u.host, so.session)) null
            else {
                val q = ("GET " + u.path.trimEnd('/') + "/api/alive HTTP/1.1\r\nHost: " + u.host + "\r\nUser-Agent: ReXUI-App\r\nConnection: close\r\n\r\n").toByteArray()
                val t0 = System.nanoTime()
                so.outputStream.write(q); so.outputStream.flush()
                if (so.inputStream.read() < 0) null else (System.nanoTime() - t0) / 1_000_000
            }
        }
    } catch (e: Exception) { null }

    private fun tcp(url: String): Long? {
        return try {
            val u = URL(url)
            val port = if (u.port > 0) u.port else u.defaultPort
            val addr = InetAddress.getByName(u.host)
            var best: Long? = null
            for (i in 0..1) {
                try {
                    val so = java.net.Socket()
                    val t0 = System.nanoTime()
                    so.connect(java.net.InetSocketAddress(addr, port), 4000)
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    so.close()
                    if (best == null || ms < best) best = ms
                } catch (e: Exception) { }
            }
            best
        } catch (e: Exception) {
            null
        }
    }

    fun sha256(der: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(der).joinToString(":") { "%02X".format(it) }

    fun flag(cc: String): String {
        if (cc.length != 2 || !cc.all { it in 'A'..'Z' }) return "🌐"
        return String(Character.toChars(0x1F1E6 + (cc[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (cc[1] - 'A')))
    }

    private val def: X509TrustManager by lazy {
        val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        f.init(null as KeyStore?)
        f.trustManagers.first { it is X509TrustManager } as X509TrustManager
    }

    /**
     * Trusts a normal (CA) certificate, or the self-signed certificate saved for this server (pin).
     * tofu = true only while adding a server: then any certificate is accepted and saved.
     */
    private class Tm(private val pin: String, private val tofu: Boolean) : X509TrustManager {
        var seen = ""
        var pinned = false
        var bad = false
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (chain.isNullOrEmpty()) throw CertificateException("no certificate")
            seen = sha256(chain[0].encoded)
            // a saved self-signed certificate must stay the same, even if a CA certificate appears
            if (!tofu && pin.isNotEmpty() && seen != pin) { bad = true; throw CertificateException("certificate changed") }
            try {
                def.checkServerTrusted(chain, authType)
                // exactly the certificate the user said yes to: right also when the link has the IP and the certificate the domain
                if (pin.isNotEmpty() && seen == pin) pinned = true
            } catch (e: CertificateException) {
                if (tofu || (pin.isNotEmpty() && seen == pin)) {
                    pinned = true
                    return
                }
                bad = true
                throw e
            }
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }

    /**
     * Is the panel answering? Asks for a tiny address under the panel path (any 2xx–4xx answer
     * = the panel is up) instead of the panel page, which is hundreds of KB and timed out on slow
     * mobile data, so a working server was shown as offline. Tries for about 12 seconds before saying no.
     * Throws PinError when the certificate changed.
     */
    fun alive(url: String, pin: String, timeout: Int = 8000): Boolean {
        val probe = (if (url.endsWith("/")) url else "$url/") + "api/alive"
        val t0 = System.nanoTime()
        for (i in 0..5) {   // quick failures (the phone holds the internet for some seconds) are asked again for about 12 seconds
            try { if (req(probe, pin, timeout = if (i == 0) timeout else timeout + 6000).code in 200..499) return true }
            catch (e: PinError) { throw e }
            catch (e: Exception) { }
            if (i >= 1 && System.nanoTime() - t0 > 11_000_000_000L) return false
            try { Thread.sleep(2000) } catch (e: InterruptedException) { return false }
        }
        return false
    }

    fun req(url: String, pin: String, method: String = "GET", json: String? = null, timeout: Int = 8000, tofu: Boolean = false, cookie: String? = null): Res {
        val tm = Tm(pin, tofu)
        val t0 = System.currentTimeMillis()
        val c = URL(url).openConnection() as HttpURLConnection
        if (c is HttpsURLConnection) {
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf<TrustManager>(tm), null)
            c.sslSocketFactory = ctx.socketFactory
            val dv = HttpsURLConnection.getDefaultHostnameVerifier()
            c.hostnameVerifier = HostnameVerifier { h, s -> tm.pinned || dv.verify(h, s) }
        }
        c.connectTimeout = minOf(timeout, 8000)   // a held connection is given up soon and asked again
        c.readTimeout = timeout
        c.instanceFollowRedirects = false
        c.requestMethod = method
        c.setRequestProperty("User-Agent", "ReXUI-App")
        if (!cookie.isNullOrEmpty()) c.setRequestProperty("Cookie", cookie)
        try {
            if (json != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("X-Req", "1")
                c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val st = if (code >= 400) c.errorStream else c.inputStream
            val body = st?.use { inp ->
                val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(65536)
                while (true) { val k = inp.read(buf); if (k < 0) break; out.write(buf, 0, k)
                    if (out.size() > 64 * 1024 * 1024) throw Msg("response too large") }
                String(out.toByteArray(), Charsets.UTF_8)
            } ?: ""
            val sid = (c.getHeaderField("Set-Cookie") ?: "").substringBefore(';').let { if (it.startsWith("sid=")) it else "" }
            return Res(code, body, System.currentTimeMillis() - t0, tm.seen, tm.pinned, sid)
        } catch (e: SSLException) {
            if (tm.bad && pin.isNotEmpty()) throw PinError(tm.seen)
            throw e
        } finally {
            c.disconnect()
        }
    }

    /** Panel numbers with the panel's own session cookie; null when there are none, Msg(401) when the session is gone. */
    fun stats(url: String, pin: String, cookie: String?): Stats? {
        if (cookie.isNullOrEmpty()) return null
        val cached = userCache[url]
        val r = req(url + "api/state" + (if (cached != null) "?uh=" + cached.first else ""), pin, timeout = 12000, cookie = cookie)
        if (r.code == 401) throw Msg("login", 401)
        if (r.code == 404) throw Msg("HTTP 404", 404)   // no panel under this link
        if (r.code != 200) return null
        val j = JSONObject(r.body)
        val ua = j.optJSONArray("users")
        val users = if (ua != null) ua.length() else cached?.second ?: 0
        if (j.optString("uh").isNotEmpty()) userCache[url] = j.optString("uh") to users
        val ram = j.optJSONArray("ram")
        val ramP = if (ram != null && ram.length() == 2 && ram.optDouble(1) > 0) (ram.optDouble(0) * 100 / ram.optDouble(1)).toInt() else 0
        val hr = j.optJSONObject("hist")?.optJSONArray("rx"); val ht = j.optJSONObject("hist")?.optJSONArray("tx")
        val hn = minOf(hr?.length() ?: 0, ht?.length() ?: 0)
        fun line(a: org.json.JSONArray?) = if (a == null) listOf() else (maxOf(0, hn - 40) until hn).map { a.optDouble(a.length() - hn + it, 0.0) }
        val fd = line(hr); val fu = line(ht)
        val flow = fd.indices.map { fd[it] + fu[it] }
        val dk = j.optJSONArray("disk")
        val diskP = if (dk != null && dk.optDouble(1, 0.0) > 0) (dk.optDouble(0, 0.0) * 100 / dk.optDouble(1)).toInt() else 0
        val days = j.optJSONObject("stats")?.optJSONArray("days")
        val last = if (days != null && days.length() > 0) days.optJSONArray(days.length() - 1) else null
        val today = if (last != null) last.optDouble(1) + last.optDouble(2) else 0.0
        val months = j.optJSONObject("stats")?.optJSONArray("months")
        val lm = if (months != null && months.length() > 0) months.optJSONArray(months.length() - 1) else null
        val month = if (lm != null) lm.optDouble(1) + lm.optDouble(2) else 0.0
        val rx = j.optJSONObject("rxup")
        val rxNew = if (rx != null && rx.optBoolean("new")) rx.optString("latest") else ""
        val up = j.optJSONObject("up")
        return Stats(users, j.optJSONArray("online")?.length() ?: 0, Math.round(j.optDouble("cpu", 0.0)).toInt(), ramP, today,
            month, j.optDouble("rx", 0.0), j.optDouble("tx", 0.0), j.optJSONObject("info")?.optDouble("uptime", 0.0) ?: 0.0,
            rx?.optString("cur") ?: "", rxNew, j.optJSONObject("xray")?.optString("ver") ?: "",
            if (up != null && !up.isNull("pct")) up.optDouble("pct", -1.0) else -1.0, diskP, flow, fd, fu, try { Golu.find(j).size } catch (e: Exception) { 0 })
    }

    /** Log in like the panel's login page. Returns "sid=..." or "" (2FA or the picture is needed), throws Msg on a wrong password. */
    fun login(url: String, pin: String, user: String, pass: String): String {
        val r = req(url + "api/login", pin, "POST", JSONObject().put("u", user).put("p", pass).toString(), 15000)
        if (r.code == 200) return r.sid
        val j = try { JSONObject(r.body) } catch (e: Exception) { JSONObject() }
        if (j.optInt("need2fa") == 1 && j.optInt("needcap") != 1) return ""
        // the panel wants the picture first (too many wrong logins from anywhere): the password was not looked at, only the panel page can go on
        if (j.optInt("needcap") == 1 && j.optString("e").startsWith("Type the letters")) return ""
        throw Msg(j.optString("e").ifEmpty { "HTTP " + r.code }, r.code)
    }

    /** Country code and "city · provider" of a host, from its IP. */
    fun geo(host: String): Pair<String, String>? = try {
        val ip = InetAddress.getByName(host).hostAddress ?: host
        val j = JSONObject(req("https://ipwho.is/$ip", "", timeout = 6000).body)
        if (!j.optBoolean("success", false)) null
        else {
            val isp = j.optJSONObject("connection")?.optString("isp") ?: ""
            Pair(j.optString("country_code"), listOf(j.optString("city"), isp).filter { it.isNotEmpty() }.joinToString(" · "))
        }
    } catch (e: Exception) {
        null
    }
}
