package com.rexui.app

import android.app.Activity
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

fun Activity.restartXray(s: Server) {
    Toast.makeText(this, R.string.working, Toast.LENGTH_SHORT).show()
    Thread {
        val err = try { Api.json(s, "api/svc", org.json.JSONObject().put("unit", "xray")); null } catch (e: Net.Msg) { e.message } catch (e: Throwable) { getString(R.string.offline) }
        runOnUiThread { if (!isFinishing) Toast.makeText(this, err ?: getString(R.string.xray_restarted), Toast.LENGTH_LONG).show() }
    }.start()
}

/** The panel's Speedtest by Ookla, with live progress. */
fun Activity.ooklaTest(s: Server) {
    val d = AlertDialog.Builder(this).setTitle("Speedtest by Ookla · " + Net.flag(s.cc) + " " + s.name)
        .setMessage(R.string.speed_running).setPositiveButton(android.R.string.ok, null).create()
    d.show()
    Thread {
        var msg: String
        try {
            try { Api.json(s, "api/st-run", org.json.JSONObject()) } catch (e: Net.Msg) { if (e.message?.contains("already") != true) throw e }
            msg = getString(R.string.offline)
            for (i in 0 until 150) {
                Thread.sleep(1500)
                val now = Api.json(s, "api/st-status", org.json.JSONObject()).optJSONObject("now") ?: continue
                if (now.optInt("run") == 1) {
                    val lv = now.optDouble("live", 0.0)
                    val p = when (now.optString("phase")) {
                        "ping" -> getString(R.string.ping) + ": " + lv.toInt() + " ms"
                        "download" -> "↓ " + String.format(java.util.Locale.US, "%.0f Mbps", lv)
                        "upload" -> "↑ " + String.format(java.util.Locale.US, "%.0f Mbps", lv)
                        else -> getString(R.string.speed_running)
                    } + now.optString("sname").let { if (it.isNotEmpty()) "\n$it" else "" }
                    runOnUiThread { if (!isFinishing && !isDestroyed && d.isShowing) d.setMessage(p) }
                    continue
                }
                val r = now.optJSONObject("res")
                msg = if (r == null) now.optString("err").ifEmpty { getString(R.string.offline) } else
                    "↓ " + String.format(java.util.Locale.US, "%.1f Mbps", r.optDouble("down", 0.0)) +
                    "\n↑ " + String.format(java.util.Locale.US, "%.1f Mbps", r.optDouble("up", 0.0)) +
                    (if (!r.isNull("ping")) "\n" + getString(R.string.ping) + ": " + String.format(java.util.Locale.US, "%.1f", r.optDouble("ping")) + " ms" else "") +
                    listOf(r.optString("sname"), r.optString("sloc")).filter { it.isNotEmpty() }.joinToString(", ").let { if (it.isNotEmpty()) "\n$it" else "" }
                break
            }
        } catch (e: Net.Msg) { msg = e.message ?: "" } catch (e: Throwable) { msg = getString(R.string.offline) }
        runOnUiThread { if (!isFinishing && !isDestroyed && d.isShowing) d.setMessage(msg) }
    }.start()
}



/** Some panel actions are logged only as "Inbound", with nothing else: not worth a line. */
fun blankLog(t: String) = t.trim().ifEmpty { "Inbound" } == "Inbound"

/** Why a request failed, in the user's words. */
fun android.content.Context.loadErr(e: Throwable): String = when (e) {
    is Api.TwoFa -> getString(R.string.open_once)
    is Net.Msg -> if (e.message == "login") getString(R.string.login_bad) else e.message ?: getString(R.string.offline)
    is Net.PinError -> getString(R.string.cert_changed)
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
    sheet("⛔  " + getString(R.string.ban_ip) + " · " + ip, getString(R.string.ban_note, user), opts.map { (h, t) ->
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
fun android.content.Context.roundBtn(ic: String, col: Int, go: () -> Unit): android.widget.TextView {
    val k = label(ic, 14f, col, true)
    k.gravity = android.view.Gravity.CENTER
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
