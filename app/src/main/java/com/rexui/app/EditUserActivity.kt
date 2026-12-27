package com.rexui.app

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

/** Change a user: password, days (add / set / never), GB, devices, inbounds, note. */
class EditUserActivity : Base() {
    private val pool = newPool(1)
    private lateinit var s: Server
    private lateinit var uname: String
    private lateinit var pane: LinearLayout
    private var d: JSONObject? = null
    private var mode = "add"
    private var ibs = listOf<Pair<String, String>>()
    private val picked = mutableSetOf<String>()

    private var pw: EditText? = null
    private lateinit var modeRow: FlowRow
    private lateinit var days: EditText
    private lateinit var daysBox: LinearLayout
    private lateinit var gbs: EditText
    private lateinit var dev: EditText
    private var slim: EditText? = null
    private var slim0 = -1
    private var had = setOf<String>()   // the inbounds when the form opened
    private lateinit var note: EditText
    private var ibRow: FlowRow? = null
    private var ibAll: android.widget.FrameLayout? = null
    private lateinit var msg: TextView
    private lateinit var save: android.widget.Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sv0 = Store.get(this, intent.getStringExtra("server") ?: "")
        if (sv0 == null) { finish(); return }
        s = sv0
        uname = intent.getStringExtra("name") ?: ""
        title = getString(R.string.edit_user) + ": " + uname
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        pane = LinearLayout(this)
        pane.orientation = LinearLayout.VERTICAL
        pane.setPadding(dp(16), dp(12), dp(16), dp(24))
        pane.addView(label(getString(R.string.checking), 14f, C.muted))
        val sv = ScrollView(this)
        sv.addView(pane)
        setContentView(sv)
        pool.execute {
            var r: JSONObject? = null; var err = ""
            val l = mutableListOf<Pair<String, String>>()
            try {
                r = detail()
                val k = r.optString("kind")
                if (PUser.hasX(k) || slimKind(k)) {
                    val stt = steady { Api.json(s, "api/state") }
                    val a = stt.optJSONArray("ibs")
                    if (PUser.hasX(k) && a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let { l.add(it.optString("id") to it.optString("name")) }
                    // the speed limit is in the user list, not in the details
                    stt.optJSONArray("users")?.let { us -> for (i in 0 until us.length()) us.optJSONObject(i)?.let { if (it.optString("name") == uname) { slim0 = it.optInt("slim", -1); r.put("slim", maxOf(0, slim0)) } } }
                }
            } catch (e: Exception) { err = loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (r == null) { pane.removeAllViews(); pane.addView(label(err, 14f, C.red)); return@runOnUiThread }
                d = r; ibs = l
                r.optJSONArray("ibs")?.let { a -> for (i in 0 until a.length()) picked.add(a.optString(i)) }
                had = picked.toSet()
                form(r)
            }
        }
    }

    override fun onStart() { super.onStart(); Lock.onStart() }
    override fun onStop() { super.onStop(); Lock.onStop() }
    override fun onResume() { super.onResume(); Lock.check(this) { } }
    override fun onDestroy() { super.onDestroy(); pool.shutdownNow() }
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    /** The user as the panel has it now. An answer that is not about this user is an error, never "unlimited". */
    private fun detail(): JSONObject = steady { Api.json(s, "api/user/detail", JSONObject().put("name", uname)) }
        .also { if (it.optString("name") != uname || !it.has("lim") || !it.has("dev")) throw java.io.IOException("answer") }

    private fun head(t: String): TextView {
        val h = label(t, 13f, C.muted)
        h.setPadding(dp(2), dp(14), 0, dp(6))
        return h
    }

