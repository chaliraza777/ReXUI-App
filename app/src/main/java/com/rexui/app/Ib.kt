package com.rexui.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * One inbound in the add / edit form, with the same rules as the panel's own form (which options fit together, what is sent).
 * The panel checks everything again when it is saved. [st] = the panel's api/state, [x] = the inbound to change or clone, null = a new one.
 */
class Ib(private val st: JSONObject, val x: JSONObject?, val clone: Boolean = false) {
    class Fb(var name: String = "", var alpn: String = "", var path: String = "", var dest: String = "", var xver: Int = 0)
    class Ext(var addr: String = "", var port: String = "", var remark: String = "")

    val ed = x != null && !clone
    private val o = x ?: JSONObject()
    private fun s(k: String, d: String = "") = if (o.has(k) && !o.isNull(k)) o.optString(k, d) else d
    private fun b(k: String, d: Boolean = false) = if (o.has(k) && !o.isNull(k)) o.optBoolean(k, d) else d
    private fun l(j: JSONObject, k: String) = j.optJSONArray(k).let { a -> (0 until (a?.length() ?: 0)).map { a!!.optString(it) } }

    private val set = st.optJSONObject("set") ?: JSONObject()
    private val h443 = st.optJSONObject("h443")?.optBoolean("on") == true
    private val others = (st.optJSONArray("ibs") ?: JSONArray()).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }
    /** ports in use: port -> by what (from api/inbound/ports) */
    var used = mapOf<Int, String>()

    var name = s("name"); var proto = s("proto", "vless"); var port = s("port"); var on = b("on", true); var excl = b("excl")
    var listen = s("listen"); var addr = s("addr"); var venc = s("venc")
    var ssm = s("ssm").ifEmpty { SSM[0] }; var udp = b("udp", true); var taddr = s("taddr"); var tport = s("tport").takeIf { it != "0" } ?: ""; var tnet = s("tnet").ifEmpty { "tcp,udp" }
    var net = s("net", "xhttp").let { if (it in NETS.map { n -> n.first } || it == "kcp") it else "xhttp" }
    var cdn = b("cdn"); var host = s("host"); val path = s("path"); var xmode = s("xmode").ifEmpty { "auto" }; var svc = s("svc"); var multi = b("multi", true)
    var obfs = b("obfs"); var obhost = s("obhost"); var obpath = s("obpath").ifEmpty { "/" }; var hb = s("hb").takeIf { it != "0" } ?: ""; var tfo = b("tfo")
    val hdrs = mutableListOf<Array<String>>().also { r -> o.optJSONArray("hdrs")?.let { a -> for (i in 0 until a.length()) a.optJSONArray(i)?.let { r.add(arrayOf(it.optString(0), it.optString(1))) } } }
    private val fr = o.optJSONObject("frag") ?: JSONObject()
    var frag = fr.optBoolean("on"); var fPackets = fr.optString("packets").ifEmpty { "tlshello" }; var fLengths = fr.optString("lengths").ifEmpty { "100-200" }; var fDelays = fr.optString("delays").ifEmpty { "10-20" }
    var sec = s("sec", "tls"); var minv = if (x == null) "1.2" else s("minv"); var maxv = if (x == null) "1.3" else s("maxv")
    var fp = s("fp").ifEmpty { "chrome" }; private var alpn = s("alpn"); var rsni = b("rsni")
    val ciphers = s("cs").split(":").filter { it.isNotEmpty() }.toMutableList()
    var cmode = s("cmode").ifEmpty { "panel" }; var cfile = s("cfile"); var kfile = s("kfile"); var ccrt = s("ccrt"); var ckey = ""
    val keySaved = o.optBoolean("ckey_set")
    private val pcs = if (x == null) "auto" else s("pcs")
    /** pinned certificate: auto, custom or off */
    var pin = if (pcs == "auto") "auto" else if (pcs.isEmpty()) "off" else "custom"; var pinv = if (pin == "custom") pcs else ""
    var ech = b("ech"); var echNew = false
    private var flow = s("flow"); private var flowSet = x != null
    var target = s("target")
    /** SNI of TLS (a name of this server) and of Reality (names of the target site, the first one goes in the links): kept apart, so going from one to the other leaves no wrong name */
    var sni = if (s("sec") == "reality") "" else s("sni")
    val names = (if (s("sec") == "reality") listOf(s("sni")) + l(o, "snix") else listOf()).filter { it.isNotEmpty() }.toMutableList()
    private var named = false
    val sids = l(o, "sids").toMutableList(); var spx = s("spx")
    private val lf = o.optJSONObject("lfb") ?: JSONObject()
    var lfb = lf.optBoolean("on"); var lfAfter = lf.optString("after").ifEmpty { "1024" }; var lfRate = lf.optString("rate").ifEmpty { "100" }
    private val w = o.optJSONObject("rw") ?: JSONObject()
    var watch = w.optBoolean("on"); val spares = l(w, "spares").toMutableList()
    private val sn = o.optJSONObject("sniff") ?: JSONObject()
    var sniff = sn.optBoolean("on"); var sniffRo = sn.optBoolean("ro"); val sniffs = l(sn, "dest").ifEmpty { listOf("http", "tls") }.toMutableList()
    val fbs = mutableListOf<Fb>().also { r -> o.optJSONArray("fbs")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { r.add(Fb(it.optString("name"), it.optString("alpn"), it.optString("path"), it.optString("dest"), it.optInt("xver"))) } } }
    val ext = mutableListOf<Ext>().also { r -> o.optJSONArray("ext")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { r.add(Ext(it.optString("addr"), it.optString("port"), it.optString("remark"))) } } }
    var extOn = ext.isNotEmpty()
    /** the port was picked by the app: it may pick another one */
    var auto = false

    init {
        if (x == null) { auto = true; port = freePort() }
        if (clone) { name = (name + " copy").take(40); auto = true; port = freePort() }
        if (x == null) fix()   // what is there already stays as it is, until something is changed
    }

    // ---- what fits together ----
    /** no transport and no TLS of its own */
    val plain get() = proto in listOf("shadowsocks", "mixed", "tunnel", "wireguard")
    val p443 get() = port == "80" || port == "443"
    val canReality get() = !cdn && net !in listOf("ws", "httpupgrade", "kcp") && (proto == "vless" || proto == "trojan")
    /** it was a Reality inbound and is TLS now: it works, but still on its own port and not on 443 */
    val wasReality get() = ed && s("sec") == "reality" && sec == "tls" && h443 && !cdn && !p443 && (proto == "vless" || proto == "trojan")
    val hasFlow get() = flow.isNotEmpty()
    fun to443() { port = "443"; auto = false; vision = false; alpn = "http/1.1"; minv = "1.2"; maxv = "1.3"; pin = "auto"; pinv = "" }
    val canFlow get() = proto == "vless" && net == "tcp" && !obfs && sec != "none" && !cdn
    val canFallback get() = (proto == "vless" || proto == "trojan") && net == "tcp" && sec != "reality" && venc.isEmpty()
    val canEnc get() = proto == "vless" && !(ed && s("b").isNotEmpty())
    var vision: Boolean
        get() = flow == "vision"
        set(v) { flow = if (v) "vision" else ""; flowSet = true }

    fun fix() {
        if (plain) { net = "tcp"; sec = "none"; cdn = false; obfs = false; flow = "" }
        if (net == "kcp") { sec = "none"; cdn = false }
        if (net == "tcp") cdn = false else obfs = false
        if (sec == "reality" && !canReality) sec = "tls"
        if (sec == "reality") obfs = false
        if (cdn) ech = false
        if (!canFallback) fbs.clear()
        if (!canFlow) flow = "" else if (!flowSet) flow = if (sec == "reality") "vision" else ""
        if (auto && (if (cdn) port.toIntOrNull() !in cfPorts() else port.isEmpty())) port = freePort()
        // the usual name is filled in once, when Reality is picked: a list the user emptied stays empty
        if (sec != "reality") named = false
        else if (!named) { named = true; if (names.isEmpty()) set.optString("rsni").takeIf { it.isNotEmpty() }?.let { names.add(it) } }
    }

    /** Ports Cloudflare lets through. */
    fun cfPorts() = if (sec == "tls") listOf(443, 2053, 2083, 2087, 2096, 8443) else listOf(80, 8080, 8880, 2052, 2082, 2086, 2095)

    fun freePort(): String {
        val taken = used.keys + others.map { it.optInt("port") }
        if (cdn) return cfPorts().firstOrNull { it != 80 && it != 443 && it !in taken }?.toString() ?: ""   // no other port works there
        // UDP ports that Hysteria2 hops over are not free for Shadowsocks, Mixed and Tunnel
        val hop = (st.optJSONObject("ports")?.optString("HY_HOP") ?: "").split("-").mapNotNull { it.toIntOrNull() }.let { if (it.size == 2) it[0]..it[1] else IntRange.EMPTY }
        val r = java.security.SecureRandom()
        for (i in 0..2000) { val p = 10000 + r.nextInt(50001); if (p !in taken && p !in hop) return p.toString() }
        return ""
    }

    /** Who has this port: (text, true = an inbound, which may share it when it has the same type). null = free. */
    fun usedBy(): Pair<String, Boolean>? {
        val p = port.toIntOrNull() ?: return null
        if (ed && p == o.optInt("port")) return null
        val u = used[p] ?: return null
        return if (u.startsWith("inbound: ")) u.substring(9) to true else u to false
    }

    private val alOk get() = if (h443 && p443) listOf("http/1.1") else ALPN
    private val alNeed get() = if (h443 && p443 || net == "ws" || net == "httpupgrade") listOf("http/1.1") else if (net == "grpc") listOf("h2") else listOf()
    fun alpns(): List<String> {
        val base = if (alpn.isNotEmpty()) alpn.split(",") else if (net == "xhttp" || net == "tcp") ALPN else if (net == "grpc") listOf("h2") else listOf("http/1.1")
        val a = base.filter { it in alOk } + alNeed
        return ALPN.filter { it in a }.ifEmpty { alOk }
    }
    fun flipAlpn(v: String) {
        val a = alpns()
        if (v in a && (v in alNeed || a.size == 1) || v !in alOk) return
        alpn = ALPN.filter { (it in a) != (it == v) }.joinToString(",")
    }
    fun pickNet(v: String) { net = v; alpn = "" }

    /** The path the panel gives (it is not typed by hand, so every inbound also works on 443). */
    fun pathShown(): String {
        val main = AUTOP["$proto $net"] ?: if (net == "ws") set.optString("wspath").ifEmpty { "/vws" } else set.optString("path").ifEmpty { "/vless" }
        return if (p443) main else path.ifEmpty { main }
    }
    /** What an empty Host / SNI box means here. */
    fun hostHint(): String = (if (cdn) st.optJSONObject("cdn")?.optString("dom") else set.optString("host").ifEmpty { st.optJSONObject("cert")?.optString("domain") ?: "" }.ifEmpty { st.optString("addr") }) ?: ""
    fun sniHint(): String = (if (cdn) st.optJSONObject("cdn")?.optString("dom") else set.optString("sni").ifEmpty { st.optJSONObject("cert")?.optString("domain") ?: "" }) ?: ""
    fun addrHint(): String = st.optString("addr")
    fun certPin(): String = st.optString("cfp")

    fun addSni(v: String) = words(v).forEach { if (it !in names && names.size < 11) names.add(it) }
    fun addSid(v: String) = words(v).forEach { if (it !in sids && sids.size < 8) sids.add(it) }
    fun addSpare(v: String) = words(v).map { it.removeSuffix(":443") }.forEach { if (it !in spares && spares.size < 10) spares.add(it) }
    fun newSid() { if (sids.size < 8) sids.add(hex(listOf(2, 3, 4, 8).random())) }
    fun newSpx() { val a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"; val r = java.security.SecureRandom(); spx = "/" + (1..12).map { a[r.nextInt(a.length)] }.joinToString("") }
    private fun hex(n: Int) = ByteArray(n).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private fun words(v: String) = v.split(Regex("[\\s,]+")).map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    /** A target that was checked: its name becomes the first SNI, up to 4 more names of its certificate follow. */
    fun scanned(r: JSONObject) {
        val h = r.optString("target").substringBeforeLast(":")
        if (target.isEmpty()) target = r.optString("target")
        if (names.firstOrNull() != h) { names.clear(); names.add(h) }
        val more = l(r, "names").filter { !it.contains("*") && it !in names }
        for (n in more) if (names.size < 5) names.add(n)
    }
    fun useTarget(d: String) { target = "$d:443"; names.clear(); names.add(d) }

    /** What is sent to api/inbound/add or api/inbound/edit: the same fields the panel's form sends. */
    fun body(): JSONObject {
        fix()
        val n = if (plain) "tcp" else net
        val tls = sec == "tls"; val real = sec == "reality"
        fun arr(l: List<String>) = JSONArray().also { a -> l.forEach { a.put(it) } }
        val j = JSONObject().put("name", name.trim()).put("proto", proto).put("port", port.trim()).put("net", n).put("cdn", cdn).put("sec", sec)
            .put("sni", if (real) names.firstOrNull() ?: "" else if (tls) sni.trim().lowercase() else "").put("snix", arr(if (real) names.drop(1) else listOf()))
            .put("target", if (real) target.trim() else "").put("fp", fp).put("alpn", if (tls) alpns().joinToString(",") else "")
            .put("addr", addr.trim()).put("host", if (n != "tcp") host.trim() else "").put("path", if (n in listOf("tcp", "grpc", "kcp")) "" else path).put("on", on)
            .put("xmode", xmode).put("svc", svc.trim()).put("multi", multi).put("obfs", obfs).put("obhost", obhost.trim()).put("obpath", obpath.trim())
            .put("hb", hb.trim().toIntOrNull() ?: 0).put("tfo", tfo).put("minv", minv).put("maxv", maxv).put("rsni", rsni).put("ech", ech).put("echnew", ech && echNew)
            .put("pcs", if (!tls) "" else if (pin == "auto") "auto" else if (pin == "custom") pinv.trim() else "").put("flow", flow)
            .put("sids", arr(sids)).put("spx", spx.trim()).put("venc", if (proto == "vless") venc else "")
            .put("cmode", if (tls && !cdn) cmode else "panel").put("cfile", cfile.trim()).put("kfile", kfile.trim()).put("ccrt", ccrt.trim()).put("ckey", ckey.trim())
            .put("listen", listen.trim()).put("excl", excl).put("cs", if (tls) ciphers.joinToString(":") else "")
            .put("ssm", ssm).put("udp", udp).put("taddr", taddr.trim()).put("tport", tport.trim()).put("tnet", tnet).put("mtu", o.optInt("mtu", 1420))
            .put("kcph", s("kcph").ifEmpty { "none" }).put("kcps", s("kcps"))
        j.put("hdrs", JSONArray().also { a -> hdrs.filter { it[0].isNotBlank() || it[1].isNotBlank() }.forEach { a.put(arr(listOf(it[0].trim(), it[1].trim()))) } })
        j.put("frag", if (frag) JSONObject().put("on", true).put("packets", fPackets.trim()).put("lengths", fLengths.trim()).put("delays", fDelays.trim()) else JSONObject())
        j.put("sniff", JSONObject().put("on", sniff).put("dest", arr(sniffs)).put("ro", sniffRo))
        j.put("lfb", if (real && lfb) JSONObject().put("on", true).put("after", lfAfter.trim()).put("rate", lfRate.trim()) else JSONObject())
        j.put("rw", if (real) JSONObject().put("on", watch).put("spares", arr(spares)) else JSONObject())
        j.put("ext", JSONArray().also { a -> if (extOn) ext.filter { it.addr.isNotBlank() }.forEach { a.put(JSONObject().put("addr", it.addr.trim()).put("port", it.port.trim()).put("remark", it.remark.trim())) } })
        j.put("fbs", JSONArray().also { a -> if (canFallback) fbs.filter { it.dest.isNotBlank() }.forEach { a.put(JSONObject().put("name", it.name.trim()).put("alpn", it.alpn).put("path", it.path.trim()).put("dest", it.dest.trim()).put("xver", it.xver)) } })
        if (ed) j.put("id", o.optString("id")) else if (clone) j.put("from", o.optString("id"))
        return j
    }

    companion object {
        val PROTOS = listOf("vless" to "VLESS", "trojan" to "Trojan", "shadowsocks" to "Shadowsocks", "mixed" to "Mixed (SOCKS / HTTP)", "tunnel" to "Tunnel")
        val NETS = listOf("tcp" to "TCP (RAW)", "ws" to "WebSocket", "grpc" to "gRPC", "httpupgrade" to "HTTPUpgrade", "xhttp" to "XHTTP")
        val SSM = listOf("2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "aes-128-gcm", "aes-256-gcm", "chacha20-ietf-poly1305")
        val XMODES = listOf("auto", "packet-up", "stream-up", "stream-one")
        val FPS = listOf("chrome", "firefox", "safari", "edge", "ios", "android", "random", "randomized")
        val ALPN = listOf("h2", "http/1.1")
        val CIPHERS = listOf("TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256" to "ECDSA AES128-GCM", "TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384" to "ECDSA AES256-GCM",
            "TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256" to "ECDSA CHACHA20", "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256" to "RSA AES128-GCM",
            "TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384" to "RSA AES256-GCM", "TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256" to "RSA CHACHA20",
            "TLS_AES_128_GCM_SHA256" to "TLS 1.3 AES128", "TLS_AES_256_GCM_SHA384" to "TLS 1.3 AES256", "TLS_CHACHA20_POLY1305_SHA256" to "TLS 1.3 CHACHA20")
        private val AUTOP = mapOf("vless httpupgrade" to "/vhu", "trojan ws" to "/tws", "trojan httpupgrade" to "/thu", "trojan xhttp" to "/txh")

        /** "VLESS WS", "Shadowsocks", ... for the list */
        fun kind(o: JSONObject): String {
            val p = when (val v = o.optString("proto")) { "vless" -> "VLESS"; "trojan" -> "Trojan"; "vmess" -> "VMess"; "shadowsocks" -> "Shadowsocks"; "mixed" -> "Mixed"; "tunnel" -> "Tunnel"; else -> v }
            val n = when (val v = o.optString("net")) { "tcp" -> "TCP"; "ws" -> "WS"; "grpc" -> "gRPC"; "httpupgrade" -> "HTTPUpgrade"; "xhttp" -> "XHTTP"; else -> v }
            return if (p in listOf("Shadowsocks", "Mixed", "Tunnel")) p else "$p $n"
        }
        fun secName(o: JSONObject): String = (when (o.optString("sec")) { "tls" -> "TLS"; "reality" -> "Reality"; else -> "" } + if (o.optBoolean("cdn")) " CDN" else "").trim()

        /** After a broken connection: is this new inbound there already? (so it is not made twice) */
        fun made(list: JSONArray?, b: JSONObject, before: Set<String>): Boolean = (0 until (list?.length() ?: 0)).mapNotNull { list!!.optJSONObject(it) }
            .any { it.optString("id") !in before && it.optString("name") == b.optString("name") && it.optString("port") == b.optString("port") }
    }
}
