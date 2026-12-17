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
    var loc: String = ""
)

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

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun load(ctx: Context): MutableList<Server> {
        val out = mutableListOf<Server>()
        val a = try { JSONArray(prefs(ctx).getString("servers", "[]")) } catch (e: Exception) { JSONArray() }
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(
                Server(
                    o.optString("id"), o.optString("name"), o.optString("url"), o.optString("user"),
                    dec(o.optString("pw")), o.optString("pin"), o.optString("cc"), o.optString("loc")
                )
            )
        }
        return out
    }

    fun save(ctx: Context, list: List<Server>) {
        val a = JSONArray()
        for (s in list) {
            a.put(
                JSONObject().put("id", s.id).put("name", s.name).put("url", s.url).put("user", s.user)
                    .put("pw", enc(s.pass)).put("pin", s.pin).put("cc", s.cc).put("loc", s.loc)
            )
        }
        prefs(ctx).edit().putString("servers", a.toString()).apply()
    }

    fun get(ctx: Context, id: String): Server? = load(ctx).firstOrNull { it.id == id }

    fun put(ctx: Context, s: Server) {
        val l = load(ctx)
        val i = l.indexOfFirst { it.id == s.id }
        if (i >= 0) l[i] = s else l.add(s)
        save(ctx, l)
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
