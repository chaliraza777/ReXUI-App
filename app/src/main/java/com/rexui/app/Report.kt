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
    /** minutes after midnight; default 0 = 12 at night: the report of the day that has just ended (older versions sent it at 23:55) */
    fun time(c: Context) = p(c).getInt("rtime", 0).let { if (it == 23 * 60 + 55) 0 else it }
    fun setTime(c: Context, m: Int) = p(c).edit().putInt("rtime", m).remove("rdone").apply()
    fun timeText(m: Int) = String.format(java.util.Locale.US, "%d:%02d %s", ((m / 60) + 11) % 12 + 1, m % 60, if (m / 60 < 12) "AM" else "PM")

    private fun intent(c: Context) = PendingIntent.getBroadcast(c, 4, Intent(c, DayReceiver::class.java).setAction("report"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** An alarm at the report time, by the clock and time zone of this phone. It also works while the phone sleeps (the job below may come hours late). */
    fun alarm(c: Context) {
        val now = java.time.LocalDateTime.now(); val m = time(c)
        var at = now.toLocalDate().atTime(m / 60, m % 60)
        if (!at.isAfter(now.plusMinutes(1))) at = at.plusDays(1)
        try { c.getSystemService(android.app.AlarmManager::class.java)?.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), intent(c)) } catch (e: Exception) { }
    }

    /**
     * The daily report by itself. last = false: when a server did not answer, say nothing and return false (it is tried again).
     * Once per day, whoever comes first: the alarm or the job.
     */
    @Synchronized
    fun auto(c: Context, last: Boolean): Boolean {
        if (!on(c) || Store.load(c).isEmpty()) return true
        val day = dayOf(java.time.LocalDateTime.now(), time(c)).toString()
        if (Store.str(c, "rdone") == day) return true
        val snap = JSONObject()
        val r = make(c, day, false, snap)
        if ((r.optJSONArray("off")?.length() ?: 0) > 0 && !last) return false
        Store.setStr(c, "rdone", day)
        Store.setSecretStr(c, "rsnap", JSONObject().put("t", System.currentTimeMillis() / 1000).put("s", snap).toString())
        keep(c, r)
        notify(c, r)
        return true
    }

    /** The numbers kept at the last report, when they are good to count this phone's day from: about 24 hours old, or from midnight for a report made by hand. */
    private fun start(c: Context, byHand: Boolean): JSONObject? {
        val j = try { JSONObject(Store.secretStr(c, "rsnap")) } catch (e: Exception) { return null }
        val t = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochSecond(j.optLong("t")), java.time.ZoneId.systemDefault())
        return if (fits(t, java.time.LocalDateTime.now(), byHand)) j.optJSONObject("s") else null
    }

    fun fits(from: java.time.LocalDateTime, now: java.time.LocalDateTime, byHand: Boolean): Boolean {
        val h = java.time.Duration.between(from, now).toMinutes() / 60.0
        return if (byHand) h in 0.0..25.0 && (from.hour == 23 && from.toLocalDate() == now.toLocalDate().minusDays(1) || from.hour == 0 && from.toLocalDate() == now.toLocalDate()) else h in 22.0..26.0
    }

    /** Data since the start of the day. A smaller number than before = the user's data was reset meanwhile; no number = a new user. */
    fun since(used: Double, before: Double?) = if (before == null || used < before) used else used - before

    fun schedule(c: Context, replace: Boolean = false) {
        alarm(c)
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

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("report"); try { c.getSystemService(android.app.AlarmManager::class.java)?.cancel(intent(c)) } catch (e: Exception) { } }

    fun list(c: Context): List<JSONObject> = try {
        val a = JSONArray(p(c).getString("reports", "[]"))
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    } catch (e: Exception) { listOf() }

    private fun keep(c: Context, r: JSONObject) {
        val l = (listOf(r) + list(c)).take(30)
        p(c).edit().putString("reports", JSONArray(l).toString()).apply()
    }

    /** The day a report belongs to: the phone may run it hours late (asleep), then it is about the day before. */
    fun dayOf(now: java.time.LocalDateTime, minute: Int): java.time.LocalDate =
        if (minute == 0) now.toLocalDate().minusDays(1)
        else if (now.hour * 60 + now.minute >= minute - 20) now.toLocalDate() else now.toLocalDate().minusDays(1)

    /**
     * Ask every server and build the report of today, or of [want] when that day is already over
     * (slow: run off the main thread). save = false: only look, do not keep it.
     */
    fun make(c: Context, want: String? = null, save: Boolean = true, snap: JSONObject? = null): JSONObject {
        var past = false
        val from = start(c, want == null)
        var total = 0.0; var conn = 0; var all = 0; var fresh = 0; var tomorrow = 0; var low = 0
        val types = HashMap<String, DoubleArray>()   // type -> [bytes, users]
        val ibs = HashMap<String, Double>()
        var top = ""; var topB = 0.0
        val srv = JSONArray(); val off = JSONArray()
        val servers = Store.load(c)
        for ((s, st) in servers.zip(together(servers) { try { Api.json(it, "api/state") } catch (e: Exception) { null } })) {
            try {
                if (st == null) throw Exception("offline")
                val days = st.optJSONObject("stats")?.optJSONArray("days")
                val day = days?.optJSONArray(days.length() - 1)?.optString(0) ?: java.time.LocalDate.now().toString()
                val ua = st.optJSONArray("users") ?: JSONArray()
                val old = want != null && day > want   // that day is over on this server: take it from the users' 30-day history
                if (old) past = true
                val rep = if (old) want!! else day
                // the server's day starts at its own midnight; with the numbers of the last report the day is this phone's day
                val was = from?.optJSONObject(s.id)
                val kept = JSONObject()
                var sd = 0.0; var sc = 0
                for (i in 0 until ua.length()) {
                    val o = ua.optJSONObject(i) ?: continue
                    val u = PUser(s, o)
                    all++
                    if (o.optString("created") == rep) fresh++
                    if (!u.disabled && !u.trial && u.days == 1) tomorrow++
                    if (!u.disabled && u.lowData) low++
                    kept.put(u.name, u.used)
                    val b = if (was != null && was.has(u.name)) since(u.used, was.optDouble(u.name, 0.0)) else if (was != null) (if (o.optString("created") >= rep) u.used else u.today)   // not known by this name before: new, or renamed / restored, then only what the panel counts for today
                        else if (old) oldDay(s, u, rep) else u.today
                    if (b <= 0) continue
                    sd += b; sc++
                    val k = PUser.kindName(u.kind)
                    val t = types.getOrPut(k) { DoubleArray(2) }
                    t[0] += b; t[1] += 1.0
                    if (b > topB) { topB = b; top = u.name + " · " + s.name }
                }
                if (!old && was == null) st.optJSONObject("stats")?.optJSONObject("ptoday")?.let { pt ->
                    for (k in pt.keys()) pt.optJSONArray(k)?.let { ibs[k] = (ibs[k] ?: 0.0) + it.optDouble(0, 0.0) + it.optDouble(1, 0.0) }
                }
                snap?.put(s.id, kept)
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
        if (want != null && (past || want != java.time.LocalDate.now().toString())) r.put("day", want)
        if (save) keep(c, r)
        return r
    }

    /** Data of one user on a past day. Only users seen since then are asked for. */
    private fun oldDay(s: Server, u: PUser, day: String): Double {
        val from = try { java.time.LocalDate.parse(day).minusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() } catch (e: Exception) { return 0.0 }
        if (u.used <= 0 || (u.seen in 1 until from)) return 0.0
        val h = Api.json(s, "api/user/detail", JSONObject().put("name", u.name)).optJSONArray("hist") ?: return 0.0
        for (i in h.length() - 1 downTo 0) h.optJSONArray(i)?.let { if (it.optString(0) == day) return it.optDouble(1, 0.0) + it.optDouble(2, 0.0) }
        return 0.0
    }

    fun title(c: Context, r: JSONObject): String {
        val n = size(r.optDouble("total"))
        val d = r.optString("day")
        return if (d.isEmpty()) c.getString(R.string.rep_title, n) else dayLabel(d) + ": " + n
    }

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
        // a phone that just woke up often has no real connection yet: try again (about 1 and 3 minutes later) before saying "not reached"
        if (!Report.auto(c, runAttemptCount >= 2)) return Result.retry()
        if (Report.on(c)) { Alerts.again(c, "report", ReportWorker::class.java, Report.time(c)); Report.alarm(c) }
        return Result.success()
    }
}

/** The report alarm, and a new time zone / clock / phone start: the daily jobs follow the clock of this phone. */
class DayReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == "report") {
            val p = goAsync()
            Thread {
                try { Report.auto(c.applicationContext, false); if (Report.on(c)) Report.alarm(c) } catch (e: Throwable) { } finally { p.finish() }
            }.start()
            return
        }
        if (i.action == Intent.ACTION_TIMEZONE_CHANGED || i.action == Intent.ACTION_TIME_CHANGED) {
            if (Report.on(c)) Report.schedule(c, true)
            if (Store.expiryOn(c)) Alerts.scheduleExpiry(c, true)
        } else if (Report.on(c)) Report.alarm(c)
    }
}
