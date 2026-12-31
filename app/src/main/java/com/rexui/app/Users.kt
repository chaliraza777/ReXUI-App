package com.rexui.app

import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One panel user, as the panel's user list gives it. */
class PUser(val s: Server, val o: JSONObject) {
    val name: String = o.optString("name")
    val kind: String = o.optString("kind", "both")
    val exp: String = o.optString("exp", "never")
    val fdays: Int = o.optInt("fdays")
    val lim: Double = o.optDouble("lim", 0.0).let { if (it.isNaN()) 0.0 else it }
    val used: Double = o.optDouble("used", 0.0).let { if (it.isNaN()) 0.0 else it }
    val on: Int = o.optInt("on")
    val st: String = o.optString("st")
    val up: Double = o.optJSONArray("spd")?.optDouble(0) ?: 0.0
    val down: Double = o.optJSONArray("spd")?.optDouble(1) ?: 0.0
    val trial: Boolean = o.optBoolean("trial")
    val expts: Double = o.optDouble("expts", 0.0).let { if (it.isNaN()) 0.0 else it }
    val today: Double = o.optDouble("today", 0.0).let { if (it.isNaN()) 0.0 else it }
    val seen: Long = o.optLong("seen", 0L)

    /** Days left, null = no end date. */
    val days: Int? = if (exp == "never" || fdays > 0) null else try {
        // the server decides when a day is over (its clock may be hours behind this phone)
        ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(exp)).toInt().let { if (it < 0 && st != "expired") 0 else it }
    } catch (e: Exception) { null }

    /** end as unix seconds (trial: exact time, else end of the exp day), null = never. */
    val endTs: Long? get() = when {
        expts > 0 -> expts.toLong()
        exp == "never" || fdays > 0 -> null
        else -> try { LocalDate.parse(exp).plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() } catch (e: Exception) { null }
    }

    val usedPart: Double get() = if (lim > 0) used / (lim * GIB) else 0.0
    val expiring: Boolean get() = (days != null && days <= 3) || st == "expired"
    val lowData: Boolean get() = lim > 0 && usedPart >= 0.9
    val disabled: Boolean get() = st == "disabled"

    companion object {
        /** Types offered when making a user (SSH + V2Ray is left out on purpose). */
        val KINDS = listOf("v2ray", "ssh", "ovpn", "hy2", "wg", "dns")
        fun kindName(k: String) = when (k) {
            "both" -> "SSH + V2Ray"
            "v2ray" -> "V2Ray"
            "ssh" -> "SSH"
            "ovpn" -> "OpenVPN"
            "hy2" -> "UDP Custom"
            "wg" -> "WireGuard"
            "dns" -> "DNS + V2Ray"
            else -> k
        }
        /** The short name on a small tag. */
        fun kindTag(k: String) = when (k) { "hy2" -> "UDP"; "dns" -> "DNS"; else -> kindName(k) }
        fun hasX(k: String) = k == "both" || k == "v2ray"
        fun hasPw(k: String) = k == "both" || k == "ssh" || k == "ovpn" || k == "hy2"
    }
}
