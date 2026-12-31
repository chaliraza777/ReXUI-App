package com.rexui.app

import android.app.Activity
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

fun Activity.restartXray(s: Server) {
    Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
    Thread {
        val err = try { Api.json(s, "api/svc", org.json.JSONObject().put("unit", "xray")); null } catch (e: Throwable) { loadErr(e) }
        runOnUiThread { if (!isFinishing) Toast.makeText(this, err ?: getString(R.string.xray_restarted), Toast.LENGTH_LONG).show() }
    }.start()
}

/** "Select all" and "Clear all" above a list of inbounds, with how many are picked. */
fun android.app.Activity.pickAll(ids: List<String>, picked: MutableSet<String>, redraw: () -> Unit): android.view.View {
    val r = FlowRow(this)
    r.setPadding(0, 0, 0, dp(6))
    r.addView(chip(getString(R.string.sel_all), false).also { it.setOnClickListener { picked.addAll(ids); redraw() } })
    r.addView(chip(getString(R.string.clr_all), false).also { it.setOnClickListener { picked.clear(); redraw() } })
    r.addView(label(ids.count { it in picked }.toString() + " / " + ids.size, 13f, C.muted).also { it.setPadding(dp(6), dp(9), dp(6), dp(9)) })
    return r
}

/** The inbounds of a panel that are switched on: id and name. */
fun onInbounds(st: org.json.JSONObject): List<Pair<String, String>> {
    val a = st.optJSONArray("ibs") ?: return listOf()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optBoolean("on", true) }.map { it.optString("id") to it.optString("name") }
}

/** Give a user exactly these inbounds, everything else stays. Panels before 2.1.21 make a trial with all of them. */
fun setInbounds(s: Server, name: String, ids: List<String>) {
    val d = steady { Api.json(s, "api/user/detail", org.json.JSONObject().put("name", name)) }
    if (d.optString("name") != name || !d.has("lim") || !d.has("dev")) throw java.io.IOException("answer")
    val now = d.optJSONArray("ibs")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }
    if (now == ids.toSet()) return
    Api.json(s, "api/user/edit", org.json.JSONObject().put("name", name).put("pw", "").put("expmode", "add").put("days", 0)
        .put("lim", d.optDouble("lim", 0.0)).put("dev", d.optInt("dev")).put("rday", d.optInt("rday"))
        .put("sni", d.optString("sni")).put("host", d.optString("host")).put("ibs", org.json.JSONArray(ids)))
}

/** Some panel actions are logged only as "Inbound", with nothing else: not worth a line. */
fun blankLog(t: String) = t.trim().ifEmpty { "Inbound" } == "Inbound"

/**
 * Add days and / or GB to a user, everything else stays as the panel has it now (asked just before, so two quick taps both count).
 * Unlimited data stays unlimited. An answer that is not about this user is an error: his limits must never turn into "unlimited".
 */
fun renew(s: Server, name: String, days: Int, addGb: Double) {
    val d = steady { Api.json(s, "api/user/detail", org.json.JSONObject().put("name", name)) }
    if (d.optString("name") != name || !d.has("lim") || !d.has("dev")) throw java.io.IOException("answer")
    Api.json(s, "api/user/edit", org.json.JSONObject().put("name", name).put("pw", "").put("expmode", "add").put("days", days)
        .put("lim", d.optDouble("lim", 0.0).let { if (it > 0) it + addGb else it }).put("dev", d.optInt("dev")).put("rday", d.optInt("rday"))
        .put("sni", d.optString("sni")).put("host", d.optString("host")))
}

/** Why a request failed, in the user's words. */
fun android.content.Context.loadErr(e: Throwable): String = when (e) {
    is Api.TwoFa -> getString(R.string.open_once)
    is Net.Msg -> if (e.message == "login") getString(R.string.login_bad) else e.message ?: getString(R.string.offline)
    is Net.PinError -> getString(R.string.cert_changed)
    is TrialLeft -> getString(R.string.trial_left, e.name)
    else -> getString(R.string.offline)
}

/** Error text from the panel; an older panel that does not know the action gets "update the panel". */
fun Activity.panelErr(e: Throwable, need: Int): String = when {
    e is Net.Msg && (e.message == "bad request" || e.message == "HTTP 404") -> getString(need)
    e is Net.Msg -> e.message ?: getString(R.string.offline)
    e is Api.TwoFa -> getString(R.string.open_once)
    else -> getString(R.string.offline)
}

/** Ban one IP from one user's account: 1 h, 24 h, 7 days or always. Other users on that IP are not touched. */
fun Activity.banSheet(s: Server, user: String, ip: String, done: () -> Unit) {
    val opts = listOf(1 to R.string.ban_1h, 24 to R.string.ban_24h, 168 to R.string.ban_7d, 0 to R.string.ban_always)
    sheet(getString(R.string.ban_ip) + " · " + ip, getString(R.string.ban_note, user), opts.map { (h, t) ->
        SheetItem(if (h == 0) "∞" else "⏱", getString(t), if (h == 0) C.red else C.amber) {
            Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
            Thread {
                val err = try { Api.json(s, "api/user/banip", org.json.JSONObject().put("name", user).put("ip", ip).put("hours", h)); null } catch (e: Throwable) { panelErr(e, R.string.need_217) }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    Toast.makeText(this, err ?: getString(R.string.banned_ok, ip, user), Toast.LENGTH_LONG).show()
                    if (err == null) done()
                }
            }.start()
        }
    })
}