    private fun form(d: JSONObject) {
        pane.removeAllViews()
        val kind = d.optString("kind", "both")
        pane.addView(label(uname, 22f, C.text, true))
        pane.addView(label(Net.flag(s.cc) + " " + s.name + "  ·  " + PUser.kindName(kind), 13f, C.muted))
        // what he has now, in plain words, so it is clear before anything is changed
        val lim = d.optDouble("lim", 0.0); val dv = d.optInt("dev")
        val cur = label(listOf(if (lim > 0) limText(lim) + " GB" else "GB ∞", getString(R.string.devices) + " " + (if (dv > 0) dv.toString() else "∞"), expNow(d)).joinToString("  ·  "), 14f, C.accent, true)
        cur.setPadding(0, dp(4), 0, 0)
        pane.addView(cur)
        if (PUser.hasPw(kind)) {
            pane.addView(head(getString(R.string.password_keep)))
            val p = input(d.optString("pw"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
            pw = p
            pane.addView(p)
        }
        pane.addView(head(getString(R.string.expires) + ": " + expNow(d)))
        modeRow = FlowRow(this)
        pane.addView(modeRow)
        daysBox = LinearLayout(this)
        daysBox.orientation = LinearLayout.VERTICAL
        days = input("", InputType.TYPE_CLASS_NUMBER, "")
        days.gravity = Gravity.CENTER
        val dl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dl.topMargin = dp(8)
        daysBox.addView(days, dl)
        pane.addView(daysBox)
        drawMode()

        val nums = LinearLayout(this)
        nums.orientation = LinearLayout.HORIZONTAL
        gbs = numBox(nums, getString(R.string.gb_0), limText(d.optDouble("lim", 0.0)))
        dev = numBox(nums, getString(R.string.devices_0), limText(d.optInt("dev").toDouble()))
        if (kind == "wg") dev.isEnabled = false
        pane.addView(nums)
        if (slimKind(kind) && slim0 >= 0) { val sb = slimBox(slim0); slim = sb.second; pane.addView(sb.first) }

        if (PUser.hasX(kind) && ibs.isNotEmpty()) {
            pane.addView(head(getString(R.string.inbounds)))
            val al = android.widget.FrameLayout(this)
            ibAll = al
            pane.addView(al)
            val r = FlowRow(this)
            ibRow = r
            pane.addView(r)
            drawIbs()
        }

        pane.addView(head(getString(R.string.note)))
        note = input("", InputType.TYPE_CLASS_TEXT, d.optString("note"))
        pane.addView(note)

        msg = label("", 13f, C.red)
        msg.setPadding(0, dp(8), 0, dp(6))
        pane.addView(msg)
        save = button(getString(R.string.save), true)
        save.setOnClickListener { submit(d) }
        pane.addView(save, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
    }

    private fun numBox(row: LinearLayout, t: String, v: String): EditText {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(head(t))
        val e = input("∞", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, v)
        e.gravity = Gravity.CENTER
        col.addView(e)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginEnd = dp(6)
        row.addView(col, lp)
        return e
    }

    private fun drawMode() {
        modeRow.removeAllViews()
        for ((k, t) in listOf("add" to R.string.add_days, "set" to R.string.set_days, "never" to R.string.never_exp)) {
            val c = chip(getString(t), mode == k)
            c.setOnClickListener { mode = k; drawMode() }
            modeRow.addView(c)
        }
        daysBox.visibility = if (mode == "never") View.GONE else View.VISIBLE
        days.hint = getString(if (mode == "set") R.string.days_from_today else R.string.days_to_add)
    }

    private fun drawIbs() {
        val r = ibRow ?: return
        ibAll?.let { it.removeAllViews(); if (ibs.size > 1) it.addView(pickAll(ibs.map { x -> x.first }, picked) { drawIbs() }) }
        r.removeAllViews()
        for ((id, n) in ibs) {
            val c = chip((if (id in picked) "✓ " else "") + n, id in picked)
            c.setOnClickListener { if (id in picked) picked.remove(id) else picked.add(id); drawIbs() }
            r.addView(c)
        }
    }

    private fun expNow(d: JSONObject): String {
        val fd = d.optInt("fdays")
        val e = d.optString("exp", "never")
        return when {
            fd > 0 -> getString(R.string.first_use, fd)
            e == "never" -> getString(R.string.never_exp)
            else -> e
        }
    }

    private fun submit(d: JSONObject) {
        msg.text = ""
        val dy = if (mode == "never") 0 else intOf(days.text)
        val g = numOf(gbs.text); val dv = intOf(dev.text); val sl = slim?.let { intOf(it.text) } ?: if (slim == null) 0 else null
        if (dy == null || g == null || dv == null || sl == null) { msg.text = getString(R.string.err_num); return }
        if (mode == "set" && dy < 1) { msg.text = getString(R.string.days_from_today); return }
        val ids = ibs.map { it.first }.filter { it in picked }
        if (ibRow != null && ids.isEmpty()) { msg.text = getString(R.string.err_ibs); return }
        val p = pw?.text?.toString() ?: ""
        val b = JSONObject().put("name", uname).put("pw", if (p == d.optString("pw")) "" else p)
            .put("expmode", mode).put("days", if (mode == "never") 0 else dy)
            .put("lim", g).put("dev", dv).put("rday", d.optInt("rday"))
            .put("sni", d.optString("sni")).put("host", d.optString("host")).put("note", note.text.toString())
        if (ibRow != null) b.put("ibs", JSONArray(ids))
        if (slim != null) b.put("slim", sl)
        save.isEnabled = false
        val noteSame = note.text.toString() == d.optString("note"); val ibSame = ids.toSet() == ibs.map { it.first }.filter { it in had }.toSet(); val slSame = sl == slim0
        val same = gbs.text.toString() == limText(d.optDouble("lim", 0.0)); val sameDev = dev.text.toString() == limText(d.optInt("dev").toDouble())
        Work.act(s.id) {   // goes on when this screen is closed right after the tap
            val err = try {
                // boxes that were not touched keep what the panel has now
                val f = detail()
                if (same) b.put("lim", f.optDouble("lim", 0.0)); if (sameDev) b.put("dev", f.optInt("dev"))
                b.put("rday", f.optInt("rday")).put("sni", f.optString("sni")).put("host", f.optString("host"))
                // not sent = the panel leaves it as it is
                if (noteSame) b.remove("note"); if (ibSame) b.remove("ibs"); if (slSame) b.remove("slim")
                Api.json(s, "api/user/edit", b); null
            } catch (e: Exception) { loadErr(e) }
            runOnUiThread {
                if (isFinishing || isDestroyed) { Toast.makeText(applicationContext, err ?: getString(R.string.done_ok), Toast.LENGTH_SHORT).show(); return@runOnUiThread }
                save.isEnabled = true
                if (err != null) { msg.text = err; return@runOnUiThread }
                Toast.makeText(this, R.string.done_ok, Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}
