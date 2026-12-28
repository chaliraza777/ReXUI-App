package com.rexui.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 7: ping from this phone to each server, kept for 24 hours (one point every 4 minutes at most). */
object Pings {
    private fun p(c: Context) = c.getSharedPreferences("rexui_ping2", Context.MODE_PRIVATE)

    fun record(c: Context, id: String, ms: Int) {
        if (ms < 2) return   // a VPN on this phone answers by itself in 0-1 ms: not the server
        val now = System.currentTimeMillis() / 1000
        val l = list(c, id).filter { now - it.first < 86400 }.toMutableList()
        if (l.isNotEmpty() && now - l.last().first < 240) return
        l.add(now to ms)
        val a = JSONArray()
        for ((t, v) in l) a.put(JSONArray().put(t).put(v))
        p(c).edit().putString(id, a.toString()).apply()
    }

    fun list(c: Context, id: String): List<Pair<Long, Int>> = try {
        val a = JSONArray(p(c).getString(id, "[]"))
        (0 until a.length()).mapNotNull { a.optJSONArray(it) }.map { it.optLong(0) to it.optInt(1) }
    } catch (e: Exception) { listOf() }
}

/** 9: the last good state of each server, shown (read only) when the server can not be reached. */
object Cache {
    private fun f(c: Context, id: String) = File(File(c.filesDir, "state").also { it.mkdirs() }, id.filter { it.isLetterOrDigit() } + ".enc")

    /** at most once a minute (the Users tab asks every 3 seconds) */
    fun save(c: Context, s: Server, st: JSONObject) {
        try { val x = f(c, s.id); if (System.currentTimeMillis() - x.lastModified() > 60_000) x.writeBytes(Store.encBytes(("{\"url\":" + JSONObject.quote(s.url) + ",\"st\":" + st + "}").toByteArray(Charsets.UTF_8))) } catch (e: Exception) { }
    }

    /** (state, saved at unix seconds) or null when there is nothing, it is older than 2 days, or it is of another address (the server was edited). */
    fun load(c: Context, s: Server): Pair<JSONObject, Long>? = try {
        val x = f(c, s.id)
        val t = x.lastModified() / 1000
        if (!x.exists() || System.currentTimeMillis() / 1000 - t > 2 * 86400) null
        else JSONObject(String(Store.decBytes(x.readBytes()), Charsets.UTF_8)).let { o -> if (o.optString("url") == s.url) o.optJSONObject("st")?.let { it to t } else null }
    } catch (e: Exception) { null }

    fun clear(c: Context, id: String) { try { f(c, id).delete()
        File(File(c.filesDir, "state"), id.filter { it.isLetterOrDigit() } + ".json").delete() } catch (e: Exception) { } }
}

/** api/state for a screen: saved when it works; when the server can not be reached the saved copy comes back with "_cached" (its time). [tries] = false: one question only (a screen that asks again by itself). */
fun Context.stateOf(s: Server, tries: Boolean = true): JSONObject = try {
    (if (tries) steady { States.get(s) } else States.get(s)).also { Cache.save(this, s, it); Alerts.seenUp(this, s.id) }
} catch (e: Api.TwoFa) { throw e
} catch (e: Net.PinError) { throw e   // certificate changed: say so, do not call it "offline"
} catch (e: Net.Msg) { throw e
} catch (e: Exception) {
    val k = Cache.load(this, s) ?: throw e
    k.first.put("_cached", k.second).put("_why", why(e))
}

/** 5: one account used from places far apart, or from more devices than it may use. */
object Sharing {
    private fun p(c: Context) = c.getSharedPreferences("rexui", Context.MODE_PRIVATE)
    fun on(c: Context) = p(c).getBoolean("sharing", true)
    fun setOn(c: Context, v: Boolean) = p(c).edit().putBoolean("sharing", v).apply()

    class Hit(val s: Server, val user: String, val text: String)

    /** Users of one server that look shared now. */
    fun find(c: Context, s: Server, st: JSONObject?): List<Hit> {
        val out = mutableListOf<Hit>()
        val seen = HashSet<String>()
        try {
            val g = Api.json(s, "api/geo", JSONObject())
            val al = g.optJSONArray("alerts") ?: JSONArray()
            for (i in 0 until al.length()) {
                val o = al.optJSONObject(i) ?: continue
                val pl = o.optJSONArray("places")?.let { a -> (0 until a.length()).joinToString(" + ") { a.optString(it) } } ?: ""
                out.add(Hit(s, o.optString("name"), c.getString(R.string.share_far, o.optString("name"), pl, o.optInt("km"))))
                seen.add(o.optString("name"))
            }
        } catch (e: Exception) { }
        val ua = st?.optJSONArray("users") ?: JSONArray()
        for (i in 0 until ua.length()) {
            val o = ua.optJSONObject(i) ?: continue
            val n = o.optString("name"); val dev = o.optInt("dev"); val on = o.optInt("on")
            if (dev in 1 until on && n !in seen) out.add(Hit(s, n, c.getString(R.string.share_dev, n, on, dev)))
        }
        return out
    }

    /** Notify once per user in 6 hours. */
    fun notify(c: Context, h: Hit) {
        val k = "shr_" + h.s.id + "|" + h.user
        val now = System.currentTimeMillis() / 1000
        if (now - p(c).getLong(k, 0L) < 6 * 3600) return
        p(c).edit().putLong(k, now).apply()
        if (!Alerts.allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("sharing", c.getString(R.string.sharing_alert), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(c, UserActivity::class.java).putExtra("server", h.s.id).putExtra("name", h.user)
        val pi = PendingIntent.getActivity(c, k.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, "sharing")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("⚠ " + c.getString(R.string.sharing_alert) + " · " + Net.flag(h.s.cc) + " " + h.s.name)
            .setContentText(h.text)
            .setStyle(Notification.BigTextStyle().bigText(h.text))
            .setColor(C.amber)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(k.hashCode(), n)
    }
}
