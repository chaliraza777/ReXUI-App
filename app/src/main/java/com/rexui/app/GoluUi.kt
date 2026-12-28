package com.rexui.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/** The little ghost that floats above the + button on every tab. A tap opens the talk, holding moves it. */
object Ghost {
    /** what needs a look on all servers, shown as a red number */
    private var count = 0
    private var badge = java.lang.ref.WeakReference<TextView>(null)
    fun problems(n: Int) { count = n; badge.get()?.let { show(it) } }
    private fun show(t: TextView) { t.put(if (count > 9) "9+" else count.toString()); t.visibility = if (count > 0) View.VISIBLE else View.GONE }

    fun attach(a: Activity, frame: FrameLayout, fab: Boolean) {
        if (a !is AppCompatActivity || !Chat.shown(a)) return
        Chat.host(a)
        val size = a.dp(64)
        val img = GoluView(a)
        val box = FrameLayout(a)
        img.contentDescription = a.getString(R.string.golu)
        box.addView(img, FrameLayout.LayoutParams(size, size))
        val bd = a.label("", 10f, Color.WHITE, true)
        bd.gravity = Gravity.CENTER
        bd.background = com.rexui.app.box(C.red, a.dp(9).toFloat(), C.bg, a.dp(2))
        bd.minWidth = a.dp(19)
        box.addView(bd, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, a.dp(19), Gravity.TOP or Gravity.END))
        badge = java.lang.ref.WeakReference(bd); show(bd)
        box.elevation = a.dp(10).toFloat()
        box.outlineProvider = null   // it has its own shape: no square shadow
        val lp = FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.END)
        lp.setMargins(0, 0, a.dp(14), a.dp(if (fab) 82 else 16))
        frame.addView(box, lp)
        // Its bed: where the user put it on this tab (kept as a part of the screen, so it fits a turned phone too), else the
        // top card of the servers. On the other tabs that place is taken: there it sleeps at the + button.
        val pr = a.getSharedPreferences("rexui", android.content.Context.MODE_PRIVATE)
        var held = false
        val main = a is MainActivity; val tab = a.componentName.shortClassName
        fun bed(): Pair<Float, Float>? {
            fun at(k: String) = pr.getFloat("golu_x$k", -1f).let { if (it < 0) null else it to pr.getFloat("golu_y$k", 0f) }
            return at(tab) ?: at("")?.takeIf { main || it.second > 0.2f } ?: if (main) 0.46f to 0f else null
        }
        fun place(fly: Boolean = false) {
            if (frame.width == 0) return
            val b = if (Mood.fresh) null else bed()
            val x = if (b == null) box.left.toFloat() else b.first.coerceIn(0f, 1f) * (frame.width - size)
            val y = if (b == null) box.top.toFloat() else b.second.coerceIn(0f, 1f) * (frame.height - size)
            box.animate().cancel()
            if (fly && android.animation.ValueAnimator.areAnimatorsEnabled()) box.animate().x(x).y(y).setDuration(1500).setInterpolator(android.view.animation.AccelerateDecelerateInterpolator()).start()
            else { box.x = x; box.y = y }
        }
        img.onShown = { frame.post { place() } }
        img.onTired = { if (Mood.fresh && !held) { Mood.fresh = false; place(true) } }
        frame.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) frame.post { place() } }
        var sx = 0f; var sy = 0f; var bx = 0f; var by = 0f; var moved = false
        val shake = Shake(a.dp(16).toFloat())
        box.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { held = true; v.animate().cancel(); Mood.touch(); shake.start(e.rawX, e.rawY); sx = e.rawX; sy = e.rawY; bx = v.x; by = v.y; moved = false; img.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start() }
                MotionEvent.ACTION_MOVE -> {
                    if (shake.move(e.rawX, e.rawY, e.eventTime)) Mood.shaken()
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (!moved && Math.hypot(dx.toDouble(), dy.toDouble()) > a.dp(9)) { moved = true; v.parent.requestDisallowInterceptTouchEvent(true) }
                    if (moved) { v.x = (bx + dx).coerceIn(0f, maxOf(0, frame.width - size).toFloat()); v.y = (by + dy).coerceIn(0f, maxOf(0, frame.height - size).toFloat()) }
                }
                MotionEvent.ACTION_UP -> {
                    held = false
                    img.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                    if (moved) { Mood.fresh = false; pr.edit().putFloat("golu_x$tab", v.x / maxOf(1, frame.width - size)).putFloat("golu_y$tab", v.y / maxOf(1, frame.height - size)).apply() }
                    else v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> { held = false; img.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }
            }
            true
        }
        box.setOnClickListener { Talk.open(a) }
        if (Chat.reopen) { Chat.reopen = false; frame.post { if (!a.isFinishing && !a.isDestroyed) Talk.open(a) } }
    }
}

