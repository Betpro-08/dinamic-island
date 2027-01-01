package com.dinamicisland.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LrcLine(val timeMs: Long, val text: String) {
    /** Cuándo empieza cada palabra de [text] (separadas por espacios). Lo rellena [LrcParser.parse]. */
    var starts: LongArray = LongArray(0)
    /** true si [starts] viene de LRCLIB; false si está calculado. */
    var real = false
}

object LrcParser {
    private val WORD = Regex("""<(\d{1,3}):(\d{1,2})[.:](\d{1,3})>""")
    private val SPACES = Regex("\\s+")
    private val VOWELS = Regex("[aeiouyáéíóúüàèìòùâêîôûäëïö]+")
    private val TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrc: String): List<LrcLine> {
        val out = ArrayList<LrcLine>()
        for (raw in lrc.lines()) {
            val tags = TAG.findAll(raw).toList()
            if (tags.isEmpty()) continue
            val body = raw.substring(tags.last().range.last + 1).trim()
            val marks = if (tags.size == 1) WORD.findAll(body).toList() else emptyList()
            val text = WORD.replace(body, "").trim()
            for (t in tags) out.add(LrcLine(ms(t), text).also { l ->
                val starts = marks.map { ms(it) }
                if (starts.isNotEmpty() && starts.size == text.split(SPACES).size && starts == starts.sorted()) {
                    l.starts = starts.toLongArray(); l.real = true
                }
            })
        }
        out.sortBy { it.timeMs }
        for ((i, l) in out.withIndex()) if (l.text.isNotEmpty()) {
            val next = out.getOrNull(i + 1)?.timeMs ?: (l.timeMs + 6000)
            if (!l.real) l.starts = estimate(l.text, l.timeMs, next)
            // dos voces a la vez: lo que quede de esta frase cabe antes de la siguiente
            else for (k in l.starts.indices) l.starts[k] = l.starts[k].coerceIn(l.timeMs, maxOf(l.timeMs, next - 1))
        }
        return out
    }

    private fun ms(t: MatchResult): Long {
        val (min, sec, frac) = t.destructured
        return min.toLong() * 60_000 + sec.toLong() * 1000 + frac.padEnd(3, '0').take(3).toLong()
    }

    /** Sin tiempos reales: reparte la frase por sílabas, con una pausa tras cada signo y aire al final. */
    private fun estimate(text: String, start: Long, next: Long): LongArray {
        val units = text.split(SPACES).map { w ->
            maxOf(1, VOWELS.findAll(w.lowercase()).count()) + 0.4 + if (w.last() in ",;:.?!") 1.0 else 0.0
        }
        val dur = minOf((next - start) * 0.85, units.sum() * 240)
        var c = 0.0
        return LongArray(units.size) { k -> (start + dur * c / units.sum()).toLong().also { c += units[k] } }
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
        val l = lines[i]
        val n = l.starts.size
        if (n == 0) return 1f
        var k = 0
        while (k + 1 < n && l.starts[k + 1] <= posMs) k++
        // avanza por letras dentro de la palabra que suena; si se alarga mucho, espera llena
        var from = 0
        repeat(k) { from = l.text.indexOf(' ', from) + 1 }
        val to = if (k + 1 < n) l.text.indexOf(' ', from) + 1 else l.text.length
        val next = lines.getOrNull(i + 1)?.timeMs ?: Long.MAX_VALUE
        val end = if (k + 1 < n) l.starts[k + 1] else minOf(next, l.starts[k] + maxOf(300L, (to - from) * 110L))
        val dur = minOf(end - l.starts[k], 1200L).coerceAtLeast(1)
        val f = ((posMs - l.starts[k]).toFloat() / dur).coerceIn(0f, 1f)
        return (from + (to - from) * f) / l.text.length
    }
}

/**
 * El campo «lyricsfile» de LRCLIB: un YAML con la letra y, en muchas canciones, el momento de cada palabra.
 * Solo se lee lo que hace falta: frases, palabras y sus tiempos.
 */
