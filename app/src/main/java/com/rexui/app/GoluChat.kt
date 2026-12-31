package com.rexui.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** One piece of an answer. */
sealed class Bit {
    class Text(val t: String, val style: Int = 0) : Bit()   // 0 normal, 1 bold, 2 quiet, 3 good, 4 bad
    class Row(val name: String, val small: String, val value: String, val bar: Double = -1.0, val col: Int = 0, val calm: Boolean = false, val go: (() -> Unit)? = null) : Bit()   // calm: a long bar is not a warning
    /** 0 good, 1 look here, 2 bad */
    class Check(val state: Int, val t: String, val go: (() -> Unit)? = null) : Bit()
    class Btns(val l: List<Btn>) : Bit()
}
class Btn(val t: String, val style: Int = 0, val go: () -> Unit)   // 0 plain, 1 main, 2 danger

/**
 * Rex Assistant in the app. It talks about all servers at once and does the work with the same calls as the app's own buttons,
 * always after a "Yes". It collects nothing. Only when it does not know an answer and one of the panels has the owner's own AI key,
 * that panel asks this AI; the names of the users are replaced before.
 */
object Chat {
    class Msg(val me: Boolean, val bits: List<Bit>) { var old = false }
    val log = ArrayList<Msg>()
    var busy = false; private set
    var since = 0L; private set
    /** the open window redraws itself when something changed */
    var changed: (() -> Unit)? = null
    var close: (() -> Unit)? = null
    private var act = WeakReference<Activity>(null)
    fun host(a: Activity) { act = WeakReference(a) }

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newCachedThreadPool()
    private fun p(c: Context) = c.getSharedPreferences("rexui", Context.MODE_PRIVATE)
    fun shown(c: Context) = p(c).getBoolean("golu_btn", true)
    fun setShown(c: Context, v: Boolean) = p(c).edit().putBoolean("golu_btn", v).apply()
    private var roman: Boolean? = null
    private fun isRoman(): Boolean = roman ?: (act.get()?.let { p(it).getBoolean("golu_rm", false) } ?: false).also { roman = it }
    fun inRoman() = isRoman()
    private fun ali() = isRoman() && (act.get()?.let { p(it).getBoolean("golu_ali", false) } ?: false)

    /** A text in the language of the talk: Roman Urdu for whoever writes like that, else the language of the app. */
    fun say(id: Int, vararg a: Any): String {
        val r = if (isRoman()) ROMAN[id] else null
        if (r != null) return if (a.isEmpty()) r else String.format(java.util.Locale.US, r, *a)
        val c = act.get() ?: return ""
        return if (a.isEmpty()) c.getString(id) else c.getString(id, *a)
    }

