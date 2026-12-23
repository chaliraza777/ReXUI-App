package com.rexui.app

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView

class SheetItem(val icon: String, val label: String, val color: Int = C.text, val go: () -> Unit)

/** A bottom sheet with big rows (icon + label), used for long press menus. */
fun Activity.sheet(title: String, sub: String, items: List<SheetItem>) {
    val d = Dialog(this)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    val bg = GradientDrawable()
    bg.setColor(C.card)
    val r = dp(22).toFloat()
    bg.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    root.background = bg
    root.setPadding(dp(16), dp(10), dp(16), dp(18))

    val handle = android.view.View(this)
    handle.background = box(C.line, dp(3).toFloat())
    val hl = LinearLayout.LayoutParams(dp(40), dp(5))
    hl.gravity = Gravity.CENTER_HORIZONTAL
    hl.bottomMargin = dp(12)
    root.addView(handle, hl)
    root.addView(label(title, 17f, C.text, true))
    if (sub.isNotEmpty()) {
        val s = label(sub, 12f, C.muted)
        s.setPadding(0, dp(2), 0, dp(6))
        root.addView(s)
    }
    for (it in items) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = box(C.card2, dp(12).toFloat())
        row.setPadding(dp(12), dp(10), dp(12), dp(10))
        val ic = tile(it.icon, 22, if (it.color == C.text) C.accent else it.color, 12)
        row.addView(ic, LinearLayout.LayoutParams(dp(36), dp(36)))
        val t = label(it.label, 15f, it.color)
        t.setPadding(dp(12), 0, 0, 0)
        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(label("›", 18f, C.muted))
        row.setOnClickListener { _ -> d.dismiss(); it.go() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        root.addView(row, lp)
    }
    val sv = ScrollView(this)
    sv.addView(root)
    d.setContentView(sv)
    d.window?.let { w ->
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setGravity(Gravity.BOTTOM)
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    d.show()
}

/** A sheet with a list to tick (nothing is ticked at the start) and one button. */
fun Activity.pickSheet(title: String, sub: String, items: List<Pair<String, String>>, ok: String, go: (List<String>) -> Unit) {
    val d = Dialog(this)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    val bg = GradientDrawable()
    bg.setColor(C.card)
    val r = dp(22).toFloat()
    bg.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    root.background = bg
    root.setPadding(dp(16), dp(16), dp(16), dp(18))
    root.addView(label(title, 17f, C.text, true))
    root.addView(label(sub, 13f, C.muted).also { it.setPadding(0, dp(2), 0, dp(10)) })
    val picked = linkedSetOf<String>()
    val top = LinearLayout(this)
    val row = FlowRow(this)
    val msg = label("", 13f, C.red)
    msg.visibility = android.view.View.GONE
    fun draw() {
        top.removeAllViews(); row.removeAllViews()
        top.addView(pickAll(items.map { it.first }, picked) { draw() })
        for ((id, n) in items) row.addView(chip((if (id in picked) "✓ " else "") + n, id in picked).also { c -> c.setOnClickListener { if (!picked.remove(id)) picked.add(id); draw() } })
        if (picked.isNotEmpty()) msg.visibility = android.view.View.GONE
    }
    draw()
    val match = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    root.addView(top, LinearLayout.LayoutParams(match, wrap))
    // a long list scrolls, the button stays in view
    val sv = object : ScrollView(this) {
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, android.view.View.MeasureSpec.makeMeasureSpec((resources.displayMetrics.heightPixels * 0.45f).toInt(), android.view.View.MeasureSpec.AT_MOST))
    }
    sv.addView(row)
    root.addView(sv, LinearLayout.LayoutParams(match, wrap))
    root.addView(msg, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(8) })
    val b = button(ok, true)
    b.setOnClickListener {
        if (picked.isEmpty()) { msg.text = getString(R.string.err_ibs); msg.visibility = android.view.View.VISIBLE }
        else { d.dismiss(); go(items.map { it.first }.filter { it in picked }) }
    }
    root.addView(b, LinearLayout.LayoutParams(match, dp(50)).also { it.topMargin = dp(12) })
    d.setContentView(root)
    d.window?.let { w ->
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setGravity(Gravity.BOTTOM)
        w.setLayout(match, wrap)
    }
    d.show()
}