/** The window of the talk: over the lower part of the screen, inside the app. */
object Talk {
    private const val VOICE = 909
    private var typed = ""   // what was not sent yet stays

    fun open(a: AppCompatActivity) {
        val top = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (top.findViewWithTag<View>("golu") != null) return
        Chat.host(a)
        val match = ViewGroup.LayoutParams.MATCH_PARENT; val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val tall = (a.resources.displayMetrics.heightPixels * 0.8f).toInt()

        // the dark behind it; the sheet sits at the bottom and gets smaller when the keyboard comes
        val back = object : FrameLayout(a) {
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(w, h)
                val s = getChildAt(0) ?: return
                s.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(minOf(tall, measuredHeight), MeasureSpec.EXACTLY))
            }
        }
        back.tag = "golu"
        back.setBackgroundColor(0x99000000.toInt())
        back.elevation = a.dp(30).toFloat()
        back.isClickable = true
        val sheet = LinearLayout(a)
        sheet.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable(); bg.setColor(C.card); val r = a.dp(24).toFloat(); bg.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        sheet.background = bg
        sheet.isClickable = true
        back.addView(sheet, FrameLayout.LayoutParams(match, match, Gravity.BOTTOM))

        // ---- head ----
        val head = LinearLayout(a)
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(a.dp(14), a.dp(10), a.dp(10), a.dp(8))
        val gi = GoluView(a); gi.setOnClickListener { Mood.touch() }
        head.addView(gi, LinearLayout.LayoutParams(a.dp(50), a.dp(50)))
        val hc = LinearLayout(a); hc.orientation = LinearLayout.VERTICAL; hc.setPadding(a.dp(9), 0, a.dp(6), 0)
        hc.addView(a.label(a.getString(R.string.golu), 17f, C.text, true))
        val n = Store.load(a).size
        hc.addView(a.label("● " + a.getString(R.string.tab_servers) + ": " + n, 12f, if (n > 0) C.green else C.muted))
        head.addView(hc, LinearLayout.LayoutParams(0, wrap, 1f))
        fun small(ic: String, what: Int, go: () -> Unit) { val b = a.sym(ic, 20, C.muted); b.contentDescription = a.getString(what); b.background = a.press(C.card2, a.dp(13).toFloat()); b.setOnClickListener { go() }; head.addView(b, LinearLayout.LayoutParams(a.dp(40), a.dp(40)).also { it.marginStart = a.dp(8) }) }
        sheet.addView(head)
        val line = View(a); line.setBackgroundColor(C.line); sheet.addView(line, LinearLayout.LayoutParams(match, 1))

        // ---- talk ----
        val log = LinearLayout(a); log.orientation = LinearLayout.VERTICAL; log.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(12))
        val sc = ScrollView(a); sc.isFillViewport = true
        sc.addView(log)
        sheet.addView(sc, LinearLayout.LayoutParams(match, 0, 1f))

        // ---- write or speak ----
        val row = LinearLayout(a); row.gravity = Gravity.CENTER_VERTICAL; row.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(12))
        val e: EditText = a.input(Chat.say(R.string.gc_hint), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, typed)
        e.background = box(C.card2, a.dp(23).toFloat(), C.line, 1)
        e.setPadding(a.dp(17), a.dp(12), a.dp(17), a.dp(12))
        e.imeOptions = EditorInfo.IME_ACTION_SEND
        e.filters = arrayOf(android.text.InputFilter.LengthFilter(300))
        row.addView(e, LinearLayout.LayoutParams(0, wrap, 1f))
        fun round(ic: String, what: Int, p: Pair<Int, Int>, go: () -> Unit) { val b = a.sym(ic, 21, Color.WHITE); b.contentDescription = a.getString(what); b.background = a.solid(p, 23); b.setOnClickListener { go() }; row.addView(b, LinearLayout.LayoutParams(a.dp(46), a.dp(46)).also { it.marginStart = a.dp(8) }) }
        fun send() { val t = e.text.toString().trim(); if (t.isEmpty() || Chat.busy) return; e.setText(""); typed = ""; Chat.hear(t) }
        round("🎤", R.string.gc_hint, 0xFF2CC58C.toInt() to 0xFF08784F.toInt()) { listen(a) }
        round("↑", R.string.gc_yes, 0xFF9D6EFF.toInt() to 0xFF5423D2.toInt()) { send() }
        e.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { send(); true } else false }
        sheet.addView(row)

        val h = Handler(Looper.getMainLooper())
        var dots: TextView? = null
        fun down() = sc.post { sc.scrollTo(0, log.height) }
        fun draw() {
            log.removeAllViews(); dots = null
            for (m in Chat.log) log.addView(bubble(a, m))
            if (Chat.busy) {
                val t = a.label("●  ●  ●", 13f, C.accent, true); t.setPadding(a.dp(6), a.dp(12), 0, a.dp(6)); log.addView(t); dots = t
            }
            e.hint = Chat.say(R.string.gc_hint)
            down()
        }
        val beat = object : Runnable {
            var i = 0
            override fun run() {
                i++
                dots?.let { t -> val s = ((System.currentTimeMillis() - Chat.since) / 1000).toInt()
                    t.text = listOf("●  ○  ○", "○  ●  ○", "○  ○  ●")[i % 3] + (if (s > 2) "   $s s" else "") }
                gi.translationY = if (Chat.busy && i % 2 == 0) -a.dp(3).toFloat() else 0f
                h.postDelayed(this, 350)
            }
        }
        val mode = a.window.attributes.softInputMode
        var gone = false
        var backKey: OnBackPressedCallback? = null
        fun close() {
            if (gone) return
            gone = true; typed = e.text.toString()
            h.removeCallbacks(beat); Chat.changed = null; Chat.close = null; backKey?.remove()
            (a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(e.windowToken, 0)
            a.window.setSoftInputMode(mode)
            back.animate().alpha(0f).setDuration(140).withEndAction { top.removeView(back) }.start()
        }
        small("↺", R.string.gc_new) { Chat.clear() }
        small("✕", R.string.cancel) { close() }
        back.setOnClickListener { close() }
        val bk = object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { close() } }
        backKey = bk
        a.onBackPressedDispatcher.addCallback(a, bk)
        back.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { h.removeCallbacks(beat); if (!gone) { gone = true; typed = e.text.toString(); Chat.changed = null; Chat.close = null
                if (a.isChangingConfigurations && a !is GoluActivity) Chat.reopen = true } }   // turned phone: it opens again on the new screen
        })
        @Suppress("DEPRECATION")
        a.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
        Chat.changed = { if (!gone && !a.isDestroyed) draw() }
        Chat.close = { close() }
        top.addView(back, ViewGroup.LayoutParams(match, match))
        back.alpha = 0f; sheet.translationY = a.dp(60).toFloat()
        back.animate().alpha(1f).setDuration(150).start()
        sheet.animate().translationY(0f).setDuration(220).start()
        sc.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) down() }   // the keyboard came: the last words stay in view
        h.post(beat)
        Chat.hello(); draw()
    }

    // ---- one message ----
    private fun bubble(a: Activity, m: Chat.Msg): View {
        val match = ViewGroup.LayoutParams.MATCH_PARENT; val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val line = LinearLayout(a)
        line.gravity = if (m.me) Gravity.END else Gravity.START
        val b = LinearLayout(a); b.orientation = LinearLayout.VERTICAL
        val r = a.dp(17).toFloat(); val s = a.dp(5).toFloat()
        val rtl = a.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val g = GradientDrawable(); g.setColor(if (m.me) C.fill else C.card2)
        val right = m.me != rtl
        g.cornerRadii = if (right) floatArrayOf(r, r, r, r, s, s, r, r) else floatArrayOf(r, r, r, r, r, r, s, s)
        b.background = g
        b.setPadding(a.dp(13), a.dp(9), a.dp(13), a.dp(10))
        val wide = m.bits.any { it !is Bit.Text }
        for ((i, x) in m.bits.withIndex()) {
            val v: View = when (x) {
                is Bit.Text -> a.label(x.t, if (x.style == 2) 12f else 15f, if (m.me) Color.WHITE else when (x.style) { 2 -> C.muted; 3 -> C.green; 4 -> C.red; else -> C.text }, x.style == 1).also { v -> if (x.style < 2) v.setOnLongClickListener { a.copySecret(x.t); true } }
                is Bit.Check -> check(a, x)
                is Bit.Row -> row(a, x)
                is Bit.Btns -> if (m.old) continue else btns(a, x)
            }
            b.addView(v, LinearLayout.LayoutParams(if (wide) match else wrap, wrap).also { if (i > 0) it.topMargin = a.dp(if (x is Bit.Btns) 10 else if (x is Bit.Row) 3 else 6) })
        }
        val max = (a.resources.displayMetrics.widthPixels * (if (wide) 0.92f else 0.82f)).toInt() - a.dp(12)
        if (wide) line.addView(b, LinearLayout.LayoutParams(minOf(max, a.dp(460)), wrap))
        else { for (i in 0 until b.childCount) (b.getChildAt(i) as? TextView)?.maxWidth = max - a.dp(26); line.addView(b, LinearLayout.LayoutParams(wrap, wrap)) }
        line.layoutParams = LinearLayout.LayoutParams(match, wrap).also { it.topMargin = a.dp(9) }
        if (m.old && !m.me) line.alpha = 0.78f
        return line
    }

    private fun check(a: Activity, x: Bit.Check): View {
        val l = LinearLayout(a)
        l.addView(a.label(if (x.state == 0) "✓" else if (x.state == 1) "●" else "✕", 14f, if (x.state == 0) C.green else if (x.state == 1) C.amber else C.red, true), LinearLayout.LayoutParams(a.dp(21), ViewGroup.LayoutParams.WRAP_CONTENT))
        l.addView(a.label(x.t, 14f, C.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val go = x.go
        if (go != null) { l.background = a.press(C.card2, a.dp(10).toFloat()); l.setPadding(0, a.dp(4), 0, a.dp(4)); l.setOnClickListener { if (!Chat.busy) go() } }
        return l
    }

    private fun row(a: Activity, x: Bit.Row): View {
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val o = LinearLayout(a); o.orientation = LinearLayout.VERTICAL
        val go = x.go
        if (go != null) { o.background = a.press(C.card, a.dp(12).toFloat(), C.line, 1); o.setPadding(a.dp(11), a.dp(8), a.dp(11), a.dp(8)); o.setOnClickListener { if (!Chat.busy) go() } }
        else o.setPadding(0, a.dp(3), 0, a.dp(3))
        val l = LinearLayout(a); l.gravity = Gravity.CENTER_VERTICAL
        val t = LinearLayout(a); t.orientation = LinearLayout.VERTICAL
        t.addView(a.label(x.name, 15f, if (go != null || x.small.isNotEmpty()) C.text else C.muted, go != null))
        if (x.small.isNotEmpty()) t.addView(a.label(x.small, 12f, C.muted))
        l.addView(t, LinearLayout.LayoutParams(0, wrap, 1f))
        val v = a.label(x.value, 13f, if (x.col == 1) C.green else if (x.col == 2) C.amber else C.text, true)
        v.gravity = Gravity.END; v.setPadding(a.dp(8), 0, 0, 0); v.maxWidth = a.dp(150)
        l.addView(v)
        o.addView(l)
        if (x.bar >= 0) o.addView(a.pbar(x.bar, if (x.calm) C.accent else barColor(x.bar)), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, a.dp(5)).also { it.topMargin = a.dp(6) })
        return o
    }

    private fun btns(a: Activity, x: Bit.Btns): View {
        val f = FlowRow(a)
        for (b in x.l) {
            val t = a.label(b.t, 14f, if (b.style == 0) C.text else Color.WHITE, b.style != 0)
            val col = when (b.style) { 1 -> C.fill; 2 -> if (C.light) C.red else 0xFFC81F3E.toInt(); else -> C.card }
            t.background = a.press(col, a.dp(17).toFloat(), if (b.style == 0) C.line else col, 1)
            t.setPadding(a.dp(14), a.dp(8), a.dp(14), a.dp(9))
            t.setOnClickListener { if (!Chat.busy) b.go() }
            f.addView(t)
        }
        return f
    }

    // ---- voice: the phone's own speech window; the app itself has no access to the microphone ----
    private fun listen(a: Activity) {
        val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, a.getString(R.string.golu))
        if (Chat.inRoman()) i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "en-IN")   // writes Hindi and Urdu words in Roman letters
        try { @Suppress("DEPRECATION") a.startActivityForResult(i, VOICE) }
        catch (e: Exception) { android.widget.Toast.makeText(a, Chat.say(R.string.gc_nomic), android.widget.Toast.LENGTH_LONG).show() }
    }
    fun heard(code: Int, result: Int, d: Intent?): Boolean {
        if (code != VOICE) return false
        if (result == Activity.RESULT_OK) d?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { Chat.hear(it) }
        return true
    }
}
