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
    class Msg(m: String) : Exception(m)
    class PinError : Exception("certificate changed")

    class Res(val code: Int, val body: String, val ms: Long, val pin: String, val pinned: Boolean)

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
            try {
                def.checkServerTrusted(chain, authType)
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

    fun req(url: String, pin: String, method: String = "GET", json: String? = null, timeout: Int = 8000, tofu: Boolean = false): Res {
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
        c.connectTimeout = timeout
        c.readTimeout = timeout
        c.instanceFollowRedirects = false
        c.requestMethod = method
        c.setRequestProperty("User-Agent", "ReXUI-App")
        try {
            if (json != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("X-Req", "1")
                c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val st = if (code >= 400) c.errorStream else c.inputStream
            val body = st?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            return Res(code, body, System.currentTimeMillis() - t0, tm.seen, tm.pinned)
        } catch (e: SSLException) {
            if (tm.bad && pin.isNotEmpty()) throw PinError()
            throw e
        } finally {
            c.disconnect()
        }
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
