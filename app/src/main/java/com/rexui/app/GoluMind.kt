package com.rexui.app

/** What the assistant makes of one sentence. No network, no screen: only words. The word lists are the ones of the panel's assistant (six languages). */
object Mind {
    private fun x(s: String) = Regex(s, RegexOption.IGNORE_CASE)
    val K: Map<String, Regex> = mapOf(
        "yes" to x("^(yes|yep|yup|ok|okay|okey|oky|okk+|sure|confirm|haa?n?|ji|jee|theek|acha|sahi|kar ?do|bana ?do|bna ?do|да|ага)\\b|^(ок|好|是|确定|بله|آره|نعم|ايوه|تمام)"),
        "no" to x("^(no|nope|cancel|stop|nahi|nai|rehne ?do|chh?oro?|нет|отмена|不|取消|نه|لغو|لا|إلغاء|الغاء)( |$)"),
        "mk" to x("\\b(make|create|new|add|bana\\w*|bna\\w*|naya|nya)\\b|созда|добав|нов|创建|新建|添加|新用户|بساز|ساخت|جدید|أنشئ|انشئ|إنشاء|جديد|أضف|اضف"),
        "us" to x("\\b(user|users|account|client|customer)\\b|v2ray|vless|\\bssh\\b|ovpn|openvpn|wireguard|польз|аккаунт|用户|账号|کاربر|حساب|مستخدم"),
        "trial" to x("\\btr[ai]+l\\b|\\btest (user|account)|пробн|тестов|试用|测试用户|آزمایشی|تست|تجريبي|تجربة"),
        "load0" to x("\\bkis server\\b|which server|какой сервер|哪台服务器|کدام سرور|أي خادم"),
        "load" to x("\\bload\\b|\\bbusy\\b|\\bcpu\\b|processor|\\bram\\b|memory|\\bdisk\\b|\\bslow\\b|\\blag(s|gy|ging)?\\b|нагруз|загруж|процессор|памят|диск|медлен|负载|忙|处理器|内存|磁盘|慢|شلوغ|پردازنده|حافظه|دیسک|کند|مشغول|المعالج|الذاكرة|القرص|بطيء"),
        "bt" to x("tor+ent|\\bbt\\b|spam|торрент|спам|种子|垃圾|تورنت|اسپم|سبام"),
        "multi" to x("multi.?(login|device|user)|more than one (phone|device)|same account|(do|2|kai|kitn\\w*|zyada|zayada|bohat) (phone|mobile|device|jag\\w+)s? (me|mein|par|pe|per|se|chal)|sharing|share kar|share kr|shared account|(одн[а-я]+ аккаунт|много устройств|мультилогин|делит)|多设备|多人|共享|چند (دستگاه|گوشی|کاربره)|مولتی|(عدة|أكثر من) (أجهزة|جهاز)|يشارك"),
        "exp" to x("expir|end(s|ing)? soon|ends?\\b|ended|khatam|khtm|истека|заканч|конец|到期|过期|منقضی|تمام می|انقضا|ينتهي|تنتهي|منتهي"),
        "on" to x("\\bonline\\b|connected now|(kaun|kon) (abhi )?(laga|connect|chala|use|istemal)|онлайн|в сети|在线|آنلاین|متصل|أونلاين"),
        "today" to x("\\btoday\\b|\\ba+j\\b|traffic|сегодня|трафик|今天|今日|流量|امروز|ترافیک|اليوم|الاستهلاك"),
        "check" to x("\\bcheck\\b|\\bmasl[ae]\\b|\\bkharab\\b|health|\\bha+l\\b|status|problem|error|\\bservers?\\b|проверь|проверк|ошибк|сервер|检查|问题|错误|服务器|بررسی|چک|خطا|مشکل|سرور|فحص|افحص|مشكلة|خطأ|خوادم|الخادم"),
        "re" to x("restart|dobara (chala|start)|reboot|reload|перезапус|перезагруз|重启|راه.?اندازی|ریستارت|ری.?استارت|إعادة تشغيل|اعادة تشغيل|ريستارت"),
        "bk" to x("back ?up|бэкап|резервн|备份|بکاپ|پشتیبان|نسخة احتياطية|نسخ احتياطي"),
        "up" to x("\\bupdates?\\b|version|обнов|верси|更新|版本|آپدیت|به.?روز|نسخه|تحديث|إصدار"),
        "can" to x("^(help|menu|\\?)|what (else )?(can|could|do) you|what you (can|could|do)\\b|\\bhelp me\\b|(what|huh).{0,12}\\bmean\\b|^(huh|what|matlab|kya matlab)\\??$|samajh? nahi|не понял|什么意思|یعنی چه|ماذا تقصد|kya (kya )?(kaam )?(kar|kr)|помощ|что ты уме|帮助|你能|کمک|راهنما|مساعدة|ماذا يمكن"),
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
        "speed" to x("speed ?(test|check|dekho|dikhao|batao)|тест скорост|测速|تست سرعت|اختبار السرعة"),
        "open" to x("\\b(open|kholo|khol|dikhao|show)\\b|открой|打开|باز کن|افتح"),
        "dark" to x("\\bdark\\b|\\bandhera\\b|тёмн|темн|深色|تاریک|تیره|داكن"),
        "light" to x("\\b(light|white|roshan)\\b|светл|浅色|روشن کن|فاتح"),
        "mad" to x("\\b(paglu|pagl[ae]|pa+gal|bew[ao]kof|bew[ao]koof|bewaqoof|ullu|gadh[ae]|nikamm[ae]|beka+r (ho|hai|bot|golu)|golu beka+r|stupid|idiot|dumb|useless|bad bot|shut up|chup (kar|karo|raho|ho ja|ho jao))\\b|дурак|тупой|глупый|бесполезн|笨蛋|傻瓜|没用|احمق|بی.?مصرف|غبي|أحمق|عديم الفائدة"),
        "love" to x("\\b(love you|luv|pyar|pyaar|cute|good (bot|job|boy)|bohat (acha|ache|khoob)|wah|jaan|shabash|zabardast|zaberdast|awesome|golu molu)\\b|люблю|молодец|我爱你|真棒|دوستت? دارم|آفرین|أحبك|احبك|أحسنت"),
        "thx" to x("\\b(thanks?|thank you|thx|shukriya|shukria|me+ha?rbaa?ni)\\b|спасибо|谢谢|مرسی|ممنون|شكرا"),
        "news" to x("\\b(aur|or|kuch|kuchh?) (sunao|suna|batao|bta|btao|sunaiye)\\b|kya (haal|hal|chal|scene|ho raha|ho rha)|sab (theek|thik|khair)|what.?s (up|new)|any news|что нового|有什么新|چه خبر|ما الأخبار|ما الجديد"),
        "ask" to x("\\b(what (is|are|does|do)|what.?s|how (do|to|can|does|should)|why|explain|meaning|kya (hai|hy|he|hota|hoti|hote|kart\\w*|cheez|matlab)|kaise|kese|kaisy|kesy|matlab|samjha\\w*|kyun?|kyu|kon ?sa|kon ?si|which)\\b|что такое|\\bкак\\b|зачем|почему|какой|什么是|是什么|怎么|如何|为什么|哪个|چیست|چطور|چگونه|چرا|یعنی|کدام|ما هو|ما هي|كيف|لماذا"),
        "who1" to x("\\b(kaun|kon|who|which users?|konsa user|kis (user|ne|bande))\\b|\\bкто\\b|谁|چه کسی|کدام کاربر|من ي"),
        "cpu" to x("\\bcpu\\b|processor|процессор|处理器|پردازنده|المعالج"),
        "ib" to x("\\binbounds?\\b|инбаунд|入站|اینباند|الوارد"),
        "num" to x("how many|\\b(kitn\\w*|total|count|ginti|list|show|dikha\\w*|batao|status)\\b|сколько|список|多少|几个|列表|چند|لیست|كم |قائمة"),
        "svc" to x("\\bservices?\\b|сервисы|службы|服务状态|سرویس|الخدمات"),
        "cert" to x("certificate|\\bssl\\b|сертификат|证书|گواهی|شهادة"),
        "whenx" to x("\\b(when|kab|expir\\w*|valid|days|kitn\\w*|khatam|ends?)\\b|когда|истека|何时|到期|多久|کی|چند روز|متى|تنتهي"),
        "info" to x("kab se (chal|on|chalu)|\\b(uptime|ubuntu|debian|kernel|cores?|specs?|operating system|system info|server (info|details?)|vps (info|details?)|kitni ram|total ram|xray version|rexui version)\\b|\\bos\\b|характеристик|аптайм|系统信息|配置信息|مشخصات|آپتایم|مواصفات|مدة التشغيل"),
        "ppl" to x("\\b(users?|clients?|customers?|accounts?|kitne log|log)\\b|польз|用户|کاربر|مستخدم"),
        "yest" to x("yesterday|\\bkal (ka|ki|kitn\\w*|ke)\\b|вчера|昨天|دیروز|أمس"),
        "week" to x("\\b(week|haft\\w*|7 din|7 days)\\b|недел|一周|本周|这周|هفته|أسبوع"),
        "month" to x("\\b(month|mahin\\w*|maheen\\w*)\\b|месяц|本月|这个月|每月|این ماه|ماهانه|الشهر"),
        "gbs" to x("\\b(data|traffic|usage|used|use|gb|net|bandwidth|istemal\\w*)\\b|трафик|данны|расход|流量|用量|ترافیک|حجم|مصرف|بيانات|الاستهلاك|استهلاك"),
        "top" to x("\\b(top|most|highest|sab ?se (zyada|zayada)|zyada (data |net )?(kon|kaun|kis))\\b|больше всех|самый|最多|بیشترین|الأكثر"),
        "last" to x("\\b(last (seen|online|time|visit)|kab (online|aya|aaya|connect|laga|tha|thi)|kahan|kahaan|kidhar|kaha|where|location|country|city|mulk|shehar|jagah|aakhri|akhri|when was)\\b|когда (был|заход)|откуда|где|哪里|上次|从哪|کجا|آخرین|أين|آخر (مرة|ظهور)"),
        "diskx" to x("(disk|storage).{0,24}(kya|kis|what|which|full|bhar\\w*|fill\\w*|why|kyu\\w*|le raha)|(what|kya|kis).{0,24}(disk|storage)|(чем|что).{0,16}диск|磁盘.{0,8}(占|什么)|دیسک.{0,16}(پر|چه)|القرص.{0,16}(يملأ|ماذا)|يملأ القرص"),
        "procs" to x("(ram|memory).{0,24}(kya|kis|what|which|kaun|kon|who|le raha|kha raha|using)|(what|which|kaun|kon|kis).{0,24}(ram|memory)|(что|кто).{0,16}памят|(什么|谁).{0,8}内存|حافظه.{0,16}(چه|کی)|(ماذا|من).{0,12}الذاكرة"),
        "sshin" to x("(kaun|kon|who|kisne|kis ne).{0,28}(login|log(ged)? in|ghusa|root)|ssh logins?|root logins?|кто (входил|заходил)|谁登录|چه کسی وارد|من دخل"),
        "portl" to x("(open|khul\\w*|kon ?s[ae]|which|list|show|kitn\\w*).{0,16}\\bports?\\b|\\bports?\\b.{0,16}(open|khul\\w*|list)|открытые порты|开放.{0,4}端口|پورت.{0,8}باز|المنافذ المفتوحة"),
        "sysup" to x("(system|ubuntu|debian|apt|security|os) updates?|обновлени\\w* системы|系统更新|به.?روزرسانی سیستم|تحديثات النظام"),
        "go" to x("\\b(open|khol\\w*|go to|le ?chalo|dikhao|dikha do)\\b|открой|打开|باز کن|افتح"),
        "iam" to x("who am i|what is my name|(me|mai|main|mein|ma) (kon|kaun|kun) h|(kon|kaun) (hon|hun|hoon|hu)\\b|mera naam (kya|batao)|кто я|как меня зовут|我是谁|من کی هستم|من کیستم|من أنا|من انا"),
        "who" to x("who are you|your name|(kon|kaun) ho|tum kon|naam kya|кто ты|как тебя зовут|你是谁|کی هستی|من أنت|من انت"),
        "how" to x("(apna|tumhara|tera|aapka) (haal|hal)\\b|how are you|how r u|(kaise|kaisy|kese|kesy) (ho|hain)\\b|как (ты|дела)|你好吗|چطوری|خوبی|كيف حالك"),
        "joke" to x("\\b(joke|lateefa|latifa|funny|hansao|chutkul\\w*)\\b|анекдот|шутк|笑话|جوک|نكتة"),
        "bye" to x("^(bye|good ?bye|good ?night|khuda hafiz|allah hafiz|shab\\w*|so ?ja\\w*)\\b|^пока$|再见|خداحافظ|مع السلامة"),
        "food" to x("\\bpara?t?ha\\b|\\bparath\\w*|\\bcoach\\b|\\bnashta\\b"),
    )
    private val NEG = x("\\b(mat|matt)\\b|\\bna (kar\\w*|kr\\w*|de|do|hata\\w*|delete|band|kaat\\w*)\\b|\\b(do not|don.?t|never) \\w+|\\bне (удал|отключ|выключ|включ|сбрас|добав|перезап)|(?:别|不要)|(حذف|قطع|غیرفعال|خاموش) نکن|لا ت(حذف|وقف|قطع)")
    private val DOWN = x("\\b(band|off)( ho (gaya|gai|raha|rahi|jata|jati))? ?(hai|he|h)?$|\\b(net|internet|vpn|config|link)\\b.{0,20}\\b(band|off)\\b")
    // "remove the days / data": taken away or taken back, never the user himself
    private val THD = x("\\b(days?|din|dino|time|date|expiry|validity|muddat)\\b|дн[яеий]|срок|天|时间|روز|زمان|يوم|أيام|ايام|مدة")
    private val THG = x("\\b(data|gb)\\b|дан+ы|трафик|流量|حجم|دیتا|ترافیک|بيانات|باقة")
    private val THX = x("\\b(limits?|password|note)\\b|лимит|парол|限制|密码|محدودیت|رمز|كلمة")
    private val BACK = x("\\b(undo|revert|take back|wap[ai]s (lo|le|kar|kr|ho)\\w*)\\b|отмени|верни|撤销|撤回|برگردان|تراجع")
    private val ENDIT = x("\\b(time|expire|expired?|muddat|date)\\b.{0,12}\\b(khatam|expire|end) ?(kar|kr)?\\b|\\bexpire (kar|kr|now)|\\bkhatam (kar|kr) ?(do|den|dein)?$")
    private val REBOOT = x("\\b(server|vps|system|machine)\\b.{0,12}\\b(reboot|restart)|\\breboot\\b.{0,12}\\b(server|vps|system)|\\breboot\\b")
    private val COMMON = "user users data day days add gb test trial all on off set new the to for my me a is of and online server servers admin make give ko ka ki ke do kar karo din check limit speed device devices xray ssh v2ray cpu ram why can not how link share delete remove restart backup today help sab band chalu cloud host vps vpn wale wala wali par".split(" ").toSet()
    private val ROM = x("\\b(kab|hua|hoa|tha|thi|kahan|kidhar|abhi|konsi|tera|bhi|kis|kisi|naye|wo|ye|mujhe|sunao|pagal|hai|hain|hy|hota|hone|kon|kaun|konsa|kya|kia|kro|karo|krdo|krna|karna|dedo|dena|bna|bana|bnao|banao|kitna|kitne|kitni|nahi|nai|kyun|kyu|batao|btao|bta|raha|rha|rahi|janu|shona|barha|barhao|bhai|yaar|zyada|masla|theek|kaise|kaisy|mera|meri|mere|tum|aap|apko|wala|wali|wale|chalu|dikhao|khatam|yaad|likho|chahiye|baqi|bhejo|bhejun|nikal|dekho|dobara|kaise|hafte|gaya|mulk|acha|lelo|lagaun|lagao|badlun?|rehne|bhool|mahine|mahina|aaj|kal|sab|salam|shukriya|kaam|bolo|kholo)\\b")
    private val ROM2 = x("\\b(ka|ki|ko|ke|ky|do|din|band|aur|se|mein|me|kar|kr)\\b")
    private val ENG = x("\\b(the|is|are|who|what|please|make|give|show|delete|ended|turn|how|why|can|does|which|my|for)\\b")

