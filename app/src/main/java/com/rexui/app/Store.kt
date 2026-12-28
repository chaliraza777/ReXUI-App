package com.rexui.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Server(
    var id: String,
    var name: String,
    var url: String,
    var user: String,
    var pass: String,
    var pin: String = "",
    var cc: String = "",
    var loc: String = "",
    /** encrypted password as stored, kept if it could not be decrypted so a save never wipes it */
    var rawPw: String = "",
    /** the whole stored entry, kept when the phone could not decrypt it now, so a save never wipes the server */
    var raw: String = ""
) {
    fun copy() = Server(id, name, url, user, pass, pin, cc, loc, rawPw, raw)
    /** changes when anything of the server was edited */
    val sig: String get() = listOf(id, name, url, user, pass, pin, cc, loc).joinToString("\u0001")
}

/** Servers are kept in app-private storage; passwords are encrypted with a key in the Android Keystore. */
object Store {
    private const val PREF = "rexui"
    private const val KEY = "rexui_pw"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val k = ks.getKey(KEY, null)
        if (k is SecretKey) return k
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return g.generateKey()
    }

    fun encBytes(b: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(b)
    }

    fun decBytes(b: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        return c.doFinal(b, 12, b.size - 12)
    }

    private fun enc(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(s.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun dec(s: String): String {
        if (s.isEmpty()) return ""
        return try {
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
            String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }

    /** Server fields (secret panel link, username, ...) are encrypted too; old plain values still read. */
    private fun encF(s: String) = if (s.isEmpty()) "" else "e1:" + enc(s)
    private fun decF(s: String) = if (s.startsWith("e1:")) dec(s.substring(3)) else s

    fun setSecretStr(ctx: Context, k: String, v: String) = prefs(ctx).edit().putString(k, encF(v)).apply()
    fun secretStr(ctx: Context, k: String): String = decF(prefs(ctx).getString(k, "") ?: "")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** the last list read, so the live screens do not decrypt every server again every 3 seconds */
    private var memRaw: String? = null
    private var mem = listOf<Server>()

    @Synchronized
    fun load(ctx: Context): MutableList<Server> {
        val txt = prefs(ctx).getString("servers", "[]") ?: "[]"
        if (txt == memRaw) return mem.map { it.copy() }.toMutableList()
        val out = mutableListOf<Server>()
        val a = try { JSONArray(txt) } catch (e: Exception) { JSONArray() }
        var whole = true
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val s = Server(
                o.optString("id"), decF(o.optString("name")), decF(o.optString("url")), decF(o.optString("user")),
                dec(o.optString("pw")), decF(o.optString("pin")), decF(o.optString("cc")), decF(o.optString("loc")),
                o.optString("pw")
            )
            if (s.url.isEmpty() || (s.pass.isEmpty() && s.rawPw.isNotEmpty())) whole = false
            if (s.url.isEmpty()) s.raw = o.toString()
            out.add(s)
        }
        if (whole) { memRaw = txt; mem = out.map { it.copy() } }
        return out
    }

    @Synchronized
    fun save(ctx: Context, list: List<Server>) {
        val a = JSONArray()
        for (s in list) {
            if (s.url.isEmpty() && s.raw.isNotEmpty()) { a.put(JSONObject(s.raw)); continue }
            a.put(
                JSONObject().put("id", s.id).put("name", encF(s.name)).put("url", encF(s.url)).put("user", encF(s.user))
                    .put("pw", if (s.pass.isNotEmpty()) enc(s.pass) else s.rawPw)
                    .put("pin", encF(s.pin)).put("cc", encF(s.cc)).put("loc", encF(s.loc))
            )
        }
        prefs(ctx).edit().putString("servers", a.toString()).commit()
    }

    fun get(ctx: Context, id: String): Server? = load(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun put(ctx: Context, s: Server) {
        val l = load(ctx)
        val i = l.indexOfFirst { it.id == s.id }
        if (i >= 0 && l[i].url != s.url) try { Cache.clear(ctx, s.id) } catch (e: Exception) { }   // the copy of the old address
        if (i >= 0) l[i] = s else l.add(s)
        save(ctx, l)
    }

    /** Delete everything kept for one server: offline copy, card numbers, pings, alerts, backups, session. */
    fun removeServerData(ctx: Context, s: Server) {
        States.drop(s.id)
        try { Cache.clear(ctx, s.id) } catch (e: Exception) { }
        Book.forget(ctx, s.id)
        try { Golu.forget(ctx, s.id) } catch (e: Exception) { }
        try { PhoneBackup.deleteFor(ctx, s.id) } catch (e: Exception) { }
        prefs(ctx).edit().remove("card_" + s.id).remove("pb_last_" + s.id).apply()
        setDown(ctx, down(ctx) - s.id)
        ctx.getSharedPreferences("rexui_ping2", Context.MODE_PRIVATE).edit().remove(s.id).apply()
        try {
            val path = try { java.net.URL(s.url).path.ifEmpty { "/" } } catch (e: Exception) { "/" }
            android.webkit.CookieManager.getInstance().setCookie(s.url, "sid=; Path=$path; Max-Age=0; Secure; HttpOnly")
            android.webkit.CookieManager.getInstance().flush()
        } catch (e: Exception) { }
    }

    fun expiryOn(ctx: Context) = prefs(ctx).getBoolean("expiry", true)
    fun setExpiry(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("expiry", on).apply()
    fun alertsOn(ctx: Context) = prefs(ctx).getBoolean("alerts", true)
    fun setAlerts(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("alerts", on).apply()
    fun down(ctx: Context): Set<String> = HashSet(prefs(ctx).getStringSet("down", emptySet()) ?: emptySet())
    fun setDown(ctx: Context, s: Set<String>) = prefs(ctx).edit().putStringSet("down", HashSet(s)).apply()
    fun getLong(ctx: Context, k: String) = prefs(ctx).getLong(k, 0L)
    fun setLong(ctx: Context, k: String, v: Long) = prefs(ctx).edit().putLong(k, v).apply()
    fun flag(ctx: Context, k: String) = prefs(ctx).getBoolean(k, false)
    fun setFlag(ctx: Context, k: String) = prefs(ctx).edit().putBoolean(k, true).apply()
    fun setFlagTo(ctx: Context, k: String, v: Boolean) = prefs(ctx).edit().putBoolean(k, v).apply()
    /** newest app version seen on GitHub (code, name), to show a dot on Settings */
    fun newVer(ctx: Context): Pair<Long, String> = prefs(ctx).getLong("nv_code", 0L) to (prefs(ctx).getString("nv_name", "") ?: "")
    fun setNewVer(ctx: Context, code: Long, name: String) = prefs(ctx).edit().putLong("nv_code", code).putString("nv_name", name).apply()
    fun str(ctx: Context, k: String): String = prefs(ctx).getString(k, "") ?: ""
    fun setStr(ctx: Context, k: String, v: String) = prefs(ctx).edit().putString(k, v).apply()
    fun lockOn(ctx: Context) = prefs(ctx).getBoolean("lock", false)
    fun setLock(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("lock", on).apply()
}
