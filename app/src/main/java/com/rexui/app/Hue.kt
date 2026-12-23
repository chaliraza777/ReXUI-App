package com.rexui.app

/** Every icon has its own colour, the same one on every screen: (upper left, lower right) of its tile. Red, amber and green keep their meaning where a screen asks for them. */
object Hue {
    private fun h(hi: Long, lo: Long) = hi.toInt() to lo.toInt()
    private val BLUE = h(0xFF5B9CFF, 0xFF1D4ED8)
    private val SKY = h(0xFF36B3F0, 0xFF0467A0)
    private val TEAL = h(0xFF25BDAA, 0xFF0A6C64)
    private val GREEN = h(0xFF2CC58C, 0xFF08784F)
    private val AMBER = h(0xFFF7A02E, 0xFFBF6200)
    private val ORANGE = h(0xFFFF8748, 0xFFC2410C)
    private val RED = h(0xFFFF6F7D, 0xFFC81F3E)
    private val PINK = h(0xFFF26BB0, 0xFFB5185F)
    private val INDIGO = h(0xFF8089F9, 0xFF4338CA)
    private val VIOLET = h(0xFFB078FF, 0xFF6D28D9)
    private val SLATE = h(0xFF8391A8, 0xFF465467)

    private val ALL = mapOf(
        "🖥" to BLUE, "✎" to BLUE, "☑" to BLUE, "📊" to BLUE, "📱" to BLUE,
        "🌐" to SKY, "📦" to SKY, "⬇" to SKY, "⟳" to SKY,
        "🔗" to TEAL, "🔒" to TEAL, "🔄" to TEAL, "⧉" to TEAL,
        "＋" to GREEN, "📅" to GREEN, "▶" to GREEN, "⬆" to GREEN,
        "⚡" to AMBER, "🔔" to AMBER, "⏱" to AMBER, "⏸" to AMBER, "★" to AMBER,
        "↻" to ORANGE, "⏏" to ORANGE, "⚠" to ORANGE,
        "🗑" to RED,
        "📋" to PINK, "▣" to PINK, "Aa" to PINK, "🧪" to PINK, "↺" to PINK,
        "👥" to INDIGO, "🕛" to INDIGO, "⤴" to INDIGO,
        "▦" to VIOLET, "◐" to VIOLET, "✨" to VIOLET,
        "↑" to SLATE, "↓" to SLATE, "⇅" to SLATE,
        // user types, the colours the panel uses for them
        "◈" to INDIGO, "⌁" to SKY, "◎" to ORANGE, "◆" to RED, "◉" to VIOLET,
    )
    /** The bottom tabs: servers, users, online, alerts, settings. */
    private val TABS = listOf(BLUE, INDIGO, GREEN, AMBER, SLATE)

    fun of(ic: String): Pair<Int, Int>? = ALL[ic]
    private fun line(p: Pair<Int, Int>) = if (C.light) mix(p.first, p.second, 0.55f) else mix(p.first, -1, 0.12f)
    /** For an icon without a tile: readable on the cards of every theme. */
    fun line(ic: String, other: Int): Int = ALL[ic]?.let { line(it) } ?: other
    fun tab(i: Int): Int = line(TABS[i])
}
