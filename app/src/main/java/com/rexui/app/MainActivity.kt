package com.rexui.app

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private var list = mutableListOf<Server>()
    private val stText = HashMap<String, String>()
    private val stColor = HashMap<String, Int>()
    private val pool = Executors.newFixedThreadPool(4)
    private lateinit var lv: ListView
    private lateinit var empty: TextView
    private val ad = Ad()

    private val green = Color.parseColor("#16A34A")
    private val red = Color.parseColor("#DC2626")
    private val amber = Color.parseColor("#D97706")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        empty = TextView(this)
        empty.setText(R.string.empty)
        empty.textSize = 15f
        empty.gravity = Gravity.CENTER
        empty.setPadding(dp(24), dp(40), dp(24), dp(8))
        lv = ListView(this)
        lv.adapter = ad
        val add = Button(this)
        add.setText(R.string.add_server)
        add.setOnClickListener { edit(null) }
        root.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(lv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(16), dp(8), dp(16), dp(16))
        root.addView(add, lp)
        setContentView(root)
        lv.setOnItemClickListener { _, _, i, _ ->
            startActivity(Intent(this, PanelActivity::class.java).putExtra("id", list[i].id))
        }
        lv.setOnItemLongClickListener { _, _, i, _ -> menu(i); true }
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() {
        super.onResume()
        Lock.check(this) { reload(true) }
    }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }

    private fun reload(check: Boolean) {
        list = Store.load(this)
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        if (check) for (s in list) status(s)
        ad.notifyDataSetChanged()
    }

    private fun status(s: Server) {
        stText[s.id] = getString(R.string.checking)
        stColor[s.id] = Color.GRAY
        val id = s.id; val url = s.url; val pin = s.pin; val needGeo = s.cc.isEmpty()
        pool.execute {
            var t = ""
            var c = red
            try {
                val r = Net.req(url, pin, timeout = 6000)
                if (r.code in 200..499) { t = getString(R.string.online) + " · " + getString(R.string.ms, r.ms.toInt()); c = green }
                else { t = getString(R.string.offline); c = red }
            } catch (e: Net.PinError) { t = getString(R.string.cert_changed); c = amber
            } catch (e: Exception) { t = getString(R.string.offline); c = red }
            val g = if (needGeo) Net.geo(host(url)) else null
            runOnUiThread {
                stText[id] = t
                stColor[id] = c
                if (g != null) {
                    list.firstOrNull { it.id == id }?.let { it.cc = g.first; it.loc = g.second; Store.save(this, list) }
                }
                ad.notifyDataSetChanged()
            }
        }
    }

    private fun host(u: String) = try { URL(u).host } catch (e: Exception) { u }

    private fun menu(i: Int) {
        val s = list[i]
        val items = arrayOf(getString(R.string.edit), getString(R.string.move_up), getString(R.string.delete))
        AlertDialog.Builder(this).setTitle(s.name).setItems(items) { _, w ->
            when (w) {
                0 -> edit(s)
                1 -> if (i > 0) { list.add(i - 1, list.removeAt(i)); Store.save(this, list); reload(false) }
                2 -> AlertDialog.Builder(this).setMessage(getString(R.string.delete_q, s.name))
                    .setPositiveButton(R.string.delete) { _, _ ->
                        list.removeAll { it.id == s.id }; Store.save(this, list); reload(false)
                    }
                    .setNegativeButton(R.string.cancel, null).show()
            }
        }.show()
    }

    private fun normalize(raw: String): String? {
        var u = raw.trim()
        if (u.isEmpty()) return null
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        u = u.substringBefore('#').substringBefore('?')
        if (!u.endsWith("/")) u += "/"
        return try { if (URL(u).host.isNullOrEmpty()) null else u } catch (e: Exception) { null }
    }

    private fun edit(old: Server?) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        fun field(hint: Int, type: Int, v: String): EditText {
            val e = EditText(this)
            e.setHint(hint)
            e.inputType = type
            e.setSingleLine()
            e.setText(v)
            box.addView(e)
            return e
        }
        val link = field(R.string.panel_link, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, old?.url ?: "")
        val user = field(R.string.username, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, old?.user ?: "")
        val pass = field(if (old == null) R.string.password else R.string.password_keep,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, "")
        val name = field(R.string.name_opt, InputType.TYPE_CLASS_TEXT, old?.name ?: "")
        val msg = TextView(this)
        msg.textSize = 13f
        msg.setPadding(0, dp(8), 0, dp(4))
        msg.setText(R.string.hint_add)
        val normal = msg.currentTextColor
        box.addView(msg)
        val sv = ScrollView(this)
        sv.addView(box)
        val d = AlertDialog.Builder(this)
            .setTitle(if (old == null) R.string.add_server else R.string.edit_server)
            .setView(sv)
            .setPositiveButton(R.string.check_save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        d.setOnShowListener {
            val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
            ok.setOnClickListener {
                fun err(t: String) { msg.setTextColor(red); msg.text = t }
                val u = normalize(link.text.toString())
                if (u == null) { err(getString(R.string.err_link)); return@setOnClickListener }
                val us = user.text.toString().trim()
                val pw = pass.text.toString().ifEmpty { old?.pass ?: "" }
                if (us.isEmpty() || pw.isEmpty()) { err(getString(R.string.err_user)); return@setOnClickListener }
                val h = host(u)
                val nm = name.text.toString().trim().ifEmpty {
                    if (h.any { it.isLetter() }) h.substringBefore('.') else h
                }
                msg.setTextColor(normal); msg.setText(R.string.checking); ok.isEnabled = false
                Thread {
                    var pin = ""
                    var note = ""
                    var geo: Pair<String, String>? = null
                    val error: String? = try {
                        val r = Net.req(u, "", timeout = 10000, tofu = true)
                        if (r.code != 200 || !r.body.contains("ReXUI")) throw Net.Msg(getString(R.string.err_notpanel))
                        if (r.pinned) pin = r.pin
                        val l = Net.req(u + "api/login", pin, "POST", JSONObject().put("u", us).put("p", pw).toString(), 15000)
                        val j = try { JSONObject(l.body) } catch (e: Exception) { JSONObject() }
                        if (l.code != 200) {
                            if (j.optInt("need2fa") == 1 && j.optInt("needcap") != 1) note = getString(R.string.note_2fa)
                            else throw Net.Msg(getString(R.string.err_login, j.optString("e", "HTTP " + l.code)))
                        }
                        geo = Net.geo(h)
                        null
                    } catch (e: Net.Msg) {
                        e.message
                    } catch (e: Exception) {
                        getString(R.string.err_conn, e.message ?: e.javaClass.simpleName)
                    }
                    runOnUiThread {
                        ok.isEnabled = true
                        if (error != null) { err(error); return@runOnUiThread }
                        val s = Server(old?.id ?: UUID.randomUUID().toString(), nm, u, us, pw, pin,
                            geo?.first ?: (old?.cc ?: ""), geo?.second ?: (old?.loc ?: ""))
                        val l = Store.load(this)
                        val i = l.indexOfFirst { it.id == s.id }
                        if (i >= 0) l[i] = s else l.add(s)
                        Store.save(this, l)
                        d.dismiss()
                        if (note.isNotEmpty()) Toast.makeText(this, note, Toast.LENGTH_LONG).show()
                        reload(true)
                    }
                }.start()
            }
        }
        d.show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, R.string.refresh)
        menu.add(0, 2, 1, R.string.app_lock).setCheckable(true).setChecked(Store.lockOn(this))
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> { reload(true); return true }
            2 -> {
                val on = !item.isChecked
                if (on && !Lock.can(this)) { Toast.makeText(this, R.string.lock_none, Toast.LENGTH_LONG).show(); return true }
                Store.setLock(this, on)
                item.isChecked = on
                if (on) Lock.markUnlocked()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    inner class Ad : BaseAdapter() {
        override fun getCount() = list.size
        override fun getItem(position: Int): Any = list[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val s = list[position]
            val c = this@MainActivity
            val row = LinearLayout(c)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(16), dp(12), dp(16), dp(12))
            val fl = TextView(c)
            fl.text = Net.flag(s.cc)
            fl.textSize = 26f
            val mid = LinearLayout(c)
            mid.orientation = LinearLayout.VERTICAL
            mid.setPadding(dp(12), 0, dp(8), 0)
            val n = TextView(c)
            n.text = s.name
            n.textSize = 16f
            n.setTypeface(n.typeface, Typeface.BOLD)
            val sub = TextView(c)
            val h = host(s.url)
            sub.text = if (s.loc.isEmpty()) h else "$h · ${s.loc}"
            sub.textSize = 12f
            sub.maxLines = 1
            sub.ellipsize = TextUtils.TruncateAt.END
            mid.addView(n)
            mid.addView(sub)
            val st = TextView(c)
            st.text = "● " + (stText[s.id] ?: "")
            st.textSize = 12f
            st.setTextColor(stColor[s.id] ?: Color.GRAY)
            row.addView(fl)
            row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(st)
            return row
        }
    }
}
