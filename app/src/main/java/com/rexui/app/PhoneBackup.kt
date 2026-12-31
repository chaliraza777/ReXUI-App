package com.rexui.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Weekly auto backup (Settings → Servers backup). Every week, on any network, each
 * server's panel backup is saved ENCRYPTED (Android Keystore) in the app's private
 * storage. The last 4 of each server are kept. Settings can share the newest one
 * as a normal .json for a restore. Old plain copies are deleted.
 */
object PhoneBackup {
    private const val WORK = "phone-backup"
    private const val KEEP = 4

    fun on(c: Context) = Store.flag(c, "pbackup")
    fun setOn(c: Context, v: Boolean) { Store.setFlagTo(c, "pbackup", v); if (v) schedule(c, true) else cancel(c) }

    fun schedule(c: Context, replace: Boolean = false) {
        if (!on(c)) return
        // old versions kept plain .json copies other apps/file managers could read: remove them
        try { File(c.getExternalFilesDir(null) ?: c.filesDir, "Backups").listFiles()?.forEach { it.delete() } } catch (e: Exception) { }
        File(c.filesDir, "pbackups").takeIf { it.exists() }?.deleteRecursively()
        val req = PeriodicWorkRequest.Builder(PhoneBackupWorker::class.java, 7, TimeUnit.DAYS)
            .setInitialDelay(10, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        val upd = Store.str(c, "pb_v") != "3"
        if (upd) Store.setStr(c, "pb_v", "3")
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK,
            if (replace || upd) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork(WORK) }

    private fun folder(c: Context): File = File(c.filesDir, "BackupsEnc").also { it.mkdirs() }

    /** Shown in Settings. */
    fun where(c: Context): String = c.getString(R.string.pb_private)

    private fun safe(n: String) = n.replace(Regex("[^A-Za-z0-9_-]"), "").ifEmpty { "server" }
    private fun prefix(s: Server) = safe(s.name) + "_" + safe(s.id).take(6) + "_"

    /** Take one backup of [s] now. Returns null when it worked, else a short reason. */
    fun take(c: Context, s: Server): String? = try {
        val body = Api.call(s, "api/backup", timeout = 90000).body.toByteArray(Charsets.UTF_8)
        if (body.size < 20 || body[0] != '{'.code.toByte()) throw Exception("not a backup")
        val d = folder(c)
        val pre = prefix(s)
        val t = java.text.SimpleDateFormat("yyyy-MM-dd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val f = File(d, "$pre$t.json.enc")
        val tmp = File(d, "$pre$t.tmp")
        tmp.writeBytes(Store.encBytes(body))
        if (!tmp.renameTo(f)) { f.writeBytes(Store.encBytes(body)); tmp.delete() }
        d.listFiles { x -> x.name.contains("_" + safe(s.id).take(6) + "_") && x.name.endsWith(".enc") }?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
        Store.setLong(c, "pb_last_" + s.id, System.currentTimeMillis())
        null
    } catch (e: Exception) { e.message ?: "error" }

    /** The day of the oldest "last backup" of all servers, 0 = one of them has none. */
    fun lastAll(c: Context): Long = Store.load(c).minOfOrNull { Store.getLong(c, "pb_last_" + it.id) } ?: 0L

    /** A weekly backup that did not work is said, not kept quiet. */
    fun tell(c: Context, names: List<String>) {
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (names.isEmpty()) { nm.cancel(779); return }
        if (!Alerts.allowed(c)) return
        nm.createNotificationChannel(android.app.NotificationChannel("backup", c.getString(R.string.pb_weekly), android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val pi = android.app.PendingIntent.getActivity(c, 779, android.content.Intent(c, SettingsActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val t = c.getString(R.string.pb_some_failed, names.joinToString(", "))
        nm.notify(779, android.app.Notification.Builder(c, "backup").setSmallIcon(R.drawable.ic_stat).setContentTitle(c.getString(R.string.pb_weekly)).setContentText(t)
            .setStyle(android.app.Notification.BigTextStyle().bigText(t)).setColor(C.amber).setContentIntent(pi).setAutoCancel(true).build())
    }

    fun hasAny(c: Context) = folder(c).listFiles { x -> x.name.endsWith(".enc") }?.isNotEmpty() == true

    /** Newest saved backup of one server. */
    fun newest(c: Context, s: Server): File? {
        val tag = "_" + safe(s.id).take(6) + "_"
        return folder(c).listFiles { x -> x.name.contains(tag) && x.name.endsWith(".enc") }?.maxByOrNull { it.lastModified() }
    }

    /** That backup decrypted to a shareable .json in cache (deleted later by cleanShared), or null. */
    fun latestPlain(c: Context, s: Server): File? = try {
        val f = newest(c, s) ?: return null
        val dir = File(c.cacheDir, "share").also { it.mkdirs() }
        val out = File(dir, f.name.removeSuffix(".enc"))
        out.writeBytes(Store.decBytes(f.readBytes()))
        out
    } catch (e: Exception) { null }

    fun deleteFor(c: Context, id: String) {
        try {
            val tag = "_" + safe(id).take(6) + "_"
            folder(c).listFiles { x -> x.name.contains(tag) }?.forEach { it.delete() }
        } catch (e: Exception) { }
    }
}

/** Files made for "Share" (backups, .ovpn, QR) hold passwords: they do not stay in the app's cache. */
fun cleanShared(c: Context) {
    try { File(c.cacheDir, "share").listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3600_000) it.delete() } } catch (e: Exception) { }
}

class PhoneBackupWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        cleanShared(c)
        if (!PhoneBackup.on(c)) return Result.success()
        // only who has none of the last days: a try again, or the first run after "backup now", makes no second one
        val need = Store.load(c).filter { System.currentTimeMillis() - Store.getLong(c, "pb_last_" + it.id) > 5 * 86_400_000L }
        val bad = need.filter { PhoneBackup.take(c, it) != null }
        if (bad.isEmpty()) { PhoneBackup.tell(c, listOf()); return Result.success() }
        if (runAttemptCount < 4) return Result.retry()
        PhoneBackup.tell(c, bad.map { it.name })
        return Result.success()
    }
}
