package com.rexui.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONObject

/** Updates ReXUI on the servers. The panel does the work itself (signed file, backup first); the app starts it and watches. */
object RxUp {
    /** 2.1.9 < 2.1.10 */
    fun atLeast(have: String, want: String): Boolean {
        fun n(v: String) = v.trim().trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
        val a = n(have); val b = n(want)
        for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
        return have.isNotBlank()
    }

    /** The newer version a panel offers, or "". */
    fun offered(st: JSONObject): String = st.optJSONObject("rxup")?.let { if (it.optBoolean("new")) it.optString("latest") else "" } ?: ""

    /** Services that do not run (stopped with an error, or not running / port not open). */
    fun failed(st: JSONObject): Set<String> {
        val a = st.optJSONArray("svc") ?: return setOf()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("st") == "FAILED" || it.optString("st") == "IDLE" }.map { it.optString("name") }.toSet()
    }

    /** Update one server and wait until it is done (not on the main thread). null = it runs [v] or newer now, else what went wrong. */
    fun update(c: Context, s: Server, v: String, phase: (Float, Float, String?) -> Unit): String? {
        // the panel downloads the new file and makes a backup before it answers: a slow server needs some minutes for that
        var doubt = false
        try { Api.json(s, "api/rx-update", JSONObject(), 240_000) } catch (e: java.net.SocketTimeoutException) { doubt = true } catch (e: java.net.SocketException) { if (e is java.net.ConnectException) return c.loadErr(e); doubt = true } catch (e: Exception) {
            // already updated from somewhere else: nothing is wrong
            val cur = try { Api.json(s, "api/state").optJSONObject("rxup")?.optString("cur") ?: "" } catch (x: Exception) { "" }
            return if (atLeast(cur, v)) null else c.loadErr(e)
        }
        phase(3f, 8f, c.getString(R.string.upd_running))
        val t0 = android.os.SystemClock.elapsedRealtime()
        var seen = false
        while (android.os.SystemClock.elapsedRealtime() - t0 < 8 * 60_000L) {
            try { Thread.sleep(2500) } catch (e: InterruptedException) { break }
            val st = try { Api.json(s, "api/rx-upd-status", JSONObject()) } catch (e: Exception) { null }   // fails while the panel restarts
            if (st == null && doubt && android.os.SystemClock.elapsedRealtime() - t0 > 90_000L) return c.getString(R.string.offline)
            if (st != null && doubt) {   // no answer came: did it begin? What the panel tells before that is about an older update
                if (st.optBoolean("run") || atLeast(st.optString("cur"), v) || atLeast(st.optString("to"), v)) doubt = false
                else { if (android.os.SystemClock.elapsedRealtime() - t0 > 90_000L) return c.getString(R.string.upd_slow); continue }
            }
            if (st != null) {
                val step = st.optJSONArray("step")
                if (step != null && step.length() >= 3) {
                    val i = step.optString(0).toFloatOrNull() ?: 0f
                    val n = (step.optString(1).toFloatOrNull() ?: 11f).coerceAtLeast(1f)
                    seen = true
                    phase(5f + (i - 1) / n * 80f, 5f + i / n * 80f, "[" + step.optString(0) + "/" + step.optString(1) + "] " + step.optString(2))
                }
                // a newer release may have come out in the meantime: that one counts too
                if (atLeast(st.optString("cur"), v)) return null
                if (st.optBoolean("done")) {
                    if (!st.optBoolean("ok")) return st.optString("tail").takeLast(300).ifBlank { c.getString(R.string.upd_slow) }
                    phase(88f, 97f, c.getString(R.string.upd_restart))
                }
            } else {
                if (seen) phase(88f, 97f, c.getString(R.string.upd_restart))
                val cur = try { Api.json(s, "api/state").optJSONObject("rxup")?.optString("cur") ?: "" } catch (e: Exception) { "" }
                if (atLeast(cur, v)) return null
            }
        }
        return c.getString(R.string.upd_slow)
    }

    /** Several servers, one after another. It goes on when the screen is closed (as long as Android lets the app live). */
    class Job(val list: List<Pair<Server, String>>) {
        @Volatile var at = 0
        @Volatile var from = 0f
        @Volatile var to = 3f
        @Volatile var text = ""
        @Volatile var fail: String? = null
        @Volatile var over = false
        @Volatile var done = listOf<String>()
    }
    @Volatile var job: Job? = null
        private set
    val running: Boolean get() = job?.over == false

    @Synchronized
    fun all(ctx: Context, list: List<Pair<Server, String>>): Boolean {
        if (running || list.isEmpty()) return false
        val c = ctx.applicationContext
        val j = Job(list); job = j
        Thread {
            try {
                for ((i, p) in list.withIndex()) {
                    val (s, v) = p
                    j.from = 0f; j.to = 3f; j.text = c.getString(R.string.upd_start); j.at = i
                    val before = try { failed(Api.json(s, "api/state")) } catch (e: Exception) { null }
                    var err = update(c, s, v) { f, t, x -> if (f > j.from) j.from = f; if (t > j.to) j.to = t; if (x != null) j.text = x }
                    if (err == null) err = after(c, s, before)
                    if (err != null) { j.fail = err; break }   // the servers after it stay as they are
                    j.done = j.done + s.id
                }
            } catch (e: Throwable) { j.fail = c.loadErr(e) }
            j.over = true
            if (!GoluActivity.open) tell(c, j)
        }.start()
        return true
    }

    fun clear() { if (!running) job = null }

    /** After an update every service that ran before must run again (they may need up to a minute). */
    private fun after(c: Context, s: Server, before: Set<String>?): String? {
        if (before == null) return null
        var bad = setOf<String>()
        for (i in 0 until 14) {
            bad = try { failed(Api.json(s, "api/state")) - before } catch (e: Exception) { setOf(s.name) }
            if (bad.isEmpty()) return null
            Thread.sleep(5000)
        }
        return c.getString(R.string.golu_after, bad.joinToString(", "))
    }

    private fun tell(c: Context, j: Job) {
        if (!Alerts.allowed(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val s = j.list[j.at].first
        val t = if (j.fail == null) c.getString(R.string.golu_up_ok) else c.getString(R.string.golu_up_stop, s.name)
        nm.notify(UP_ID, Golu.note(c, t, if (j.fail == null) j.list.joinToString(", ") { it.first.name } else j.fail ?: "", GoluActivity.intent(c), UP_ID).build())
    }

    const val UP_ID = 7788

    /** One notification for all servers that can be updated, told once for each version. */
    fun ready(c: Context, all: List<Server>, states: Map<Server, JSONObject>) {
        if (running) return
        val p = c.getSharedPreferences("rexui", Context.MODE_PRIVATE)
        val told = try { JSONObject(p.getString("golu_up", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
        val (keep, ups, say) = pick(all.map { it.id }, states.map { it.key.id to offered(it.value) }.toMap(), told.keys().asSequence().associateWith { told.optString(it) })
        val o = JSONObject()
        for ((k, x) in keep) o.put(k, x)
        p.edit().putString("golu_up", o.toString()).apply()
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (keep.isEmpty()) { if (told.length() > 0) nm.cancel(UP_ID); return }
        if (!say || !Alerts.allowed(c)) return
        val l = all.filter { it.id in ups }
        val v = l.mapNotNull { states[it]?.let { st -> offered(st) } }.reduce { a, b -> if (atLeast(a, b)) a else b }
        val go = PendingIntent.getActivity(c, UP_ID + 1, GoluActivity.intent(c).putExtra("all", true).setAction("all"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Golu.note(c, c.getString(R.string.golu_up, v), l.joinToString(", ") { it.name }, GoluActivity.intent(c), UP_ID)
        @Suppress("DEPRECATION")
        n.addAction(Notification.Action.Builder(R.drawable.ic_stat, c.getString(if (l.size > 1) R.string.golu_upall else R.string.upd_now), go).build())
        nm.notify(UP_ID, n.build())
    }

    /** (what is kept: server -> version told, servers with an update now, is there something to say). A server that did not answer keeps its entry. */
    fun pick(ids: List<String>, now: Map<String, String>, told: Map<String, String>): Triple<Map<String, String>, Set<String>, Boolean> {
        val keep = LinkedHashMap<String, String>()
        for (id in ids) { val v = now[id]; if (v == null) told[id]?.let { keep[id] = it } else if (v.isNotEmpty()) keep[id] = v }
        val ups = now.filter { it.value.isNotEmpty() && it.key in ids }
        return Triple(keep, ups.keys, ups.any { told[it.key] != it.value })
    }
}
