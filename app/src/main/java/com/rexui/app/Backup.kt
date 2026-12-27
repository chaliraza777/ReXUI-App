package com.rexui.app

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Server list backup file, encrypted with a password (PBKDF2 + AES-GCM). */
object Backup {
    private fun key(pw: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(f.generateSecret(PBEKeySpec(pw.toCharArray(), salt, 120000, 256)).encoded, "AES")
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    fun export(list: List<Server>, pw: String): String {
        val a = JSONArray()
        for (s in list) a.put(
            JSONObject().put("name", s.name).put("url", s.url).put("user", s.user).put("pw", s.pass)
                .put("pin", s.pin).put("cc", s.cc).put("loc", s.loc)
        )
        val rnd = SecureRandom()
        val salt = ByteArray(16)
        val iv = ByteArray(12)
        rnd.nextBytes(salt)
        rnd.nextBytes(iv)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pw, salt), GCMParameterSpec(128, iv))
        val data = c.doFinal(a.toString().toByteArray(Charsets.UTF_8))
        return JSONObject().put("rexui_app_backup", 1).put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(data)).toString()
    }

    /** Throws if the password is wrong or the file is not a backup. */
    fun import(text: String, pw: String): List<Server> {
        val j = JSONObject(text)
        if (j.optInt("rexui_app_backup") != 1) throw Exception("not a backup")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(pw, unb64(j.optString("salt"))), GCMParameterSpec(128, unb64(j.optString("iv"))))
        val a = JSONArray(String(c.doFinal(unb64(j.optString("data"))), Charsets.UTF_8))
        val out = mutableListOf<Server>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val url = panelUrl(o.optString("url")) ?: continue   // https only, like in the form
            out.add(Server(UUID.randomUUID().toString(), o.optString("name"), url, o.optString("user"),
                o.optString("pw"), o.optString("pin"), o.optString("cc"), o.optString("loc")))
        }
        return out
    }
}

/** The link of a panel as the app keeps it: https, no question mark part, a slash at the end. null = not a link. */
fun panelUrl(raw: String): String? {
    var u = raw.trim()
    if (u.isEmpty()) return null
    if (u.startsWith("http://")) u = "https://" + u.substring(7)
    if (!u.startsWith("https://")) u = "https://$u"
    u = u.substringBefore('#').substringBefore('?')
    if (!u.endsWith("/")) u += "/"
    return try { if (java.net.URL(u).host.isNullOrEmpty()) null else u } catch (e: Exception) { null }
}
