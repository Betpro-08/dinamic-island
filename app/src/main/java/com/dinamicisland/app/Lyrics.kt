package com.dinamicisland.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LrcLine(val timeMs: Long, val text: String)

object LrcParser {
    private val TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrc: String): List<LrcLine> {
        val out = ArrayList<LrcLine>()
        for (raw in lrc.lines()) {
            val tags = TAG.findAll(raw).toList()
            if (tags.isEmpty()) continue
            val text = raw.substring(tags.last().range.last + 1).trim()
            for (t in tags) {
                val min = t.groupValues[1].toLong()
                val sec = t.groupValues[2].toLong()
                val frac = t.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                out.add(LrcLine(min * 60_000 + sec * 1000 + ms, text))
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    /** Índice de la línea que suena en [posMs], o -1 si todavía no ha empezado la letra. */
    fun indexAt(lines: List<LrcLine>, posMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }

    /** Progreso 0..1 dentro de la línea [i] (para el efecto karaoke). */
    fun progressAt(lines: List<LrcLine>, i: Int, posMs: Long): Float {
        if (i < 0) return 0f
        val start = lines[i].timeMs
        val next = if (i + 1 < lines.size) lines[i + 1].timeMs else start + 5000
        val natural = maxOf(1500L, lines[i].text.length * 110L)
        val dur = minOf(next - start, natural).coerceAtLeast(1)
        return ((posMs - start).toFloat() / dur).coerceIn(0f, 1f)
    }
}

enum class LyricsKind { SYNCED, PLAIN, NONE, ERROR }

data class LyricsResult(val kind: LyricsKind, val synced: String? = null)

/** Cliente de LRCLIB (lrclib.net): base de datos libre de letras sincronizadas. */
object LrcLib {
    private const val BASE = "https://lrclib.net/api"

    /** Letra sincronizada ya interpretada, o null si no hay. */
    fun fetch(title: String, artist: String, album: String?, durationSec: Long): List<LrcLine>? =
        lookup(title, artist, album, durationSec).synced?.let { LrcParser.parse(it) }?.takeIf { it.isNotEmpty() }

    /** Busca la letra y dice de qué tipo es: sincronizada, solo texto o ninguna. */
    fun lookup(title: String, artist: String, album: String?, durationSec: Long): LyricsResult {
        val firstArtist = firstArtist(artist)
        var best = LyricsKind.NONE

        // 1) búsqueda exacta
        val q = StringBuilder("$BASE/get?track_name=${enc(title)}&artist_name=${enc(artist)}")
        if (!album.isNullOrBlank()) q.append("&album_name=${enc(album)}")
        if (durationSec > 0) q.append("&duration=$durationSec")
        val (code, body) = get(q.toString())
        if (code == -1) return LyricsResult(LyricsKind.ERROR)
        if (code == 200 && body != null) {
            val o = JSONObject(body)
            val synced = o.str("syncedLyrics")
            if (synced != null && LrcParser.parse(synced).isNotEmpty()) return LyricsResult(LyricsKind.SYNCED, synced)
            if (o.str("plainLyrics") != null) best = LyricsKind.PLAIN
        }

        // 2) búsqueda flexible
        val (c2, s) = get("$BASE/search?track_name=${enc(cleanTitle(title))}&artist_name=${enc(firstArtist)}")
        if (c2 == -1) return LyricsResult(if (best == LyricsKind.PLAIN) LyricsKind.PLAIN else LyricsKind.ERROR)
        if (c2 != 200 || s == null) return LyricsResult(best)
        val arr = JSONArray(s)
        var bestSynced: String? = null
        var bestDiff = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val diff = if (durationSec > 0) Math.abs(o.optDouble("duration", 0.0) - durationSec) else 0.0
            if (diff > 4) continue
            val synced = o.str("syncedLyrics")
            if (synced != null && diff < bestDiff) { bestDiff = diff; bestSynced = synced }
            else if (o.str("plainLyrics") != null) best = LyricsKind.PLAIN
        }
        if (bestSynced != null && LrcParser.parse(bestSynced).isNotEmpty()) return LyricsResult(LyricsKind.SYNCED, bestSynced)
        return LyricsResult(best)
    }

    private fun JSONObject.str(k: String): String? = optString(k).takeIf { it.isNotBlank() && it != "null" }

    fun firstArtist(a: String) = a.split(",", "&", " feat.", " ft.").first().trim()

    fun cleanTitle(t: String): String =
        t.replace(Regex("""\s*[-–]\s*(Remaster|Remastered|Live|Radio Edit|Versión|Version|From|Mono|Stereo).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\((feat|with|ft)\.?[^)]*\)""", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** (código HTTP, cuerpo). Código -1 = error de red. */
    private fun get(url: String): Pair<Int, String?> {
        repeat(2) { attempt ->
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000
                c.readTimeout = 10000
                c.setRequestProperty("User-Agent", "dinamic-island/1.5 (Android)")
                val code = c.responseCode
                val body = if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else null
                return code to body
            } catch (e: Exception) {
                if (attempt == 1) return -1 to null
            } finally {
                c.disconnect()
            }
        }
        return -1 to null
    }
}
