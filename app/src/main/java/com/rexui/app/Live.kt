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
    object : ThreadPoolExecutor(n, n, 20, TimeUnit.SECONDS, LinkedBlockingQueue(), { _, p -> if (!p.isShutdown) throw IllegalStateException("pool") }) {
        // closing a screen wakes its waiting jobs with an error: that is the end of the job, not a crash
        override fun execute(job: Runnable) = super.execute { try { job.run() } catch (e: Throwable) { if (!isShutdown) throw e } }
    }.also { it.allowCoreThreadTimeOut(true) }

/** The user's own changes (delete, edit, kick, ...): one queue per server, in order, and they finish even when the screen is closed. */
object Work {
    private val q = HashMap<String, ExecutorService>()
    @Synchronized
    fun act(key: String, job: () -> Unit) { q.getOrPut(key) { newPool(1) }.execute(job) }
}

/**
 * Which servers are being checked now (main thread only). A server that has not answered yet is not asked again.
 * A server is called offline only after 12 seconds without any answer while the screen is open: after switching apps or a VPN change
 * the phone holds the app's internet for some seconds. Until then it is asked again every 2 seconds, after that every 10.
 */
class Turns(private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val busy = HashSet<String>()
    private val again = HashSet<String>()
    private val wait = HashMap<String, Long>()
    private val since = HashMap<String, Long>()      // the first question without an answer
    private val asked = HashMap<String, Long>()
    private val miss = HashMap<String, Int>()

    /** One visit of the screen. Questions of an earlier visit say nothing when they fail: the phone cut them. */
    var visit = 0
        private set

    /** The screen is open again: start clean. */
    fun back() { visit++; busy.clear(); again.clear(); wait.clear(); since.clear(); miss.clear() }

    /** May this server be asked now? live = the timer; anything else (a change, a pull) is asked once more when the running check ends. */
    fun start(id: String, live: Boolean): Boolean {
        if (id in busy) { if (!live) again.add(id); return false }
        if (live && clock() < (wait[id] ?: 0L)) return false
        busy.add(id); asked[id] = clock()
        return true
    }

    /** The answer is here. true = ask again at once. */
    fun done(id: String, ok: Boolean, of: Int = visit): Boolean {
        if (of != visit) { if (ok) { since.remove(id); miss.remove(id); wait.remove(id) }; return false }
        busy.remove(id)
        if (ok) { wait.remove(id); since.remove(id); miss.remove(id) }
        else {
            since.getOrPut(id) { asked[id] ?: clock() }
            miss[id] = (miss[id] ?: 0) + 1
            wait[id] = clock() + if (down(id)) 10_000 else 2_000
        }
        return again.remove(id)
    }

    /** No answer for 12 seconds, asked more than once = really not reachable. */
    fun down(id: String): Boolean = (miss[id] ?: 0) > 1 && clock() - (since[id] ?: clock()) >= 12_000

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

/** Ask again when the phone's network failed (app just opened, VPN going on or off): a few quick tries within about 8 seconds, at least two. */
fun <T> steady(pause: Long = 1500, job: () -> T): T {
    val t0 = System.nanoTime()
    var n = 0
    while (true) {
        n++
        try { return job() } catch (e: Net.PinError) { throw e } catch (e: java.io.IOException) {
            if (n >= 5 || n > 1 && System.nanoTime() - t0 > 6_500_000_000L) throw e
        }
        Thread.sleep(pause)
    }
}

/** The notes above a list. Every server silent at the same time: it is this phone's internet or VPN, not the servers. [silent] = how many gave no answer at all. */
fun android.content.Context.netNotes(notes: List<String>, silent: Int, all: Int): List<String> {
    if (all < 2 || silent < all) return notes
    val w = notes.firstOrNull()?.let { if (it.endsWith(")")) " (" + it.substringAfterLast("(") else "" } ?: ""
    return listOf(getString(R.string.no_net) + w)
}

/** Short word for why there was no answer, so a screenshot says what went wrong. */
fun why(e: Throwable): String = when (e) {
    is java.net.UnknownHostException -> "DNS"
    is java.net.SocketTimeoutException -> "timeout"
    is java.net.ConnectException -> "no connection"
    is javax.net.ssl.SSLException -> "TLS"
    is java.net.SocketException -> "network cut"
    else -> e.javaClass.simpleName
}

/** The same question to several servers at once; the answers come back in the same order. */
fun <A, B> together(l: List<A>, f: (A) -> B): List<B> {
    if (l.size < 2) return l.map(f)
    val p = java.util.concurrent.Executors.newFixedThreadPool(minOf(8, l.size))
    try { return l.map { x -> p.submit(java.util.concurrent.Callable { f(x) }) }.map { it.get() } } finally { p.shutdown() }
}

/** Set a text only when it is different (no new layout for a row that did not change). */
fun android.widget.TextView.put(t: String) { if (text.toString() != t) text = t }