/** Small round icon button (✕ kick, ⛔ ban, ...). */
fun android.content.Context.roundBtn(ic: String, col: Int, go: () -> Unit): android.view.View {
    val k = android.widget.FrameLayout(this)
    k.addView(sym(ic, 17, col), android.widget.FrameLayout.LayoutParams(-1, -1))
    k.contentDescription = ic
    k.background = press((col and 0x00FFFFFF) or 0x1F000000, dp(17).toFloat())
    k.setOnClickListener { go() }
    k.layoutParams = android.widget.LinearLayout.LayoutParams(dp(34), dp(34)).also { it.marginStart = dp(6) }
    return k
}

/** 17: copy the list of all users of a server (name, type, expiry, data) for accounting. */
fun Activity.copyUsers(s: Server) {
    Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
    Thread {
        val text: String? = try {
            val a = Api.json(s, "api/state").optJSONArray("users") ?: org.json.JSONArray()
            val us = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { PUser(s, it) }.sortedBy { it.name.lowercase() }
            val sb = StringBuilder()
            sb.append("ReXUI · ").append(s.name).append(" · ").append(java.time.LocalDate.now()).append('\n')
            us.forEachIndexed { i, u ->
                val exp = when { u.fdays > 0 -> getString(R.string.first_use, u.fdays); u.exp == "never" -> getString(R.string.never_exp); else -> u.exp }
                val data = gb(u.used) + (if (u.lim > 0) " / " + (if (u.lim == Math.floor(u.lim)) u.lim.toLong().toString() else u.lim.toString()) else " / ∞") + " GB"
                sb.append(i + 1).append(". ").append(u.name).append(" — ").append(PUser.kindName(u.kind)).append(" — ").append(exp).append(" — ").append(data)
                if (u.disabled) sb.append(" — ").append(getString(R.string.f_disabled))
                sb.append('\n')
            }
            sb.append(getString(R.string.total_users, us.size))
            sb.toString()
        } catch (e: Throwable) { null }
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (text == null) { Toast.makeText(this, R.string.offline, Toast.LENGTH_LONG).show(); return@runOnUiThread }
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("ReXUI users", text))
            buzz()
            Toast.makeText(this, R.string.users_copied, Toast.LENGTH_SHORT).show()
        }
    }.start()
}

/** The trial is there, but with the wrong inbounds, and it could not be taken away again. */
class TrialLeft(val name: String) : Exception()

/** A trial with exactly these inbounds (null = nothing to choose). Gives its name back. */
fun makeTrial(s: Server, kind: String, ids: List<String>?): String {
    val name = trialAsk(s, kind, ids)
    if (name.isEmpty()) throw java.io.IOException("answer")
    // the trial is there, but it may still have inbounds that were not picked: better none than the wrong one
    if (ids != null) try { steady { setInbounds(s, name, ids) } } catch (e: Throwable) {
        try { steady { Api.json(s, "api/user/del", org.json.JSONObject().put("name", name)) } } catch (x: Throwable) { throw TrialLeft(name) }
        throw e
    }
    return name
}

/** Ask for a trial. When the connection broke, look first if the panel made it already, so there are never two. */
private fun trialAsk(s: Server, kind: String, ids: List<String>?): String {
    var knows = false
    fun trials() = States.get(s).also { knows = it.optInt("trid") > 0 }.optJSONArray("users").let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a?.optJSONObject(it) }.filter { it.optBoolean("trial") && it.optString("kind") == kind }.map { it.optString("name") } }
    val rid = java.util.UUID.randomUUID().toString()   // the panel gives the same user for the same number (from 2.1.27 on)
    fun ask() = Api.json(s, "api/trial", org.json.JSONObject().put("kind", kind).put("rid", rid).also { if (ids != null) it.put("ibs", org.json.JSONArray(ids)) }).optString("name")
    val had = steady { trials() }.toSet()
    return try { ask() } catch (e: Net.PinError) { throw e } catch (e: java.io.IOException) {
        Thread.sleep(1500)
        if (knows) return steady { ask() }   // asked again with the same number: ours, never the trial of another admin
        // more than one is new: somebody else made one too, and nobody can say which is ours
        val new = steady { trials() }.filter { it !in had }
        if (new.size > 1) throw e
        new.firstOrNull() ?: if (e is java.net.SocketTimeoutException) throw e else ask()
    }
}

/** Change one thing of a user, everything else stays as the panel has it now. [f] gets the form and what the panel says about the user. */
fun editUser(s: Server, name: String, f: (org.json.JSONObject, org.json.JSONObject) -> Unit) {
    val d = steady { Api.json(s, "api/user/detail", org.json.JSONObject().put("name", name)) }
    // an answer that is not about this user must never turn his limits into "unlimited"
    if (d.optString("name") != name || !d.has("lim") || !d.has("dev")) throw java.io.IOException("answer")
    val b = org.json.JSONObject().put("name", name).put("pw", "").put("expmode", "add").put("days", 0)
        .put("lim", d.optDouble("lim", 0.0)).put("dev", d.optInt("dev")).put("rday", d.optInt("rday"))
        .put("sni", d.optString("sni")).put("host", d.optString("host"))
    f(b, d)
    Api.json(s, "api/user/edit", b)
}
