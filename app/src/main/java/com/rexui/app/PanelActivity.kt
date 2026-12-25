package com.rexui.app

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.Menu
import android.view.MenuItem
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URLConnection

class PanelActivity : Base() {
    private lateinit var wv: WebView
    private lateinit var s: Server
    private var tried = false
    private var allowInject = false
    private var loginRetry = false
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private val pend = mutableListOf<SslErrorHandler>()
    private var asking = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv = Store.get(this, intent.getStringExtra("id") ?: "")
        if (sv == null) { finish(); return }
        s = sv
        title = Net.flag(s.cc) + "  " + s.name
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        wv = WebView(this)
        wv.setBackgroundColor(C.bg)
        val frame = android.widget.FrameLayout(this)
        val full = android.view.ViewGroup.LayoutParams.MATCH_PARENT
        frame.addView(wv, android.widget.FrameLayout.LayoutParams(full, full))
        cover = android.widget.LinearLayout(this)
        cover.orientation = android.widget.LinearLayout.VERTICAL
        cover.gravity = android.view.Gravity.CENTER
        cover.setBackgroundColor(C.bg)
        cover.isClickable = true
        frame.addView(cover, android.widget.FrameLayout.LayoutParams(full, full))
        bar = Bar(this)
        frame.addView(bar, android.widget.FrameLayout.LayoutParams(full, dp(3)))
        setContentView(frame)
        waiting()
        val st = wv.settings
        st.javaScriptEnabled = true
        st.domStorageEnabled = true
        st.setSupportMultipleWindows(false)
        st.allowFileAccess = false
        st.allowContentAccess = false
        st.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        st.setGeolocationEnabled(false)
        CookieManager.getInstance().setAcceptCookie(true)
        wv.addJavascriptInterface(Bridge(), "RxApp")
        applyDesktop()

        wv.webViewClient = object : WebViewClient() {
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                // only the panel itself may be trusted by hand: another site's bad certificate must not become the saved one
                if (!same(Uri.parse(error.url ?: ""))) { handler.cancel(); return }
                val fp = certFp(error.certificate)
                if (fp != null && s.pin.isNotEmpty() && fp == s.pin) { handler.proceed(); return }
                pend.add(handler)
                if (asking) return
                asking = true
                AlertDialog.Builder(this@PanelActivity)
                    .setTitle(R.string.cert_title)
                    .setMessage(R.string.cert_msg)
                    .setCancelable(false)
                    .setPositiveButton(R.string.yes_continue) { _, _ ->
                        if (fp != null) { s.pin = fp; Store.put(this@PanelActivity, s) }
                        pend.forEach { it.proceed() }; pend.clear(); asking = false
                    }
                    .setNegativeButton(R.string.no_cancel) { _, _ ->
                        pend.forEach { it.cancel() }; pend.clear(); asking = false; finish()
                    }
                    .show()
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (same(u)) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { }
                return true
            }