object LyricsFile {
    private class Item(var text: String) { var start = -1L; var end = -1L; val words = ArrayList<Item>() }
    private val KEY = Regex("""^( *)(- )?(text|start_ms|end_ms|words|[a-z_]+):(?: (.*))?$""")

    /** La letra en formato LRC con <mm:ss.mmm> delante de cada palabra, o null si no trae tiempos por palabra. */
    fun toLrc(yaml: String): String? {
        val lines = ArrayList<Item>()
        var inside = false
        var open: Item? = null                     // texto que puede seguir en el renglón de abajo
        for (raw in yaml.lineSequence()) {
            val m = KEY.matchEntire(raw)
            if (m == null) { open?.let { it.text += " " + raw.trim() }; continue }
            val (pad, dash, key, v) = m.destructured
            if (pad.isEmpty() && dash.isEmpty()) { inside = key == "lines"; open = null; continue }
            if (!inside) continue
            open = null
            when {
                key == "text" && dash.isNotEmpty() -> {
                    val it = Item(v); open = it
                    if (pad.isEmpty()) lines.add(it) else lines.lastOrNull()?.words?.add(it)
                }
                key == "start_ms" -> (if (pad.length >= 4) lines.lastOrNull()?.words?.lastOrNull() else lines.lastOrNull())?.start = v.trim().toLongOrNull() ?: -1
                key == "end_ms" && pad.length < 4 -> lines.lastOrNull()?.end = v.trim().toLongOrNull() ?: -1
            }
        }
        var real = false
        val out = StringBuilder()
        val sorted = lines.filter { it.start >= 0 }.sortedBy { it.start }
        for ((i, l) in sorted.withIndex()) {
            val text = scalar(l.text).trim().replace(Regex("\\s+"), " ")
            // trozos seguidos sin espacio son la misma palabra
            val words = ArrayList<Pair<Long, String>>()
            var gap = true
            for (w in l.words) {
                val t = scalar(w.text)
                if (t.isBlank()) { gap = true; continue }
                for ((n, piece) in t.trim().split(Regex("\\s+")).withIndex()) {
                    if (gap || n > 0 || t[0].isWhitespace()) words.add(w.start to piece)
                    // «hoy (¡» + «eso!)»: el signo suelto empieza con la palabra que lo sigue
                    else words[words.size - 1] = words.last().let { (if (it.second.any(Char::isLetterOrDigit)) it.first else w.start) to it.second + piece }
                }
                gap = t.last().isWhitespace()
            }
            val ok = words.isNotEmpty() && words.joinToString(" ") { it.second } == text &&
                words.all { it.first >= 0 } && words.zipWithNext().all { (a, b) -> a.first <= b.first }
            if (ok) {
                real = true
                out.append('[').append(stamp(words[0].first)).append(']')
                out.append(words.joinToString(" ") { "<${stamp(it.first)}>${it.second}" }).append('\n')
            } else out.append('[').append(stamp(l.start)).append(']').append(text).append('\n')
            // hueco largo sin voz
            val next = sorted.getOrNull(i + 1)?.start
            if (next != null && l.end > l.start && next - l.end > 3000) out.append('[').append(stamp(l.end)).append("]\n")
        }
        return if (real) out.toString() else null
    }

    private fun stamp(ms: Long) = "%02d:%02d.%03d".format(java.util.Locale.ROOT, ms / 60_000, ms / 1000 % 60, ms % 1000)

