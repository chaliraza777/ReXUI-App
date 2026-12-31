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
    const val CH = "alerts"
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

    /** Has this phone internet at all? */
    fun internet() = try { Net.req("https://connectivitycheck.gstatic.com/generate_204", "", timeout = 8000).code == 204 } catch (e: Exception) { false }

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

    /** Users the daily reminder is about: (end in 3 days or less, almost out of data). Trials last some hours and are not meant here. */
    fun due(l: List<PUser>): Pair<List<PUser>, List<PUser>> {
        val a = l.filter { !it.disabled && !it.trial }
        return a.filter { it.days != null && it.days in 0..3 && it.st != "expired" }.sortedBy { it.days } to a.filter { it.lowData && it.st != "expired" }.sortedByDescending { it.usedPart }
    }

    fun expiry(c: Context, soon: List<PUser>, low: List<PUser>, off: List<String> = listOf()) {
        if (!allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("expiry", c.getString(R.string.expiry_reminder), NotificationManager.IMPORTANCE_DEFAULT))
        fun some(l: List<PUser>, what: (PUser) -> String) = l.take(6).joinToString("\n") { "• " + it.name + "  ·  " + what(it) } + (if (l.size > 6) "\n+ " + (l.size - 6) else "")
        val a = some(soon) { if (it.days == 0) c.getString(R.string.today) else c.getString(R.string.days_left, it.days ?: 0) }
        val b = some(low) { minOf(100, (it.usedPart * 100).toInt()).toString() + "%" }
        val lowT = c.getString(R.string.exp_body, low.size)
        val text = if (soon.isEmpty()) b else if (low.isEmpty()) a else a + "\n" + lowT + "\n" + b
        val full = text + (if (off.isEmpty()) "" else "\n🔴 " + c.getString(R.string.rep_off, off.joinToString(", ")))
        val open = Intent(c, UsersActivity::class.java).putExtra("filter", if (soon.isNotEmpty()) "expiring" else "low")
        val pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, "expiry")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (soon.isNotEmpty()) c.getString(R.string.exp_title, soon.size) else lowT)
            .setContentText(text.substringBefore("\n"))
            .setStyle(Notification.BigTextStyle().bigText(full))
            .setColor(C.amber)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(777, n)
    }

    /** May a notification be seen: the permission, the switch of the app and the one of the channel [ch] in the settings of the phone. */
    fun allowed(c: Context, ch: String = ""): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val nm = c.getSystemService(NotificationManager::class.java) ?: return false
        return nm.areNotificationsEnabled() && (ch.isEmpty() || nm.getNotificationChannel(ch)?.importance != NotificationManager.IMPORTANCE_NONE)
    }

    /** The panel answers with another certificate: that is not "offline". */
    fun cert(c: Context, s: Server) {
        if (!allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH, c.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val t = c.getString(R.string.cert_alert)
        nm.notify(s.id.hashCode(), Notification.Builder(c, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(Net.flag(s.cc) + " " + s.name + ": " + c.getString(R.string.cert_changed))
            .setContentText(t).setStyle(Notification.BigTextStyle().bigText(t)).setColor(C.amber).setContentIntent(pi).setAutoCancel(true).build())
    }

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
    private val newCert = java.util.Collections.synchronizedSet(HashSet<String>())
    override fun doWork(): Result {
        val c = applicationContext
        val al = Store.alertsOn(c) && Alerts.allowed(c, Alerts.CH); val sh = Sharing.on(c); val go = Golu.on(c)
        if (!al && !sh && !go) return Result.success()
        val list = Store.load(c)
        if (list.isEmpty()) return Result.success()
        // If the phone itself has no internet (or sleeps), do not blame the servers.
        if (c.getSystemService(android.os.PowerManager::class.java)?.isDeviceIdleMode == true || !Alerts.internet()) return Result.success()
        val down = Store.down(c).toMutableSet()
        down.retainAll(list.map { it.id }.toSet())
        // all at once: a sleeping phone gives the app only a short moment of internet
        val up = list.zip(together(list) { alive(it) }).toMap().toMutableMap()
        var bad = list.filter { up[it] != true && it.id !in down && it.id !in newCert }
        if (al && bad.isNotEmpty()) {
            Thread.sleep(15_000)
            for ((s, ok) in bad.zip(together(bad) { alive(it) })) if (ok) up[s] = true
            bad = bad.filter { up[it] != true && it.id !in newCert }
            // the internet of the phone (or its VPN) went away in between: this check says nothing
            if (bad.isNotEmpty() && !Alerts.internet()) return Result.success()
        }
        val now = System.currentTimeMillis()
        val seen = Alerts.suspects(c)
        val (say, wait) = Alerts.judge(bad.map { it.id }, seen, now)
        Alerts.setSuspects(c, wait)
        if (al) for (s in list) {
            if (s.id in say) { down.add(s.id); Alerts.show(c, s, false) }
            else if (up[s] == true && s.id in down) { down.remove(s.id); if (s.id in Store.down(c)) Alerts.show(c, s, true) }   // the app may have seen it first
        }
        if (al) for (s in list) {   // said once, until the certificate is right again
            val k = "newcert_" + s.id
            if (s.id in newCert) { if (!Store.flag(c, k)) { Store.setFlag(c, k); Alerts.cert(c, s) } } else if (up[s] == true && Store.flag(c, k)) Store.setFlagTo(c, k, false)
        }
        Store.setDown(c, down)
        // a server said to be offline is looked at again every 3 minutes (for about an hour), so "back online" comes soon
        val n = if (down.isEmpty()) 0L else Store.getLong(c, "down_n") + 1
        Store.setLong(c, "down_n", n)
        if (al && (wait.isNotEmpty() || n in 1L..20L)) Alerts.recheck(c)
        val states = LinkedHashMap<Server, org.json.JSONObject>()
        for (s in list) if (up[s] == true) {
            Net.ping(s.url, s.pin)?.let { Pings.record(c, s.id, it.toInt()) }
            if (sh || go) {
                val st = try { Api.json(s, "api/state") } catch (e: Exception) { null }
                if (st != null && go && !RxUp.running) try { states[s] = st; Golu.look(c, s, st) } catch (e: Exception) { }
                if (st != null && sh) for (h in Sharing.find(c, s, st)) Sharing.notify(c, h)
            }
        }
        if (go) try { RxUp.ready(c, list, states) } catch (e: Exception) { }
        return Result.success()
    }


    private fun alive(s: Server) = try {
        Net.alive(s.url, s.pin, timeout = 10000)
    } catch (e: Net.PinError) {
        newCert.add(s.id); false   // it answers, but with another certificate: the user must confirm that in the app
    } catch (e: Exception) {
        false
    }
}

class ExpiryWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!Store.expiryOn(c)) return Result.success()
        val all = mutableListOf<PUser>(); val off = mutableListOf<String>()
        for (s in Store.load(c)) {
            try {
                val a = steady { Api.json(s, "api/state") }.optJSONArray("users") ?: continue
                for (i in 0 until a.length()) all.add(PUser(s, a.optJSONObject(i) ?: continue))
            } catch (e: Exception) { off.add(s.name) }
        }
        if (off.isNotEmpty() && runAttemptCount < 3) return Result.retry()   // a phone that just woke up: a moment later it often works
        val (soon, low) = Alerts.due(all)
        if (soon.size + low.size > 0) Alerts.expiry(c, soon, low, off)
        if (Store.expiryOn(c)) Alerts.again(c, "expiry", ExpiryWorker::class.java, 9 * 60)
        return Result.success()
    }
}
