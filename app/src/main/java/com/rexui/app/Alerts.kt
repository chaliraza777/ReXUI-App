package com.rexui.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Checks every server about every 15 minutes and notifies when one goes offline or comes back. */
object Alerts {
    private const val CH = "alerts"
    private const val WORK = "check"

    fun schedule(c: Context) {
        val req = PeriodicWorkRequest.Builder(CheckWorker::class.java, 15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork(WORK) }

    /** One failed check is only a suspicion (phone asleep, VPN reconnecting). Offline is said when a second check, minutes later, fails too. */
    fun judge(bad: List<String>, seen: Map<String, Long>, now: Long): Pair<Set<String>, Map<String, Long>> {
        val say = bad.filter { val t = seen[it]; t != null && now - t in 120_000L..45 * 60_000L }.toSet()
        return say to bad.filter { it !in say }.associateWith { id -> seen[id]?.takeIf { now - it in 0..45 * 60_000L } ?: now }
    }

    fun suspects(c: Context): Map<String, Long> = Store.str(c, "suspects").split(",").mapNotNull { x -> x.split("=").takeIf { it.size == 2 }?.let { it[0] to (it[1].toLongOrNull() ?: 0L) } }.toMap()
    fun setSuspects(c: Context, m: Map<String, Long>) = Store.setStr(c, "suspects", m.entries.joinToString(",") { it.key + "=" + it.value })

    /** The app itself just talked to this server: an "offline" message still on the phone is not true any more. */
    fun seenUp(c: Context, id: String) {
        val d = Store.down(c)
        if (id !in d) return
        Store.setDown(c, d - id)
        c.getSystemService(NotificationManager::class.java)?.cancel(id.hashCode())
    }

    /** The second look, about 3 minutes later. */
    fun recheck(c: Context) {
        val req = androidx.work.OneTimeWorkRequest.Builder(CheckWorker::class.java).setInitialDelay(3, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(c).enqueueUniqueWork("recheck", androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    /** Once a day around 9:00: how many users expire in 3 days or are almost out of data. */
    fun scheduleExpiry(c: Context, replace: Boolean = false) {
        val now = java.time.LocalDateTime.now()
        var at = now.toLocalDate().atTime(9, 0)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val wait = java.time.Duration.between(now, at).toMinutes()
        val req = PeriodicWorkRequest.Builder(ExpiryWorker::class.java, 24, TimeUnit.HOURS)
            .setInitialDelay(wait, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("expiry", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** A late run must not move the next ones too: put the next run back on its hour. Called at the end of a daily job. */
    fun again(c: Context, name: String, job: Class<out Worker>, minute: Int) {
        val now = java.time.LocalDateTime.now()
        var at = now.toLocalDate().atTime(minute / 60, minute % 60)
        if (!at.isAfter(now.plusMinutes(30))) at = at.plusDays(1)
        val req = PeriodicWorkRequest.Builder(job, 24, TimeUnit.HOURS)
            .setNextScheduleTimeOverride(at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancelExpiry(c: Context) { WorkManager.getInstance(c).cancelUniqueWork("expiry") }

    fun expiry(c: Context, soon: Int, low: Int) {
        if (!allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("expiry", c.getString(R.string.expiry_reminder), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(c, UsersActivity::class.java).putExtra("filter", if (soon > 0) "expiring" else "low")
        val pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, "expiry")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(c.getString(R.string.exp_title, soon))
            .setContentText(c.getString(R.string.exp_body, low))
            .setColor(C.amber)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(777, n)
    }

    fun allowed(c: Context) = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(c: Context, s: Server, up: Boolean) {
        if (!allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH, c.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(Net.flag(s.cc) + " " + c.getString(if (up) R.string.alert_on else R.string.alert_off, s.name))
            .setContentText(c.getString(if (up) R.string.alert_on_body else R.string.alert_off_body))
            .setColor(if (up) C.green else C.red)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(s.id.hashCode(), n)
    }
}

class CheckWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        val al = Store.alertsOn(c); val sh = Sharing.on(c)
        if (!al && !sh) return Result.success()
        val list = Store.load(c)
        if (list.isEmpty()) return Result.success()
        // If the phone itself has no internet (or sleeps), do not blame the servers.
        if (c.getSystemService(android.os.PowerManager::class.java)?.isDeviceIdleMode == true || !internet()) return Result.success()
        val down = Store.down(c).toMutableSet()
        down.retainAll(list.map { it.id }.toSet())
        // all at once: a sleeping phone gives the app only a short moment of internet
        val up = list.zip(together(list) { alive(it) }).toMap().toMutableMap()
        var bad = list.filter { up[it] != true && it.id !in down }
        if (al && bad.isNotEmpty()) {
            Thread.sleep(15_000)
            for ((s, ok) in bad.zip(together(bad) { alive(it) })) if (ok) up[s] = true
            bad = bad.filter { up[it] != true }
            // the internet of the phone (or its VPN) went away in between: this check says nothing
            if (bad.isNotEmpty() && !internet()) return Result.success()
        }
        val now = System.currentTimeMillis()
        val seen = Alerts.suspects(c)
        val (say, wait) = Alerts.judge(bad.map { it.id }, seen, now)
        Alerts.setSuspects(c, wait)
        if (al) for (s in list) {
            if (s.id in say) { down.add(s.id); Alerts.show(c, s, false) }
            else if (up[s] == true && s.id in down) { down.remove(s.id); Alerts.show(c, s, true) }
        }
        Store.setDown(c, down)
        // a server said to be offline is looked at again every 3 minutes (for about an hour), so "back online" comes soon
        val n = if (down.isEmpty()) 0L else Store.getLong(c, "down_n") + 1
        Store.setLong(c, "down_n", n)
        if (al && (wait.isNotEmpty() || n in 1L..20L)) Alerts.recheck(c)
        for (s in list) if (up[s] == true) {
            Net.ping(s.url, s.pin)?.let { Pings.record(c, s.id, it.toInt()) }
            if (sh) {
                val st = try { Api.json(s, "api/state") } catch (e: Exception) { null }
                if (st != null) for (h in Sharing.find(c, s, st)) Sharing.notify(c, h)
            }
        }
        return Result.success()
    }

    private fun internet() = try { Net.req("https://connectivitycheck.gstatic.com/generate_204", "", timeout = 8000).code == 204 } catch (e: Exception) { false }

    private fun alive(s: Server) = try {
        Net.alive(s.url, s.pin, timeout = 10000)
    } catch (e: Net.PinError) {
        false   // certificate changed: not "up", the user must confirm in the app
    } catch (e: Exception) {
        false
    }
}

class ExpiryWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!Store.expiryOn(c)) return Result.success()
        var soon = 0
        var low = 0
        for (s in Store.load(c)) {
            try {
                val a = Api.json(s, "api/state").optJSONArray("users") ?: continue
                for (i in 0 until a.length()) {
                    val u = PUser(s, a.optJSONObject(i) ?: continue)
                    if (u.disabled) continue
                    val d = u.days
                    if (d != null && d in 0..3) soon++
                    if (u.lowData) low++
                }
            } catch (e: Exception) { }
        }
        if (soon + low > 0) Alerts.expiry(c, soon, low)
        if (Store.expiryOn(c)) Alerts.again(c, "expiry", ExpiryWorker::class.java, 9 * 60)
        return Result.success()
    }
}
