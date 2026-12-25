package com.rexui.app

/** What the assistant makes of one sentence. No network, no screen: only words. The word lists are the ones of the panel's assistant (six languages). */
object Mind {
    private fun x(s: String) = Regex(s, RegexOption.IGNORE_CASE)
    val K: Map<String, Regex> = mapOf(
        "yes" to x("^(yes|yep|ok|okay|sure|confirm|haa?n?|ji|theek|kar ?do|bana ?do|bna ?do|да|ага)\\b|^(ок|好|是|确定|بله|آره|نعم|ايوه|تمام)"),
        "no" to x("^(no|nope|cancel|stop|nahi|nai|rehne ?do|chh?oro?|нет|отмена|不|取消|نه|لغو|لا|إلغاء|الغاء)( |$)"),
        "mk" to x("\\b(make|create|new|add|bana\\w*|bna\\w*|naya|nya)\\b|созда|добав|нов|创建|新建|添加|新用户|بساز|ساخت|جدید|أنشئ|انشئ|إنشاء|جديد|أضف|اضف"),
        "us" to x("\\b(user|users|account|client|customer)\\b|v2ray|vless|\\bssh\\b|ovpn|openvpn|wireguard|польз|аккаунт|用户|账号|کاربر|حساب|مستخدم"),
        "trial" to x("\\btr[ai]+l\\b|\\btest (user|account)|пробн|тестов|试用|测试用户|آزمایشی|تست|تجريبي|تجربة"),
        "load" to x("\\bload\\b|\\bbusy\\b|\\bcpu\\b|processor|\\bram\\b|memory|\\bdisk\\b|\\bslow\\b|\\blag|нагруз|загруж|процессор|памят|диск|медлен|负载|忙|处理器|内存|磁盘|慢|شلوغ|پردازنده|حافظه|دیسک|کند|مشغول|المعالج|الذاكرة|القرص|بطيء"),
        "bt" to x("tor+ent|\\bbt\\b|spam|торрент|спам|种子|垃圾|تورنت|اسپم|سبام"),
        "multi" to x("multi.?(login|device|user)|more than one (phone|device)|same account|(do|2|kai|kitn\\w*|zyada|zayada|bohat) (phone|mobile|device|jag\\w+)s? (me|mein|par|pe|per|se|chal)|sharing|share kar|share kr|shared account|(одн[а-я]+ аккаунт|много устройств|мультилогин|делит)|多设备|多人|共享|چند (دستگاه|گوشی|کاربره)|مولتی|(عدة|أكثر من) (أجهزة|جهاز)|يشارك"),
        "exp" to x("expir|end(s|ing)? soon|ends?\\b|ended|khatam|khtm|истека|заканч|конец|到期|过期|منقضی|تمام می|انقضا|ينتهي|تنتهي|منتهي"),
        "on" to x("\\bonline\\b|connected now|(kaun|kon) (laga|connect)|онлайн|в сети|在线|آنلاین|متصل|أونلاين"),
        "today" to x("\\btoday\\b|\\ba+j\\b|traffic|сегодня|трафик|今天|今日|流量|امروز|ترافیک|اليوم|الاستهلاك"),
        "check" to x("\\bcheck\\b|health|\\bha+l\\b|status|problem|error|\\bservers?\\b|проверь|проверк|ошибк|сервер|检查|问题|错误|服务器|بررسی|چک|خطا|مشکل|سرور|فحص|افحص|مشكلة|خطأ|خوادم|الخادم"),
        "re" to x("restart|reboot|reload|перезапус|перезагруз|重启|راه.?اندازی|ریستارت|ری.?استارت|إعادة تشغيل|اعادة تشغيل|ريستارت"),
        "bk" to x("back ?up|бэкап|резервн|备份|بکاپ|پشتیبان|نسخة احتياطية|نسخ احتياطي"),
        "up" to x("\\bupdates?\\b|version|обнов|верси|更新|版本|آپدیت|به.?روز|نسخه|تحديث|إصدار"),
        "can" to x("^(help|menu|\\?)|what (else )?(can|could|do) you|what you (can|could|do)\\b|\\bhelp me\\b|(what|huh).{0,12}\\bmean\\b|^(huh|what|matlab|kya matlab)\\??$|samajh? nahi|не понял|什么意思|یعنی چه|ماذا تقصد|kya (kya )?(kar|kr)|помощ|что ты уме|帮助|你能|کمک|راهنما|مساعدة|ماذا يمكن"),
        "hi" to x("^(hi|hey|hello|salam|slam|assalam\\w*|aoa|привет|здрав|你好|سلام|مرحبا|السلام)"),
        "del" to x("\\b(delete|remove|erase|(uda|ura|mita|hata) ?(do|den|dy|o|dein)|khatam (kar|kr))\\b|удал|删除|حذف|پاک کن|احذف"),
        "kick" to x("\\b(kick|disconnect|nikal\\w*|kaato|kato)\\b|отключи от|踢|断开|قطع|اخراج|اطرد|افصل"),
        "reset" to x("\\breset\\b|\\bzero\\b|сброс|обнул|重置|清零|ریست|صفر"),
        "off" to x("\\b(turn off|switch off|disable|band|bnd|off)\\b|выключ|отключ|заблок|停用|禁用|关闭|غیرفعال|خاموش|عطل|تعطيل|أوقف|اوقف"),
        "onn" to x("\\b(turn on|switch on|enable|chalu|chala ?do|on (kar|kr) ?do|khol ?do)\\b|включ|разблок|启用|打开|开启|فعال|روشن|تفعيل|شغل"),
        "dev" to x("\\bdevices?\\b|\\bmobiles?\\b|\\bphones?\\b|устройств|设备|دستگاه|جهاز|أجهزة|اجهزة"),
        "share" to x("\\b(share|link|qr|send|config|bhejo?)\\b|ссылк|поделис|链接|分享|二维码|لینک|اشتراک|رابط|شارك"),
        "all" to x("\\b(all|every|everyone|sab|sub|saray|sare)\\b|всем|все |所有|全部|همه|الكل|جميع|كل "),
        "more" to x("\\b(add|more|give|increase|extend|renew|ba?[dr]h\\w*|do|de|dy|dedo|dydo|den)\\b|добав|продл|увелич|增加|加|续|اضافه|تمدید|بده|أضف|اضف|زد|جدد|تمديد"),
        "less" to x("\\b(less|reduce|decrease|minus|subtract|kam|ghata\\w*|kaat ?lo)\\b|убав|уменьш|减少|扣|کم کن|انقص|أنقص|قلل"),
        "fix" to x("\\b(kar|kr) ?(do|den|dein|dy)\\b|\\bkaro\\b|\\bkro\\b"),
        "plus" to x("ba?[dr]h\\w*|\\b(aur|add|more|extra|mazeed|increase|extend|renew)\\b"),
        "set" to x("\\b(total|limit|set|max)\\b|лимит|установ|设置|限制|总|محدود|تنظیم|سقف|حدد|الحد"),
        "speed" to x("speed ?test|тест скорост|测速|تست سرعت|اختبار السرعة"),
        "open" to x("\\b(open|kholo|khol|dikhao|show)\\b|открой|打开|باز کن|افتح"),
        "dark" to x("\\bdark\\b|\\bandhera\\b|тёмн|темн|深色|تاریک|تیره|داكن"),
        "light" to x("\\b(light|white|roshan)\\b|светл|浅色|روشن کن|فاتح"),
        "love" to x("\\b(love you|luv|pyar|pyaar|cute|good (bot|job|boy)|shabash|zabardast|zaberdast|awesome|golu molu)\\b|люблю|молодец|我爱你|真棒|دوستت? دارم|آفرین|أحبك|احبك|أحسنت"),
        "thx" to x("\\b(thanks?|thank you|thx|shukriya|shukria|meherbani)\\b|спасибо|谢谢|مرسی|ممنون|شكرا"),
        "who" to x("who are you|your name|(kon|kaun) ho|tum kon|naam kya|кто ты|как тебя зовут|你是谁|کی هستی|من أنت|من انت"),
        "how" to x("how are you|how r u|(kaise|kaisy|kese|kesy) (ho|hain)\\b|как (ты|дела)|你好吗|چطوری|خوبی|كيف حالك"),
        "joke" to x("\\b(joke|lateefa|latifa|funny|hansao|chutkul\\w*)\\b|анекдот|шутк|笑话|جوک|نكتة"),
        "bye" to x("^(bye|good ?bye|good ?night|khuda hafiz|allah hafiz|shab\\w*|so ?ja\\w*)\\b|^пока$|再见|خداحافظ|مع السلامة"),
        "food" to x("\\bpara?t?ha\\b|\\bparath\\w*|\\bcoach\\b|\\bnashta\\b"),
    )
    private val COMMON = "user users data day days add gb test trial all on off set new the to for my me a is of and online server servers admin make give ko ka ki ke do kar karo din check limit speed device devices xray ssh v2ray cpu ram why can not how link share delete remove restart backup today help sab band chalu cloud host vps vpn wale wala wali par".split(" ").toSet()
    private val ROM = x("\\b(kab|hua|hoa|tha|thi|kahan|kidhar|abhi|konsi|tera|bhi|kis|kisi|naye|wo|ye|mujhe|sunao|pagal|hai|hain|hy|hota|hone|kon|kaun|konsa|kya|kia|kro|karo|krdo|krna|karna|dedo|dena|bna|bana|bnao|banao|kitna|kitne|kitni|nahi|nai|kyun|kyu|batao|btao|bta|raha|rha|rahi|janu|shona|barha|barhao|bhai|yaar|zyada|masla|theek|kaise|kaisy|mera|meri|mere|tum|aap|apko|wala|wali|wale|chalu|dikhao|khatam|yaad|likho|chahiye|baqi|mahine|mahina|aaj|kal|sab|salam|shukriya|kaam|bolo|kholo)\\b")
    private val ROM2 = x("\\b(ka|ki|ko|ke|ky|do|din|band|aur|se|mein|me|kar|kr)\\b")
    private val ENG = x("\\b(the|is|are|who|what|please|make|give|show|delete|ended|turn|how|why|can|does|which|my|for)\\b")

