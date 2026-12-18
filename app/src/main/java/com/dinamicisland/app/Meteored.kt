package com.dinamicisland.app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/** Una localidad de Meteored (se identifica por su hash). */
data class MrLoc(val hash: String, val name: String, val desc: String, val country: String) {
    val label get() = listOf(desc, country).filter { it.isNotBlank() && !it.equals(name, true) }.distinct().joinToString(", ")
    fun toJson(): JSONObject = JSONObject().put("h", hash).put("n", name).put("d", desc).put("c", country)

    companion object {
        fun fromJson(o: JSONObject) = MrLoc(o.getString("h"), o.optString("n"), o.optString("d"), o.optString("c"))
    }
}

/** Las 24 horas de hoy según Meteored (hora local del sitio, de 0 a 23). */
data class MrDay(val startMs: Long, val hours: List<WxHour>)

class MeteoredException(val code: Int, msg: String) : java.io.IOException(msg)

/**
 * Lluvia de Meteored (api.meteored.com). Necesita la API key de la cuenta del usuario,
 * que se guarda solo en el móvil (Ajustes › Tiempo).
 */
object Meteored {
    private const val BASE = "https://api.meteored.com"
    private const val CACHE_MS = 30 * 60_000L

    fun key(c: Context) = Prefs.sp(c).getString("mr_key", "") ?: ""
    fun setKey(c: Context, v: String) = Prefs.sp(c).edit().putString("mr_key", v.trim()).remove("mr_cache").apply()
    fun enabled(c: Context) = key(c).isNotBlank()

    /** La localidad de Meteored emparejada con el lugar elegido (o null si aún no hay). */
    fun loc(c: Context, p: Place): MrLoc? = runCatching {
        val o = JSONObject(Prefs.sp(c).getString("mr_loc", null) ?: return null)
        if (o.optString("for") != placeId(p)) return null
        MrLoc.fromJson(o)
    }.getOrNull()

    fun setLoc(c: Context, p: Place, l: MrLoc) =
        Prefs.sp(c).edit().putString("mr_loc", l.toJson().put("for", placeId(p)).toString()).remove("mr_cache").apply()

    private fun placeId(p: Place) = "%.4f,%.4f".format(java.util.Locale.US, p.lat, p.lon)

    private fun get(path: String, key: String): String {
        val con = URL(BASE + path).openConnection() as HttpURLConnection
        con.connectTimeout = 8000; con.readTimeout = 8000
        con.setRequestProperty("x-api-key", key)
        con.setRequestProperty("Accept", "application/json")
        try {
            val code = con.responseCode
            if (code == 401 || code == 403) throw MeteoredException(code, "La API key de Meteored no es válida")
            if (code == 429) throw MeteoredException(code, "Has gastado las consultas de tu plan de Meteored")
            if (code != 200) throw MeteoredException(code, "Meteored respondió HTTP $code")
            return con.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { con.disconnect() }
    }

    /** Busca localidades. Llamar fuera del hilo principal. */
    fun search(q: String, key: String): List<MrLoc> {
        val enc = URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")
        return parseSearch(get("/api/location/v1/search/txt/$enc", key))
    }

    fun parseSearch(body: String): List<MrLoc> {
        val arr = JSONObject(body).optJSONObject("data")?.optJSONArray("locations") ?: return emptyList()
        val out = ArrayList<MrLoc>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val h = o.optString("hash")
            if (h.isBlank() || out.any { it.hash == h }) continue
            out.add(MrLoc(h, o.optString("name"), o.optString("description"), o.optString("country_name")))
        }
        return out
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    /** La localidad que mejor encaja con el lugar elegido (mismo nombre y misma zona), o null. */
    fun best(p: Place, list: List<MrLoc>): MrLoc? {
        val name = norm(p.name)
        val area = norm(p.detail).split(',').map { it.trim() }.filter { it.isNotBlank() }
        fun score(l: MrLoc): Int {
            val n = norm(l.name)
            var s = when {
                n == name -> 10
                n.startsWith("$name ") || name.startsWith("$n ") || n.contains(name) -> 4
                else -> return -1
            }
            val where = norm(l.desc + ", " + l.country)
            s += area.count { it.length >= 3 && where.contains(it) } * 3
            return s
        }
        return list.map { it to score(it) }.filter { it.second >= 0 }.maxByOrNull { it.second }?.first
    }

    /** Empareja el lugar con Meteored buscando por su nombre. */
    fun match(c: Context, p: Place): MrLoc? {
        loc(c, p)?.let { return it }
        val l = best(p, search(p.name, key(c))) ?: return null
        setLoc(c, p, l)
        return l
    }

    /** Las horas de hoy en Meteored (con caché de 30 min). Llamar fuera del hilo principal. */
    fun today(c: Context, p: Place): MrDay? {
        if (!enabled(c)) return null
        val l = match(c, p) ?: return null
        val sp = Prefs.sp(c)
        val cached = runCatching {
            val o = JSONObject(sp.getString("mr_cache", null)!!)
            if (o.getString("h") == l.hash && System.currentTimeMillis() - o.getLong("at") < CACHE_MS) o.getString("body") else null
        }.getOrNull()
        val body = cached ?: get("/api/forecast/v2/hourly/${l.hash}", key(c)).also {
            sp.edit().putString("mr_cache", JSONObject().put("h", l.hash).put("at", System.currentTimeMillis()).put("body", it).toString()).apply()
        }
        return parseHourly(body)
    }

    /** La última respuesta guardada para ese lugar, aunque sea vieja (sin red). */
    fun cachedToday(c: Context, p: Place): MrDay? = runCatching {
        val l = loc(c, p) ?: return null
        val o = JSONObject(Prefs.sp(c).getString("mr_cache", null) ?: return null)
        if (o.getString("h") != l.hash) return null
        parseHourly(o.getString("body"))
    }.getOrNull()

    fun parseHourly(body: String): MrDay {
        val d = JSONObject(body).getJSONObject("data")
        val arr = d.getJSONArray("hours")
        val hours = (0 until arr.length()).map { i ->
            val h = arr.getJSONObject(i)
            val pr = h.optJSONObject("precipitation")
            val sym = h.optJSONObject("symbol")
            val night = sym?.optBoolean("night", false) ?: false
            WxHour(
                hour = i % 24,
                temp = h.optJSONObject("temperature")?.optDouble("value", 0.0) ?: 0.0,
                prob = pr?.optInt("probability", 0) ?: 0,
                precip = pr?.optDouble("total", 0.0) ?: 0.0,
                code = 0,
                isDay = !night,
            )
        }
        return MrDay(d.optLong("start"), hours)
    }
}
