package com.dinamicisland.app

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer

/** Letras sincronizadas guardadas en el móvil para que la isla las muestre al instante y sin conexión. */
object LyricsStore {
    fun key(title: String, artist: String): String {
        val raw = norm(LrcLib.cleanTitle(title)) + "|" + norm(LrcLib.firstArtist(artist))
        val md = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray())
        return md.joinToString("") { "%02x".format(it) }
    }

    private fun norm(s: String) = Normalizer.normalize(s.replace(' ', ' '), Normalizer.Form.NFC).lowercase().trim()

    private fun dir(c: Context) = File(c.filesDir, "lyrics").apply { mkdirs() }

    fun save(c: Context, title: String, artist: String, lrc: String) {
        runCatching { File(dir(c), key(title, artist) + ".lrc").writeText("$MARK\n$lrc") }
    }

    fun load(c: Context, title: String, artist: String): List<LrcLine>? = runCatching {
        val f = File(dir(c), key(title, artist) + ".lrc")
        if (f.exists()) LrcParser.parse(f.readText()).takeIf { it.isNotEmpty() } else null
    }.getOrNull()

    private const val MARK = "[words]"
    private const val RETRY_MS = 30L * 24 * 3600_000

    /** Falta mirar si ya hay tiempos por palabra: se guardó antes de la 2.30, o hace un mes que no los tenía. */
    fun stale(c: Context, title: String, artist: String): Boolean = runCatching {
        val f = File(dir(c), key(title, artist) + ".lrc")
        val t = f.readText()
        !t.contains('<') && (!t.startsWith(MARK) || System.currentTimeMillis() - f.lastModified() > RETRY_MS)
    }.getOrDefault(true)

    // ---- ajuste de cada canción: ms que se adelanta (+) o se atrasa (-) su letra

    const val OFFSET_STEP = 250L
    const val OFFSET_MAX = 10_000L

    private fun offsets(c: Context) = c.getSharedPreferences("lyrics_offset", Context.MODE_PRIVATE)

    /** Con el título completo: un directo o un remix no comparten ajuste con la original. */
    private fun offsetKey(title: String, artist: String) = norm(title) + "|" + norm(artist)

    fun offset(c: Context, title: String, artist: String): Long = offsets(c).getLong(offsetKey(title, artist), 0L)

    fun setOffset(c: Context, title: String, artist: String, ms: Long) {
        val k = offsetKey(title, artist)
        offsets(c).edit().apply { if (ms == 0L) remove(k) else putLong(k, ms) }.apply()
    }

    fun count(c: Context) = dir(c).listFiles()?.size ?: 0
}
