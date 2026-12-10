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


