package com.rexui.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject

/**
 * Rex Assistant looks at every server together with the offline check (about every 15 minutes) and tells what needs a look:
 * a stopped service, full memory or disk, a certificate that ends, torrents, wrong panel passwords, something new on the server.
 * It only reads the state of your own panel. Nothing goes anywhere else.
 */
object Golu {
    private fun p(c: Context) = c.getSharedPreferences("rexui", Context.MODE_PRIVATE)
    fun on(c: Context) = p(c).getBoolean("golu", true)
    fun setOn(c: Context, v: Boolean) = p(c).edit().putBoolean("golu", v).apply()

    /** [key] stays the same while the problem lasts, so it is told once. [args] go into the text. */
    class Note(val key: String, val res: Int, vararg val args: Any) {
        /** may only be a restart that is going on: a notification waits for the second look */
        var soft = false
    }

    /** What needs a look in the state of one panel. Older panels simply have fewer of these fields. */
    fun find(st: JSONObject): List<Note> {
        val out = mutableListOf<Note>()
        val sv = st.optJSONArray("svc") ?: JSONArray()
        val names = LinkedHashMap<String, Boolean>()   // name -> it failed for sure
        for (i in 0 until sv.length()) sv.optJSONObject(i)?.let { val x = it.optString("st"); if (x == "FAILED" || x == "IDLE") names[it.optString("name")] = x == "FAILED" || names[it.optString("name")] == true }
        for ((n, hard) in names) out.add(Note("svc:$n", R.string.golu_svc, n).also { it.soft = !hard })
        fun part(k: String): Int { val a = st.optJSONArray(k) ?: return 0; val t = a.optDouble(1, 0.0); return if (t > 0) (a.optDouble(0, 0.0) / t * 100).toInt() else 0 }
        part("ram").let { if (it >= 93) out.add(Note("ram", R.string.golu_ram, it)) }
        part("disk").let { if (it >= 90) out.add(Note("disk", R.string.golu_disk, it)) }
        st.optJSONObject("cert")?.let { if (!it.isNull("days") && it.has("days") && it.optInt("days", 99) in 0..7) out.add(Note("cert", R.string.golu_cert, it.optInt("days"))) }
        st.optJSONObject("subp")?.let { if (it.optBoolean("bad")) out.add(Note("link", R.string.golu_link, it.optInt("port"))) }
        val w = st.optJSONArray("watch") ?: JSONArray()
        for (i in 0 until minOf(w.length(), 5)) w.optJSONObject(i)?.let {
            if (it.optInt("bt") > 0) out.add(Note("bt:" + it.optString("name"), R.string.golu_bt, it.optString("name")))
            if (it.optInt("mail") > 0) out.add(Note("mail:" + it.optString("name"), R.string.golu_mail, it.optString("name")))
        }
        st.optInt("badl").let { if (it >= 5) out.add(Note("badl", R.string.golu_badl, it)) }
        val nw = st.optJSONArray("sysn") ?: JSONArray()
        for (i in 0 until nw.length()) nw.optJSONArray(i)?.let { a ->
            val f = a.optString(1).split("|")
            val r = when (f[0]) { "root" -> R.string.golu_root; "user" -> R.string.golu_user; "key" -> R.string.golu_key; "cron" -> R.string.golu_cron; "ukey" -> R.string.golu_akey; "unit" -> R.string.golu_unit; "port" -> R.string.golu_port; else -> 0 }
            if (r != 0) out.add(Note("new:" + a.optLong(0) + ":" + a.optString(1).take(60), r, f.drop(if (f[0].endsWith("key") && f.getOrElse(2) { "" }.isNotEmpty()) 2 else 1).filter { it.isNotEmpty() }.joinToString(" ").take(60)))
        }
        return out
    }

    /** Something new on the server: told one time only. */
    private fun once(k: String) = k.startsWith("new:")

    /**
     * Which notes are said now, and what is kept for the next look (key -> last seen, seconds).
     * A problem is said once; it can be said again when it was gone for 6 hours.
     */
    fun fresh(keys: List<String>, told: Map<String, Long>, now: Long): Pair<Set<String>, Map<String, Long>> {
        val say = keys.filter { k -> told[k].let { it == null || !once(k) && now - it > 6 * 3600 } }.toSet()
        val keep = told.filter { now - it.value < 40 * 86400 && (once(it.key) || now - it.value < 7 * 3600) } + keys.associateWith { now }
        return say to keep
    }

    private fun told(c: Context, id: String): Map<String, Long> = try {
        val o = JSONObject(p(c).getString("golu_$id", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.optLong(it) }
    } catch (e: Exception) { mapOf() }

    fun look(c: Context, s: Server, st: JSONObject) {
        if (!Alerts.allowed(c, "golu")) return   // nobody would see it: it is still news when notifications are on again
        val all = find(st)
        val before = p(c).getStringSet("golu_s_" + s.id, setOf()) ?: setOf()
        p(c).edit().putStringSet("golu_s_" + s.id, all.filter { it.soft }.map { it.key }.toSet()).apply()
        val l = all.filter { !it.soft || it.key in before }
        val (say, keep) = fresh(l.map { it.key }, told(c, s.id), System.currentTimeMillis() / 1000)
        val o = JSONObject()
        for ((k, v) in keep) o.put(k, v)
        p(c).edit().putString("golu_" + s.id, o.toString()).apply()
        val n = l.filter { it.key in say }
        if (n.isNotEmpty()) show(c, s, n)
    }

    fun forget(c: Context, id: String) = p(c).edit().remove("golu_$id").remove("golu_s_$id").apply()

    fun text(c: Context, n: Note): String = c.getString(n.res, *n.args)

    /** A notification of the assistant, with its picture. */
    fun note(c: Context, title: String, text: String, open: Intent, id: Int): Notification.Builder {
        c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(NotificationChannel("golu", c.getString(R.string.golu), NotificationManager.IMPORTANCE_DEFAULT))
        return Notification.Builder(c, "golu")
            .setSmallIcon(R.drawable.ic_stat)
            .setLargeIcon(BitmapFactory.decodeResource(c.resources, R.drawable.golu))
            .setContentTitle(title)
            .setContentText(text.substringBefore("\n"))
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setColor(C.accent)
            .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
    }

    private fun show(c: Context, s: Server, l: List<Note>) {
        if (!Alerts.allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val id = ("golu" + s.id).hashCode()
        val t = l.take(6).map { text(c, it) }
        val body = if (t.size == 1) t[0] else t.joinToString("\n") { "• $it" } + (if (l.size > 6) "\n+ " + (l.size - 6) else "")
        val ask = PendingIntent.getActivity(c, id + 1, Intent(c, MainActivity::class.java).putExtra("golu", s.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = note(c, (Net.flag(s.cc) + " " + s.name).trim(), body, Intent(c, ServerActivity::class.java).putExtra("id", s.id), id)
        @Suppress("DEPRECATION")
        n.addAction(Notification.Action.Builder(R.drawable.ic_stat, c.getString(R.string.golu_ask), ask).build())
        nm.notify(id, n.build())
    }
}