    /** Is this Roman Urdu? null = the sentence does not say (a name, a number): stay as before. */
    fun roman(s: String): Boolean? {
        val l = s.lowercase()
        // "me" and "do" are English words too: "can you help me what you can do" is no Roman Urdu
        val sure = Regex("\\b(ka|ki|ko|ke|ky|din|aur|mein|kar|kr)\\b").containsMatchIn(l); val eng = ENG.containsMatchIn(l)
        if (words(l).any { x -> SPELL[x] != null && x !in setOf("or", "sub", "me", "ap", "hay", "so", "k", "bi", "pe", "honey", "loo", "hal", "hen", "nay", "gay", "pr", "ni", "kn") }) return true
        if (ROM.containsMatchIn(l) || (sure || !eng) && ROM2.findAll(l).count() > 1 || !eng && Regex("\\b(trial|gb|link|user|backup) (le |de )?(do|lo|de)$").containsMatchIn(l)) return true
        if (l.any { it.code in 0x250..0x1FFF || it.code in 0x3000..0xD7FF } || ENG.containsMatchIn(l)) return false
        return null
    }

    /** The language that the letters of a question tell, null = Latin letters. */
    fun script(s: String): String? = when {
        s.any { it in 'а'..'я' || it in 'А'..'Я' } -> "ru"
        s.any { it.code in 0x4E00..0x9FFF } -> "zh"
        s.any { it in "پچژگکی" } -> "fa"
        s.any { it.code in 0x0600..0x06FF } -> "ar"
        else -> null
    }

