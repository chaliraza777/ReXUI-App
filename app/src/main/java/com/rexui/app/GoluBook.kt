package com.rexui.app

import android.content.Context
import java.io.File

/**
 * The book of Rex Assistant: what every setting of the panel is, in six languages. The panel and the app use the same file.
 * A panel with a newer book gives it to the app, so both always know the same.
 */
object Book {
    class Page(val rx: Regex, val title: String, val place: String, private val t: List<String>) {
        /** en, fa, ru, zh, ar, and Roman Urdu */
        fun text(lang: String, roman: Boolean): String = t[if (roman) 5 else when (lang) { "fa" -> 1; "ru" -> 2; "zh" -> 3; "ar" -> 4; else -> 0 }]
    }

    @Volatile private var pages: List<Page>? = null
    @Volatile var version = 0
        private set

    /** The first line is "# version", then one page per line, nine parts. null = this is not a book. */
    fun parse(s: String): Pair<Int, List<Page>>? {
        val l = s.split('\n').filter { it.isNotBlank() }
        val v = l.firstOrNull()?.takeIf { it.startsWith("#") }?.drop(1)?.trim()?.toIntOrNull() ?: return null
        val p = l.drop(1).mapNotNull { x -> val f = x.split(" ¦ "); if (f.size != 9) null else try { Page(Regex(f[0], RegexOption.IGNORE_CASE), f[1], f[2], f.drop(3)) } catch (e: Exception) { null } }
        return if (p.size < 20) null else v to p
    }

    private fun file(c: Context) = File(c.filesDir, "book.txt")
    /** the server that gave us the book: when it is removed from the app, its book goes too */
    private fun from(c: Context) = File(c.filesDir, "book.from")

    @Synchronized
    fun forget(c: Context, id: String) {
        try { if (from(c).exists() && from(c).readText() == id) { file(c).delete(); from(c).delete(); pages = null; version = 0 } } catch (e: Exception) { }
    }

    @Synchronized
    fun load(c: Context): List<Page> {
        pages?.let { return it }
        val own = try { parse(c.resources.openRawResource(R.raw.book).use { String(it.readBytes(), Charsets.UTF_8) }) } catch (e: Exception) { null }
        val got = try { file(c).takeIf { it.exists() }?.let { parse(it.readText()) } } catch (e: Exception) { null }
        val b = if (got != null && got.first > (own?.first ?: 0)) got else own ?: (0 to listOf())
        version = b.first; pages = b.second
        return b.second
    }

    /** Newer than ours? Then it is kept for the next time too. */
    @Synchronized
    fun take(c: Context, s: String, id: String = ""): Boolean {
        val b = if (s.length > 800_000) null else parse(s)
        if (b == null || b.first <= version || b.first > version + 100) return false   // a number far away would keep every real book out
        try { file(c).writeText(s); from(c).writeText(id) } catch (e: Exception) { }
        version = b.first; pages = b.second
        return true
    }

    /** The pages for a question, the best one first: the longest part of the question that a page knows. */
    fun find(c: Context, q: String): List<Page> {
        val s = Mind.digits(q.lowercase())
        return load(c).mapNotNull { p -> p.rx.findAll(s).maxOfOrNull { it.value.length }?.takeIf { it > 0 }?.let { p to it } }.sortedByDescending { it.second }.map { it.first }
    }
}