    /** Is this Roman Urdu? null = the sentence does not say (a name, a number): stay as before. */
    fun roman(s: String): Boolean? {
        val l = s.lowercase()
        // "me" and "do" are English words too: "can you help me what you can do" is no Roman Urdu
        val sure = Regex("\\b(ka|ki|ko|ke|ky|din|aur|mein|kar|kr)\\b").containsMatchIn(l); val eng = ENG.containsMatchIn(l)
        if (ROM.containsMatchIn(l) || (sure || !eng) && ROM2.findAll(l).count() > 1 || !eng && Regex("\\b(trial|gb|link|user|backup) (do|lo|de)$").containsMatchIn(l)) return true
        if (l.any { it.code in 0x250..0x1FFF || it.code in 0x3000..0xD7FF } || ENG.containsMatchIn(l)) return false
        return null
    }

    fun digits(s: String) = s.map { if (it in '۰'..'۹') '0' + (it - '۰') else if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")

    fun kind(l: String) = when {
        Regex("v2ray|vless|trojan|vmess|reality").containsMatchIn(l) -> "v2ray"
        Regex("openvpn|ovpn").containsMatchIn(l) -> "ovpn"
        Regex("wireguard|\\bwg\\b").containsMatchIn(l) -> "wg"
        Regex("udp|hysteria|hy2").containsMatchIn(l) -> "hy2"
        Regex("\\bdns\\b|slowdns").containsMatchIn(l) -> "dns"
        "ssh" in l -> "ssh"
        else -> ""
    }

    /** One server as the mind needs it: id, name and the English name of its country. */
    class Srv(val id: String, val name: String, val land: String = "")

    class Want(val text: String) {
        /** what to do: hi, status, on, exp, load, today, user, act, make, trial, re, ... or "" = not understood */
        var what = ""
        /** for "act": days, data, lim, gless, dless, dset, dev, off, on, kick, reset, del */
        var act = ""
        var num = 0.0
        var user = ""      // lower case, "" = none
        var near = ""      // a name that is almost the same
        var called = ""    // a name that nobody has
        var servers = setOf<String>()   // servers named in the sentence
        var kind = ""
        var days: Int? = null
        var gb: Double? = null
        var words = 0
        /** only a weak word was found: with an AI at hand a long sentence is better answered there */
        var weak = false
    }

    private fun lev(a: String, b: String): Int {
        var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { val c = IntArray(b.length + 1); c[0] = i
            for (j in 1..b.length) c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + (if (a[i - 1] != b[j - 1]) 1 else 0)); p = c }
        return p[b.length]
    }

