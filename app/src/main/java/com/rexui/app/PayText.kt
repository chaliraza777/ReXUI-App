package com.rexui.app

/** The texts of the payload guide: the same words as in the panel (English -> Persian, Russian, Chinese, Arabic). */
object PayText {
    private val T: Map<String, List<String>> = mapOf(
        "How to set up payloads" to listOf("راه‌اندازی پیلود", "Как настроить payload", "如何设置载荷", "كيفية إعداد البايلود"),
        "Server setup" to listOf("راه‌اندازی سرور", "Настройка сервера", "服务器设置", "إعداد الخادم"),
        "A payload is a short text that the app sends first, so that the network takes the connection for a normal website. Use it only where a direct connection does not work, because it makes everything a little slower." to listOf("پیلود متن کوتاهی است که برنامه اول می‌فرستد تا شبکه اتصال را یک سایت معمولی بداند. فقط جایی از آن استفاده کنید که اتصال مستقیم کار نمی‌کند، چون همه چیز را کمی کندتر می‌کند.", "Payload это короткий текст, который приложение отправляет первым, чтобы сеть приняла соединение за обычный сайт. Используйте его только там, где прямое соединение не работает: с ним всё немного медленнее.", "载荷是应用最先发送的一小段文字，让网络把连接当作普通网站。只在直接连接不可用时使用，因为它会让速度稍微变慢。", "البايلود نص قصير يرسله التطبيق أولاً حتى تظن الشبكة أن الاتصال موقع عادي. استخدمه فقط حيث لا يعمل الاتصال المباشر، لأنه يجعل كل شيء أبطأ قليلاً."),
        "Before you start" to listOf("پیش از شروع", "Перед началом", "开始之前", "قبل أن تبدأ"),
        "Turn on 443 mode in Settings → Network ports." to listOf("حالت 443 را در تنظیمات ← پورت‌های شبکه روشن کنید.", "Включите режим 443 в разделе Настройки → Сетевые порты.", "在 设置 → 网络端口 中开启 443 模式。", "شغّل وضع 443 من الإعدادات ← منافذ الشبكة."),
        "First make the config work without a payload. Then add the payload." to listOf("اول کانفیگ را بدون پیلود وصل کنید. بعد پیلود را اضافه کنید.", "Сначала добейтесь, чтобы конфиг работал без payload. Потом добавьте payload.", "先让配置在没有载荷时能用，然后再加载荷。", "اجعل الإعداد يعمل أولاً بدون بايلود، ثم أضف البايلود."),
        "The app must be able to send a payload. For V2Ray only some apps can do that." to listOf("برنامه باید بتواند پیلود بفرستد. برای V2Ray فقط بعضی برنامه‌ها این را دارند.", "Приложение должно уметь отправлять payload. Для V2Ray это умеют только некоторые приложения.", "应用必须支持发送载荷。对于 V2Ray，只有部分应用支持。", "يجب أن يكون التطبيق قادراً على إرسال بايلود. مع V2Ray بعض التطبيقات فقط تدعم ذلك."),
        "The path" to listOf("مسیر", "Путь", "路径", "المسار"),
        "The path tells the server what comes after the payload. With the wrong path it does not connect." to listOf("مسیر به سرور می‌گوید بعد از پیلود چه چیزی می‌آید. با مسیر اشتباه وصل نمی‌شود.", "Путь говорит серверу, что идёт после payload. С неверным путём соединения не будет.", "路径告诉服务器载荷之后是什么。路径错误就无法连接。", "المسار يخبر الخادم بما يأتي بعد البايلود. مع مسار خاطئ لن يتم الاتصال."),
        "Copy a payload" to listOf("کپی پیلود", "Скопируйте payload", "复制载荷", "انسخ بايلود"),
        "Start with Simple. When the network does not let it through, try the next one." to listOf("با «ساده» شروع کنید. اگر شبکه آن را رد نکرد، بعدی را امتحان کنید.", "Начните с «Простой». Если сеть его не пропускает, попробуйте следующий.", "先用“简单”。如果网络不放行，再试下一个。", "ابدأ بـ «بسيط». إذا لم تسمح به الشبكة، جرّب التالي."),
        "Simple" to listOf("ساده", "Простой", "简单", "بسيط"),
        "Browser-like" to listOf("شبیه مرورگر", "Как браузер", "类似浏览器", "مثل المتصفح"),
        "Full WebSocket" to listOf("وب‌سوکت کامل", "Полный WebSocket", "完整 WebSocket", "WebSocket كامل"),
        "In two parts" to listOf("در دو بخش", "В двух частях", "分两段发送", "على جزأين"),
        "For the CDN (Cloudflare)" to listOf("برای CDN (Cloudflare)", "Для CDN (Cloudflare)", "用于 CDN (Cloudflare)", "للـ CDN (Cloudflare)"),
        "What to write in the app" to listOf("در برنامه چه بنویسید", "Что вписать в приложение", "在应用中填写什么", "ماذا تكتب في التطبيق"),
        "Without the CDN" to listOf("بدون CDN", "Без CDN", "不用 CDN", "بدون CDN"),
        "With the CDN" to listOf("با CDN", "С CDN", "使用 CDN", "مع CDN"),
        "With an HTTP proxy" to listOf("با پروکسی HTTP", "С HTTP-прокси", "使用 HTTP 代理", "مع بروكسي HTTP"),
        "Address" to listOf("آدرس", "Адрес", "地址", "العنوان"),
        "Your server, port 443 or 80" to listOf("سرور شما، پورت 443 یا 80", "Ваш сервер, порт 443 или 80", "你的服务器，端口 443 或 80", "خادمك، المنفذ 443 أو 80"),
        "V2Ray: leave TLS and SNI as in the link. SSH: no TLS on port 80, with or without TLS on port 443." to listOf("V2Ray: TLS و SNI را مثل لینک نگه دارید. SSH: روی پورت 80 بدون TLS، روی پورت 443 با TLS یا بدون آن.", "V2Ray: TLS и SNI оставьте как в ссылке. SSH: на порту 80 без TLS, на порту 443 с TLS или без него.", "V2Ray：TLS 和 SNI 保持与链接一致。SSH：80 端口不用 TLS，443 端口用不用都可以。", "V2Ray: اترك TLS و SNI كما في الرابط. SSH: بدون TLS على المنفذ 80، ومع TLS أو بدونه على المنفذ 443."),
        "Your CDN domain, port 80" to listOf("دامنه CDN شما، پورت 80", "Ваш домен CDN, порт 80", "你的 CDN 域名，端口 80", "نطاق CDN الخاص بك، المنفذ 80"),
        "V2Ray: TLS stays on, and the SNI is the domain of your server, not the CDN domain. SSH and OpenVPN: no TLS." to listOf("V2Ray: TLS روشن می‌ماند و SNI دامنه سرور شماست، نه دامنه CDN. SSH و OpenVPN: بدون TLS.", "V2Ray: TLS остаётся включённым, а SNI это домен вашего сервера, а не домен CDN. SSH и OpenVPN: без TLS.", "V2Ray：TLS 保持开启，SNI 是你服务器的域名，不是 CDN 域名。SSH 和 OpenVPN：不用 TLS。", "V2Ray: يبقى TLS مفعّلاً، و SNI هو نطاق خادمك وليس نطاق CDN. ‏SSH و OpenVPN: بدون TLS."),
        "SSH and OpenVPN also work on port 443 with TLS. There the SNI is the CDN domain." to listOf("SSH و OpenVPN روی پورت 443 با TLS هم کار می‌کنند. آنجا SNI دامنه CDN است.", "SSH и OpenVPN работают и на порту 443 с TLS. Там SNI это домен CDN.", "SSH 和 OpenVPN 也可以用 443 端口加 TLS，此时 SNI 是 CDN 域名。", "يعمل SSH و OpenVPN أيضاً على المنفذ 443 مع TLS. هناك يكون SNI هو نطاق CDN."),
        "In Cloudflare: Always Use HTTPS off, WebSockets on, SSL/TLS mode Full." to listOf("در Cloudflare: گزینه Always Use HTTPS خاموش، WebSockets روشن، حالت SSL/TLS روی Full.", "В Cloudflare: Always Use HTTPS выключено, WebSockets включено, режим SSL/TLS Full.", "在 Cloudflare 中：关闭 Always Use HTTPS，开启 WebSockets，SSL/TLS 模式选 Full。", "في Cloudflare: ‏Always Use HTTPS مغلق، و WebSockets مفعّل، ووضع SSL/TLS هو Full."),
        "V2Ray through the CDN on port 443 needs no payload. Use the CDN link of the user." to listOf("V2Ray از راه CDN روی پورت 443 پیلود نمی‌خواهد. از لینک CDN کاربر استفاده کنید.", "V2Ray через CDN на порту 443 не требует payload. Используйте CDN-ссылку пользователя.", "V2Ray 走 CDN 的 443 端口不需要载荷，直接用用户的 CDN 链接。", "لا يحتاج V2Ray عبر CDN على المنفذ 443 إلى بايلود. استخدم رابط CDN الخاص بالمستخدم."),
        "Your server, port 443, with TLS" to listOf("سرور شما، پورت 443، با TLS", "Ваш сервер, порт 443, с TLS", "你的服务器，端口 443，使用 TLS", "خادمك، المنفذ 443، مع TLS"),
        "Write the address and port of the proxy into the proxy fields of the app. These two payloads have no path." to listOf("آدرس و پورت پروکسی را در بخش پروکسی برنامه بنویسید. این دو پیلود مسیر ندارند.", "Впишите адрес и порт прокси в поля прокси в приложении. У этих двух payload нет пути.", "把代理的地址和端口填入应用的代理栏。这两个载荷没有路径。", "اكتب عنوان البروكسي ومنفذه في خانات البروكسي في التطبيق. هذان البايلودان بلا مسار."),
        "Proxy of your network or company" to listOf("پروکسی شبکه یا شرکت شما", "Прокси вашей сети или компании", "你的网络或公司的代理", "بروكسي شبكتك أو شركتك"),
        "Proxy of this server" to listOf("پروکسی همین سرور", "Прокси этого сервера", "本服务器的代理", "بروكسي هذا الخادم"),
        "The proxy of this server runs together with OpenVPN. The panel can not see the real address of a V2Ray user who comes through it, so his device limit and IP bans do not work there." to listOf("پروکسی این سرور همراه OpenVPN کار می‌کند. پنل آدرس واقعی کاربر V2Ray را که از آن می‌آید نمی‌بیند، پس محدودیت دستگاه و مسدودی IP او آنجا کار نمی‌کند.", "Прокси этого сервера работает вместе с OpenVPN. Панель не видит настоящий адрес пользователя V2Ray, который идёт через него, поэтому его лимит устройств и блокировка IP там не действуют.", "本服务器的代理随 OpenVPN 一起运行。面板看不到经由它的 V2Ray 用户的真实地址，所以他的设备限制和 IP 封禁在那里不起作用。", "يعمل بروكسي هذا الخادم مع OpenVPN. لا ترى اللوحة العنوان الحقيقي لمستخدم V2Ray القادم عبره، لذلك لا يعمل حد الأجهزة وحظر IP معه هناك."),
        "Words in a payload" to listOf("کلمه‌های داخل پیلود", "Слова в payload", "载荷中的标记", "الكلمات داخل البايلود"),
        "The address in the config" to listOf("آدرس داخل کانفیگ", "Адрес из конфига", "配置中的地址", "العنوان الموجود في الإعداد"),
        "The address with the port" to listOf("آدرس همراه با پورت", "Адрес вместе с портом", "地址加端口", "العنوان مع المنفذ"),
        "A new line. A payload ends with two of them." to listOf("خط جدید. پیلود با دو تا از آن تمام می‌شود.", "Новая строка. Payload заканчивается двумя такими.", "换行。载荷以两个换行结尾。", "سطر جديد. ينتهي البايلود باثنين منه."),
        "The name of a browser" to listOf("نام یک مرورگر", "Имя браузера", "浏览器名称", "اسم متصفح"),
        "The rest is sent a moment later" to listOf("بقیه یک لحظه بعد فرستاده می‌شود", "Остальное отправляется чуть позже", "其余部分稍后发送", "يُرسل الباقي بعد لحظة"),
        "When it does not connect" to listOf("وقتی وصل نمی‌شود", "Если не подключается", "无法连接时", "عندما لا يتم الاتصال"),
        "101 comes, then it stops" to listOf("101 می‌آید، بعد قطع می‌شود", "Приходит 101, потом обрыв", "收到 101 后中断", "يصل 101 ثم يتوقف"),
        "The path is wrong, or 443 mode is off." to listOf("مسیر اشتباه است یا حالت 443 خاموش است.", "Неверный путь, или режим 443 выключен.", "路径错误，或 443 模式未开启。", "المسار خاطئ، أو وضع 443 مغلق."),
        "Turn off Always Use HTTPS in Cloudflare." to listOf("گزینه Always Use HTTPS را در Cloudflare خاموش کنید.", "Выключите Always Use HTTPS в Cloudflare.", "在 Cloudflare 中关闭 Always Use HTTPS。", "أغلق Always Use HTTPS في Cloudflare."),
        "The payload is not complete. Copy it again." to listOf("پیلود کامل نیست. دوباره کپی کنید.", "Payload неполный. Скопируйте его ещё раз.", "载荷不完整，请重新复制。", "البايلود غير مكتمل. انسخه مرة أخرى."),
        "The proxy does not allow this address. For the proxy of this server the payload must say 127.0.0.1:443." to listOf("پروکسی این آدرس را اجازه نمی‌دهد. برای پروکسی این سرور باید در پیلود 127.0.0.1:443 باشد.", "Прокси не разрешает этот адрес. Для прокси этого сервера в payload должно быть 127.0.0.1:443.", "代理不允许此地址。使用本服务器的代理时，载荷中必须写 127.0.0.1:443。", "البروكسي لا يسمح بهذا العنوان. مع بروكسي هذا الخادم يجب أن يحتوي البايلود على 127.0.0.1:443."),
        "The proxy wants a username and password." to listOf("پروکسی نام کاربری و رمز می‌خواهد.", "Прокси требует имя пользователя и пароль.", "代理需要用户名和密码。", "البروكسي يطلب اسم مستخدم وكلمة مرور."),
        "Certificate error" to listOf("خطای گواهی", "Ошибка сертификата", "证书错误", "خطأ في الشهادة"),
        "The SNI must be the domain of your server." to listOf("SNI باید دامنه سرور شما باشد.", "SNI должен быть доменом вашего сервера.", "SNI 必须是你服务器的域名。", "يجب أن يكون SNI هو نطاق خادمك."),
        "Nothing works" to listOf("هیچ چیز کار نمی‌کند", "Ничего не работает", "全都不行", "لا شيء يعمل"),
        "Try the config without payload and proxy. When that fails too, the payload is not the reason." to listOf("کانفیگ را بدون پیلود و پروکسی امتحان کنید. اگر آن هم وصل نشد، مشکل از پیلود نیست.", "Проверьте конфиг без payload и прокси. Если и так не работает, дело не в payload.", "先不用载荷和代理测试配置。如果也不行，问题就不在载荷。", "جرّب الإعداد بدون بايلود وبروكسي. إذا فشل أيضاً، فالسبب ليس البايلود."),
        "What do you connect with?" to listOf("با چه چیزی وصل می‌شوید؟", "Чем вы подключаетесь?", "你用什么连接？", "بماذا تتصل؟"),
        "Made by" to listOf("ساخته", "Создали", "作者", "من صنع"),
        "Copy" to listOf("کپی", "Копировать", "复制", "نسخ"),
        "HTTP proxy" to listOf("پروکسی HTTP", "HTTP-прокси", "HTTP 代理", "بروكسي HTTP"),
    )
    /** [en] in the language of the app */
    fun t(c: android.content.Context, en: String): String {
        val i = when (c.resources.configuration.locales[0].language) { "fa" -> 0; "ru" -> 1; "zh" -> 2; "ar" -> 3; else -> return en }
        return T[en]?.getOrNull(i) ?: en
    }
    fun all() = T
}
