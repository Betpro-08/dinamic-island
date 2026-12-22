package com.dinamicisland.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Un lugar elegido en la pestaña Tiempo (ciudad o barrio). */
data class Place(val name: String, val detail: String, val lat: Double, val lon: Double) {
    fun toJson(): JSONObject = JSONObject().put("n", name).put("d", detail).put("lat", lat).put("lon", lon)

    companion object {
        fun fromJson(o: JSONObject) = Place(o.getString("n"), o.optString("d"), o.getDouble("lat"), o.getDouble("lon"))
    }
}

enum class WxKind { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

data class WxHour(val hour: Int, val temp: Double, val prob: Int, val precip: Double, val code: Int, val isDay: Boolean)

/** Lluvia del resto del día: tramos (hora de inicio, última hora con lluvia), probabilidad máxima y litros. */
data class RainInfo(val windows: List<Pair<Int, Int>>, val maxProb: Int, val mm: Double) {
    val from get() = windows.first().first
    val to get() = windows.last().second
}

data class Forecast(
    val place: Place,
    val date: String,          // yyyy-MM-dd del lugar
    val nowHour: Int,
    val temp: Double,
    val feels: Double,
    val code: Int,
    val isDay: Boolean,
    val max: Double,
    val min: Double,
    val dayCode: Int,
    val dayProbMax: Int,
    val dayMm: Double,
    /** Próximas 24 horas desde la actual. */
    val hours: List<WxHour>,
    /** null = no va a llover en lo que queda de día. */
    val rain: RainInfo?,
    /** Desfase horario del lugar respecto a UTC, en segundos. */
    val offsetSec: Int = 0,
    /** De dónde sale la lluvia: «Meteored» u «Open-Meteo». */
    val rainSrc: String = "Open-Meteo",
)

object Weather {
    private const val UA = "dinamic-island/2.3 (Android)"

    private fun get(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 8000; con.readTimeout = 8000
        con.setRequestProperty("User-Agent", UA)
        con.setRequestProperty("Accept-Language", "es")
        try {
            if (con.responseCode != 200) throw java.io.IOException("HTTP ${con.responseCode}")
            return con.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { con.disconnect() }
    }

    /** Busca ciudades (Open-Meteo) y barrios (OpenStreetMap) a la vez. Llamar fuera del hilo principal. */
    fun search(q: String): List<Place> {
        val enc = URLEncoder.encode(q.trim(), "UTF-8")
        val a = runCatching { parseOpenMeteo(get("https://geocoding-api.open-meteo.com/v1/search?name=$enc&count=8&language=es")) }.getOrDefault(emptyList())
        val b = runCatching { parseNominatim(get("https://nominatim.openstreetmap.org/search?q=$enc&format=jsonv2&limit=8&accept-language=es&addressdetails=1")) }.getOrDefault(emptyList())
        if (a.isEmpty() && b.isEmpty()) {
            // las dos fallaron: que se vea el error real
            get("https://geocoding-api.open-meteo.com/v1/search?name=$enc&count=1&language=es")
        }
        return merge(b, a)
    }

    /** Une las dos listas sin repetir el mismo sitio (mismo nombre a menos de 3 km). */
    fun merge(first: List<Place>, second: List<Place>): List<Place> {
        val out = ArrayList<Place>()
        for (p in first + second) {
            if (out.none { it.name.equals(p.name, true) && distKm(it, p) < 3.0 }) out.add(p)
        }
        return out.take(10)
    }

    private fun distKm(a: Place, b: Place): Double {
        val dLat = Math.toRadians(b.lat - a.lat); val dLon = Math.toRadians(b.lon - a.lon)
        val h = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(a.lat)) * Math.cos(Math.toRadians(b.lat)) * Math.sin(dLon / 2).let { it * it }
        return 6371 * 2 * Math.asin(Math.sqrt(h))
    }

    fun parseOpenMeteo(body: String): List<Place> {
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").ifBlank { return@mapNotNull null }
            val parts = listOf(o.optString("admin3"), o.optString("admin2"), o.optString("admin1"), o.optString("country"))
                .filter { it.isNotBlank() && !it.equals(name, true) }.distinct().take(2)
            Place(name, parts.joinToString(", "), o.getDouble("latitude"), o.getDouble("longitude"))
        }
    }

