package com.rexui.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.PathParser

/** Line icons in one style, drawn on a 24 x 24 grid. Anything not listed here is shown as text. */
private val SYM = mapOf(
    "↻" to "M4.5 10.2 A8 8 0 0 1 18.6 7.4 M19 3.4 V7.8 H14.6 M19.5 13.8 A8 8 0 0 1 5.4 16.6 M5 20.6 V16.2 H9.4",
    "⟳" to "M4.5 10.2 A8 8 0 0 1 18.6 7.4 M19 3.4 V7.8 H14.6 M19.5 13.8 A8 8 0 0 1 5.4 16.6 M5 20.6 V16.2 H9.4",
    "🔄" to "M4.5 10.2 A8 8 0 0 1 18.6 7.4 M19 3.4 V7.8 H14.6 M19.5 13.8 A8 8 0 0 1 5.4 16.6 M5 20.6 V16.2 H9.4",
    "↺" to "M4.6 9 A8.2 8.2 0 1 1 3.9 13.5 M4 4.6 V9.2 H8.6",
    "📱" to "M8 3 H16 Q17.5 3 17.5 4.5 V19.5 Q17.5 21 16 21 H8 Q6.5 21 6.5 19.5 V4.5 Q6.5 3 8 3 M11 18 H13",
    "◐" to "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3",
    "⬆" to "M12 15 V4 M7.5 8.5 L12 4 L16.5 8.5 M4 15 V19 Q4 20 5 20 H19 Q20 20 20 19 V15",
    "⬇" to "M12 4 V15 M7.5 10.5 L12 15 L16.5 10.5 M4 15 V19 Q4 20 5 20 H19 Q20 20 20 19 V15",
    "⤴" to "M13.5 5 L20 11 L13.5 17 M20 11 H10 Q4 11 4 19",
    "⇅" to "M8 20 V5 M4.5 8.5 L8 5 L11.5 8.5 M16 4 V19 M12.5 15.5 L16 19 L19.5 15.5",
    "☑" to "M5 4 H19 Q20 4 20 5 V19 Q20 20 19 20 H5 Q4 20 4 19 V5 Q4 4 5 4 M8 12 L11 15 L16 9",
    "✎" to "M4 20 L5 15.5 L16 4.5 L19.5 8 L8.5 19 Z M13.5 7 L17 10.5",
    "▦" to "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H16 M20 14 V16 M14 20 V18 M18 20 H20",
    "⏏" to "M12 5 L19 14 H5 Z M5 19 H19",
    "⏸" to "M9 5 V19 M15 5 V19",
    "▶" to "M7 4.5 L19 12 L7 19.5 Z",
    "🔗" to "M10 14 L14 10 M8.6 11 L6 13.6 A3.1 3.1 0 0 0 10.4 18 L13 15.4 M15.4 13 L18 10.4 A3.1 3.1 0 0 0 13.6 6 L11 8.6",
    "⧉" to "M9 9 H20 V20 H9 Z M5 15 H4 V4 H15 V5",
    "▣" to "M3 12 Q7 5.5 12 5.5 Q17 5.5 21 12 Q17 18.5 12 18.5 Q7 18.5 3 12 M4 4 L20 20",
    "👁" to "M3 12 Q7 5.5 12 5.5 Q17 5.5 21 12 Q17 18.5 12 18.5 Q7 18.5 3 12 M12 9.5 A2.5 2.5 0 1 0 12 14.5 A2.5 2.5 0 1 0 12 9.5",
    "＋" to "M12 5 V19 M5 12 H19",
    "⚡" to "M13 3 L5 14 H11 L10 21 L19 10 H13 Z",
    "↑" to "M12 20 V5 M6 11 L12 5 L18 11",
    "↓" to "M12 4 V19 M6 13 L12 19 L18 13",
    "⚠" to "M12 4 L21 20 H3 Z M12 10 V14 M12 17 V17.1",
    "📅" to "M5 5 H19 Q20 5 20 6 V19 Q20 20 19 20 H5 Q4 20 4 19 V6 Q4 5 5 5 M4 10 H20 M8 3 V6 M16 3 V6",
    "📊" to "M4 20 H20 M7 16 V12 M12 16 V6 M17 16 V9",
    "🕛" to "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 M12 7 V12 L15.5 14",
    "🔒" to "M6 11 H18 Q19 11 19 12 V19 Q19 20 18 20 H6 Q5 20 5 19 V12 Q5 11 6 11 M8 11 V8 A4 4 0 0 1 16 8 V11",
    "★" to "M12 3.5 L14.6 9 L20.5 9.7 L16.1 13.7 L17.3 19.6 L12 16.7 L6.7 19.6 L7.9 13.7 L3.5 9.7 L9.4 9 Z",
    "✨" to "M12 3 Q12.5 11.5 21 12 Q12.5 12.5 12 21 Q11.5 12.5 3 12 Q11.5 11.5 12 3 Z",
    "🖥" to "M4 5 H20 V16 H4 Z M9 20 H15 M12 16 V20",
    "📋" to "M9 5 H6 V21 H18 V5 H15 M9 3 H15 V7 H9 Z M9 11 H15 M9 15 H13",
    "🗑" to "M4 7 H20 M9 7 V4 H15 V7 M6.5 7 L7.5 20 H16.5 L17.5 7 M10 11 V16 M14 11 V16",
    "⏱" to "M12 6 A7.5 7.5 0 1 0 12 21 A7.5 7.5 0 1 0 12 6 M12 6 V3 M9.5 3 H14.5 M12 9.5 V13.5 L14.5 15.5 M18.5 5.5 L20 7",
    "◈" to "M12 3 L20 7.5 V16.5 L12 21 L4 16.5 V7.5 Z M8.5 9.5 L12 15.5 L15.5 9.5",
    "⌁" to "M5 5 H19 Q20 5 20 6 V18 Q20 19 19 19 H5 Q4 19 4 18 V6 Q4 5 5 5 M7.5 9.5 L10.5 12 L7.5 14.5 M12.5 15 H16.5",
    "◎" to "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 M12 8 A2.3 2.3 0 1 0 12 12.6 A2.3 2.3 0 1 0 12 8 M12 12.6 V17",
    "◆" to "M12 3 L20 6 V11.5 Q20 17.5 12 21 Q4 17.5 4 11.5 V6 Z M8.5 12 L11 14.5 L15.5 9.5",
    "◉" to "M9 4 H15 V9 H9 Z M12 9 V12 M5.5 15 V12 H18.5 V15 M3 15 H8 V20 H3 Z M16 15 H21 V20 H16 Z",
    "●" to "M12 4 A8 8 0 1 0 12 20 A8 8 0 1 0 12 4 M8.5 12 L11 14.5 L15.5 9.5",
    "○" to "M12 4 A8 8 0 1 0 12 20 A8 8 0 1 0 12 4",
    "🧪" to "M9 3.5 H15 M10 3.5 V9.5 L4.8 18 Q3.8 20.5 6.5 20.5 H17.5 Q20.2 20.5 19.2 18 L14 9.5 V3.5 M7.6 14.5 H16.4",
    "🔋" to "M5 8 H16 Q18 8 18 10 V14 Q18 16 16 16 H5 Q3 16 3 14 V10 Q3 8 5 8 M21 11 V13 M11 9.5 L8.5 12.3 H12.5 L10 15",
    "🧠" to "M7 5.5 H17 Q18.5 5.5 18.5 7 V17 Q18.5 18.5 17 18.5 H7 Q5.5 18.5 5.5 17 V7 Q5.5 5.5 7 5.5 M9.5 9.5 H14.5 V14.5 H9.5 Z M9.5 5.5 V3 M14.5 5.5 V3 M9.5 21 V18.5 M14.5 21 V18.5 M5.5 9.5 H3 M5.5 14.5 H3 M21 9.5 H18.5 M21 14.5 H18.5",
    "🎤" to "M12 3.5 A2.8 2.8 0 0 1 14.8 6.3 V11.2 A2.8 2.8 0 0 1 9.2 11.2 V6.3 A2.8 2.8 0 0 1 12 3.5 M6 11 A6 6 0 0 0 18 11 M12 17 V20.5 M9 20.5 H15",
    "✕" to "M6.5 6.5 L17.5 17.5 M17.5 6.5 L6.5 17.5",
    "⛔" to "M12 3.5 A8.5 8.5 0 1 0 12 20.5 A8.5 8.5 0 1 0 12 3.5 M6 6 L18 18",
    "📦" to "M4 8 L12 4 L20 8 V16 L12 20 L4 16 Z M4 8 L12 12 L20 8 M12 12 V20",
)

