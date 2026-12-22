package com.rexui.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Background threads of one screen. Work given after the screen is closed is dropped (it used to crash the app). */
fun newPool(n: Int): ExecutorService =
    ThreadPoolExecutor(n, n, 20, TimeUnit.SECONDS, LinkedBlockingQueue(), { _, p -> if (!p.isShutdown) throw IllegalStateException("pool") })
        .also { it.allowCoreThreadTimeOut(true) }

/** The user's own changes (delete, edit, kick, ...): one queue per server, in order, and they finish even when the screen is closed. */
object Work {
    private val q = HashMap<String, ExecutorService>()
    @Synchronized
    fun act(key: String, job: () -> Unit) { q.getOrPut(key) { newPool(1) }.execute(job) }
}

/**
 * Which servers are being checked now (main thread only). A server that has not answered yet is not asked again,
 * and one that failed is left alone for some seconds, so one dead server never slows down the others.
 * The first miss is asked again soon: after switching apps or a VPN change the phone's network needs a moment.
 */
class Turns(private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val busy = HashSet<String>()
    private val again = HashSet<String>()
    private val wait = HashMap<String, Long>()
    private val miss = HashMap<String, Int>()

    /** May this server be asked now? live = the timer; anything else (a change, a pull) is asked once more when the running check ends. */
    fun start(id: String, live: Boolean): Boolean {
        if (id in busy) { if (!live) again.add(id); return false }
        if (live && clock() < (wait[id] ?: 0L)) return false
        busy.add(id)
        return true
    }

    /** The answer is here. true = ask again at once. */
    fun done(id: String, ok: Boolean): Boolean {
        busy.remove(id)
        if (ok) { wait.remove(id); miss.remove(id) }
        else { val n = (miss[id] ?: 0) + 1; miss[id] = n; wait[id] = clock() + if (n == 1) 2_000 else 15_000 }
        return again.remove(id)
    }

    /** Failed more than once in a row = really not reachable. */
    fun down(id: String) = (miss[id] ?: 0) > 1

    fun idle() = busy.isEmpty()
}

/** api/state, with the user list sent by the panel only when it changed (?uh=). The same JSONArray comes back while nothing changed. */
object States {
    private class E(val uh: String, val users: JSONArray)
    private val m = ConcurrentHashMap<String, E>()

    fun get(s: Server): JSONObject {
        val k = s.id + "|" + s.url
        val e = m[k]
        val j = Api.json(s, "api/state" + (if (e != null) "?uh=" + e.uh else ""))
        val a = j.optJSONArray("users")
        val uh = j.optString("uh")
        if (a != null) {
            if (uh.isNotEmpty()) m[k] = E(uh, a) else m.remove(k)
            return j
        }
        if (e != null && uh == e.uh) return j.put("users", e.users)
        m.remove(k)
        return if (e != null) Api.json(s, "api/state") else j
    }

    fun drop(id: String) { m.keys.removeAll { it.startsWith("$id|") } }
}

/** Ask again once when the phone's network failed at once (app just opened, VPN going on or off). A slow time-out is not repeated. */
fun <T> steady(pause: Long = 1200, job: () -> T): T {
    val t0 = System.nanoTime()
    try { return job() } catch (e: Net.PinError) { throw e } catch (e: java.io.IOException) {
        if (System.nanoTime() - t0 > 4_000_000_000L) throw e
    }
    Thread.sleep(pause)
    return job()
}

/** The same question to several servers at once; the answers come back in the same order. */
fun <A, B> together(l: List<A>, f: (A) -> B): List<B> {
    if (l.size < 2) return l.map(f)
    val p = java.util.concurrent.Executors.newFixedThreadPool(minOf(8, l.size))
    try { return l.map { x -> p.submit(java.util.concurrent.Callable { f(x) }) }.map { it.get() } } finally { p.shutdown() }
}

/** Set a text only when it is different (no new layout for a row that did not change). */
fun android.widget.TextView.put(t: String) { if (text.toString() != t) text = t }
