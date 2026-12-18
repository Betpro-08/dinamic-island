package com.dinamicisland.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

enum class FotKind { GOAL, RED_CARD, PENALTY_MISSED, KICK_OFF, HALF_TIME, SECOND_HALF, EXTRA_TIME, PENALTIES, FULL_TIME }

/** Lo que se lee de una notificación de FotMob. */
data class FotEvent(
    val kind: FotKind,
    val home: String?,
    val away: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    /** Goleador (gol) o jugador (roja, penalti), con el minuto si viene. */
    val player: String?,
    /** true = local, false = visitante, null = no se sabe. */
    val scoringHome: Boolean?,
    /** Detalle tras la coma ("tanda de penaltis", "de penalti", "asistencia de..."). */
    val detail: String? = null,
)

/** Tarjeta ya lista para dibujar en la isla. */
data class FotCard(
    val event: FotEvent,
    val homeCrest: Bitmap?,
    val awayCrest: Bitmap?,
    /** Color de fondo (el del equipo que marca, rojo en una expulsión...). */
    val color: Int,
)

object FotmobParser {
    private val SCORE = Regex("""^(.+?)\s*[\[(]?\s*(\d{1,2})\s*[\])]?\s*[-–—:]\s*[\[(]?\s*(\d{1,2})\s*[\])]?\s*(.+?)$""")
    private val TEAMS_VS = Regex("""^(.+?)\s+(?:-|–|—|vs\.?|v)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val BRACKET_HOME = Regex("""[\[(]\s*\d{1,2}\s*[\])]\s*[-–—:]""")
    private val BRACKET_AWAY = Regex("""[-–—:]\s*[\[(]\s*\d{1,2}\s*[\])]""")
    private val MINUTE = Regex("""\(?\b\d{1,3}(?:\+\d{1,2})?\s*['’′]\)?|\(\d{1,3}(?:\+\d{1,2})?\)""")
    private val GOAL_WORD = Regex("""(^|[^a-z])(go+l+|goal|golazo)([^a-z]|$)""")
    private val EMOJI = Regex("""[\p{So}\p{Cn}\x{FE0F}\x{200D}]""")

    /** Frases que se quitan para quedarse con nombres de equipos y jugadores. */
    private val PREFIXES = listOf(
        "penalti fallado", "penalty fallado", "penal fallado", "falla el penalti", "falla un penalti", "penalti parado", "penalti detenido",
        "missed penalty", "penalty missed", "penalty saved", "tarjeta roja", "segunda amarilla", "doble amarilla", "red card", "second yellow",
        "expulsado", "expulsion", "sent off", "gol en propia puerta", "autogol", "own goal", "gol de penalti", "penalty goal",
        "gol de", "gol del", "gol para", "goal for", "goal by", "¡gol!", "gol!", "goal!", "golazo", "gooool", "goool", "gol", "goal",
        "descanso", "medio tiempo", "half-time", "half time", "halftime", "final del partido", "final", "full-time", "full time", "fulltime",
        "finalizado", "terminado", "comienza la segunda parte", "segunda parte", "second half", "2nd half", "comienza el partido",
        "el partido ha comenzado", "ha comenzado", "comienza", "comenzo", "empieza", "inicio del partido", "inicio", "kick-off", "kick off",
        "kickoff", "match started", "started", "arranca",
    )

    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")

    /** El título manda (p. ej. «¡Antequera ha marcado!» con «tanda de penaltis» en el texto es un gol). */
    fun kindOf(title: String, text: String): FotKind? {
        val t = norm(title)
        if (t.contains("anulado") || t.contains("disallowed")) return null
        return kindOf(title) ?: kindOf(text)
    }

    fun kindOf(all: String): FotKind? {
        val t = norm(all)
        if (t.isBlank()) return null
        fun has(vararg k: String) = k.any { t.contains(it) }
        return when {
            has("gol anulado", "goal disallowed", "disallowed", "anulado", "var:") -> null
            has("penalti fallado", "penalty fallado", "penal fallado", "falla el penalti", "falla un penalti", "fallado un penalti",
                "penalti parado", "penalti detenido", "missed penalty", "penalty missed", "penalty saved", "misses penalty", "fallo un penalti",
                "ha fallado", "falla ", "ha errado", "para el penalti", "detiene el penalti", "ataja", "misses", "missed", "saved") -> FotKind.PENALTY_MISSED
            has("tarjeta roja", "roja directa", "segunda amarilla", "doble amarilla", "red card", "second yellow", "expulsado", "expulsion", "sent off") -> FotKind.RED_CARD
            GOAL_WORD.containsMatchIn(t) || t.contains("⚽") ||
                has("ha marcado", "marca ", "marcado", "anota", "scores", "scored", "has scored") -> FotKind.GOAL
            has("penaltis", "penales", "penalties", "shootout", "shoot-out") -> FotKind.PENALTIES
            has("prorroga", "tiempo extra", "extra time", "extra-time") -> FotKind.EXTRA_TIME
            has("descanso", "medio tiempo", "half-time", "half time", "halftime", "fin de la primera parte", "end of first half") -> FotKind.HALF_TIME
            has("segunda parte", "second half", "2nd half", "segundo tiempo", "reanuda") -> FotKind.SECOND_HALF
            has("final del partido", "fin del partido", "finalizado", "full-time", "full time", "fulltime", "termina el partido", "ha terminado",
                "terminado", "match ended", "resultado final") -> FotKind.FULL_TIME
            has("comienza", "comenzado", "comenzo", "empieza", "empezado", "inicio", "kick-off", "kick off", "kickoff", "started", "arranca", "en juego") -> FotKind.KICK_OFF
            else -> null
        }
    }

    private fun clean(s: String): String {
        var r = EMOJI.replace(s, " ")
        val n = norm(r)
        // quita frases conocidas del principio ("¡Gol! Real Madrid" → "Real Madrid")
        for (p in PREFIXES) {
            val idx = n.indexOf(p)
            if (idx == 0 || (idx > 0 && n.substring(0, idx).isBlank())) {
                r = r.substring((idx + p.length).coerceAtMost(r.length)); break
            }
        }
        return r.trim().trim(':', '-', '–', '!', '¡', '·', ',', '.', '|').trim()
    }

    /** [prev] = último marcador conocido de ese partido (para saber quién ha marcado). */
    fun parse(title: String, text: String, prev: (String, String) -> Pair<Int, Int>?): FotEvent? {
        val kind = kindOf(title, text) ?: return null
        val titleLines = title.split('\n').map { it.trim() }.filter { it.isNotBlank() }
        val lines = titleLines + text.split('\n').map { it.trim() }.filter { it.isNotBlank() }
        var home: String? = null; var away: String? = null; var hs: Int? = null; var aws: Int? = null
        var scoring: Boolean? = null
        var scoreLine = -1
        for ((i, raw) in lines.withIndex()) {
            val l = EMOJI.replace(raw, " ").replace(MINUTE, " ").trim()
            // las partes tras ":" o "|" (p. ej. "Descanso: Real Madrid 1-0 Barcelona")
            val parts = listOf(l) + l.split(':', '|', '·').map { it.trim() }
            for (part in parts) {
                val m = SCORE.find(part) ?: continue
                val h = clean(m.groupValues[1]); val a = clean(m.groupValues[4])
                if (h.isBlank() || a.isBlank() || h.length > 40 || a.length > 40) continue
                home = h; away = a; hs = m.groupValues[2].toInt(); aws = m.groupValues[3].toInt()
                if (BRACKET_HOME.containsMatchIn(part)) scoring = true
                else if (BRACKET_AWAY.containsMatchIn(part)) scoring = false
                scoreLine = i
                break
            }
            if (scoreLine >= 0) break
        }
        if (home == null) {
            // sin marcador (p. ej. "Comienza el partido: Real Madrid - Barcelona")
            for ((i, raw) in lines.withIndex()) {
                val l = clean(EMOJI.replace(raw, " ").substringAfter(':').ifBlank { raw })
                val m = TEAMS_VS.find(l) ?: continue
                val h = clean(m.groupValues[1]); val a = clean(m.groupValues[2])
                if (h.isBlank() || a.isBlank() || h.length > 40 || a.length > 40 || h.any { it.isDigit() }) continue
                home = h; away = a; scoreLine = i
                if (kind == FotKind.KICK_OFF) { hs = 0; aws = 0 }
                break
            }
        }
        // jugador: la primera línea que no es el marcador
        // jugador: la primera línea del texto (no del título) que no es el marcador
        var raw = lines.withIndex().firstOrNull { it.index >= titleLines.size && it.index != scoreLine && clean(it.value).isNotBlank() }?.value
        if (raw == null && kind == FotKind.RED_CARD) raw = titleLines.firstOrNull { norm(it).contains(" para ") }?.let { it.substring(norm(it).indexOf(" para ") + 6) }
        val pd = raw?.let { cleanPlayer(it, home, away) }
        var player = pd?.first
        if (player != null && player.isBlank()) player = null
        val detail = pd?.second?.takeIf { it.isNotBlank() }
        if (kind == FotKind.GOAL && scoring == null && home != null && away != null && hs != null && aws != null) {
            val p = prev(home, away)
            scoring = when {
                p != null && hs > p.first && aws == p.second -> true
                p != null && aws > p.second && hs == p.first -> false
                // "Gol de Real Madrid" / "Goal for Barcelona"
                mentions(lines, scoreLine, home) && !mentions(lines, scoreLine, away) -> true
                mentions(lines, scoreLine, away) && !mentions(lines, scoreLine, home) -> false
                hs + aws == 1 -> hs == 1
                else -> null
            }
        }
        return FotEvent(kind, home, away, hs, aws, player, scoring, detail)
    }

    private fun mentions(lines: List<String>, skip: Int, team: String): Boolean {
        val t = norm(team)
        return lines.withIndex().any { it.index != skip && norm(it.value).contains(t) }
    }

    /** "Gerard Moreno, tanda de penaltis" → ("Gerard Moreno", "tanda de penaltis"); "Vinícius Jr. 78'" → ("Vinícius Jr.  78'", null). */
    fun cleanPlayer(raw: String, home: String?, away: String?): Pair<String, String?> {
        var s = EMOJI.replace(raw, " ")
        val minute = MINUTE.find(s)?.value?.trim('(', ')', ' ')
        s = MINUTE.replace(s, " ")
        // "Vinícius Jr. (Real Madrid)" → "Vinícius Jr."
        s = s.replace(Regex("""\(([^)]*)\)"""), " ")
        var detail: String? = null
        val comma = s.indexOf(',')
        if (comma > 0) { detail = s.substring(comma + 1).trim().trim(',', '.').trim(); s = s.substring(0, comma) }
        s = clean(s)
        for (t in listOfNotNull(home, away)) {
            if (norm(s).startsWith(norm(t) + " ") && s.length > t.length + 2) s = s.substring(t.length)
        }
        s = clean(s).replace(Regex("""\s{2,}"""), " ")
        if (s.isBlank()) return "" to null
        return (if (minute != null) "$s  $minute" else s) to detail?.ifBlank { null }
    }
}

/** Escudos de los equipos: caché en disco → FotMob → TheSportsDB → escudo generado. */
object Crests {
    private val mem = ConcurrentHashMap<String, Bitmap>()
    private val failed = ConcurrentHashMap<String, Long>()
    private const val UA = "Mozilla/5.0 (Linux; Android 15) dinamic-island"

    private fun key(team: String) = MessageDigest.getInstance("SHA-1")
        .digest(FotmobParser.norm(team).trim().toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

    private fun dir(c: Context) = File(c.filesDir, "crests").apply { mkdirs() }

    /** Sin red: memoria o disco. */
    fun cached(c: Context, team: String): Bitmap? {
        val k = key(team)
        mem[k]?.let { return it }
        val f = File(dir(c), "$k.png")
        if (!f.exists()) return null
        return BitmapFactory.decodeFile(f.path)?.also { mem[k] = it }
    }

    /** Puede ir a la red: llamar fuera del hilo principal. */
    fun get(c: Context, team: String, timeoutMs: Int = 1500): Bitmap? {
        cached(c, team)?.let { return it }
        val k = key(team)
        if ((failed[k] ?: 0) > System.currentTimeMillis() - 30 * 60_000) return null
        val b = runCatching { fromFotmob(team, timeoutMs) }.getOrNull()
            ?: runCatching { fromSportsDb(team, timeoutMs) }.getOrNull()
        if (b == null) { failed[k] = System.currentTimeMillis(); return null }
        mem[k] = b
        runCatching { File(dir(c), "$k.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    private fun http(url: String, timeoutMs: Int): ByteArray? {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = timeoutMs; con.readTimeout = timeoutMs
        con.setRequestProperty("User-Agent", UA)
        return try { if (con.responseCode == 200) con.inputStream.use { it.readBytes() } else null } finally { con.disconnect() }
    }

    private fun image(url: String, timeoutMs: Int): Bitmap? =
        http(url, timeoutMs)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    private fun fromFotmob(team: String, timeoutMs: Int): Bitmap? {
        val q = URLEncoder.encode(team, "UTF-8")
        for (u in listOf(
            "https://www.fotmob.com/api/search/suggest?hits=5&lang=es&term=$q",
            "https://apigw.fotmob.com/searchapi/suggest?term=$q&lang=es",
        )) {
            val body = runCatching { http(u, timeoutMs)?.toString(Charsets.UTF_8) }.getOrNull() ?: continue
            val id = runCatching { teamId(body.trim()) }.getOrNull() ?: continue
            image("https://images.fotmob.com/image_resources/logo/teamlogo/$id.png", timeoutMs)?.let { return it }
        }
        return null
    }

    /** Busca el primer equipo en la respuesta de búsqueda de FotMob (dos formatos conocidos). */
    fun teamId(body: String): String? {
        val root: Any = if (body.startsWith("[")) JSONArray(body) else JSONObject(body)
        fun walk(o: Any?, inTeams: Boolean): String? {
            when (o) {
                is JSONObject -> {
                    val type = o.optString("type")
                    if (type.equals("team", true) && o.has("id")) return o.get("id").toString()
                    if (inTeams) {
                        o.optJSONObject("payload")?.let { p -> if (p.has("id")) return p.get("id").toString() }
                        // formato antiguo: "text": "Real Madrid|8633"
                        o.optString("text").substringAfterLast('|', "").takeIf { it.all(Char::isDigit) && it.isNotEmpty() }?.let { return it }
                    }
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        walk(o.opt(k), inTeams || k.contains("team", true))?.let { return it }
                    }
                }
                is JSONArray -> for (i in 0 until o.length()) walk(o.opt(i), inTeams)?.let { return it }
            }
            return null
        }
        return walk(root, false)
    }

    private fun fromSportsDb(team: String, timeoutMs: Int): Bitmap? {
        val q = URLEncoder.encode(team, "UTF-8")
        val body = http("https://www.thesportsdb.com/api/v1/json/3/searchteams.php?t=$q", timeoutMs)?.toString(Charsets.UTF_8) ?: return null
        val arr = JSONObject(body).optJSONArray("teams") ?: return null
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            if (!t.optString("strSport").equals("Soccer", true)) continue
            val url = t.optString("strBadge").ifBlank { t.optString("strTeamBadge") }
            if (url.isBlank()) continue
            return image("$url/small", timeoutMs) ?: image(url, timeoutMs)
        }
        return null
    }

    /** Color estable para un equipo sin escudo. */
    fun colorFor(team: String): Int {
        val h = (FotmobParser.norm(team).hashCode().toLong() and 0xffffffffL) % 360
        return ArtColors.hslToRgb(h.toFloat(), 0.62f, 0.42f)
    }

    /** Escudo dibujado: forma de escudo con las iniciales del equipo. */
    fun generated(team: String, size: Int = 160): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val s = size.toFloat()
        val col = colorFor(team)
        val path = Path().apply {
            moveTo(s * 0.5f, s * 0.04f)
            cubicTo(s * 0.68f, s * 0.13f, s * 0.84f, s * 0.15f, s * 0.92f, s * 0.15f)
            lineTo(s * 0.92f, s * 0.48f)
            cubicTo(s * 0.92f, s * 0.74f, s * 0.72f, s * 0.88f, s * 0.5f, s * 0.97f)
            cubicTo(s * 0.28f, s * 0.88f, s * 0.08f, s * 0.74f, s * 0.08f, s * 0.48f)
            lineTo(s * 0.08f, s * 0.15f)
            cubicTo(s * 0.16f, s * 0.15f, s * 0.32f, s * 0.13f, s * 0.5f, s * 0.04f)
            close()
        }
        val hsl = ArtColors.rgbToHsl(col)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, s, ArtColors.hslToRgb(hsl[0], hsl[1], 0.55f), ArtColors.hslToRgb(hsl[0], hsl[1], 0.32f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.045f; p.color = 0xE6FFFFFF.toInt()
        c.drawPath(path, p)
        val words = team.split(' ', '-').filter { it.isNotBlank() && it.length > 2 || it.all(Char::isUpperCase) }.ifEmpty { listOf(team) }
        val ini = (if (words.size >= 2) "${words[0].first()}${words[1].first()}" else words[0].take(3)).uppercase()
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
            textSize = s * (if (ini.length > 2) 0.26f else 0.32f)
        }
        c.drawText(ini, s * 0.5f, s * 0.52f - (tp.ascent() + tp.descent()) / 2, tp)
        return b
    }

    /** Color principal de un escudo, oscurecido para que el texto blanco se lea bien. */
    fun mainColor(b: Bitmap?, fallback: Int): Int {
        if (b == null) return fallback
        return runCatching {
            val small = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 24, 24, true)
            val px = IntArray(24 * 24)
            small.getPixels(px, 0, 24, 0, 0, 24, 24)
            // solo los píxeles opacos y con color (el blanco y el negro de los escudos no cuentan)
            val bins = FloatArray(24); val sums = Array(24) { FloatArray(3) }
            val hsv = FloatArray(3)
            for (c in px) {
                if (Color.alpha(c) < 200) continue
                Color.colorToHSV(c, hsv)
                if (hsv[1] < 0.35f || hsv[2] < 0.25f) continue
                val i = ((hsv[0] / 15f).toInt()).coerceIn(0, 23)
                val w = hsv[1] * hsv[2]
                bins[i] += w; sums[i][0] += Color.red(c) * w; sums[i][1] += Color.green(c) * w; sums[i][2] += Color.blue(c) * w
            }
            val best = bins.indices.maxByOrNull { bins[it] } ?: return fallback
            if (bins[best] < 6f) return fallback
            val w = bins[best]
            ArtColors.rgb((sums[best][0] / w).toInt(), (sums[best][1] / w).toInt(), (sums[best][2] / w).toInt())
        }.getOrDefault(fallback)
    }

    /** Esquema de colores de la isla a partir del color del equipo. */
    fun scheme(color: Int): ArtColors.Scheme {
        val hsl = ArtColors.rgbToHsl(color)
        val s = hsl[1].coerceIn(0.35f, 0.85f)
        return ArtColors.Scheme(
            ArtColors.hslToRgb(hsl[0], s, 0.30f),
            ArtColors.hslToRgb(hsl[0], s, 0.14f),
            ArtColors.hslToRgb(hsl[0], s, 0.70f),
            ArtColors.hslToRgb((hsl[0] + 20f) % 360f, s, 0.62f),
        )
    }
}

/** Monta la tarjeta (escudos y color) de un evento. Puede ir a la red. */
object FotCards {
    const val RED = 0xFFC8102E.toInt()
    const val PENALTY = 0xFF37415A.toInt()

    fun build(c: Context, e: FotEvent, network: Boolean): FotCard {
        fun crest(team: String?): Bitmap? = team?.let { (if (network) Crests.get(c, it) else Crests.cached(c, it)) ?: Crests.generated(it) }
        val hc = crest(e.home); val ac = crest(e.away)
        val color = when (e.kind) {
            FotKind.RED_CARD -> RED
            FotKind.PENALTY_MISSED -> PENALTY
            FotKind.GOAL -> when (e.scoringHome) {
                true -> Crests.mainColor(hc, e.home?.let { Crests.colorFor(it) } ?: ACCENT)
                false -> Crests.mainColor(ac, e.away?.let { Crests.colorFor(it) } ?: ACCENT)
                null -> 0xFF1E7A46.toInt()
            }
            else -> 0xFF2A2F45.toInt()
        }
        return FotCard(e, hc, ac, color)
    }
}