    fun parseNominatim(body: String): List<Place> {
        val arr = JSONArray(body)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val ad = o.optJSONObject("address")
            val name = o.optString("name").ifBlank { o.optString("display_name").substringBefore(',') }.ifBlank { return@mapNotNull null }
            val parts = if (ad != null) {
                listOf("city", "town", "village", "municipality", "province", "state", "country")
                    .map { ad.optString(it) }.filter { it.isNotBlank() && !it.equals(name, true) }.distinct().take(2)
            } else o.optString("display_name").split(',').drop(1).map { it.trim() }.take(2)
            Place(name, parts.joinToString(", "), o.getString("lat").toDouble(), o.getString("lon").toDouble())
        }
    }

    fun url(p: Place) = "https://api.open-meteo.com/v1/forecast?latitude=${"%.4f".format(Locale.US, p.lat)}&longitude=${"%.4f".format(Locale.US, p.lon)}" +
        "&current=temperature_2m,apparent_temperature,weather_code,is_day" +
        "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max" +
        "&timezone=auto&forecast_days=2"

    /** Descarga la previsión y la guarda. Llamar fuera del hilo principal. */
    fun fetch(c: Context, p: Place): Forecast {
        val body = get(url(p))
        var f = parse(body, p)
        if (Meteored.enabled(c)) {
            val m = runCatching { Meteored.today(c, p) }
            m.exceptionOrNull()?.let { mrError = it.message ?: "Meteored no responde" }
            m.getOrNull()?.let { mrError = null; f = withMeteored(f, it) }
            if (m.isSuccess && m.getOrNull() == null) mrError = "Meteored no tiene «${p.name}». Elige la localidad a mano."
            if (m.isFailure) Meteored.cachedToday(c, p)?.let { f = withMeteored(f, it) }
        } else mrError = null
        Prefs.sp(c).edit().putString("wx_cache", JSONObject().put("place", p.toJson()).put("body", body).toString())
            .putLong("wx_cache_at", System.currentTimeMillis()).apply()
        return f
    }

    /** ¿La previsión guardada es de hace más de media hora? Entonces «Ahora» ya no es ahora. */
    fun stale(c: Context, now: Long = System.currentTimeMillis()): Boolean = now - Prefs.sp(c).getLong("wx_cache_at", 0L) !in 0L..30 * 60_000L

    /** La última previsión guardada para ese lugar (sin red). */
    fun cached(c: Context, p: Place): Forecast? = runCatching {
        val o = JSONObject(Prefs.sp(c).getString("wx_cache", null) ?: return null)
        val cp = Place.fromJson(o.getJSONObject("place"))
        if (cp.lat != p.lat || cp.lon != p.lon) return null
        val f = parse(o.getString("body"), p)
        Meteored.cachedToday(c, p)?.takeIf { Meteored.enabled(c) }?.let { withMeteored(f, it) } ?: f
    }.getOrNull()

    /** Último error al pedir la lluvia a Meteored (null si fue bien). */
    @Volatile var mrError: String? = null

    /** Sustituye la lluvia de hoy por la de Meteored (si es del mismo día). */
    fun withMeteored(f: Forecast, m: MrDay): Forecast {
        if (m.hours.size < 24) return f
        val day = java.time.Instant.ofEpochMilli(m.startMs + f.offsetSec * 1000L).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
        if (day != f.date) return f
        val byHour = m.hours.associateBy { it.hour }
        val todayLeft = 24 - f.nowHour
        val hours = f.hours.mapIndexed { i, h ->
            val mh = if (i < todayLeft) byHour[h.hour] else null
            if (mh == null) h else h.copy(prob = mh.prob, precip = mh.precip)
        }
        val rest = m.hours.filter { it.hour >= f.nowHour }
        return f.copy(
            hours = hours,
            dayProbMax = m.hours.maxOf { it.prob },
            dayMm = m.hours.sumOf { it.precip },
            rain = rainOf(rest),
            rainSrc = "Meteored",
        )
    }

    fun parse(body: String, p: Place): Forecast {
        val o = JSONObject(body)
        val cur = o.getJSONObject("current")
        val now = cur.getString("time")                     // "2026-12-16T10:30" (hora del lugar)
        val date = now.substringBefore('T')
        val nowHour = now.substringAfter('T').substringBefore(':').toInt()
        val h = o.getJSONObject("hourly")
        val times = h.getJSONArray("time")
        val temps = h.getJSONArray("temperature_2m")
        val probs = h.optJSONArray("precipitation_probability")
        val mm = h.optJSONArray("precipitation")
        val codes = h.getJSONArray("weather_code")
        val days = h.optJSONArray("is_day")
        val all = ArrayList<Pair<String, WxHour>>()
        for (i in 0 until times.length()) {
            val t = times.getString(i)
            all.add(t to WxHour(
                t.substringAfter('T').substringBefore(':').toInt(),
                temps.optDouble(i, 0.0),
                if (probs == null || probs.isNull(i)) 0 else probs.optInt(i),
                if (mm == null || mm.isNull(i)) 0.0 else mm.optDouble(i, 0.0),
                codes.optInt(i),
                days?.optInt(i, 1) != 0,
            ))
        }
        val startIdx = all.indexOfFirst { it.first.substringBefore('T') == date && it.second.hour == nowHour }.coerceAtLeast(0)
        val next = all.drop(startIdx).take(24).map { it.second }
        val restOfDay = all.drop(startIdx).filter { it.first.substringBefore('T') == date }.map { it.second }
        val d = o.getJSONObject("daily")
        return Forecast(
            place = p, date = date, nowHour = nowHour,
            temp = cur.optDouble("temperature_2m"), feels = cur.optDouble("apparent_temperature"),
            code = cur.optInt("weather_code"), isDay = cur.optInt("is_day", 1) != 0,
            max = d.getJSONArray("temperature_2m_max").optDouble(0), min = d.getJSONArray("temperature_2m_min").optDouble(0),
            dayCode = d.getJSONArray("weather_code").optInt(0),
            dayProbMax = d.optJSONArray("precipitation_probability_max")?.optInt(0) ?: 0,
            dayMm = d.optJSONArray("precipitation_sum")?.optDouble(0, 0.0) ?: 0.0,
            hours = next,
            rain = rainOf(restOfDay),
            offsetSec = o.optInt("utc_offset_seconds", 0),
        )
    }

    /** Horas con lluvia: probabilidad ≥ 35 %, o se esperan ≥ 0,1 mm, o el código ya es de lluvia. */
    fun rainOf(hours: List<WxHour>): RainInfo? {
        val wet = hours.filter { it.prob >= 35 || it.precip >= 0.1 || kind(it.code) in setOf(WxKind.DRIZZLE, WxKind.RAIN, WxKind.STORM, WxKind.SNOW) }
        if (wet.isEmpty()) return null
        // horas seguidas (o con un hueco de 1 h) forman un tramo
        val win = ArrayList<Pair<Int, Int>>()
        for (h in wet.map { it.hour }) {
            val last = win.lastOrNull()
            if (last != null && h - last.second <= 2) win[win.size - 1] = last.first to h else win.add(h to h)
        }
        return RainInfo(win, wet.maxOf { it.prob }, hours.sumOf { it.precip })
    }

    fun kind(code: Int): WxKind = when (code) {
        0, 1 -> WxKind.CLEAR
        2 -> WxKind.PARTLY
        3 -> WxKind.CLOUDY
        45, 48 -> WxKind.FOG
        51, 53, 55, 56, 57 -> WxKind.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> WxKind.RAIN
        71, 73, 75, 77, 85, 86 -> WxKind.SNOW
        95, 96, 99 -> WxKind.STORM
        else -> WxKind.CLOUDY
    }

    fun describe(code: Int): String = when (code) {
        0 -> "Despejado"
        1 -> "Casi despejado"
        2 -> "Parcialmente nublado"
        3 -> "Nublado"
        45, 48 -> "Niebla"
        51, 53, 55 -> "Llovizna"
        56, 57 -> "Llovizna helada"
        61 -> "Lluvia débil"
        63 -> "Lluvia"
        65 -> "Lluvia fuerte"
        66, 67 -> "Lluvia helada"
        71, 73, 75, 77 -> "Nieve"
        80, 81 -> "Chubascos"
        82 -> "Chubascos fuertes"
        85, 86 -> "Chubascos de nieve"
        95 -> "Tormenta"
        96, 99 -> "Tormenta con granizo"
        else -> "Sin datos"
    }

    fun deg(v: Double) = "${Math.round(v)}°"

    /** «Lluvia de 14:00 a 18:00 · 60 %» o «Hoy no va a llover». */
    fun rainText(f: Forecast): String {
        val r = f.rain ?: return if (f.nowHour >= 21) "No va a llover lo que queda de día" else "Hoy no va a llover"
        fun w(p: Pair<Int, Int>) = if (p.first == p.second) "a las %02d:00".format(p.first) else "de %02d:00 a %02d:00".format(p.first, (p.second + 1) % 24)
        val when_ = when (r.windows.size) {
            1 -> w(r.windows[0])
            2 -> w(r.windows[0]) + " y " + w(r.windows[1])
            else -> "de %02d:00 a %02d:00 a ratos".format(r.from, (r.to + 1) % 24)
        }
        val what = if (kind(f.dayCode) == WxKind.SNOW) "Nieve" else "Lluvia"
        val mm = if (r.mm >= 0.1) " · ${"%.1f".format(Locale("es"), r.mm)} mm" else ""
        return "$what $when_ · ${r.maxProb} %$mm"
    }

    /** Colores de la isla según el cielo. */
    fun scheme(f: Forecast): ArtColors.Scheme {
        val k = kind(f.code)
        val (a, b) = when {
            !f.isDay && (k == WxKind.CLEAR || k == WxKind.PARTLY) -> 0xFF2A2F6B.toInt() to 0xFF0E1030.toInt()
            k == WxKind.CLEAR -> 0xFF1F6FD1.toInt() to 0xFF0C2D66.toInt()
            k == WxKind.PARTLY -> 0xFF3567A8.toInt() to 0xFF15294A.toInt()
            k == WxKind.CLOUDY -> 0xFF4A5568.toInt() to 0xFF1C2230.toInt()
            k == WxKind.FOG -> 0xFF59606B.toInt() to 0xFF23272E.toInt()
            k == WxKind.STORM -> 0xFF3D2F5C.toInt() to 0xFF140F24.toInt()
            k == WxKind.SNOW -> 0xFF5C7FA6.toInt() to 0xFF233650.toInt()
            else -> 0xFF2F4F78.toInt() to 0xFF111E33.toInt()      // lluvia y llovizna
        }
        return ArtColors.Scheme(a, b, 0xFFFFD24A.toInt(), 0xFF8FD3FF.toInt())
    }
}