            /** Low memory: Android ended the page's process. Without this the whole app would close. */
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                if (!isFinishing && !isDestroyed) { Toast.makeText(applicationContext, R.string.panel_again, Toast.LENGTH_LONG).show(); finish() }
                return true
            }

            override fun onPageCommitVisible(view: WebView, url: String?) { if (!failed) cover.visibility = android.view.View.GONE }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) { failed = true; trouble() }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(HELPERS, null)
                view.evaluateJavascript(CALM, null)
                if (Store.flag(this@PanelActivity, "desktop")) view.evaluateJavascript(
                    "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m)}m.content='width=1280'})()", null)
                if (!allowInject && (url ?: "").startsWith(s.url))
                    view.evaluateJavascript("(function(){var f=document.getElementById('lf'),a=document.getElementById('app');if(f&&f.offsetParent!==null&&(!a||a.hidden))RxApp.loginNeeded()})()", null)
                if (intent.getBooleanExtra("golu", false) && (url ?: "").startsWith(s.url)) view.evaluateJavascript(GOLU, null)
                if (allowInject && (url ?: "").startsWith(s.url)) {
                    view.evaluateJavascript(
                        "rxLogin(" + JSONObject.quote(s.user) + "," + JSONObject.quote(s.pass) + "," + (!tried) + ")", null
                    )
                    tried = true
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                bar.f = p / 100f
                bar.visibility = if (p >= 100) android.view.View.GONE else android.view.View.VISIBLE
            }

            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                return try {
                    startActivityForResult(params.createIntent(), 7)
                    true
                } catch (e: Exception) {
                    fileCb = null
                    false
                }
            }
        }

        wv.setDownloadListener { url, _, cd, mime, _ ->
            val n = URLUtil.guessFileName(url, cd, mime)
            wv.evaluateJavascript("rxDl(" + JSONObject.quote(url) + "," + JSONObject.quote(n) + ")", null)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (wv.canGoBack()) wv.goBack() else finish()
            }
        })

        if (savedInstanceState == null || wv.restoreState(savedInstanceState) == null) startPanel()   // nothing to restore: open it fresh
    }

    /** Check the certificate and log in natively first, so the password is not given to the page.
     *  Only if that cannot log in (2FA/captcha) does the page get the old auto-fill. */
    private fun startPanel() {
        failed = false; allowInject = false   // decided again below: after a network break the password must not go to the page for no reason
        waiting()
        Thread {
            var changedPin: String? = null
            var changedPinned = false
            try {
                if (s.pin.isNotEmpty()) {
                    val r = Net.req(s.url, "", timeout = 10000, tofu = true)
                    if (r.pin.isNotEmpty() && r.pin != s.pin) { changedPin = r.pin; changedPinned = r.pinned }
                }
                if (changedPin == null) {
                    val ck = try { CookieManager.getInstance().getCookie(s.url) } catch (e: Exception) { null }
                    if (ck.isNullOrEmpty() || !ck.contains("sid=")) {
                        Api.login(s, ck)
                    }
                }
            } catch (e: Exception) { allowInject = true }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val np = changedPin
                if (np != null) {
                    AlertDialog.Builder(this)
                        .setTitle(R.string.cert_title).setMessage(R.string.cert_msg).setCancelable(false)
                        .setPositiveButton(R.string.yes_continue) { _, _ ->
                            s.pin = if (changedPinned) np else ""; Store.put(this, s); startPanel()
                        }
                        .setNegativeButton(R.string.no_cancel) { _, _ -> finish() }.show()
                } else wv.loadUrl(s.url)
            }
        }.start()
    }

    private fun same(u: Uri): Boolean {
        val b = Uri.parse(s.url)
        fun port(x: Uri) = if (x.port > 0) x.port else 443   // the page's address never shows ":443", a saved link may
        return u.scheme == b.scheme && u.host.equals(b.host, true) && port(u) == port(b)
    }

    private fun certFp(c: SslCertificate?): String? {
        if (c == null) return null
        if (Build.VERSION.SDK_INT >= 29) {
            c.x509Certificate?.let { return Net.sha256(it.encoded) }
        }
        val b = SslCertificate.saveState(c).getByteArray("x509-certificate") ?: return null
        return Net.sha256(b)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7) {
            fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCb = null
        }
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onPause() { super.onPause(); CookieManager.getInstance().flush() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::wv.isInitialized) wv.saveState(outState)
    }

    override fun onDestroy() {
        if (::wv.isInitialized) wv.destroy()
        super.onDestroy()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        for ((id, ic) in listOf(2 to (if (Store.flag(this, "desktop")) "📱" else "🖥"), 1 to "↻")) {
            val m = menu.add(0, id, id, ic)
            val b = sym(ic, 21, C.accent)
            b.layoutParams = android.view.ViewGroup.LayoutParams(dp(48), dp(48))
            b.setOnClickListener { tap(id) }
            m.setActionView(b)
            m.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
        return true
    }

    private lateinit var cover: android.widget.LinearLayout
    private lateinit var bar: Bar
    private var failed = false

    private fun tap(id: Int) {
        intent.removeExtra("golu")   // a reload shows the page, not the assistant again
        if (id == 2) {
            Store.setFlagTo(this, "desktop", !Store.flag(this, "desktop"))
            applyDesktop(); invalidateOptionsMenu()
        }
        if (failed || wv.url == null) startPanel() else wv.reload()
    }

    /** Server name and flag while the panel opens, instead of an empty white page. */
    private fun waiting() = say(Net.flag(s.cc), getString(R.string.checking), false)

    private fun trouble() = say("⚠", getString(R.string.offline), true)

    private fun say(ic: String, t: String, retry: Boolean) {
        cover.removeAllViews()
        val wrap = android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        fun put(v: android.view.View, top: Int, w: Int = wrap, h: Int = wrap) { val lp = android.widget.LinearLayout.LayoutParams(w, h); lp.topMargin = dp(top); lp.gravity = android.view.Gravity.CENTER_HORIZONTAL; cover.addView(v, lp) }
        put(sym(ic, 46, C.accent), 0, dp(72), dp(60))
        put(label(s.name, 20f, C.text, true), 10)
        put(label(t, 14f, C.muted), 6)
        if (retry) put(button(getString(R.string.retry), true).also { it.setOnClickListener { startPanel() } }, 22, dp(170), dp(48))
        cover.visibility = android.view.View.VISIBLE
    }

    /** Desktop mode: wide page like on a computer, zoom with two fingers. */
    private fun applyDesktop() {
        val on = Store.flag(this, "desktop")
        val st = wv.settings
        st.userAgentString = if (on) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36" else null
        st.useWideViewPort = true   // the page decides its width (phone or 1280 px): no zoom jump when a box is tapped
        st.loadWithOverviewMode = on
        st.setSupportZoom(on)
        st.builtInZoomControls = on
        st.displayZoomControls = false
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> { finish(); return true }
            1, 2 -> { tap(item.itemId); return true }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun cleanName(n: String) = n.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "download" }

    private fun saveFile(name0: String, mime0: String, b64: String) {
        // nothing came (no internet, session over): say so, do not save an empty file
        if (b64.isEmpty() || b64.length > 48 * 1024 * 1024) { Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show(); return }
        val name = cleanName(name0)
        val mime = mime0.ifEmpty { URLConnection.guessContentTypeFromName(name) ?: "application/octet-stream" }
        try {
            val data = Base64.decode(b64, Base64.DEFAULT)
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues()
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime)
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ReXUI")
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw Exception("insert")
                contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: throw Exception("open")
                Toast.makeText(this, getString(R.string.saved_to, name), Toast.LENGTH_LONG).show()
            } else {
                shareBytes(name, mime, data, "")
            }
        } catch (e: Exception) {
            Toast.makeText(this, R.string.download_fail, Toast.LENGTH_LONG).show()
        }
    }

    private fun shareBytes(name: String, mime: String, data: ByteArray, text: String) {
        val dir = File(cacheDir, "share")
        dir.mkdirs()
        val f = File(dir, cleanName(name))
        f.writeBytes(data)
        val uri = FileProvider.getUriForFile(this, "com.rexui.app.files", f)
        val i = Intent(Intent.ACTION_SEND)
            .setType(mime.ifEmpty { "application/octet-stream" })
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (text.isNotEmpty()) i.putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(i, null))
    }

    /** Called from the panel page (JavaScript). Only the panel's own pages are loaded in this WebView. */
    inner class Bridge {
        /** only the panel's own page may use these */
        private fun ok() = try {
            val u = Uri.parse(wv.url ?: ""); val b = Uri.parse(s.url)
            same(u) && (u.path ?: "").startsWith(b.path ?: "/")
        } catch (e: Exception) { false }

        @JavascriptInterface
        fun loginNeeded() = runOnUiThread {   // the page's address may only be read on the main thread
            if (isFinishing || isDestroyed || !ok() || loginRetry) return@runOnUiThread
            loginRetry = true
            Thread {
                try {
                    Api.login(s, try { CookieManager.getInstance().getCookie(s.url) } catch (e: Exception) { null })
                } catch (e: Exception) { allowInject = true }
                runOnUiThread { if (!isFinishing && !isDestroyed) wv.reload() }
            }.start()
        }

        @JavascriptInterface
        fun save(name: String, mime: String, b64: String) { runOnUiThread { if (ok()) saveFile(name, mime, b64) } }

        @JavascriptInterface
        fun shareText(t: String) {
            runOnUiThread {
                if (!ok()) return@runOnUiThread
                try {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null))
                } catch (e: Exception) { }
            }
        }

        @JavascriptInterface
        fun shareFile(name: String, mime: String, b64: String, text: String) {
            runOnUiThread {
                if (!ok()) return@runOnUiThread
                try { shareBytes(name, mime, Base64.decode(b64, Base64.DEFAULT), text) } catch (e: Exception) { }
            }
        }

        @JavascriptInterface
        fun copy(t: String) {
            runOnUiThread {
                if (!ok()) return@runOnUiThread
                copySecret(t)
            }
        }
    }

    companion object {
        /**
         * The phone zooms far into a wide page when a text box is tapped. While a box is in use the zoom is held
         * where the user left it; two-finger zoom comes back after typing.
         */
        private val CALM = """
(function(){
if(window.__calm)return;window.__calm=1;
var F='input,textarea,select,[contenteditable=true]',keep=null;
function meta(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';m.content='width=device-width';document.head.appendChild(m)}return m}
function hold(e){var t=e.target&&e.target.closest&&e.target.closest(F);if(!t||keep!==null||/^(checkbox|radio|button|submit|file|range|color)${'$'}/.test(t.type||''))return;
var m=meta(),z=((window.visualViewport&&visualViewport.scale)||1).toFixed(4);keep=m.content;
m.content=keep.split(',').filter(function(p){return !/scale|scalable/.test(p)}).concat(['minimum-scale='+z,'maximum-scale='+z]).join(',')}
function free(){setTimeout(function(){var a=document.activeElement;if(keep!==null&&!(a&&a.matches&&a.matches(F))){meta().content=keep;keep=null}},400)}
document.addEventListener('touchstart',hold,{capture:true,passive:true});document.addEventListener('focusin',hold,true);
document.addEventListener('touchend',free,true);document.addEventListener('focusout',free,true);
})();
""".trimIndent()

        /** Opens Rex Assistant once, when the panel is logged in and its button is there. A panel without it just opens. */
        private val GOLU = """
(function(){if(window.__golu)return;window.__golu=1;var n=0,t=setInterval(function(){n++;
var a=document.getElementById('app'),b=document.getElementById('gob'),p=document.getElementById('gop'),l=document.querySelector('#pg *');
if(a&&!a.hidden&&b&&p&&l){clearInterval(t);setTimeout(function(){if(p.hidden){b.dataset.m='';b.click()}},500)}
if(n>240)clearInterval(t)},250)})();
""".trimIndent()

        /** Downloads (blob/data links), share and copy for the panel page, and the auto login. */
        private val HELPERS = """
(function(){
if(window.__rx)return;window.__rx=1;
var M={};var oc=URL.createObjectURL;
URL.createObjectURL=function(b){var u=oc.call(URL,b);try{M[u]=b}catch(e){}return u};
function save(b,n){var f=new FileReader();f.onload=function(){RxApp.save(n||'download',b.type||'',String(f.result).split(',')[1]||'')};f.readAsDataURL(b)}
function get(h,n){if(M[h]){save(M[h],n);return}fetch(h,{credentials:'include'}).then(function(r){if(!r.ok)throw 0;return r.blob()}).then(function(b){save(b,n)}).catch(function(){RxApp.save(n,'','')})}
window.rxDl=get;
function isDl(a){var h=a&&a.href||'';return a&&a.hasAttribute&&a.hasAttribute('download')&&(h.indexOf('blob:')==0||h.indexOf('data:')==0)}
var ac=HTMLAnchorElement.prototype.click;
HTMLAnchorElement.prototype.click=function(){if(isDl(this)){get(this.href,this.getAttribute('download')||'download');return}return ac.call(this)};
document.addEventListener('click',function(e){var a=e.target&&e.target.closest&&e.target.closest('a[download]');if(isDl(a)){e.preventDefault();e.stopPropagation();get(a.href,a.getAttribute('download')||'download')}},true);
navigator.share=function(d){return new Promise(function(ok,no){try{d=d||{};if(d.files&&d.files.length){var f=d.files[0],r=new FileReader();r.onload=function(){RxApp.shareFile(f.name||'file',f.type||'',String(r.result).split(',')[1]||'',d.text||'');ok()};r.readAsDataURL(f)}else{RxApp.shareText(d.text||d.url||'');ok()}}catch(e){no(e)}})};
navigator.canShare=function(){return true};
try{if(!navigator.clipboard)Object.defineProperty(navigator,'clipboard',{value:{}});navigator.clipboard.writeText=function(t){RxApp.copy(String(t));return Promise.resolve()}}catch(e){}
window.rxLogin=function(u,p,go){var n=0,t=setInterval(function(){n++;var f=document.getElementById('lf'),a=document.getElementById('app');
if(a&&!a.hidden){clearInterval(t);return}
if(f&&f.offsetParent!==null){clearInterval(t);var U=document.getElementById('lu'),P=document.getElementById('lp');
if(U&&!U.value){U.value=u;U.dispatchEvent(new Event('input',{bubbles:true}))}
if(P&&!P.value){P.value=p;P.dispatchEvent(new Event('input',{bubbles:true}))}
if(go){if(f.requestSubmit)f.requestSubmit();else f.dispatchEvent(new Event('submit',{cancelable:true}))}}
if(n>60)clearInterval(t)},250)};
})();
""".trimIndent()
    }
}
