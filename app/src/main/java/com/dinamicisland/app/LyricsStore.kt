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
        runCatching { File(dir(c), key(title, artist) + ".lrc").writeText(lrc) }
    }

    fun load(c: Context, title: String, artist: String): List<LrcLine>? = runCatching {
        val f = File(dir(c), key(title, artist) + ".lrc")
        if (f.exists()) LrcParser.parse(f.readText()).takeIf { it.isNotEmpty() } else null
    }.getOrNull()

    fun count(c: Context) = dir(c).listFiles()?.size ?: 0
}
