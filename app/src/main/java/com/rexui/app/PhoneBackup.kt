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
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Weekly backup of every server's panel to this phone (Settings → Weekly backups).
 * Each file is encrypted with an Android Keystore key (AES-GCM), so it can not be read
 * off the phone; "Save backups" writes plain panel backup files (.json) for a restore.
 * The last 4 backups of each server are kept.
 */
object PhoneBackup {
    private const val WORK = "phone-backup"
    private const val ALIAS = "rexui_phone_backup"
    private const val KEEP = 4

    fun on(c: Context) = Store.flag(c, "pbackup")
    fun setOn(c: Context, v: Boolean) { Store.setFlagTo(c, "pbackup", v); if (v) schedule(c) else cancel(c) }

    fun schedule(c: Context) {
        val req = PeriodicWorkRequest.Builder(PhoneBackupWorker::class.java, 7, TimeUnit.DAYS)
            .setInitialDelay(10, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork(WORK) }

    private fun dir(c: Context, id: String) = File(c.filesDir, "pbackups/" + id.replace(Regex("[^A-Za-z0-9_-]"), "")).also { it.mkdirs() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return g.generateKey()
    }

    private fun seal(b: ByteArray): ByteArray {
        val ci = Cipher.getInstance("AES/GCM/NoPadding"); ci.init(Cipher.ENCRYPT_MODE, key())
        return ci.iv + ci.doFinal(b)
    }

    private fun open(b: ByteArray): ByteArray {
        val ci = Cipher.getInstance("AES/GCM/NoPadding")
        ci.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        return ci.doFinal(b, 12, b.size - 12)
    }

    /** Take one backup of [s] now. Returns null when it worked, else a short reason. */
    fun take(c: Context, s: Server): String? = try {
        val body = Api.call(s, "api/backup", timeout = 90000).body.toByteArray(Charsets.UTF_8)
        if (body.size < 20 || body[0] != '{'.code.toByte()) throw Exception("not a backup")
        val d = dir(c, s.id)
        File(d, System.currentTimeMillis().toString() + ".bin").writeBytes(seal(body))
        d.listFiles()?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
        Store.setLong(c, "pb_last_" + s.id, System.currentTimeMillis())
        null
    } catch (e: Exception) { e.message ?: "error" }

    /** (server name, time, plain backup) of the newest backup of every server that has one. */
    fun latest(c: Context): List<Triple<String, Long, ByteArray>> = Store.load(c).mapNotNull { s ->
        val f = dir(c, s.id).listFiles()?.maxByOrNull { it.name } ?: return@mapNotNull null
        try { Triple(s.name, f.name.substringBefore('.').toLong(), open(f.readBytes())) } catch (e: Exception) { null }
    }

    /** All newest backups in one zip (one .json per server), for Save backups. */
    fun zip(c: Context): ByteArray? {
        val l = latest(c)
        if (l.isEmpty()) return null
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            val f = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
            val used = HashSet<String>()
            for ((name, t, b) in l) {
                var n = "rexui-backup-" + name.replace(Regex("[^A-Za-z0-9_-]"), "").ifEmpty { "server" } + "-" + f.format(java.util.Date(t))
                while (!used.add(n)) n += "-2"
                z.putNextEntry(java.util.zip.ZipEntry("$n.json")); z.write(b); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun count(c: Context): Int = Store.load(c).count { dir(c, it.id).listFiles()?.isNotEmpty() == true }
}

class PhoneBackupWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!PhoneBackup.on(c)) return Result.success()
        for (s in Store.load(c)) PhoneBackup.take(c, s)
        return Result.success()
    }
}