    /** A question about what something is or how it works. */
    fun asks(s: String) = K["ask"]!!.containsMatchIn(s.lowercase())

    /** "his", "iska", "ye": the user of the answer before. Not when the sentence is about a server, an inbound or everybody. */
    private val HE = x("\\b(ye|yeh|is ?ko|isy|isse|is ?ka|is ?ki|is ?ke|us ?ko|usy|usse|us ?ka|us ?ki|us ?ke|wo|woh|him|his|her|he|she|this (user|one)|that (user|one))\\b|\\b(его|ему|её|ей|этого)\\b|他的?|她的?|این کاربر|او را|هذا المستخدم")
    private val NOT_HE = x("\\b(servers?|panel|inbounds?|xray|vps|sab|sub|all|every\\w*|users|app)\\b|сервер|все|所有|服务器|سرور|همه|خادم|الكل")
    /** A name that is an everyday word too, like "a", goes in with quotes: read() takes it for a name only then. */
    fun he(s: String, name: String): String? = if (NOT_HE.containsMatchIn(s)) null else HE.find(s)?.let { s.replaceRange(it.range, if (name.lowercase() in COMMON) " \"$name\" " else " $name ").replace(Regex("\\s+"), " ").trim() }

    // ---- loose spelling ----
    private val SPELL: Map<String, String> = """
        iske=isky,iskay,iskey,isk iski=iskii isko=iskoo,isku uske=usky,uskay,uskey isy=isay,isey,issay usy=usay,usey,ussay unke=unky inke=inky
        kitne=kitny,kitney,kitnay kitna=ktna,kitnaa kitni=kitnii kaise=kesy,kaisy,kaisay,kese,kesay,kaisey,kese kya=kia,kiaa hai=hy,hay,hae hain=hen,hein,hn,hyn
        kar=kr karo=kro,kru,krro,karoo karna=krna karun=krun,karu,kron karta=krta karte=krty,karty,krte karti=krti sakte=skty,sakty,skte sakta=skta,sktha kare=kry,kre,karay
        mere=mery,meray,merey meri=mri mera=mra sare=sary,saray,sarey,saare,saary sab=sub,sb,subh aaj=aj,aaaj khatam=khatm,khtm,khtam,khatum,katam hone=hony,honey,honay hote=hoty hoti=hty hota=hta
        de=dy,dey ke=k,ky,kay bare=bary,baray rehne=rehny,rehney,rehnay,rhne,rhny rehte=rehty,rhty raha=rha rahe=rahy,rhy,rhe,rahay rahi=rhi zyada=zayada,ziada,ziyada,zada,jyada bohat=bohot,bht,buhat,bahut,boht
        bana=bna,bnaa banao=bnao,bnado,bnaao batao=btao,btado,bta,btao,batado barha=brha,bdha,badha barhao=brhao,badhao,bdhao naya=nya naye=nay,nae,nye naam=nam nahi=nai,nahin,nhi,ni,nahe par=pe,pr,py aap=ap mujhe=mjhe,muje,mujy,mujhy,mujay
        bhool=bhol,bhul ek=aik,1k laga=lga lagaun=lagaon,lgaun,lgaon lagao=lgao jaun=jaon hafte=hafty,haftay mahine=mahiny,mahinay,maheeny,maheene,mhine mahina=maheena,mhina,mahena din=dinn,dn band=bnd,bandh chalu=chlu,chaalu
        chhoro=choro,chorro theek=thek,thik,teek,theak,thk haal=hal,haall gaya=gya gaye=gye,gay,gaey konsa=konsaa konsi=konsii kaun=kon,kn,koun dikhao=dikhado,dkhao,dikhaao hata=hta milegi=mily dalun=dalu,daloon wala=wla wale=waly,walay,wly
        abhi=abi,abhe bhi=bhe,bi kuch=kuchh,kch acha=achha,accha,axha,asha,ashaa,achaa,acho,aacha aur=or,orr sunao=snao,sunaao khule=khuly,khulay lun=loon,loo tha=thaa chala=chla user=usr,yuser users=usrs,yusers server=servr,sarver,srver servers=servrs,sarvers
    """.trim().split(Regex("\\s+")).flatMap { x -> val (to, l) = x.split("="); l.split(",").map { it to to } }.toMap()
    private val GLUED = Regex("\\b(kar|kr|de|dy|bana|bna|barha|brha|hata|hta|mita|nikal|khol|bhej|chala|uda|laga|lga)(do|dy|den|dein|dijiye)\\b")
    private val TENS = mapOf("ek" to 1, "teen" to 3, "tin" to 3, "char" to 4, "chaar" to 4, "panch" to 5, "paanch" to 5, "chay" to 6, "chhe" to 6, "saat" to 7, "sat" to 7, "aath" to 8, "ath" to 8, "nau" to 9, "das" to 10, "dus" to 10, "bara" to 12, "pandra" to 15, "pandrah" to 15, "bees" to 20, "bis" to 20, "pachees" to 25, "tees" to 30, "chalees" to 40, "pachas" to 50, "sau" to 100, "so" to 100)
    private val COUNTED = "(?=\\s*(?:din|days?|gb|mahin\\w*|hafte|hafta)\\b)"