    fun words(l: String) = l.split(Regex("[\\s\"'“”«»,،?؟!:;()]+")).map { it.trimEnd('.') }.filter { it.isNotEmpty() }

    /** [names] = every user name on every server. */
    /** A word that can only be a name, like test77 or ali_vip: letters with a number or a _, but no amount (30d, 5gb), type (v2ray) or server. */
    private fun nameLike(said: String, servers: List<Srv>): String = Regex("(?<![\\w.-])[A-Za-z][A-Za-z0-9_.-]{1,31}(?![\\w.-])").findAll(said).map { it.value }.firstOrNull { x -> val l = x.lowercase()
        l.any { it.isDigit() || it == '_' } && l !in COMMON && !Regex("v2ray|hy2|hysteria2|http2|ss2022|h2|ipv?[46]").matches(l) && servers.none { l in it.name.lowercase() } } ?: ""

    fun read(said: String, names: Collection<String>, servers: List<Srv>): Want {
        val low = digits(said.lowercase()).replace(Regex("\\b(golu|molu|rex|janu|shona|shonu|bhai|yaar|please|plz)\\b(?! molu)"), " ").replace(Regex("\\s+"), " ").trim().ifEmpty { "hi" }
        val w = Want(low); val all = names.map { it.lowercase() }.toSet(); val ws = words(low); w.words = ws.size
        // ---- which user ----
        val hit = ws.filter { it in all }
        w.user = hit.firstOrNull { it !in COMMON } ?: (if (ws.size == 1 || hit.size > 1) hit.firstOrNull() else null) ?: hit.firstOrNull { Regex("[\"'“«]" + Regex.escape(it) + "[\"'”»]").containsMatchIn(low) } ?: ""
        // ---- which servers ----
        w.servers = servers.filter { s ->
            val n = s.name.lowercase()
            n.length > 2 && n != w.user && Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(n) + "(?![\\p{L}\\p{N}])").containsMatchIn(low) ||
                words(n.replace(Regex("[-_./|·]"), " ")).any { it.length > 3 && it !in COMMON && it != w.user && it in ws } ||
                s.land.length > 3 && s.land.lowercase() in ws && s.land.lowercase() != w.user
        }.map { it.id }.toSet()
        var l = " $low "
        if (w.user.isNotEmpty()) l = l.replaceFirst(w.user, " ")
        for (s in servers) if (s.id in w.servers) l = l.replace(s.name.lowercase(), " ")
        l = l.replace(Regex("\\s+"), " ").trim()
        fun has(k: String) = K[k]!!.containsMatchIn(l)
        fun g(r: String) = Regex(r).find(l)?.groupValues?.get(1)?.toDoubleOrNull()
        val gb = g("(\\d+(?:\\.\\d+)?)\\s*(?:gb|g\\b|гб|гиг|گیگ|جيجا|غيغا|吉)")
        val dy = g("(\\d+)\\s*(?:days?|d\\b|din|dino|roz|дн|день|天|日|روز|يوم|أيام|ايام)") ?: g("(\\d+)\\s*(?:months?|mahin|maheen|mhin|мес|个月|月|ماه|شهر|أشهر)")?.times(30) ?: g("(\\d+)\\s*(?:weeks?|haft|hft|недел|周|هفته|أسبوع)")?.times(7)
        val n = g("(\\d+(?:\\.\\d+)?)")
        w.kind = kind(l); w.days = dy?.toInt(); w.gb = gb
        val u = w.user.isNotEmpty(); val short = l.length < 48
        // ---- small talk ----
        if (!u && has("no") && l.length < 16 || !u && w.words < 6 && Regex("\\b(cancel|never ?mind|leave it|rehne ?do|chh?or ?do|forget it)\\b|отмена|取消|算了|لغو|بیخیال|إلغاء").containsMatchIn(l)) { w.what = "no"; return w }
        if (!u && has("yes") && l.length < 16) { w.what = "yes"; return w }
        if (!u && short) for (k in listOf("love", "thx", "who", "how", "joke", "bye")) if (has(k)) { w.what = k; return w }
        if (!u && has("food") && !Regex("cpu|ram|online|user").containsMatchIn(l)) { w.what = "food"; return w }
        // ---- work ----
        if (has("trial") && !u) { w.what = "trial"; return w }
        if (has("re") && !u) { w.what = "re"; return w }
        if (has("bk") && !u) { w.what = "bk"; return w }
        if (has("speed") && !u) { w.what = "speed"; return w }
        if (!u && has("fix") || !u && short && !has("onn")) { if (has("dark")) { w.what = "dark"; return w }; if (has("light")) { w.what = "light"; return w } }
        // almost the name of a user: asked back, never guessed
        val near = if (u) "" else ws.filter { it.length > 3 && it !in COMMON }.firstNotNullOfOrNull { t -> all.firstOrNull { it.length > 3 && lev(t, it) == 1 } } ?: ""
        val one = u || near.isNotEmpty()
        val a = when {
            has("del") -> "del"
            has("kick") -> "kick"
            has("reset") -> "reset"
            has("dev") && n != null && gb == null && dy == null -> "dev"
            gb != null -> if (has("less")) "gless" else if (has("set") || has("fix") && !has("plus")) "lim" else "data"
            dy != null -> if (has("less")) "dless" else if (has("set") || has("fix") && !has("plus")) "dset" else "days"
            has("off") && (one || has("us")) -> "off"
            has("onn") && (one || has("us")) -> "on"
            else -> ""
        }
        w.num = when (a) { "gless", "lim", "data" -> gb ?: 0.0; "dless", "dset", "days" -> dy ?: 0.0; "dev" -> n ?: 0.0; else -> 0.0 }
        if (u) {
            w.act = a
            w.what = if (a.isNotEmpty()) "act" else if (has("share")) "share" else if (has("exp") && has("more")) { w.act = "days"; w.num = 30.0; "act" } else "user"
            return w
        }
        if (has("mk") && has("us") && a != "del") {
            w.what = "make"
            w.called = Regex("(?:\\bname|\\bnamed|\\bcalled|\\bnaam|\\bnam)\\s+([A-Za-z0-9_.-]{2,32})", RegexOption.IGNORE_CASE).find(said)?.groupValues?.get(1)?.takeIf { it.lowercase() !in COMMON } ?: nameLike(said, servers)
            return w
        }
        if (a == "del" && has("exp")) { w.what = "clean"; return w }
        if ((a == "days" || a == "dset") && has("all")) { w.what = "allday"; return w }
        if (near.isNotEmpty() && (a.isNotEmpty() || w.words < 4)) { w.near = near; w.what = "near"; w.act = a; return w }
        if (a.isNotEmpty()) {
            w.act = a; w.what = "act"
            w.called = (Regex("\\b([A-Za-z][\\w.-]{1,31})\\s+(?:ka|ki|ko|ke)\\b", RegexOption.IGNORE_CASE).find(said) ?: Regex("\\b(?:to|for|user)\\s+([A-Za-z][\\w.-]{1,31})", RegexOption.IGNORE_CASE).find(said))?.groupValues?.get(1)?.takeIf { it.lowercase() !in COMMON } ?: nameLike(said, servers)
            return w
        }
        if (has("multi")) { w.what = "multi"; return w }
        if (has("bt")) { w.what = "bt"; return w }
        if (has("load")) { w.what = "load"; return w }
        if (has("exp")) { w.what = "exp"; return w }
        if (has("on")) { w.what = "on"; return w }
        if (has("up")) { w.what = "up"; return w }
        w.weak = true
        if (has("share")) { w.what = "share"; return w }
        if (has("today")) { w.what = "today"; return w }
        if (has("can")) { w.what = "can"; w.weak = w.words > 9; return w }
        if (has("hi")) { w.what = "hi"; w.weak = w.words > 4; return w }
        if (has("check") || w.servers.isNotEmpty()) { w.what = "status"; return w }
        return w
    }
}