    // ---- the talk ----
    private fun put(m: Msg) {
        Mood.seen()
        val k = m.bits.filterIsInstance<Bit.Check>().map { it.state }
        if (2 in k) Mood.show(Look.PANIC, 3000) else if (0 in k) Mood.show(Look.PARTY, 3000)
        for (x in log) x.old = true; log.add(m); while (log.size > 200) log.removeAt(0); changed?.invoke(); keep() }
    // ---- the talk stays on this phone (encrypted) when the app is closed: only the words, no buttons ----
    private val disk = Executors.newSingleThreadExecutor()
    private var loaded = false
    private fun words(x: Msg, quiet: Boolean = true) = x.bits.mapNotNull { when (it) { is Bit.Text -> if (it.style == 2 && !quiet) null else it.t; is Bit.Row -> listOf(it.name, it.small, it.value).filter { v -> v.isNotBlank() && v != "›" }.joinToString(" · "); is Bit.Check -> listOf("✓", "●", "✕")[it.state] + " " + it.t; else -> null } }.joinToString("\n")
    private fun keep() {
        val c = act.get()?.applicationContext ?: return
        val l = ArrayList<JSONObject>(); var room = 40_000   // small, so a slow phone does not feel it
        for (x in log.takeLast(100).reversed()) { val t = words(x, false).take(1500); room -= t.length; if (room < 0) break; l.add(0, JSONObject().put("m", x.me).put("t", t)) }
        val a = JSONArray(l)
        disk.execute { try { Store.setSecretStr(c, "golu_log", a.toString()) } catch (e: Exception) { } }
    }
    private fun recall(c: Context) {
        if (loaded) return
        loaded = true
        try { val a = JSONArray(Store.secretStr(c, "golu_log").ifEmpty { "[]" }); for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue; val t = o.optString("t"); if (t.isNotBlank()) log.add(Msg(o.optBoolean("m"), listOf(Bit.Text(t))).also { it.old = true }) } } catch (e: Exception) { }
        fromDisk = log.lastOrNull()
    }
    /** What the user said or tapped: from here on the question before it is closed. */
    private fun me(t: String) { flow = null; pend = null; put(Msg(true, listOf(Bit.Text(t)))) }
    private fun ans(vararg b: Bit?) = put(Msg(false, b.filterNotNull()))
    private fun ans(b: List<Bit?>) = put(Msg(false, b.filterNotNull()))
    /** An answer that has to ask the servers first. */
    private fun think(f: () -> List<Bit?>) {
        busy = true; since = System.currentTimeMillis(); for (x in log) x.old = true; changed?.invoke()
        pool.execute {
            val r = try { f() } catch (e: Throwable) { val c = act.get(); listOf(Bit.Text(if (c != null) c.loadErr(e) else "", 4)) }
            main.post { busy = false; if (r.all { it == null }) changed?.invoke() else ans(r) }   // an empty answer is no answer
        }
    }
    private fun btn(id: Int, style: Int = 0, go: () -> Unit) = say(id).let { t -> Btn(t, style) { me(t); go() } }
    private fun btns(vararg b: Btn?) = Bit.Btns(b.filterNotNull())

    /** The question before every change. */
    private fun confirm(q: String, note: String = "", danger: Boolean = false, go: () -> List<Bit?>) {
        val at = System.currentTimeMillis()
        // an old question is not answered any more: users may have been renewed since then
        val yes: () -> Unit = { if (System.currentTimeMillis() - at > 120_000) ans(Bit.Text(say(R.string.gc_late), 2)) else think(go) }
        pend = yes
        ans(Bit.Text(q, 1), if (note.isNotEmpty()) Bit.Text(note, 2) else null, btns(Btn(say(R.string.gc_yes), if (danger) 2 else 1) { me(say(R.string.gc_yes)); pend = null; yes() }, btn(R.string.cancel) { nothing() }))
    }
    private fun nothing() { pend = null; flow = null; ans(Bit.Text(say(R.string.gc_not))) }
    private var pend: (() -> Unit)? = null
    /** An open question: the next words are its answer. */
    private var flow: ((String) -> Boolean)? = null

    fun clear() { if (busy) return; loaded = true; log.clear(); pend = null; flow = null; last = null; und = null; hello() }
    /** The window opens: what was said before is there again, with the first buttons below it. */
    fun hello() {
        if (busy) return
        act.get()?.let { recall(it) }
        if (log.isNotEmpty() && !log.last().old) return
        // he greeted last time and nothing was said after it: one greeting is enough
        while (log.lastOrNull()?.let { !it.me && (it.bits.firstOrNull() as? Bit.Text)?.t.let { t -> t == say(R.string.gc_hi) || t == "Ji Ali janu 😘 Hukam karo." } } == true) log.removeAt(log.size - 1)
        ans(Bit.Text(if (ali()) "Ji Ali janu 😘 Hukam karo." else say(R.string.gc_hi)), starters())
    }
    fun starters() = btns(btn(R.string.gc_c_status) { status(setOf()) }, btn(R.string.gc_c_exp) { ending(setOf()) }, btn(R.string.gc_c_on) { online(setOf()) }, btn(R.string.gc_c_make) { make(Mind.Want("")) }, btn(R.string.gc_c_trial) { trial("", setOf()) },
        btn(R.string.gc_c_load) { load(setOf()) }, btn(R.string.gc_c_today) { today(setOf()) }, btn(R.string.gc_c_up) { update(setOf()) }, btn(R.string.gc_c_can) { can() })

    // ---- the servers ----
    class Sv(val s: Server, val st: JSONObject?, val err: String) {
        val users: List<PUser> by lazy { val a = st?.optJSONArray("users"); (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }.map { PUser(s, it) } }
        val tag: String get() = (Net.flag(s.cc) + " " + s.name).trim()
    }
    /** the one user the last answer was about: "iska data", "isko 5 din do" */
    private var last: PUser? = null
    @Volatile private var snap = listOf<Sv>(); @Volatile private var snapAt = 0L
    private fun servers(only: Set<String>): List<Server> { val c = act.get() ?: return listOf(); val l = Store.load(c); return if (only.isEmpty()) l else l.filter { it.id in only } }
    /** The state of the servers, asked at the same moment. */
    private fun look(only: Set<String> = setOf(), age: Long = 0): List<Sv> {
        val l = servers(setOf())
        if (System.currentTimeMillis() - snapAt >= age || snap.map { it.s.sig } != l.map { it.sig }) {
            snap = together(l) { s -> try { Sv(s, state(s), "") } catch (e: Throwable) { Sv(s, null, act.get()?.loadErr(e) ?: "") } }
            snapAt = System.currentTimeMillis(); for (x in snap) for (u in x.users) known.add(u.name)
            act.get()?.applicationContext?.let { c -> try { books(c, snap) } catch (e: Throwable) { } }
        }
        return if (only.isEmpty()) snap else snap.filter { it.s.id in only }
    }
    /** A quick failure (the phone changes its network) is asked once more; a server that lets us wait is not asked twice. */
    private fun state(s: Server): JSONObject {
        val t0 = System.currentTimeMillis()
        return try { States.get(s) } catch (e: Net.PinError) { throw e } catch (e: java.io.IOException) { if (System.currentTimeMillis() - t0 > 3000) throw e; Thread.sleep(700); States.get(s) }
    }
    private fun silent(l: List<Sv>): Bit? = l.filter { it.st == null }.let { x -> if (x.isEmpty()) null else Bit.Check(2, say(R.string.gc_silent, x.joinToString(", ") { it.s.name })) }
    private fun many() = snap.size > 1

    private fun ends(u: PUser, only: Boolean = false): String = when {
        !only && u.st == "disabled" -> say(R.string.gc_s_dis)
        !only && u.st == "limit" -> say(R.string.gc_s_limit)
        u.st == "expired" || (u.days ?: 0) < 0 -> say(R.string.expired)
        u.fdays > 0 -> say(R.string.n_days, u.fdays)
        u.trial && u.expts > 0 -> ((u.expts - System.currentTimeMillis() / 1000) / 3600).toInt().coerceAtLeast(0).let { "$it h" }
        u.days == null -> say(R.string.never_exp)
        u.days == 0 -> say(R.string.today)
        else -> say(R.string.days_left, u.days)
    }
    private fun data(u: PUser) = size(u.used) + " / " + (if (u.lim > 0) (if (u.lim == Math.floor(u.lim)) u.lim.toLong().toString() else u.lim.toString()) + " GB" else "∞")
    private fun row(u: PUser, value: String = ends(u), go: () -> Unit = { me(u.name); user(u) }) = Bit.Row(u.name, (if (many()) Net.flag(u.s.cc) + " " + u.s.name + " · " else "") + PUser.kindName(u.kind), value, go = go)
    private fun <T> cut(l: List<T>, n: Int, f: (T) -> Bit): List<Bit> = l.take(n).map(f) + (if (l.size > n) listOf(Bit.Text(say(R.string.gc_more, l.size - n), 2)) else listOf())

    // ---- what it understands ----
    private val KEYS = setOf("3f8109ec47e68aeaba8d49bad4c9d2527f7212eb16f45fcffead5e56b51c184b", "6ac8ef0a940dd9d737f9e340c59a6311f9e4681d2faa598b669815a7a1728750")
    fun hear(text: String) {
        val s = text.trim().take(300)
        val c = act.get() ?: return
        if (s.isEmpty() || busy) return
        val z = s.lowercase().filter { it in 'a'..'z' }
        if (z.length in 12..40 && java.security.MessageDigest.getInstance("SHA-256").digest(z.toByteArray()).joinToString("") { "%02x".format(it) } in KEYS) {
            p(c).edit().putBoolean("golu_ali", true).putBoolean("golu_rm", true).apply(); roman = true; me("••••••••")
            return ans(Bit.Text("Salam Ali! 👑", 1), Bit.Text("ReXUI App aapne banayi hai. Aapka Golu Molu yahan bhi hazir hai 🫂"), starters())
        }
        val f = flow; val p0 = pend
        me(s)
        Mind.roman(s)?.let { if (it != isRoman()) { roman = it; p(c).edit().putBoolean("golu_rm", it).apply() } }
        if (Store.load(c).isEmpty()) return ans(Bit.Text(say(R.string.gc_nosrv)))
        if (f != null && f(s)) return
        busy = true; since = System.currentTimeMillis(); changed?.invoke()
        pool.execute {
            val r = try { look(age = 20_000) } catch (e: Throwable) { listOf() }
            main.post { busy = false; try { go(s, r, p0) } catch (e: Exception) { ans(Bit.Text(c.loadErr(e), 4)) } }
        }
    }

    private fun go(said: String, l: List<Sv>, p: (() -> Unit)?) {
        val names = l.flatMap { it.users }.map { it.name }
        val s = Mind.norm(said, names + l.map { it.s.name })   // loose spelling made straight; an AI gets the words as they were written
        val ai = l.any { (it.st?.optInt("ai") ?: 0) > 0 }
        val sv = l.map { Mind.Srv(it.s.id, it.s.name, if (it.s.cc.length == 2) java.util.Locale("", it.s.cc).getDisplayCountry(java.util.Locale.ENGLISH) else "") }
        Regex("^\\s*ai\\b[\\s,:]+(.{2,})", RegexOption.IGNORE_CASE).find(s)?.let { if (ai) return askAi(it.groupValues[1], Mind.read(it.groupValues[1], names, sv).servers) }
        var w = Mind.read(s, names, sv)
        val c = act.get(); val pages = if (c == null) listOf() else Book.find(c, s)
        last?.let { u -> if (w.user.isEmpty() && w.servers.isEmpty()) Mind.he(s, u.name)?.let { t -> val v = Mind.read(t, names, sv)
            if (v.user == u.name.lowercase() && (v.what in setOf("act", "share", "ucpu", "last") || v.what == "user" && (w.what.isEmpty() || w.weak) && v.words < 8 && pages.isEmpty())) { v.servers = setOf(u.s.id); w = v } } }
        if (w.what == "yes") return if (p != null) p() else ans(Bit.Text(say(R.string.gc_t_ok)))
        if (w.what == "no") return nothing()
        // what a setting is and how something works: from the book, at once and without an AI
        if (pages.isNotEmpty() && w.user.isEmpty() && w.act.isEmpty() && (!w.sure && Mind.asks(s) || w.what.isEmpty() || w.weak)) return if (ai && w.words > 9) askAi(said, w.servers) else book(pages, s, ai)
        if (w.what.isEmpty() && w.words == 1 && Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{1,31}").matches(s)) return ans(Bit.Text(say(R.string.gc_nouser, said)), silent(l), starters())
        if (w.what == "user" && pages.any { it.title == "A user can not connect" }) return who(w.user, w.servers) { user(it.first()); book(pages, s, false) }
        if (ai && (w.what.isEmpty() || w.weak && w.words > 4)) return askAi(said, w.servers)
        val a = ali()
        when (w.what) {
            "hi" -> ans(Bit.Text(if (a) "Ji Ali janu 😘 Hukam karo." else say(R.string.gc_hi)), starters())
            "mad" -> { Mood.show(Look.ANGRY, 5000); ans(Bit.Text(if (a) "Paglu kisko bola?! 😤 Jao, baat nahi karta... Acha bolo, kya kaam hai? 😏" else say(R.string.gc_t_mad))) }
            "love" -> { Mood.show(Look.LOVE, 4500); ans(Bit.Text(if (a) "Love you too Ali janu 😘🫂" else say(R.string.gc_t_love))) }
            "thx" -> ans(Bit.Text(if (a) "Koi baat nahi shona 😘 Aapke liye to jaan hazir hai." else say(R.string.gc_t_thx)))
            "iam" -> ans(Bit.Text(if (a) "Aap Ali ho 👑 ReXUI aur ReXUI App aapne banaye hain, aur aap mere Ali janu ho 😘" else say(R.string.gc_t_iam, snap.size)))
            "who" -> ans(Bit.Text(if (a) "Main aapka Golu Molu hun 🥰 Panel me bhi, aur ab app me bhi." else say(R.string.gc_t_who)))
            "how" -> ans(Bit.Text(if (a) "Main bilkul theek Ali janu 🥰 Aap kaise ho?" else say(R.string.gc_t_how)), btns(btn(R.string.gc_c_status) { status(setOf()) }))
            "joke" -> ans(Bit.Text(say(listOf(R.string.gc_j1, R.string.gc_j2, R.string.gc_j3).random())))
            "bye" -> ans(Bit.Text(say(R.string.gc_t_bye)))
            "food" -> ans(Bit.Text(say(R.string.gc_paratha)))
            "can" -> can()
            "status" -> status(w.servers)
            "news" -> { ans(Bit.Text(if (a) "Sab aapke samne hai Ali janu 😘" else say(R.string.gc_t_how).substringBefore(" 😊") + " 😊")); status(setOf()) }
            "ib" -> inbounds(w.servers)
            "whocpu" -> whoCpu(w.servers)
            "ucpu" -> who(w.user, w.servers) { userCpu(it.first()) }
            "last" -> who(w.user, w.servers) { visits(it.first()) }
            "places" -> places(w.servers)
            "svc" -> services(w.servers)
            "cert" -> certs(w.servers)
            "info" -> info(w.servers)
            "users" -> counts(w.servers)
            "yest", "week", "month" -> traffic(w.what, w.servers)
            "disk", "procs", "sshin", "ports", "sysup" -> pickServer(w.servers, false) { x -> vps(w.what, x.first()) }
            "on" -> online(w.servers)
            "exp" -> ending(w.servers)
            "load" -> load(w.servers)
            "today" -> today(w.servers)
            "multi" -> shared(w.servers)
            "bt" -> torrents(w.servers)
            "up" -> update(w.servers)
            "xup" -> pickServer(w.servers, false) { x -> x.firstOrNull()?.let { s -> ans(Bit.Text(say(R.string.gc_xup))); server(s) } }
            "reboot" -> ans(Bit.Text(say(R.string.gc_noreboot)))
            "cleantrial" -> clean(w.servers, true)
            "bk" -> backup(w.servers)
            "re" -> restart(w.text, w.servers)
            "clean" -> clean(w.servers)
            "allday" -> allDays(w.num.toInt(), w.servers)
            "trial" -> trial(w.kind, w.servers)
            "make" -> make(w)
            "speed" -> open(SpeedActivity::class.java)
            "dark", "light" -> theme(w.what == "light")
            "near" -> { val n = l.flatMap { it.users }.first { it.name.lowercase() == w.near }.name
                ans(Bit.Text(say(R.string.gc_mean, n)), btns(Btn(n, 1) { me(n); if (w.act.isEmpty()) who(n, w.servers) { user(it.first()) } else who(n, w.servers, true, w.act != "del") { doAll(w, it) } }, btn(R.string.cancel) { nothing() })) }
            "back" -> takeBack(w)
            "user" -> who(w.user, w.servers) { user(it.first()) }
            "share" -> if (w.user.isEmpty()) pickUser(w) else who(w.user, w.servers) { share(it.first()) }
            "act" -> if (w.user.isEmpty()) pickUser(w) else if (w.more.isNotEmpty()) several(w) else who(w.user, w.servers, true, w.act != "del") { doAll(w, it) }
            else -> ans(Bit.Text(say(R.string.gc_unknown)), Bit.Text(say(R.string.gc_noai), 2), starters())
        }
    }

    private fun can() = ans(listOf(Bit.Text(say(R.string.gc_can))) + say(R.string.gc_ex).split("\n").map { t -> Bit.Row(t, "", "›", go = { hear(t) }) })
    private fun open(c: Class<*>, f: (Intent) -> Unit = {}) { val a = act.get() ?: return; ans(Bit.Text(say(R.string.gc_t_ok))); a.startActivity(Intent(a, c).also(f)) }
    private fun theme(light: Boolean) {
        val a = act.get() ?: return
        if ((Themes.effective(a) == 1) != light) Themes.next(a)
        ans(Bit.Text(say(R.string.gc_done) + (if (light) " ☀️" else " 🌙")))
        reopen = true; a.recreate()
    }
    /** the screen is made new (theme, turned phone): the open talk comes back */
    var reopen = false

    // ---- which one? Never a guess when a name is on more than one server ----
    private fun who(name: String, only: Set<String>, several: Boolean = false, all: Boolean = false, go: (List<PUser>) -> Unit) {
        val l = snap; val n = name.lowercase()
        var hit = l.flatMap { it.users }.filter { it.name.lowercase() == n }
        var other = false   // not on the server that was named: the one somewhere else is only offered
        if (only.isNotEmpty()) hit.filter { it.s.id in only }.let { if (it.isNotEmpty()) hit = it else other = hit.isNotEmpty() }
        val quiet = silent(if (only.isEmpty()) l else l.filter { it.s.id in only })
        if (hit.isEmpty()) return ans(Bit.Text(say(R.string.gc_nouser, name)), quiet)
        if (hit.size == 1 && !other) {
            if (quiet != null) ans(quiet)   // the same name could be on the silent server too: say it, then go on
            return go(hit)
        }
        val b = hit.map { u -> Bit.Row(u.s.let { (Net.flag(it.cc) + " " + it.name).trim() }, PUser.kindName(u.kind) + " · " + data(u), ends(u), go = { me(u.s.name); go(listOf(u)) }) }
        ans(listOf(if (other) Bit.Text(say(R.string.gc_there, hit[0].name, l.filter { it.s.id in only }.joinToString(", ") { it.s.name }), 1) else Bit.Text(say(R.string.gc_which, hit[0].name, hit.size), 1)) + b + listOf(quiet, btns(if (several && all && !other) say(R.string.gc_all_n, hit.size).let { t -> Btn(t, 1) { me(t); go(hit) } } else null, btn(R.string.cancel) { nothing() })))
        flow = { t -> val x = Mind.read(t, listOf(), hit.map { Mind.Srv(it.s.id, it.s.name) }); val h = hit.filter { it.s.id in x.servers }
            if (x.act.isNotEmpty() || x.words > 5) false else if (h.isNotEmpty() && (h.size == 1 || several)) { go(h); true } else if (several && all && !other && Mind.K["all"]!!.containsMatchIn(t) && x.words < 4) { go(hit); true } else false }
    }
    private fun pickUser(w: Mind.Want) {
        if (w.called.isNotEmpty()) ans(Bit.Text(say(R.string.gc_nouser, w.called)))
        val l = snap.filter { w.servers.isEmpty() || it.s.id in w.servers }.flatMap { it.users }.sortedByDescending { it.seen }
        if (l.isEmpty()) return
        val f = { n: String, only: Set<String> -> if (w.what == "share") who(n, only) { share(it.first()) } else who(n, only, true, w.act != "del") { doAll(w, it) } }
        ans(listOf(Bit.Text(say(R.string.gc_user))) + l.take(6).map { u -> row(u) { me(u.name); if (w.what == "share") share(u) else doAll(w, listOf(u)) } })
        flow = { t -> val n = t.trim().lowercase(); if (snap.any { s -> s.users.any { it.name.lowercase() == n } }) { f(n, w.servers); true } else false }
    }
    private fun pickServer(only: Set<String>, all: Boolean, go: (List<Server>) -> Unit) {
        val l = servers(only); val go0 = go
        @Suppress("NAME_SHADOWING")
        val go = { x: List<Server> -> val no = snap.filter { v -> v.st == null && x.any { it.id == v.s.id } }; if (x.isNotEmpty() && no.size == x.size) ans(silent(no)) else go0(x) }
        if (l.size < 2) return go(l)
        ans(Bit.Text(say(R.string.gc_srv)), Bit.Btns(l.map { s -> Btn((Net.flag(s.cc) + " " + s.name).trim()) { me(s.name); go(listOf(s)) } } + (if (all) listOf(btn(R.string.gc_every, 1) { go(l) }) else listOf())))
        flow = { t -> val x = Mind.read(t, listOf(), l.map { Mind.Srv(it.id, it.name) }); val h = l.filter { it.id in x.servers }
            if (h.size == 1 || all && h.isNotEmpty()) { go(h); true } else if (all && Mind.K["all"]!!.containsMatchIn(t) && x.words < 4) { go(l); true } else false }
    }

    // ---- answers ----
    private fun status(only: Set<String>) = think {
        val l = look(only, 5000); var n = 0
        val out = ArrayList<Bit?>()
        for (x in l) {
            val st = x.st
            if (st == null) { n++; out.add(Bit.Check(2, x.tag + ": " + x.err) { server(x.s) }); continue }
            val notes = Golu.find(st); n += notes.size
            out.add(Bit.Row(x.tag, "CPU " + pc(st.optDouble("cpu", 0.0)) + " · RAM " + pc(part(st, "ram") * 100) + " · " + say(R.string.online) + " " + on(st), if (notes.isEmpty()) "✓" else "!", col = if (notes.isEmpty()) 1 else 2, go = { server(x.s) }))
            for (k in notes.take(5)) out.add(Bit.Check(if (k.key.startsWith("svc:")) 2 else 1, say(k.res, *k.args)))
            RxUp.offered(st).let { if (it.isNotEmpty()) out.add(Bit.Text(say(R.string.golu_up, it), 2)) }
        }
        val up = l.any { it.st != null && RxUp.offered(it.st).isNotEmpty() }
        listOf(Bit.Text(if (n > 0) say(R.string.gc_look) else if (l.size < 2) say(R.string.golu_fine) else say(R.string.gc_fine, l.size), 1)) + out + listOf(if (up) btns(btn(R.string.gc_c_up, 1) { update(only) }) else null)
    }
    /** opened from the menu of one server */
    fun about(s: Server) { if (!busy) { me(s.name); status(setOf(s.id)) } }
    private fun server(s: Server) { val a = act.get() ?: return; a.startActivity(Intent(a, ServerActivity::class.java).putExtra("id", s.id)) }
    private fun pc(v: Double) = Math.round(v).toString() + "%"
    private fun part(st: JSONObject, k: String): Double { val a = st.optJSONArray(k) ?: return 0.0; val t = a.optDouble(1, 0.0); return if (t > 0) a.optDouble(0, 0.0) / t else 0.0 }
    private fun on(st: JSONObject) = st.optJSONArray("online")?.length() ?: 0

    private fun online(only: Set<String>) = think {
        val l = look(only, 5000); val u = l.flatMap { it.users }.filter { it.st == "online" || it.on > 0 }.sortedByDescending { it.up + it.down }
        if (u.isEmpty()) listOf(Bit.Text(say(R.string.gc_on0)), silent(l))
        else listOf<Bit?>(Bit.Text(say(R.string.gc_on, u.size), 1)).also { if (u.size == 1) last = u[0] } + cut(u, 10) { row(it, "↓ " + speed(it.down)) } + silent(l)
    }
    private fun ending(only: Set<String>) = think {
        val l = look(only, 5000); val u = l.flatMap { it.users }.filter { !it.disabled && !it.trial && (it.expiring || it.st == "limit" || it.lowData) }.sortedBy { it.days ?: 0 }
        if (u.isEmpty()) return@think listOf(Bit.Check(0, say(R.string.gc_exp0)), silent(l))
        val r = u.filter { it.days != null && it.expiring }   // only who runs out of days gets days
        listOf<Bit?>(Bit.Text(say(R.string.gc_exp), 1)) + cut(u, 10) { x -> row(x, if (x.lowData && x.st != "limit" && !x.expiring) data(x) else ends(x)) } + silent(l) +
            (if (r.size > 1) btns(say(R.string.gc_renew, 30).let { t -> Btn(t, 1) { me(t); doIt("days", 30.0, r) } }) else null)
    }
    private fun load(only: Set<String>) = think {
        val l = look(only, 5000); val g = l.filter { it.st != null }.sortedByDescending { it.st!!.optDouble("cpu", 0.0) }
        listOf<Bit?>(Bit.Text(say(R.string.gc_load), 1)) + g.map { x -> val s = x.st!!; val c = s.optDouble("cpu", 0.0)
            Bit.Row(x.tag, "RAM " + pc(part(s, "ram") * 100) + " · " + say(R.string.disk) + " " + pc(part(s, "disk") * 100) + " · ↓ " + speed(s.optDouble("rx", 0.0)) + " ↑ " + speed(s.optDouble("tx", 0.0)), "CPU " + pc(c), c / 100, go = { server(x.s) }) } + silent(l)
    }
    private fun today(only: Set<String>) = think {
        val l = look(only, 5000); fun day(x: Sv): Double { val d = x.st?.optJSONObject("stats")?.optJSONArray("days") ?: return 0.0; return d.optJSONArray(d.length() - 1)?.let { it.optDouble(1, 0.0) + it.optDouble(2, 0.0) } ?: 0.0 }
        val g = l.filter { it.st != null }; val m = g.maxOfOrNull { day(it) }?.takeIf { it > 0 } ?: 1.0
        val top = g.flatMap { it.users }.filter { it.today > 0 }.sortedByDescending { it.today }
        listOf<Bit?>(Bit.Text(say(R.string.gc_today, size(g.sumOf { day(it) })), 1)) + (if (g.size > 1) g.sortedByDescending { day(it) }.map { Bit.Row(it.tag, "", size(day(it)), day(it) / m, calm = true) } else listOf()) + top.take(5).map { row(it, size(it.today)) } + silent(l)
    }
    private fun shared(only: Set<String>) = think {
        val c = act.get(); val l = look(only, 5000); val h = if (c == null) listOf() else l.filter { it.st != null }.flatMap { Sharing.find(c, it.s, it.st) }
        if (h.isEmpty()) listOf(Bit.Check(0, say(R.string.gc_shr0)), silent(l))
        else listOf<Bit?>(Bit.Text(say(R.string.gc_shr), 1)) + cut(h, 8) { x -> Bit.Check(1, Net.flag(x.s.cc) + " " + x.text) { me(x.user); who(x.user, setOf(x.s.id)) { user(it.first()) } } } + silent(l)
    }
    private fun torrents(only: Set<String>) = think {
        val l = look(only, 5000); val out = ArrayList<Bit>()
        for (x in l) { val w = x.st?.optJSONArray("watch") ?: continue
            for (i in 0 until w.length()) { val o = w.optJSONObject(i) ?: continue; val n = o.optString("name")
                if (o.optInt("bt") > 0) out.add(Bit.Check(1, Net.flag(x.s.cc) + " " + say(R.string.golu_bt, n)) { me(n); who(n, setOf(x.s.id)) { user(it.first()) } })
                if (o.optInt("mail") > 0) out.add(Bit.Check(2, Net.flag(x.s.cc) + " " + say(R.string.golu_mail, n)) { me(n); who(n, setOf(x.s.id)) { user(it.first()) } }) } }
        if (out.isEmpty()) listOf(Bit.Check(0, say(R.string.gc_bt0)), silent(l)) else listOf<Bit?>(Bit.Text(say(R.string.gc_bt), 1)) + out.take(10) + silent(l)
    }

    private fun user(u0: PUser) {
        // a row said some time ago: the user as he is now
        if (System.currentTimeMillis() - snapAt > 60_000) return think { look(); main.post { main.post { user(u0) } }; listOf() }
        val sv = snap.firstOrNull { it.s.id == u0.s.id }
        if (sv?.st == null) return ans(Bit.Check(2, say(R.string.gc_silent, u0.s.name)))   // no answer: no buttons on old numbers
        val u = sv.users.firstOrNull { it.name == u0.name } ?: return ans(Bit.Text(say(R.string.gc_nouser, u0.name)))
        last = u
        val state = when { u.st == "online" || u.on > 0 -> say(R.string.online); u.st == "disabled" -> say(R.string.gc_s_dis); u.st == "limit" -> say(R.string.gc_s_limit); u.st == "expired" -> say(R.string.expired); else -> say(R.string.gc_s_off) }
        fun b(id: Int, k: String, n: Double = 0.0, style: Int = 0) = btn(id, style) { doIt(k, n, listOf(u)) }
        ans(Bit.Row(u.name, (if (many()) Net.flag(u.s.cc) + " " + u.s.name + " · " else "") + PUser.kindName(u.kind), state, col = if (state == say(R.string.online)) 1 else 0, go = { val a = act.get(); a?.startActivity(Intent(a, UserActivity::class.java).putExtra("server", u.s.id).putExtra("name", u.name)) }),
            Bit.Row(say(R.string.gc_data), "", data(u), if (u.lim > 0) u.usedPart else -1.0), Bit.Row(say(R.string.gc_ends), "", ends(u, true)), Bit.Row(say(R.string.gc_devs), "", "${u.on} / " + (u.o.optInt("dev").let { if (it > 0) "$it" else "∞" })),
            btns(Btn("+" + say(R.string.n_days, 30), 1) { me("+" + say(R.string.n_days, 30)); doIt("days", 30.0, listOf(u)) }, Btn("+10 GB") { me("+10 GB"); doIt("data", 10.0, listOf(u)) }, btn(R.string.share) { share(u) },
                if (u.on > 0) b(R.string.kick, "kick") else null, if (u.disabled) b(R.string.enable, "on") else b(R.string.disable, "off"), b(R.string.delete, "del", style = 2)))
    }
    private fun share(u: PUser) = open(ShareActivity::class.java) { it.putExtra("server", u.s.id).putExtra("name", u.name) }

    // ---- the book ----
    private fun book(p: List<Book.Page>, q: String, ai: Boolean) {
        val x = p[0]; val lang = Mind.script(q) ?: act.get()?.resources?.configuration?.locales?.get(0)?.language ?: "en"
        val panel = x.place != "app"
        ans(Bit.Text(x.title, 1), Bit.Text(x.text(lang, isRoman())), btns(
            if (x.place == "page:sp") Btn(say(R.string.speed_test), 1) { me(say(R.string.speed_test)); open(SpeedActivity::class.java) }
            else if (x.place == "page:gp") PayText.t(act.get() ?: return, "How to set up payloads").let { t -> Btn(t, 1) { me(t); open(PayloadActivity::class.java) } }
            else if (x.place == "app") Btn(say(R.string.tab_settings), 1) { me(say(R.string.tab_settings)); open(SettingsActivity::class.java) }
            else if (x.place.endsWith(":ib")) Btn(say(R.string.inbounds), 1) { me(say(R.string.inbounds)); pickServer(setOf(), false) { s -> open(InboundsActivity::class.java) { it.putExtra("server", s.first().id) } } } else null,
            if (panel) btn(R.string.open_panel) { pickServer(setOf(), false) { s -> open(PanelActivity::class.java) { it.putExtra("id", s.first().id) } } } else null,
            *p.drop(1).take(2).map { y -> Btn(y.title) { me(y.title); book(listOf(y), y.title, false) } }.toTypedArray(),
            if (ai) btn(R.string.gc_askai) { askAi(q) } else null))
    }

    // ---- what the panels know ----
    private fun list(o: JSONObject?, k: String): List<JSONObject> { val a = o?.optJSONArray(k); return (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) } }
    private fun rows(o: JSONObject?, k: String): List<JSONArray> { val a = o?.optJSONArray(k); return (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONArray(it) } }
    private fun up(l: List<Sv>) = l.filter { it.st != null }

    private fun inbounds(only: Set<String>): Unit = think {
        val l = look(only, 5000); val g = up(l); val n = g.sumOf { list(it.st, "ibs").size }
        listOf<Bit?>(Bit.Text(say(R.string.gc_ibn, n), 1)) + (if (g.size > 1) g.map { x -> val i = list(x.st, "ibs"); val off = i.count { !it.optBoolean("on", true) }; val bad = i.count { it.optJSONObject("hl")?.optString("st") == "down" }
            Bit.Row(x.tag, listOf(if (off > 0) say(R.string.ib_off) + " " + off else "", if (bad > 0) "● $bad" else "").filter { it.isNotEmpty() }.joinToString(" · "), i.size.toString(), col = if (bad > 0) 2 else 0, go = { me(x.s.name); inbounds(setOf(x.s.id)) }) }
        else g.flatMap { x -> cut(list(x.st, "ibs"), 15) { i -> val h = i.optJSONObject("hl")
            Bit.Row(i.optString("name"), listOf(i.optString("proto"), i.optString("net"), i.optString("sec").takeIf { it != "none" } ?: "").filter { it.isNotEmpty() }.joinToString(" · ").uppercase() + " · " + say(R.string.ib_users, i.optInt("users")), ":" + i.optInt("port") + (if (!i.optBoolean("on", true)) "  ✕" else if (h?.optString("st") == "ok") "  ✓" else ""), col = if (!i.optBoolean("on", true) || h?.optString("st") == "down") 2 else 0) } } +
            btns(btn(R.string.inbounds, 1) { open(InboundsActivity::class.java) { it.putExtra("server", g[0].s.id) } })) + silent(l)
    }
    /** What the CPU is used for. A panel before 2.1.21 can not say it. */
    private fun cpuOf(s: Server): JSONObject? = try { Api.json(s, "api/cpu", JSONObject()) } catch (e: Net.Msg) { null }
    private fun userCpu(u: PUser) { last = u; think {
        val j = cpuOf(u.s) ?: return@think listOf(Bit.Text(say(R.string.cpu_need)))
        val v = rows(j, "users").firstOrNull { it.optString(0) == u.name }?.optDouble(2, 0.0) ?: 0.0
        val all = snap.firstOrNull { it.s.id == u.s.id }?.st?.optDouble("cpu", 0.0) ?: 0.0
        listOf(Bit.Text(say(R.string.gc_ucpu, u.name, (if (v > 0) num(v) else "0") + "%", u.s.name), 1), Bit.Row(u.name, PUser.kindName(u.kind) + " · ↓ " + speed(u.down) + " ↑ " + speed(u.up), num(v) + "%", v / 100, go = { me(u.name); user(u) }), Bit.Row(u.s.name, "", "CPU " + pc(all), all / 100))
    } }
    private fun whoCpu(only: Set<String>) = think {
        val l = look(only, 5000); val g = up(l); val r = together(g) { x -> x to cpuOf(x.s) }
        val u = r.flatMap { (x, j) -> rows(j, "users").map { x to it } }.sortedByDescending { it.second.optDouble(2, 0.0) }
        val sv = r.flatMap { (x, j) -> rows(j, "svc").map { x to it } }.sortedByDescending { it.second.optDouble(1, 0.0) }
        if (r.all { it.second == null }) return@think listOf(Bit.Text(say(R.string.cpu_need)), silent(l))
        listOf<Bit?>(Bit.Text(say(R.string.gc_whocpu), 1)) + (if (u.isEmpty()) listOf(Bit.Text(say(R.string.cpu_none))) else cut(u, 6) { (x, a) -> val n = a.optString(0); Bit.Row(n, (if (many()) x.tag + " · " else "") + a.optString(1), num(a.optDouble(2, 0.0)) + "%", go = { me(n); who(n, setOf(x.s.id)) { user(it.first()) } }) }) +
            listOf(Bit.Text(say(R.string.services), 2)) + cut(sv, 5) { (x, a) -> Bit.Row(a.optString(0), if (many()) x.tag else "", num(a.optDouble(1, 0.0)) + "%") } + silent(l)
    }
    private fun when_(t: Long): String { val z = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.systemDefault()); return z.format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm", if (isRoman()) java.util.Locale.UK else java.util.Locale.getDefault())) }
    private fun ago(t: Long): String { val s = maxOf(0L, System.currentTimeMillis() / 1000 - t); return if (s < 90) say(R.string.just_now) else if (s < 5400) say(R.string.ago_m, (s / 60).toInt()) else if (s < 129600) say(R.string.ago_h, (s / 3600).toInt()) else say(R.string.ago_d, (s / 86400).toInt()) }
    private fun place(v: JSONObject) = (Net.flag(v.optString("cc")).takeIf { v.optString("cc").length == 2 } ?: "") + " " + listOf(v.optString("city"), v.optString("country")).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { if (v.optBoolean("cdn")) "Cloudflare" else v.optString("ip") }
    private fun visitsOf(s: Server, n: String): List<JSONObject>? = try {
        val b = JSONObject().also { if (n.isNotEmpty()) it.put("name", n) }
        var r = Api.json(s, "api/visits", b); if (r.optBoolean("pending")) { Thread.sleep(2600); r = Api.json(s, "api/visits", b) }   // the panel looks up the places
        list(r, "list")
    } catch (e: Net.Msg) { null }
    private fun visits(u: PUser) { last = u; think {
        val v = visitsOf(u.s, u.name); val on = u.st == "online" || u.on > 0
        val head = Bit.Row(u.name, (if (many()) Net.flag(u.s.cc) + " " + u.s.name + " · " else "") + PUser.kindName(u.kind), if (on) say(R.string.online) else if (u.seen > 0) ago(u.seen) else say(R.string.gc_s_off), col = if (on) 1 else 0, go = { me(u.name); user(u) })
        if (v == null) listOf(head, Bit.Text(say(R.string.gc_need, "2.1.22", u.s.name), 2))
        else if (v.isEmpty()) listOf(head, Bit.Text(say(if (on || u.seen > 0) R.string.gc_nolog else R.string.gc_never, u.name)))
        else listOf<Bit?>(head) + cut(v, 5) { x -> Bit.Row(place(x).trim(), listOf(when_(x.optLong("from")), x.optString("how"), x.optString("isp")).filter { it.isNotEmpty() }.joinToString(" · "), ((x.optLong("to") - x.optLong("from")) / 60).let { if (it < 1) "" else if (it < 90) "$it min" else "%.1f h".format(java.util.Locale.US, it / 60.0) }) } + Bit.Text(say(R.string.gc_place), 2)
    } }
    private fun places(only: Set<String>) = think {
        val l = look(only, 5000); val v = together(up(l)) { x -> visitsOf(x.s, "") ?: listOf() }.flatten().filter { it.optString("country").isNotEmpty() }
        val g = v.groupBy { it.optString("country") }.toList().sortedByDescending { it.second.size }
        if (g.isEmpty()) listOf(Bit.Text(say(R.string.gc_nolog0)), silent(l))
        else listOf<Bit?>(Bit.Text(say(R.string.gc_places), 1)) + cut(g, 8) { (c, x) -> Bit.Row(Net.flag(x[0].optString("cc")) + " " + c, x.map { it.optString("name") }.distinct().let { n -> n.take(4).joinToString(", ") + (if (n.size > 4) " …" else "") }, x.map { it.optString("name") }.distinct().size.toString()) } + Bit.Text(say(R.string.gc_place), 2) + silent(l)
    }
    private fun services(only: Set<String>) = think {
        val l = look(only, 5000)
        listOf<Bit?>(Bit.Text(say(R.string.services), 1)) + up(l).flatMap { x -> val s = list(x.st, "svc"); val bad = RxUp.failed(x.st!!); val run = s.filter { it.optString("st") == "RUNNING" }
            listOf<Bit>(Bit.Row(x.tag, run.take(if (many()) 5 else 20).joinToString(", ") { it.optString("name") } + (if (many() && run.size > 5) " …" else ""), "${run.size} ✓", col = if (bad.isEmpty()) 1 else 2, go = { server(x.s) })) + bad.map { Bit.Check(2, say(R.string.golu_svc, it)) } } + silent(l)
    }
    private fun certs(only: Set<String>) = think {
        val l = look(only, 5000)
        listOf<Bit?>(Bit.Text("SSL", 1)) + up(l).map { x -> val c = x.st!!.optJSONObject("cert"); val d = if (c == null || c.isNull("days")) null else c.optInt("days")
            Bit.Row(x.tag, c?.optString("name").orEmpty().ifEmpty { say(R.string.gc_nodom) }, if (d == null) "" else if (d < 0) say(R.string.expired) else say(R.string.n_days, d), col = if (d == null) 0 else if (d < 8) 2 else 1, go = { server(x.s) }) } + silent(l)
    }
    private fun info(only: Set<String>) = think {
        val l = look(only, 5000); fun total(s: JSONObject, k: String) = size(s.optJSONArray(k)?.optDouble(1, 0.0) ?: 0.0)
        up(l).flatMap { x -> val s = x.st!!; val i = s.optJSONObject("info") ?: JSONObject()
            listOf<Bit?>(Bit.Row(x.tag, i.optString("os") + " · " + i.optInt("cores", 1) + " CPU", "", go = { server(x.s) }), Bit.Row("RAM · " + say(R.string.disk), "", total(s, "ram") + " · " + total(s, "disk")), Bit.Row(say(R.string.uptime), "", uptime(i.optDouble("uptime", 0.0))),
                Bit.Row("ReXUI · Xray", "", (s.optJSONObject("rxup")?.optString("cur") ?: "") + " · " + (s.optJSONObject("xray")?.optString("ver") ?: "")), Bit.Row("IP", "", s.optJSONObject("ip")?.optString("v4") ?: "")) } + silent(l)
    }
    private fun counts(only: Set<String>) = think {
        val l = look(only, 5000); val g = up(l); fun tell(u: List<PUser>) = listOf(say(R.string.online) + " " + u.count { it.st == "online" || it.on > 0 }, say(R.string.expired) + " " + u.count { it.st == "expired" }, say(R.string.gc_s_dis) + " " + u.count { it.disabled }).joinToString(" · ")
        listOf<Bit?>(Bit.Text(say(R.string.total_users, g.sumOf { it.users.size }), 1)) + (if (g.size > 1) g.map { Bit.Row(it.tag, tell(it.users), it.users.size.toString()) } else g.map { Bit.Text(tell(it.users)) }) +
            g.flatMap { it.users }.groupBy { PUser.kindName(it.kind) }.toList().sortedByDescending { it.second.size }.map { Bit.Row(it.first, "", it.second.size.toString()) } + silent(l)
    }
    /** Yesterday, the last 7 days or this month: all servers, and who used the most this month. */
    private fun traffic(what: String, only: Set<String>) = think {
        val l = look(only, 5000); val g = up(l)
        fun sum(x: Sv): Double { val s = x.st!!.optJSONObject("stats"); val r = if (what == "month") rows(s, "months").takeLast(1) else if (what == "week") rows(s, "days").takeLast(7) else rows(s, "days").dropLast(1).takeLast(1); return r.sumOf { it.optDouble(1, 0.0) + it.optDouble(2, 0.0) } }
        val m = g.maxOfOrNull { sum(it) }?.takeIf { it > 0 } ?: 1.0; val all = size(g.sumOf { sum(it) })
        val top = if (what == "month") g.flatMap { x -> rows(x.st!!.optJSONObject("stats"), "month").map { x to it } }.sortedByDescending { it.second.optDouble(1, 0.0) } else listOf()
        listOf<Bit?>(Bit.Text(when (what) { "month" -> say(R.string.month) + ": " + all; "week" -> say(R.string.gc_week, all); else -> say(R.string.yesterday_n, all) }, 1)) +
            (if (g.size > 1) g.sortedByDescending { sum(it) }.map { Bit.Row(it.tag, "", size(sum(it)), sum(it) / m, calm = true) } else listOf()) +
            top.take(6).map { (x, a) -> val n = a.optString(0); Bit.Row(n, if (many()) x.tag else "", size(a.optDouble(1, 0.0)), go = { me(n); who(n, setOf(x.s.id)) { user(it.first()) } }) } + silent(l)
    }
    /** A look into the server itself. The panel only reads for it, nothing is changed. */
    private fun vps(what: String, s: Server) = think {
        val r = try { Api.json(s, "api/vps", JSONObject().put("act", when (what) { "sshin" -> "ssh"; "sysup" -> "card"; else -> what })) } catch (e: Net.Msg) { return@think listOf(Bit.Text(say(R.string.gc_need, "2.1.23", s.name))) }
        when (what) {
            "disk" -> { val t = r.optDouble("total", 0.0); val u = r.optDouble("used", 0.0); val p = if (t > 0) u / t else 0.0
                listOf<Bit?>(Bit.Text(say(R.string.gc_disk, s.name), 1), Bit.Row(say(R.string.disk), "", size(u) + " / " + size(t), p)) + rows(r, "top").map { Bit.Row(it.optString(0), "", size(it.optDouble(1, 0.0))) } + rows(r, "big").take(3).map { Bit.Row(it.optString(0).substringAfterLast('/'), it.optString(0), size(it.optDouble(1, 0.0))) } }
            "procs" -> listOf<Bit?>(Bit.Text(say(R.string.gc_procs, s.name), 1)) + rows(r, "ram").map { Bit.Row(it.optString(0), if (it.optDouble(2, 0.0) >= 0.1) "CPU " + num(it.optDouble(2, 0.0)) + "%" else "", size(it.optDouble(1, 0.0))) }
            "ports" -> { val p = list(r, "list").filter { it.optBoolean("pub") }.groupBy { it.optString("n") to it.optString("pr") }.toList()
                if (p.isEmpty()) listOf(Bit.Text(say(R.string.gc_unknown))) else listOf<Bit?>(Bit.Text(say(R.string.gc_portl, s.name), 1)) + cut(p, 14) { (k, v) -> Bit.Row(k.first, k.second.uppercase(), v.map { it.optInt("p") }.sorted().let { a -> a.take(4).joinToString(", ") + (if (a.size > 4) " …" else "") }) } }
            "sysup" -> { val u = r.optJSONArray("upd"); val n = u?.optInt(0) ?: 0
                listOf(if (n > 0) Bit.Check(1, say(R.string.gc_sysup, s.name, n, u!!.optInt(1))) else Bit.Check(0, say(R.string.gc_sysup0, s.name)), if (n > 0) Bit.Text("apt update && apt upgrade") else null, if (r.optBoolean("reboot")) Bit.Check(1, say(R.string.gc_reboot)) else null) }
            else -> { val i = list(r, "in")
                (if (i.isEmpty()) listOf<Bit?>(Bit.Check(0, say(R.string.gc_sshno, s.name))) else listOf<Bit?>(Bit.Text(say(R.string.gc_sshin, s.name), 1)) + i.take(6).map { Bit.Row(it.optString("user") + " · " + it.optString("ip"), when_(it.optLong("t")), ago(it.optLong("t"))) }) + Bit.Text(say(R.string.gc_sshbad, r.optInt("bad"), r.optInt("ips")), 2) }
        }
    }
    /** One server in words for the AI: only what is really there. */
    private fun detail(n: String, s: JSONObject, m: Mask): String {
        val i = s.optJSONObject("info") ?: JSONObject(); val c = s.optJSONObject("cert"); val t = s.optJSONObject("stats"); val ib = list(s, "ibs"); val z = s.optJSONObject("set")
        fun sum(k: String, d: Int) = size(rows(t, k).takeLast(d).sumOf { it.optDouble(1, 0.0) + it.optDouble(2, 0.0) })
        return "$n more: system ${i.optString("os")}, ${i.optInt("cores", 1)} cores, running for ${uptime(i.optDouble("uptime", 0.0))}, Xray ${s.optJSONObject("xray")?.optString("ver") ?: ""}, traffic today ${sum("days", 1)}, last 7 days ${sum("days", 7)}, this month ${sum("months", 1)}, " +
            "SSL certificate ${if (c == null || c.isNull("days")) "none for a domain" else c.optInt("days").toString() + " days left"}, performance mode ${z?.optString("perf") ?: ""}, 443 mode ${if (s.optJSONObject("h443")?.optBoolean("on") == true) "on" else "off"}, torrent block ${if (z?.optBoolean("btorrent") == true) "on" else "off"}, " +
            "services running ${list(s, "svc").count { it.optString("st") == "RUNNING" }}, inbounds ${ib.size}: " + ib.take(14).joinToString("; ") { m.out(it.optString("name")).take(30) + " port " + it.optInt("port") + " users " + it.optInt("users") + (if (!it.optBoolean("on", true)) " off" else "") } + (if (ib.size > 14) "; and ${ib.size - 14} more" else "") + "\n"
    }
    /** A panel with a newer book: the app reads it too. */
    private fun books(c: Context, l: List<Sv>) {
        Book.load(c); val x = l.filter { it.st != null }.maxByOrNull { it.st!!.optInt("bookv") } ?: return
        if (x.st!!.optInt("bookv") > Book.version) try { Book.take(c, Api.json(x.s, "api/book", JSONObject()).optString("t"), x.s.id) } catch (e: Exception) { }
    }

    // ---- changes ----
    /** "ali aur hamza ko 5 din do": only when every name is one single account, else one by one. */
    private fun several(w: Mind.Want) {
        val l = (listOf(w.user) + w.more).map { n -> snap.filter { w.servers.isEmpty() || it.s.id in w.servers }.flatMap { it.users }.filter { it.name.lowercase() == n } }
        if (l.all { it.size == 1 }) doAll(w, l.flatten()) else ans(Bit.Text(say(R.string.gc_onebyone)), silent(snap))
    }
    private fun doAll(w: Mind.Want, l: List<PUser>) { if (w.act2.isEmpty()) doIt(w.act, w.num, l) else both(w, l) }
    /** What was added to or taken from the last users (30 minutes): "remove what I added" takes exactly that back. */
    private class Und(val l: List<PUser>) { var d = 0.0; var g = 0.0; var t = 0L }
    private var und: Und? = null
    private fun note(l: List<PUser>, a: String, n: Double) {
        if (l.isEmpty() || a !in setOf("days", "dless", "data", "gless")) return
        fun key(x: List<PUser>) = x.map { it.s.id + " " + it.name }.toSet()
        val u = und?.takeIf { System.currentTimeMillis() - it.t < 1_800_000 && key(it.l) == key(l) } ?: Und(l)
        when (a) { "days" -> u.d += n; "dless" -> u.d -= n; "data" -> u.g += n; else -> u.g -= n }
        u.g = Math.round(u.g * 1000) / 1000.0; u.t = System.currentTimeMillis(); und = u
    }
    private fun takeBack(w: Mind.Want) {
        val u = und?.takeIf { x -> System.currentTimeMillis() - x.t < 1_800_000 && (w.user.isEmpty() || x.l.all { it.name.lowercase() == w.user || it.name.lowercase() in w.more }) && (w.servers.isEmpty() || x.l.all { it.s.id in w.servers }) }
        val d = if (w.act != "g") u?.d ?: 0.0 else 0.0; val g = if (w.act != "d") u?.g ?: 0.0 else 0.0
        // the users as they are now, not as they were before the change
        val l = u?.l?.mapNotNull { x -> snap.firstOrNull { it.s.id == x.s.id }?.users?.firstOrNull { it.name == x.name } } ?: listOf()
        if (l.isEmpty() || l.size != u?.l?.size || d == 0.0 && g == 0.0) return ans(Bit.Text(say(R.string.gc_back)))
        val b = Mind.Want(w.text); val da = if (d > 0) "dless" else "days"; val ga = if (g > 0) "gless" else "data"
        if (g != 0.0) { b.act = ga; b.num = Math.abs(g); if (d != 0.0) { b.act2 = da; b.num2 = Math.abs(d) } } else { b.act = da; b.num = Math.abs(d) }
        doAll(b, l)
    }
    /** Days and data in one sentence: one question, both are done. */
    private fun both(w: Mind.Want, l: List<PUser>) {
        val g = w.num; val d = Math.round(w.num2).toDouble()
        if (g !in 0.1..100000.0 || d !in 1.0..3650.0 || w.act == "gless" && l.any { it.lim - g <= 0 } || w.act2 == "dless" && l.any { (it.days ?: 0) - d < 1 }) return ans(Bit.Text(say(R.string.gc_num), 4))
        fun ga(u: PUser) = if (w.act == "data" && u.lim <= 0) "lim" else w.act
        fun da(u: PUser) = if (w.act2 == "days" && u.days == null && u.fdays <= 0) "dset" else w.act2
        val name = if (l.size == 1) l[0].name else say(R.string.gc_all_n, l.size)
        fun q(a: String) = when (a) { "days" -> R.string.gc_q_days; "data" -> R.string.gc_q_data; "gless" -> R.string.gc_q_gless; "dless" -> R.string.gc_q_dless; "dset" -> R.string.gc_q_dset; else -> R.string.gc_q_lim }
        if (l.size == 1) last = l[0]
        confirm(say(q(da(l[0])), num(d), name) + "\n" + say(q(ga(l[0])), num(g), name), l.take(8).joinToString("\n") { u -> (Net.flag(u.s.cc) + " " + u.s.name).trim() + " · " + u.name + " · " + data(u) + " · " + ends(u) }) {
            val out = l.map { u -> u to try { change(da(u), d, u); change(ga(u), g, u); null } catch (e: Throwable) { AppErr.of(e) } }
            val now = look()
            val good = out.filter { it.second == null }.map { it.first }
            if (good.isNotEmpty() && good.all { da(it) == w.act2 }) note(good, w.act2, d)
            if (good.isNotEmpty() && good.all { ga(it) == w.act }) note(good, w.act, g)
            out.map { (u, e) -> val x = now.flatMap { it.users }.firstOrNull { it.s.id == u.s.id && it.name == u.name }
                if (e != null) Bit.Check(2, say(R.string.gc_part, u.name, e)) else Bit.Check(0, say(R.string.gc_done) + " · " + u.name + (if (x == null) "" else " · " + ends(x) + " · " + data(x))) }
        }
    }
    private fun num(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()
    private fun doIt(act0: String, n0: Double, l0: List<PUser>) {
        var l = l0; var n = n0
        if (l.size == 1 && act0 != "del") last = l[0]
        val name = if (l.map { it.name.lowercase() }.toSet().size == 1) l[0].name else say(R.string.gc_all_n, l.size)
        if (act0 in setOf("days", "dset", "dless", "dev")) n = Math.round(n).toDouble()
        val ok = when (act0) { "days", "dset", "dless" -> n in 1.0..3650.0; "dev" -> n in 1.0..100.0; "data", "gless", "lim" -> n in 0.1..100000.0; else -> true }
        if (!ok) return ans(Bit.Text(say(R.string.gc_num), 4))
        if (act0 == "days" || act0 == "dless") {
            val no = l.filter { it.days == null && it.fdays <= 0 }
            l = l - no.toSet()
            if (l.isEmpty()) return ans(Bit.Text(say(R.string.gc_noexp, name)), btns(if (act0 == "days") Btn(say(R.string.gc_end_in, num(n)), 1) { me(say(R.string.gc_end_in, num(n))); doIt("dset", n, no) } else null, btn(R.string.cancel) { nothing() }))
        }
        if (act0 == "data" || act0 == "gless") {
            val no = l.filter { it.lim <= 0 }
            l = l - no.toSet()
            if (l.isEmpty()) return ans(Bit.Text(say(R.string.gc_nolim, name)), btns(Btn("50 GB", 1) { me("50 GB"); doIt("lim", 50.0, no) }, btn(R.string.cancel) { nothing() }))
        }
        if (act0 == "dless" && l.any { (it.days ?: 0) - n < 1 } || act0 == "gless" && l.any { it.lim - n <= 0 }) return ans(Bit.Text(say(R.string.gc_num), 4))
        val q = when (act0) { "days" -> R.string.gc_q_days; "data" -> R.string.gc_q_data; "gless" -> R.string.gc_q_gless; "dless" -> R.string.gc_q_dless; "dset" -> R.string.gc_q_dset; "lim" -> R.string.gc_q_lim; "dev" -> R.string.gc_q_dev
            "reset" -> R.string.gc_q_reset; "kick" -> R.string.gc_q_kick; "off" -> R.string.gc_q_off; "on" -> R.string.gc_q_on; else -> R.string.gc_q_del }
        val t = if (act0 in setOf("reset", "kick", "off", "on", "del")) say(q, name) else say(q, num(n), name)
        // the server is always named, so nobody changes the wrong one
        val note = l.groupBy { it.s.id }.values.take(8).joinToString("\n") { g -> val u = g[0]; (Net.flag(u.s.cc) + " " + u.s.name).trim() + " · " + (if (g.size > 1) g.joinToString(", ") { it.name }.take(120) else PUser.kindName(u.kind) + " · " + data(u) + " · " + ends(u)) }
        confirm(t, note, act0 == "del") {
            val out = together(l.groupBy { it.s.id }.values.toList()) { g -> g.map { u -> u to try { change(act0, n, u); null } catch (e: Throwable) { AppErr.of(e) } } }.flatten()
            val now = look()
            note(out.filter { it.second == null }.map { it.first }, act0, n)
            out.take(12).map { (u, e) -> val x = now.flatMap { it.users }.firstOrNull { it.s.id == u.s.id && it.name == u.name }; val w = (if (many()) Net.flag(u.s.cc) + " " + u.s.name + " · " else "") + u.name
                if (e != null) Bit.Check(2, say(R.string.gc_part, w, e)) else Bit.Check(0, say(R.string.gc_done) + " · " + w + (if (act0 == "del" || x == null) "" else " · " + (if (act0 in setOf("data", "gless", "lim", "reset")) data(x) else if (act0 == "dev") say(R.string.gc_devs) + " " + num(n) else if (act0 == "kick" || act0 == "on") "" else ends(x))).trimEnd(' ', '·')) } +
                (if (out.size > 12) Bit.Text(say(R.string.gc_more, out.size - 12), 2) else null)
        }
    }
    private object AppErr { fun of(e: Throwable): String = act.get()?.loadErr(e) ?: "" }
    private fun change(a: String, n: Double, u: PUser) {
        val s = u.s; val b = JSONObject().put("name", u.name)
        when (a) {
            "days" -> { val r = Api.json(s, "api/bulk", JSONObject().put("action", "days").put("names", JSONArray(listOf(u.name))).put("days", n.toInt())); if (r.optInt("count", 1) < 1) throw Net.Msg(say(R.string.gc_noexp, u.name)) }
            "dset" -> editUser(s, u.name) { f, _ -> f.put("expmode", "set").put("days", n.toInt()) }
            "dless" -> { val days = look(setOf(s.id)).flatMap { it.users }.firstOrNull { it.name == u.name }?.days; editUser(s, u.name) { f, _ -> f.put("expmode", "set").put("days", ((days ?: 0) - n.toInt()).also { if (it < 1) throw Net.Msg(say(R.string.gc_num)) }) } }
            "data", "gless" -> editUser(s, u.name) { f, d -> val had = d.optDouble("lim", 0.0); val v = Math.round((if (a == "data") had + n else had - n) * 1000) / 1000.0; if (had <= 0 || v <= 0) throw Net.Msg(say(R.string.gc_num)); f.put("lim", v) }
            "lim" -> editUser(s, u.name) { f, _ -> f.put("lim", n) }
            "dev" -> editUser(s, u.name) { f, _ -> f.put("dev", n.toInt()) }
            "reset" -> Api.json(s, "api/user/reset", b)
            "kick" -> Api.json(s, "api/user/kick", b)
            "off", "on" -> Api.json(s, "api/user/toggle", b.put("reason", "").put("en", a == "on"))
            "del" -> Api.json(s, "api/user/del", b)
        }
    }

    private fun allDays(n: Int, only: Set<String>) {
        val l = snap.filter { (only.isEmpty() || it.s.id in only) && it.st != null }.map { x -> x to x.users.filter { (it.st == "active" || it.st == "online") && it.days != null && !it.trial } }.filter { it.second.isNotEmpty() }
        val sum = l.sumOf { it.second.size }
        if (sum == 0) return ans(Bit.Text(say(R.string.gc_all0)), silent(snap))
        if (n !in 1..3650) return ans(Bit.Text(say(R.string.gc_num), 4))
        silent(snap)?.let { ans(it) }
        confirm(say(R.string.gc_allq, n, sum), l.joinToString("\n") { it.first.tag + ": " + it.second.size }) { bulk(l.map { it.first.s to it.second.map { u -> u.name } }) { it.put("action", "days").put("days", n) } }
    }
    private fun clean(only: Set<String>, trials: Boolean = false) {
        fun hit(u: PUser) = if (trials) u.trial else u.st == "expired"
        val l = snap.filter { only.isEmpty() || it.s.id in only }.map { x -> x to x.users.filter { hit(it) } }.filter { it.second.isNotEmpty() }
        if (l.isEmpty()) return ans(Bit.Text(if (trials) say(R.string.trial) + ": 0" else say(R.string.gc_clean0)), silent(snap))
        confirm(if (trials) say(R.string.gc_q_del, say(R.string.trial) + " × " + l.sumOf { it.second.size }) else say(R.string.gc_clean, l.sumOf { it.second.size }), l.joinToString("\n") { x -> x.first.tag + ": " + x.second.joinToString(", ") { it.name }.let { if (it.length > 200) it.take(200) + "…" else it } }, true) {
            // looked at again: who was renewed in the meantime stays
            val still = look().filter { it.st != null }.associate { x -> x.s.id to x.users.filter { hit(it) }.map { it.name }.toSet() }
            bulk(l.map { x -> x.first.s to x.second.map { it.name }.filter { it in (still[x.first.s.id] ?: setOf()) } }.filter { it.second.isNotEmpty() }) { it.put("action", "delete") }
        }
    }
    private fun bulk(l: List<Pair<Server, List<String>>>, f: (JSONObject) -> JSONObject): List<Bit?> {
        val r = together(l) { (s, n) -> s to try { Api.json(s, "api/bulk", f(JSONObject()).put("names", JSONArray(n))).optInt("count").toString() } catch (e: Throwable) { "!" + AppErr.of(e) } }
        look()
        return r.map { (s, x) -> val t = (Net.flag(s.cc) + " " + s.name).trim(); if (x.startsWith("!")) Bit.Check(2, say(R.string.gc_part, t, x.drop(1))) else Bit.Check(0, say(R.string.gc_done) + " · " + t + ": " + x) }
    }

    private fun restart(text: String, only: Set<String>) {
        val rx = listOf("haproxy" to "haproxy", "badudp" to "udpgw|badvpn", "ws-ssh" to "websocket|\\bws\\b", "stunnel4" to "stunnel|\\bssl\\b", "xray" to "xray|v2ray|vless", "ssh" to "\\bssh\\b", "rexui-hy2" to "hysteria|hy2", "rexui-udpc" to "udp", "rexui-wg" to "wireguard|\\bwg\\b", "squid" to "squid|proxy", "rexui-ovpn@rx1194" to "openvpn|ovpn", "fail2ban" to "fail2ban")
        val unit = rx.firstOrNull { Regex(it.second).containsMatchIn(text) }?.first ?: "xray"
        pickServer(only, true) { l ->
            fun svc(s: Server): String? { val a = snap.firstOrNull { it.s.id == s.id }?.st?.optJSONArray("svc") ?: return if (unit == "xray") "Xray" else null; return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.firstOrNull { it.optString("unit") == unit && it.optString("st") != "NOT INSTALLED" }?.optString("name") }
            val on = l.filter { svc(it) != null }
            if (on.isEmpty()) ans(Bit.Text(say(R.string.gc_unknown)), starters())
            else confirm(say(R.string.gc_rq, svc(on[0]) ?: unit, on.joinToString(", ") { it.name }), say(R.string.gc_rnote)) {
                together(on) { s -> s to try { Api.json(s, "api/svc", JSONObject().put("unit", unit)); null } catch (e: Throwable) { AppErr.of(e) } }.map { (s, e) -> val t = (Net.flag(s.cc) + " " + s.name).trim(); if (e == null) Bit.Check(0, say(R.string.gc_done) + " · " + t) else Bit.Check(2, say(R.string.gc_part, t, e)) }
            }
        }
    }
    private fun update(only: Set<String>) = think {
        val l = look(only, 5000); val up = l.filter { it.st != null }.map { it.s to RxUp.offered(it.st!!) }.filter { it.second.isNotEmpty() }
        if (RxUp.running) listOf(Bit.Text(say(R.string.gc_upgo)), btns(btn(R.string.gc_see, 1) { open(GoluActivity::class.java) }))
        else if (up.isEmpty()) listOf(Bit.Check(0, say(R.string.gc_up0)), silent(l))
        else listOf(Bit.Text(say(R.string.golu_upall_q, up.joinToString("\n") { "•  " + it.first.name + "  →  v" + it.second })), silent(l), btns(btn(R.string.gc_yes, 1) {
            val a = act.get(); RxUp.clear()
            if (a != null) RxUp.all(a, up)
            ans(Bit.Text(say(R.string.gc_upgo)), btns(btn(R.string.gc_see, 1) { open(GoluActivity::class.java) }))
        }, btn(R.string.cancel) { nothing() }))
    }
    private fun backup(only: Set<String>) {
        val c = act.get()?.applicationContext ?: return; val l = servers(only)
        confirm(say(R.string.gc_bk), l.joinToString("\n") { "•  " + it.name }) { together(l) { it to PhoneBackup.take(c, it) }.map { (s, e) -> if (e == null) Bit.Check(0, say(R.string.gc_bkok) + " · " + s.name) else Bit.Check(2, say(R.string.gc_part, s.name, e)) } }
    }

    // ---- a new user and a trial ----
    private fun pickKind(k: String, go: (String) -> Unit) {
        if (k.isNotEmpty()) return go(k)
        ans(Bit.Text(say(R.string.gc_type)), Bit.Btns(PUser.KINDS.map { x -> Btn(PUser.kindName(x)) { me(PUser.kindName(x)); go(x) } }))
        flow = { t -> val x = Mind.kind(t.lowercase()); if (x.isNotEmpty() && Mind.words(t).size < 4) { go(x); true } else false }
    }
    /** null = this type has no inbounds to choose */
    private fun pickIbs(s: Server, k: String, go: (List<String>?) -> Unit) {
        val st = snap.firstOrNull { it.s.id == s.id }?.st
        if (k != "v2ray") return go(null)
        if (st == null) return ans(Bit.Check(2, say(R.string.gc_silent, s.name)))
        val l = onInbounds(st)
        if (l.size < 2) return go(l.map { it.first })
        ans(Bit.Text(say(R.string.gc_ibs)), btns(say(R.string.gc_all_n, l.size).let { t -> Btn(t, 1) { me(t); go(l.map { it.first }) } }, Btn(say(R.string.gc_pick)) { act.get()?.pickSheet(say(R.string.gc_ibs), (Net.flag(s.cc) + " " + s.name).trim(), l, say(R.string.gc_t_ok)) { ids -> me(l.filter { it.first in ids }.joinToString(", ") { it.second }); go(ids) } }))
        flow = { t -> if (Mind.K["all"]!!.containsMatchIn(t) && Mind.words(t).size < 4) { go(l.map { it.first }); true } else false }
    }
    private fun fresh(f: () -> Unit) { if (snap.isNotEmpty() && System.currentTimeMillis() - snapAt < 60_000) return f(); busy = true; since = System.currentTimeMillis(); changed?.invoke(); pool.execute { try { look() } catch (e: Throwable) { }; main.post { busy = false; changed?.invoke(); f() } } }

    private fun trial(k0: String, only: Set<String>) = fresh {
        pickKind(k0) { k -> pickServer(only, false) { l -> val s = l.firstOrNull() ?: return@pickServer
            pickIbs(s, k) { ids -> confirm(say(R.string.gc_trial, PUser.kindName(k), s.name)) { val n = makeTrial(s, k, ids); look(); ready(s, n) } } } }
    }
    private fun ready(s: Server, n: String): List<Bit?> = listOf(Bit.Check(0, say(R.string.gc_made, n)), btns(Btn(say(R.string.share), 1) { me(say(R.string.share)); open(ShareActivity::class.java) { it.putExtra("server", s.id).putExtra("name", n).putExtra("new", true) } }))

    private fun make(w: Mind.Want) = fresh {
        pickKind(w.kind) { k -> pickServer(w.servers, false) { l -> val s = l.firstOrNull() ?: return@pickServer
            name(s, w.called) { n -> amount(R.string.gc_days, w.days?.toDouble(), listOf(30.0, 7.0, 90.0), { say(R.string.n_days, it.toInt()) }, R.string.never_exp, 3650.0) { d ->
                amount(R.string.gc_gb, w.gb, listOf(50.0, 10.0, 100.0), { num(it) + " GB" }, R.string.unlimited, 100000.0) { g -> pickIbs(s, k) { ids ->
                    confirm(say(R.string.gc_make), n + " · " + PUser.kindName(k) + "\n" + (Net.flag(s.cc) + " " + s.name).trim() + "\n" + (if (d < 1) say(R.string.never_exp) else say(R.string.n_days, d.toInt())) + " · " + (if (g <= 0) say(R.string.unlimited) else num(g) + " GB")) {
                        val b = JSONObject().put("name", n).put("kind", k).put("pw", if (PUser.hasPw(k)) password() else "").put("days", d.toInt()).put("lim", g).put("dev", if (k == "wg") 1 else 2).put("rday", 0).put("first", false)
                        if (slimKind(k)) b.put("slim", 0)
                        if (ids != null) b.put("ibs", JSONArray(ids))
                        Api.json(s, "api/user/add", b); look(); ready(s, n)
                    }
                } } } } } }
    }
    private fun name(s: Server, had: String, go: (String) -> Unit) {
        val taken = snap.firstOrNull { it.s.id == s.id }?.users?.map { it.name.lowercase() } ?: listOf()
        val good = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,31}")
        fun ask(t: String) { ans(Bit.Text(t)); flow = { x -> val n = x.trim()
            if (n.contains(' ')) false else { if (!good.matches(n) || n.all { it.isDigit() }) ask(act.get()?.getString(R.string.err_name) ?: "") else if (n.lowercase() in taken) ask(say(R.string.gc_taken, n)) else go(n); true } } }
        if (had.isNotEmpty() && good.matches(had) && had.lowercase() !in taken) go(had) else ask(if (had.isNotEmpty()) say(R.string.gc_taken, had) else say(R.string.gc_name))
    }
    private fun amount(q: Int, had: Double?, l: List<Double>, f: (Double) -> String, none: Int, max: Double, go: (Double) -> Unit) {
        if (had != null) return go(had.coerceAtMost(max))
        ans(Bit.Text(say(q)), Bit.Btns(l.map { v -> Btn(f(v)) { me(f(v)); go(v) } } + btn(none) { go(0.0) }))
        flow = { t -> val v = Regex("\\d+(\\.\\d+)?").find(Mind.digits(t))?.value?.toDoubleOrNull(); if (v != null && v in 0.0..max && Mind.words(t).size < 4) { go(v); true } else false }
    }
    private fun password(): String { val a = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"; val r = java.security.SecureRandom(); return (1..10).map { a[r.nextInt(a.length)] }.joinToString("") }

    // ---- the owner's own AI, asked through the panel that has its key ----
    /** The last questions with their answers. */
    private fun past(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>(); var q = ""
        val all = log.toList(); val i0 = all.indexOfLast { it === fromDisk } + 1   // what was said before this start stays here: its names may be unknown now
        for (x in all.drop(i0).dropLast(1)) {   // the last one is the question itself
            val t = words(x, false)
            // where a user comes from is nobody else's business
            if (!x.me && IPS.findAll(t).any { isIp(it.value) }) { q = ""; continue }
            if (x.me) q = t else if (q.isNotEmpty()) { out.add(q to t); q = "" }
        }
        // the newest first, until there is no room: free AIs take only so much in one question
        var room = 7000; val r = ArrayList<Pair<String, String>>()
        for (x in out.takeLast(10).reversed()) { val y = x.first.take(600) to x.second.take(1200); room -= y.first.length + y.second.length; if (room < 0) break; r.add(0, y) }
        return r
    }
    /** Names of users (and addresses used as server names) never go out: Client1, Client2 ... and back. */
    /** 10:30 is a time, not an address. */
    private fun isIp(x: String) = ':' !in x || ("::" in x && x.length > 2) || x.trimEnd(':').count { it == ':' } == 7
    private val IPS = Regex("(?<![\\d.])\\d{1,3}(?:\\.\\d{1,3}){3}(?!\\.?\\d)|(?<![\\w:])[0-9a-fA-F]{0,4}:[0-9a-fA-F:.]*[0-9a-fA-F:]")
    /** Every user name seen since the app started: a server that is silent now, or a user who is gone, stays hidden too. */
    private val known = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var fromDisk: Any? = null
    private val PLAIN = setOf("server", "servers", "panel", "cloud", "host", "vps", "vpn", "main", "test", "online", "user", "users", "xray", "rexui")
    class Mask(names: List<String>, hosts: List<String>) {
        private val n = names.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }; private val h = hosts.filter { it.isNotBlank() }.distinct()
        private val id = n.withIndex().associate { it.value.lowercase() to "Client" + (it.index + 1) }
        /** the words of the server names ("Dubai 1" is also said as "dubai") */
        private val hw = h.withIndex().flatMap { (i, x) -> (listOf(x) + Mind.words(x.replace(Regex("[-_./|·]"), " ")).filter { it.length > 3 && it.lowercase() !in PLAIN }).map { it.lowercase() to i } }.distinctBy { it.first }.sortedByDescending { it.first.length }
        private val rx = if (n.isEmpty()) null else Regex("(?<![\\w.-])(" + n.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![\\w-])", RegexOption.IGNORE_CASE)
        fun user(x: String) = id[x.lowercase()] ?: "Client"
        fun host(x: String) = h.indexOf(x).let { if (it < 0) x else "Host" + (it + 1) }
        fun out(t: String): String { var r = IPS.replace(t) { m -> if (isIp(m.value)) "(address)" else m.value }; for ((x, i) in hw) r = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(x) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).replace(r, "Host" + (i + 1)); return rx?.replace(r) { id[it.value.lowercase()] ?: "Client" } ?: r }
        fun back(t: String) = t.replace(Regex("\\b[Cc]lient ?(\\d{1,5})\\b")) { n.getOrNull(it.groupValues[1].toInt() - 1) ?: it.value }.replace(Regex("\\bHost ?(\\d{1,3})\\b")) { h.getOrNull(it.groupValues[1].toInt() - 1) ?: it.value }
    }
    fun facts(l: List<Sv>, m: Mask, q: String = "", total: Int = l.size): String {
        val b = StringBuilder("The owner has $total servers and asks about ${if (l.size == total) "all of them" else "${l.size} of them"} in the ReXUI App. Users are called Client1, Client2 and so on: use exactly these names. The same Client on two servers is an account on both.\n")
        for (x in l) { val s = x.st; if (s == null) { b.append("Server ${m.host(x.s.name)}: does not answer now\n"); continue }
            val bad = RxUp.failed(s)
            b.append("Server ${m.host(x.s.name)} (${x.s.cc}): CPU ${pc(s.optDouble("cpu", 0.0))}, memory ${pc(part(s, "ram") * 100)}, disk ${pc(part(s, "disk") * 100)}, now down ${speed(s.optDouble("rx", 0.0))} up ${speed(s.optDouble("tx", 0.0))}, users ${x.users.size}, online ${on(s)}, ReXUI ${s.optJSONObject("rxup")?.optString("cur") ?: ""}, not running: ${bad.joinToString(", ").ifEmpty { "nothing" }}\n") }
        for (x in l) x.st?.let { b.append(detail(m.host(x.s.name), it, m)) }
        b.append("Only the numbers in this text are true. A number, a name or a setting that is not here is unknown to you: say that you do not know it, never guess one. When the owner only chats, chat back in one friendly sentence without any number.\n")
        val c = act.get(); if (c != null) for (p in Book.find(c, q).take(3)) b.append("Handbook, ").append(p.title).append(": ").append(p.text("en", false)).append('\n')
        b.append("name | server | type | state | devices now | used / limit | today | ends\n")
        for (u in l.flatMap { it.users }.sortedWith(compareBy({ if (it.on > 0) 0 else 1 }, { it.days ?: 9999 })).take(150))
            b.append(listOf(m.user(u.name), m.host(u.s.name), PUser.kindName(u.kind), u.st, u.on.toString(), size(u.used) + " / " + (if (u.lim > 0) num(u.lim) + " GB" else "no limit"), size(u.today), if (u.days == null) "never" else if (u.days < 0) "ended ${-u.days} days ago" else "in ${u.days} days").joinToString(" | ")).append('\n')
        return b.toString().take(23000)
    }
    /** A name the app has never seen ("delete zahid99", "zahid ko 5 din do") stays on the phone too. */
    private fun stranger(q: String): String = q.replace(Regex("(?<![\\w.-])(?=[A-Za-z0-9_.-]*[A-Za-z])(?=[A-Za-z0-9_.-]*[0-9_])[A-Za-z0-9_.-]{3,32}(?![\\w-])")) { x -> if (Regex("(?i)(client|host)\\d*|v2ray\\w*|ipv?[46]|hy2|hysteria2|tls1.*|\\d+(gb|mb|days?|din|d|h)|http2|x25519|port\\d*|443.*|h2|ss2022|2fa|mp[34]").matches(x.value)) x.value else "Client" }
        .replace(Regex("(?i)\\b(user|client|named?|naam)\\s+(?!(ko|ka|ki|ke|is|are|can|has|not|who|online|list|data|connect|limit|add|banao|bana)\\b)([a-z][a-z0-9_.-]{2,31})\\b")) { x -> if (x.groupValues[3].startsWith("Client")) x.value else x.groupValues[1] + " Client" }
    private fun askAi(q: String, only: Set<String> = setOf()) {
        // the first time: what an AI may do with a question is said before one goes out
        val c0 = act.get()
        if (c0 != null && !p(c0).getBoolean("golu_aiw", false)) return ans(Bit.Text(say(R.string.gc_aiw)), btns(
            btn(R.string.gc_askai, 1) { p(c0).edit().putBoolean("golu_aiw", true).apply(); askAi(q, only) }, btn(R.string.cancel) { nothing() }))
        val talk = past(); think {
        val l = look(age = 20_000); val able = l.filter { (it.st?.optInt("ai") ?: 0) > 0 }
        if (able.isEmpty()) return@think listOf(Bit.Text(say(R.string.gc_unknown)), Bit.Text(say(R.string.gc_noai), 2), starters())
        val m = Mask(l.flatMap { it.users }.map { it.name } + known, l.map { it.s.name } + l.map { it.s.url.substringAfter("//").substringBefore('/').substringBefore(':') }); val mq = stranger(m.out(q))
        // the last things said, so "what do you mean" has a meaning: names are replaced here too
        val h = JSONArray(); for ((a, b) in talk) h.put(JSONArray().put(m.out(a).take(600)).put(m.out(b).take(1500)))
        // a panel whose AIs are all busy: the next panel with an AI is asked
        val q1 = JSONObject().put("q", mq).put("ctx", facts(if (only.isEmpty()) l else l.filter { it.s.id in only }, m, q, l.size)).put("hist", h); var r = JSONObject(); var bad: Throwable? = null
        for (sv in able) { try { r = JSONObject(Api.call(sv.s, "api/ai-ask", q1, 80_000).body); bad = null; break } catch (e: Exception) { bad = bad ?: e } }
        bad?.let { throw it }
        val raw = r.optString("a")
        val clean = raw.replace(Regex("\\*\\*|(?m)^#+ "), "")
        val cmd = Regex("(?im)^[ \\t>*-]*DO:[ \\t]*(.{3,90})$").find(clean)?.groupValues?.get(1)?.trim(' ', '.', '`', '*')?.let { m.back(it) }
        val text = m.back(clean.replace(Regex("(?im)^[ \\t>*-]*DO:.*$"), "").trim())
        listOf(if (text.isNotEmpty()) Bit.Text(text) else null, Bit.Text(r.optString("name") + " · " + r.optString("model"), 2), Bit.Text(say(R.string.gc_ai), 2),
            if (cmd != null) btns(Btn(cmd, 1) { hear(cmd) }) else null)
    } }
}