    /** "isky 20gb kam krdo" -> "iske 20gb kam kar do", "das din" -> "10 din". Only Latin letters, and never a word of [keep] (the names of users and servers). */
    fun norm(s: String, keep: Collection<String>): String {
        if (s.none { it in 'a'..'z' || it in 'A'..'Z' }) return s
        val no = keep.flatMap { listOf(it.lowercase()) + words(it.lowercase()) }.toSet()
        val eng = ENG.findAll(s).count() > 1 || Regex("\\b(please|the|an|with|from|and)\\b", RegexOption.IGNORE_CASE).containsMatchIn(s)
        var t = Regex("(?<![\\w./?=&@:#%-])[A-Za-z0-9]+(?![\\w/=&@%-]|[.:?]\\w)").replace(s) { m -> val x = m.value.lowercase()
            if (x in no || eng && x in setOf("or", "sub", "me", "ap", "hay", "so", "k", "bi", "pe", "honey", "bara")) m.value
            else { val g = GLUED.matchEntire(x); if (g != null) (SPELL[g.groupValues[1]] ?: g.groupValues[1]) + " do" else SPELL[x] ?: m.value } }
        if (eng) return t
        t = Regex("\\bkaam nahi kar\\w*\\b", RegexOption.IGNORE_CASE).replace(t, "nahi chal")
        t = Regex("\\b(net|internet|speed)( (?:bohat|itna|itni|zyada))? (slow|kam)( chal raha)?(?: hai)?$", RegexOption.IGNORE_CASE).replace(t.trim(), "$1 slow kyun hai")
        t = Regex("(?<!kaun )(?<!kon )\\b(kaun|kon) ?s[aie]\\b", RegexOption.IGNORE_CASE).replace(t) { m -> if (m.value.lowercase() in no) m.value else "konsa" }
        t = Regex("(?<![\\w.-])(" + TENS.keys.joinToString("|") + ")\\b" + COUNTED, RegexOption.IGNORE_CASE).replace(t) { m -> if (m.value.lowercase() in no) m.value else TENS[m.value.lowercase()].toString() }
        // "do din" is two days, "10 din do" is not
        t = Regex("(?<![\\w.-])(?<!\\d )(?<!gb )(?<!din )do\\b" + COUNTED, RegexOption.IGNORE_CASE).replace(t, "2")
        return t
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
        /** "30 din aur 20 gb": the days that go with the data */
        var act2 = ""
        var num2 = 0.0
        /** more users named in the same sentence */
        var more = listOf<String>()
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
        /** clearly about the servers as they are now, not a question for the book */
        var sure = false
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
        if (w.user.isNotEmpty()) w.more = hit.filter { it != w.user && it !in COMMON }.distinct()
        // ---- which servers ----
        w.servers = servers.filter { s ->
            val n = s.name.lowercase()
            n.length > 2 && n != w.user && Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(n) + "(?![\\p{L}\\p{N}])").containsMatchIn(low) ||
                words(n.replace(Regex("[-_./|·]"), " ")).any { it.length > 3 && it !in COMMON && it != w.user && it in ws } ||
                s.land.length > 3 && s.land.lowercase() in ws && s.land.lowercase() != w.user
        }.map { it.id }.toSet()
        var l = " $low "
        if (w.user.isNotEmpty()) l = l.replaceFirst(w.user, " ")
        for (x in w.more) l = l.replaceFirst(x, " ")
        for (s in servers) if (s.id in w.servers) l = l.replace(s.name.lowercase(), " ")
        l = l.replace(Regex("\\s+"), " ").trim()
        fun has(k: String) = K[k]!!.containsMatchIn(l)
        fun g(r: String) = Regex(r).find(l)?.groupValues?.get(1)?.toDoubleOrNull()
        val gb = g("(\\d+(?:\\.\\d+)?)\\s*(?:gb|g\\b|гб|гиг|گیگ|جيجا|غيغا|吉)")
        val dy = g("(\\d+)\\s*(?:days?|d\\b|din|dino|roz|дн|день|天|日|روز|يوم|أيام|ايام)") ?: g("\\b(?:din|days?)\\b\\D{1,16}\\b(\\d+)$") ?: g("(\\d+)\\s*(?:months?|mahin|maheen|mhin|мес|个月|月|ماه|شهر|أشهر)")?.times(30) ?: g("(\\d+)\\s*(?:weeks?|haft|hft|недел|周|هفته|أسبوع)")?.times(7)
        val n = g("(\\d+(?:\\.\\d+)?)")
        w.kind = kind(l); w.days = dy?.toInt(); w.gb = gb
        val u = w.user.isNotEmpty(); val short = l.length < 48
        // ---- small talk ----
        if (!u && has("no") && l.length < 16 || !u && w.words < 6 && Regex("\\b(cancel|never ?mind|leave it|rehne ?do|chh?or ?do|forget it)\\b|отмена|取消|算了|لغو|بیخیال|إلغاء").containsMatchIn(l)) { w.what = "no"; return w }
        if (!u && has("yes") && l.length < 16 && !Regex("\\b(nahi|nai|nhi|mat|matt|na|ruko|ruk|abhi|baad|baat|pehle|wait|not|no)\\b").containsMatchIn(l)) { w.what = "yes"; return w }
        val srv = Regex("\\bservers?\\b|\\bvps\\b").containsMatchIn(l)
        if (!u && short) for (k in listOf("mad", "love", "thx", "iam", "who", "how", "joke", "bye", "news")) if (has(k) && !(srv && k in setOf("how", "news", "love", "mad"))) { w.what = k; return w }
        if (!u && has("food") && !Regex("cpu|ram|online|user").containsMatchIn(l)) { w.what = "food"; return w }
        // ---- what he can look up ----
        val word = dy == null && gb == null
        if (u && word && has("cpu")) { w.what = "ucpu"; return w }
        if (u && word && has("last") && !has("exp")) { w.what = "last"; return w }
        if (!u && !has("fix") && !has("del") && (!has("off") || has("svc")) && !has("onn")) {
            val q = has("ask"); val n0 = !has("load0")
            val z = when {
                has("sshin") -> "sshin"
                has("diskx") && !has("last") -> "disk"
                has("procs") && !has("cpu") -> "procs"
                has("cpu") && has("who1") && n0 -> "whocpu"
                has("ib") && !has("mk") && (has("num") || w.words < 3 || w.servers.isNotEmpty() && !q) -> "ib"
                has("cert") && (has("whenx") || w.words < 3 || w.servers.isNotEmpty()) && !Regex("\\b(kaise|kese|how|lag\\w*|get|new)\\b").containsMatchIn(l) -> "cert"
                has("svc") && !has("re") && !Regex("\\b(kya|what) (hai|is|are|hoti)|\\bkaise\\b|\\bhow\\b").containsMatchIn(l) -> "svc"
                has("sysup") -> "sysup"
                has("portl") && !Regex("\\b(kaise|kese|how)\\b").containsMatchIn(l) -> "ports"
                has("info") && !q -> "info"
                has("ppl") && has("last") && !has("exp") -> "places"
                has("ppl") && has("num") && !has("on") && !has("exp") && !has("gbs") && !has("mk") && !has("share") -> "users"
                has("yest") && word -> "yest"
                has("week") && has("gbs") && gb == null && !has("all") && !(dy != null && has("more")) -> "week"
                word && has("month") && (has("gbs") || has("top")) || word && has("top") && has("gbs") && !has("today") -> "month"
                else -> ""
            }
            if (z.isNotEmpty()) { w.what = z; return w }
        }
        // ---- work ----
        // "delete mat karo", "do not delete": nothing at all is done
        if (NEG.containsMatchIn(l) && (has("del") || has("kick") || has("reset") || has("off") || has("onn") || gb != null || dy != null || has("re"))) { w.what = "no"; return w }
        if (has("trial") && has("del") && !u) { w.what = "cleantrial"; return w }
        if (has("trial") && !u) { w.what = "trial"; return w }
        if (!u && has("up") && Regex("\\bxray\\b").containsMatchIn(l)) { w.what = "xup"; return w }
        if (!u && has("ib") && !has("us") && (has("del") || has("off") || has("onn") || has("mk"))) { w.what = "ib"; return w }
        if (!u && REBOOT.containsMatchIn(l)) { w.what = "reboot"; return w }
        if (has("re") && !u) { w.what = "re"; return w }
        if (has("bk") && !u) { w.what = "bk"; return w }
        if (has("speed") && !u) { w.what = "speed"; return w }
        if (!u && has("fix") || !u && short && !has("onn")) { if (has("dark")) { w.what = "dark"; return w }; if (has("light")) { w.what = "light"; return w } }
        // almost the name of a user: asked back, never guessed
        val near = if (u) "" else ws.filter { it.length > 3 && it !in COMMON }.let { c -> c.firstNotNullOfOrNull { t -> all.firstOrNull { it.length > 3 && lev(t, it) == 1 } } ?: c.firstNotNullOfOrNull { t -> all.filter { it.startsWith(t) }.singleOrNull() } } ?: ""
        val one = u || near.isNotEmpty()
        val th = THD.containsMatchIn(l) || THG.containsMatchIn(l)
        val un = (u || !has("us")) && !has("exp") && !has("trial") && (has("del") && (th || gb != null || dy != null || THX.containsMatchIn(l)) || !has("del") && BACK.containsMatchIn(l) && (th || gb != null || dy != null || w.words < 6))
        if (gb == null && dy == null && (un || th && has("less") && n == null && has("plus") && (u || !has("us")))) {
            w.what = "back"; val d = THD.containsMatchIn(l); val g = THG.containsMatchIn(l); w.act = if (d && !g) "d" else if (g && !d) "g" else ""; return w
        }
        val a = when {
            // "his net is down" is a complaint, not an order
            u && has("off") && !has("fix") && DOWN.containsMatchIn(l) -> ""
            // "ali ka time khatam kar do", "ali ko expire kar do": he is switched off, that can be taken back
            u && ENDIT.containsMatchIn(l) -> "off"
            un -> if (gb != null) "gless" else "dless"
            has("del") && u && has("dev") && !has("us") -> "kick"
            has("del") -> "del"
            has("kick") -> "kick"
            has("reset") -> "reset"
            has("dev") && n != null && gb == null && dy == null && !(!u && Regex("\\b(kon|kaun|who|konsa|kis)\\b").containsMatchIn(l)) -> "dev"
            gb != null -> if (has("less")) "gless" else if (has("set") || has("fix") && !has("plus")) "lim" else "data"
            dy != null -> if (has("less")) "dless" else if (has("set") || has("fix") && !has("plus")) "dset" else "days"
            has("off") && (one || has("us")) -> "off"
            has("onn") && (one || has("us")) -> "on"
            else -> ""
        }
        w.num = when (a) { "gless", "lim", "data" -> gb ?: 0.0; "dless", "dset", "days" -> dy ?: 0.0; "dev" -> n ?: 0.0; else -> 0.0 }
        if (gb != null && dy != null && a in setOf("gless", "lim", "data")) { w.act2 = if (has("less") || un) "dless" else if (has("set") || has("fix") && !has("plus") || a == "lim") "dset" else "days"; w.num2 = dy }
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
        if (Regex("\\b(ek|1|one|same|single) account\\b").containsMatchIn(l) && has("dev")) { w.what = "multi"; return w }
        if (has("multi")) { w.what = "multi"; return w }
        if (has("bt")) { w.what = "bt"; return w }
        // "which server is slow" is about now; "the net is slow" is a question for the book
        if (has("load")) { w.what = "load"; w.sure = srv && Regex("\\b(kis|konsa|kaunsa|which|kaun|kon)\\b").containsMatchIn(l); w.weak = !srv && Regex("\\b(net|internet|speed)\\b").containsMatchIn(l); return w }
        if (has("exp")) { w.what = "exp"; return w }
        if (has("on")) { w.what = "on"; return w }
        if (has("up")) { w.what = "up"; return w }
        w.weak = true
        if (has("share")) { w.what = "share"; w.weak = Regex("\\b(nahi|not|cannot|can.?t|won.?t)\\b").containsMatchIn(l); return w }
        if (has("today")) { w.what = "today"; return w }
        if (has("can")) { w.what = "can"; w.weak = w.words > 9; return w }
        if (has("hi")) { w.what = "hi"; w.weak = w.words > 4; return w }
        if (has("check") || w.servers.isNotEmpty()) { w.what = "status"; w.sure = srv && (has("fix") || has("how") || has("news") || Regex("\\b(batao|dikhao|theek|masla|kaise hain)\\b").containsMatchIn(l)); w.weak = !w.sure; return w }
        return w
    }
}
