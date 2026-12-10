package com.rexui.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Daily report: data, users connected, new users and types used today, kept in the Alerts tab (last 30). */
object Report {
    private fun p(c: Context) = c.getSharedPreferences("rexui", Context.MODE_PRIVATE)
    fun on(c: Context) = p(c).getBoolean("report", true)
    fun setOn(c: Context, v: Boolean) = p(c).edit().putBoolean("report", v).apply()
    /** minutes after midnight; default 23:55 ("12 at night", before the server's day ends) */
    fun time(c: Context) = p(c).getInt("rtime", 23 * 60 + 55)
    fun setTime(c: Context, m: Int) = p(c).edit().putInt("rtime", m).apply()
    fun timeText(m: Int) = if (m == 23 * 60 + 55) "12:00 AM" else String.format(java.util.Locale.US, "%d:%02d %s", ((m / 60) + 11) % 12 + 1, m % 60, if (m / 60 < 12) "AM" else "PM")

    fun schedule(c: Context, replace: Boolean = false) {
        val now = java.time.LocalDateTime.now()
        val m = time(c)
        var at = now.toLocalDate().atTime(m / 60, m % 60)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val req = PeriodicWorkRequest.Builder(ReportWorker::class.java, 24, TimeUnit.HOURS)
            .setInitialDelay(java.time.Duration.between(now, at).toMinutes(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("report", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("report") }

    fun list(c: Context): List<JSONObject> = try {
        val a = JSONArray(p(c).getString("reports", "[]"))
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    } catch (e: Exception) { listOf() }

    private fun keep(c: Context, r: JSONObject) {
        val l = (listOf(r) + list(c)).take(30)
        p(c).edit().putString("reports", JSONArray(l).toString()).apply()
    }

    /** Ask every server and build today's report (slow: run off the main thread). */
    fun make(c: Context): JSONObject {
        var total = 0.0; var conn = 0; var all = 0; var fresh = 0; var tomorrow = 0; var low = 0
        val types = HashMap<String, DoubleArray>()   // type -> [bytes, users]
        val ibs = HashMap<String, Double>()
        var top = ""; var topB = 0.0
        val srv = JSONArray(); val off = JSONArray()
        for (s in Store.load(c)) {
            try {
                val st = Api.json(s, "api/state")
                val days = st.optJSONObject("stats")?.optJSONArray("days")
                val day = days?.optJSONArray(days.length() - 1)?.optString(0) ?: java.time.LocalDate.now().toString()
                val ua = st.optJSONArray("users") ?: JSONArray()
                var sd = 0.0; var sc = 0
                for (i in 0 until ua.length()) {
                    val o = ua.optJSONObject(i) ?: continue
                    val u = PUser(s, o)
                    all++
                    if (o.optString("created") == day) fresh++
                    if (!u.disabled && u.days == 1) tomorrow++
                    if (!u.disabled && u.lowData) low++
                    if (u.today <= 0) continue
                    sd += u.today; sc++
                    val k = PUser.kindName(u.kind)
                    val t = types.getOrPut(k) { DoubleArray(2) }
                    t[0] += u.today; t[1] += 1.0
                    if (u.today > topB) { topB = u.today; top = u.name + " · " + s.name }
                }
                st.optJSONObject("stats")?.optJSONObject("ptoday")?.let { pt ->
                    for (k in pt.keys()) pt.optJSONArray(k)?.let { ibs[k] = (ibs[k] ?: 0.0) + it.optDouble(0, 0.0) + it.optDouble(1, 0.0) }
                }
                total += sd; conn += sc
                srv.put(JSONObject().put("n", s.name).put("cc", s.cc).put("d", sd).put("c", sc))
            } catch (e: Exception) {
                off.put(s.name)
            }
        }
        val tj = JSONArray()
        for ((k, v) in types.entries.sortedByDescending { it.value[0] }) tj.put(JSONArray().put(k).put(v[0]).put(v[1].toInt()))
        val ij = JSONArray()
        for ((k, v) in ibs.entries.filter { it.value >= 1048576 }.sortedByDescending { it.value }.take(5)) ij.put(JSONArray().put(k).put(v))
        val r = JSONObject().put("t", System.currentTimeMillis() / 1000).put("total", total).put("conn", conn).put("all", all)
            .put("new", fresh).put("tomorrow", tomorrow).put("low", low).put("types", tj).put("ibs", ij)
            .put("top", top).put("topb", topB).put("srv", srv).put("off", off)
        keep(c, r)
        return r
    }

    fun title(c: Context, r: JSONObject) = c.getString(R.string.rep_title, size(r.optDouble("total")))

    /** Short lines for the notification and the card. */
    fun lines(c: Context, r: JSONObject): List<String> {
        val L = mutableListOf<String>()
        L.add("👥 " + c.getString(R.string.rep_conn, r.optInt("conn"), r.optInt("all")) + "   ✨ " + c.getString(R.string.rep_new, r.optInt("new")))
        val t = r.optJSONArray("types") ?: JSONArray()
        if (t.length() > 0) L.add("🔌 " + (0 until t.length()).mapNotNull { t.optJSONArray(it) }.joinToString("  ·  ") { it.optString(0) + " " + size(it.optDouble(1)) + " (" + it.optInt(2) + ")" })
        val ib = r.optJSONArray("ibs") ?: JSONArray()
        if (ib.length() > 0) L.add("◈ " + (0 until ib.length()).mapNotNull { ib.optJSONArray(it) }.joinToString("  ·  ") { it.optString(0) + " " + size(it.optDouble(1)) })
        if (r.optString("top").isNotEmpty()) L.add("🏆 " + c.getString(R.string.rep_top, r.optString("top"), size(r.optDouble("topb"))))
        if (r.optInt("tomorrow") + r.optInt("low") > 0) L.add("⚠ " + c.getString(R.string.rep_warn, r.optInt("tomorrow"), r.optInt("low")))
        val off = r.optJSONArray("off") ?: JSONArray()
        if (off.length() > 0) L.add("🔴 " + c.getString(R.string.rep_off, (0 until off.length()).joinToString(", ") { off.optString(it) }))
        return L
    }

    fun notify(c: Context, r: JSONObject) {
        if (!Alerts.allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("report", c.getString(R.string.daily_report), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(c, AlertsActivity::class.java).putExtra("filter", "report").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(c, 3, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val ls = lines(c, r)
        val n = Notification.Builder(c, "report")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("📊 " + title(c, r))
            .setContentText(ls.firstOrNull() ?: "")
            .setStyle(Notification.BigTextStyle().bigText(ls.joinToString("\n")))
            .setColor(C.accent)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(778, n)
    }
}

class ReportWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!Report.on(c) || Store.load(c).isEmpty()) return Result.success()
        val r = Report.make(c)
        Report.notify(c, r)
        return Result.success()
    }
}