class Sym(c: Context, data: String, private val half: Boolean = false) : View(c) {
    var color = C.text
        set(v) { field = v; invalidate() }
    private val path: Path? = PathParser.createPathFromPathData(data)
    private val fill: Path? = if (half) PathParser.createPathFromPathData("M12 3 A9 9 0 0 1 12 21 Z") else null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = minOf(width, height).toFloat()
        canvas.save()
        canvas.translate((width - s) / 2, (height - s) / 2)
        canvas.scale(s / 24f, s / 24f)
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (color == -1) 2.2f else 2f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        if (color == -1) {   // white on a tile: a small shadow under the lines
            p.shader = null; p.color = 0x38000000
            canvas.translate(0f, 0.9f); path?.let { canvas.drawPath(it, p) }; canvas.translate(0f, -0.9f)
            p.color = color
        }
        p.shader = android.graphics.LinearGradient(0f, 3f, 0f, 21f, toneTop(color), toneLow(color), android.graphics.Shader.TileMode.CLAMP)
        path?.let { canvas.drawPath(it, p) }
        if (fill != null) { p.style = Paint.Style.FILL; canvas.drawPath(fill, p) }
        canvas.restore()
    }
}

fun hasSym(ic: String) = ic in SYM || ic == "👥" || ic == "🔔" || ic == "🌐"

/** An icon in the middle of its box: drawn when we have it (bell, globe and people come from the bottom tabs), else the text. */
fun Context.sym(ic: String, sizeDp: Int, color: Int): View {
    val tab = when (ic) { "👥" -> 1; "🔔" -> 2; "🌐" -> 4; else -> -1 }
    val d = SYM[ic]
    val v: View = when {
        tab >= 0 -> Icon(this, tab).also { it.color = color }
        d != null -> Sym(this, d, ic == "◐").also { it.color = color }
        else -> return label(ic, sizeDp * 0.9f, color).also { it.gravity = Gravity.CENTER }
    }
    val f = FrameLayout(this)
    f.addView(v, FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp), Gravity.CENTER))
    return f
}
