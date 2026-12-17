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
 * server's panel backup is saved as a plain .json (the panel's own backup file, ready
 * for a restore) in Android/data/com.rexui.app/files/Backups. The last 4 of each server are kept.
 * Other apps can not read that folder; Android deletes it when the app is uninstalled.
 */
object PhoneBackup {
    private const val WORK = "phone-backup"
    private const val KEEP = 4

    fun on(c: Context) = Store.flag(c, "pbackup")
    fun setOn(c: Context, v: Boolean) { Store.setFlagTo(c, "pbackup", v); if (v) schedule(c, true) else cancel(c) }

    fun schedule(c: Context, replace: Boolean = false) {
        if (!on(c)) return
        // the first version kept Keystore-encrypted copies in the private folder
        File(c.filesDir, "pbackups").takeIf { it.exists() }?.deleteRecursively()
        val req = PeriodicWorkRequest.Builder(PhoneBackupWorker::class.java, 7, TimeUnit.DAYS)
            .setInitialDelay(10, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        val upd = Store.str(c, "pb_v") != "2"
        if (upd) Store.setStr(c, "pb_v", "2")
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK,
            if (replace || upd) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork(WORK) }

    fun folder(c: Context): File = File(c.getExternalFilesDir(null) ?: c.filesDir, "Backups").also { it.mkdirs() }

    /** The folder as a user sees it in a file manager. */
    fun where(c: Context) = "Android/data/" + c.packageName + "/files/Backups"

    private fun safe(n: String) = n.replace(Regex("[^A-Za-z0-9_-]"), "").ifEmpty { "server" }

    /** Take one backup of [s] now. Returns null when it worked, else a short reason. */
    fun take(c: Context, s: Server): String? = try {
        val body = Api.call(s, "api/backup", timeout = 90000).body.toByteArray(Charsets.UTF_8)
        if (body.size < 20 || body[0] != '{'.code.toByte()) throw Exception("not a backup")
        val d = folder(c)
        val pre = safe(s.name) + "_" + safe(s.id).take(6) + "_"
        val t = java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(java.util.Date())
        val f = File(d, "$pre$t.json")
        val tmp = File(d, "$pre$t.tmp")
        tmp.writeBytes(body)
        if (!tmp.renameTo(f)) { f.writeBytes(body); tmp.delete() }
        d.listFiles { x -> x.name.startsWith(pre) && x.name.endsWith(".json") }?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
        Store.setLong(c, "pb_last_" + s.id, System.currentTimeMillis())
        null
    } catch (e: Exception) { e.message ?: "error" }
}

class PhoneBackupWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!PhoneBackup.on(c)) return Result.success()
        val servers = Store.load(c)
        val bad = servers.count { PhoneBackup.take(c, it) != null }
        // all failed (no internet yet) → try again later, not in a week
        return if (servers.isNotEmpty() && bad == servers.size && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