    /** Quita las comillas de YAML. */
    private fun scalar(s: String): String = when {
        s.length >= 2 && s[0] == '\'' && s.trimEnd().last() == '\'' -> s.trimEnd().drop(1).dropLast(1).replace("''", "'")
        s.length >= 2 && s[0] == '"' && s.trimEnd().last() == '"' -> runCatching { JSONArray("[${s.trimEnd()}]").getString(0) }.getOrDefault(s.trim('"'))
        else -> s.trim()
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

    /** Busca la letra y dice de qué tipo es. Prefiere la que trae el momento de cada palabra, aunque esté en otra ficha. */
    fun lookup(title: String, artist: String, album: String?, durationSec: Long): LyricsResult {
        val firstArtist = firstArtist(artist)
        var best = LyricsKind.NONE
        var exact: String? = null              // sincronizada por frases de la ficha exacta
        var plain: String? = null              // para reconocer la misma letra en otra ficha

        // 1) búsqueda exacta
        val q = StringBuilder("$BASE/get?track_name=${enc(title)}&artist_name=${enc(artist)}")
        if (!album.isNullOrBlank()) q.append("&album_name=${enc(album)}")
        if (durationSec > 0) q.append("&duration=$durationSec")
        val (code, body) = get(q.toString())
        if (code == -1) return LyricsResult(LyricsKind.ERROR)
        if (code == 200 && body != null) {
            val o = JSONObject(body)
            words(o)?.let { return LyricsResult(LyricsKind.SYNCED, it) }
            o.str("syncedLyrics")?.takeIf { LrcParser.parse(it).isNotEmpty() }?.let { exact = it }
            o.str("plainLyrics")?.let { best = LyricsKind.PLAIN; plain = it }
        }

        // 2) búsqueda flexible
        val (c2, s) = get("$BASE/search?track_name=${enc(cleanTitle(title))}&artist_name=${enc(firstArtist)}")
        if (c2 == -1 && exact != null) return LyricsResult(LyricsKind.SYNCED, exact)
        if (c2 == -1) return LyricsResult(if (best == LyricsKind.PLAIN) LyricsKind.PLAIN else LyricsKind.ERROR)
        val arr = if (c2 == 200 && s != null) JSONArray(s) else JSONArray()
        closest(arr, durationSec) { true }?.let { return LyricsResult(LyricsKind.SYNCED, it) }
        var bestSynced: String? = null
        var bestDiff = Double.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val diff = if (durationSec > 0) Math.abs(o.optDouble("duration", 0.0) - durationSec) else 0.0
            if (diff > 4) continue
            val synced = o.str("syncedLyrics")
            if (synced != null && diff < bestDiff) { bestDiff = diff; bestSynced = synced; if (plain == null) plain = o.str("plainLyrics") }
            else if (o.str("plainLyrics") != null) best = LyricsKind.PLAIN
        }

        // 3) a veces la buena está con otro nombre de artista: vale si la letra es la misma
        val ref = plain?.let { bag(it) }
        if (ref != null && ref.size >= 10) {
            val (c3, s3) = get("$BASE/search?track_name=${enc(cleanTitle(title))}")
            if (c3 == 200 && s3 != null) closest(JSONArray(s3), durationSec) { o -> same(ref, bag(o.str("plainLyrics").orEmpty())) }
                ?.let { return LyricsResult(LyricsKind.SYNCED, it) }
        }
        if (exact != null) return LyricsResult(LyricsKind.SYNCED, exact)
        if (bestSynced != null && LrcParser.parse(bestSynced).isNotEmpty()) return LyricsResult(LyricsKind.SYNCED, bestSynced)
        return LyricsResult(best)
    }

    private fun words(o: JSONObject): String? =
        if (o.optBoolean("hasWordSync")) o.str("lyricsfile")?.let { f -> runCatching { LyricsFile.toLrc(f) }.getOrNull() } else null

    /** La ficha con tiempos por palabra de duración más parecida (2 s como mucho: otra versión no cuadraría). */
    private fun closest(arr: JSONArray, durationSec: Long, ok: (JSONObject) -> Boolean): String? {
        if (durationSec <= 0) return null
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { Math.abs(it.optDouble("duration", 0.0) - durationSec) <= 2 && ok(it) }
            .sortedBy { Math.abs(it.optDouble("duration", 0.0) - durationSec) }
            .firstNotNullOfOrNull { words(it) }
    }

    private fun bag(t: String) = t.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()
    fun same(a: Set<String>, b: Set<String>) = b.isNotEmpty() && a.intersect(b).size >= 0.8 * maxOf(a.size, b.size)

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
                c.setRequestProperty("User-Agent", "dinamic-island/2.30 (Android)")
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
