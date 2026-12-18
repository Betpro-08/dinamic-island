package com.dinamicisland.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

data class SpTrack(val title: String, val artists: String, val album: String?, val durationMs: Long)
data class SpPlaylist(val id: String, val name: String, val total: Int)

class SpotifyError(val code: Int, msg: String) : Exception(msg)

/**
 * Acceso a la API oficial de Spotify con la cuenta del usuario (Authorization Code + PKCE).
 * Sin secreto de cliente: solo hace falta el Client ID de la app creada en el panel de Spotify.
 * El navegador vuelve a http://127.0.0.1:8888/callback, donde la app escucha un momento.
 */
object Spotify {
    const val PORT = 8888
    const val REDIRECT = "http://127.0.0.1:$PORT/callback"
    private const val SCOPES = "playlist-read-private playlist-read-collaborative"
    private const val API = "https://api.spotify.com/v1"
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var server: ServerSocket? = null

    private fun sp(c: Context) = Prefs.sp(c)
    fun clientId(c: Context) = sp(c).getString("sp_client_id", "")!!
    fun setClientId(c: Context, v: String) = sp(c).edit().putString("sp_client_id", v.trim()).apply()
    fun isConnected(c: Context) = !sp(c).getString("sp_refresh", null).isNullOrBlank()
    fun userName(c: Context) = sp(c).getString("sp_user", null)
    fun userId(c: Context) = sp(c).getString("sp_user_id", null)

    fun disconnect(c: Context) = sp(c).edit()
        .remove("sp_access").remove("sp_refresh").remove("sp_expires").remove("sp_user").remove("sp_user_id").apply()

    // ------------------------------------------------------------ inicio de sesión

    /** Abre el navegador para iniciar sesión. [done] recibe null si todo fue bien o un mensaje de error. */
    fun login(a: Activity, done: (String?) -> Unit) {
        val clientId = clientId(a)
        if (clientId.isBlank()) { done("Primero pega tu Client ID"); return }
        val ctx = a.applicationContext
        val verifier = randomString(64)
        val challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val state = randomString(16)

        runCatching { server?.close() }
        val ss = try {
            ServerSocket(PORT, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5 * 60_000 }
        } catch (e: Exception) {
            done("No se pudo abrir el puerto $PORT del móvil. Cierra otras apps e inténtalo de nuevo."); return
        }
        server = ss
        Thread {
            val err = try {
                ss.accept().use { sock ->
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val line = reader.readLine() ?: ""
                    val query = line.substringAfter("?", "").substringBefore(" ")
                    val params = query.split("&").mapNotNull {
                        val kv = it.split("=", limit = 2)
                        if (kv.size == 2) kv[0] to URLDecoder.decode(kv[1], "UTF-8") else null
                    }.toMap()
                    val result = when {
                        params["state"] != state -> "La respuesta de Spotify no coincide. Inténtalo otra vez."
                        params["error"] != null -> if (params["error"] == "access_denied") "Has cancelado el inicio de sesión" else "Spotify dijo: ${params["error"]}"
                        params["code"] == null -> "Spotify no devolvió el código de acceso"
                        else -> exchange(ctx, clientId, params["code"]!!, verifier)
                    }
                    val html = page(result == null, result)
                    val bytes = html.toByteArray()
                    sock.getOutputStream().apply {
                        write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        write(bytes); flush()
                    }
                    result
                }
            } catch (e: java.net.SocketTimeoutException) {
                "Se acabó el tiempo para iniciar sesión"
            } catch (e: Exception) {
                if (ss.isClosed) "Inicio de sesión cancelado" else "Error: ${e.message}"
            } finally {
                runCatching { ss.close() }
            }
            main.post { done(err) }
        }.start()

        val url = "https://accounts.spotify.com/authorize?client_id=${enc(clientId)}&response_type=code" +
            "&redirect_uri=${enc(REDIRECT)}&code_challenge_method=S256&code_challenge=$challenge" +
            "&scope=${enc(SCOPES)}&state=$state"
        a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun page(ok: Boolean, err: String?): String {
        val title = if (ok) "¡Conectado!" else "No se pudo conectar"
        val msg = if (ok) "Ya puedes volver a dinamic island." else (err ?: "")
        return """<!DOCTYPE html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>dinamic island</title></head><body style="margin:0;font-family:sans-serif;background:#0b0b10;color:#f2f2f5;display:flex;min-height:100vh;align-items:center;justify-content:center;text-align:center">
            <div style="padding:32px"><div style="font-size:48px">${if (ok) "✅" else "⚠️"}</div><h2>$title</h2><p style="color:#9a9ab0">${esc(msg)}</p>
            <a href="dinamicisland://spotify" style="display:inline-block;margin-top:16px;padding:14px 26px;border-radius:24px;background:#7c5cff;color:#fff;text-decoration:none;font-weight:bold">Volver a dinamic island</a></div></body></html>"""
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Cambia el código por los tokens. Devuelve null si va bien o un mensaje de error. */
    private fun exchange(c: Context, clientId: String, code: String, verifier: String): String? {
        val (rc, body) = post(
            "https://accounts.spotify.com/api/token",
            "grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(REDIRECT)}&client_id=${enc(clientId)}&code_verifier=${enc(verifier)}",
        )
        if (rc != 200 || body == null) return "Spotify rechazó el acceso ($rc). Revisa el Client ID y la Redirect URI."
        saveTokens(c, JSONObject(body))
        // nombre del usuario (para mostrarlo y saber qué playlists son suyas)
        runCatching {
            val (mc, me) = api(c, "$API/me")
            if (mc == 200 && me != null) {
                val o = JSONObject(me)
                sp(c).edit().putString("sp_user", o.optString("display_name").ifBlank { o.optString("id") })
                    .putString("sp_user_id", o.optString("id")).apply()
            } else if (mc == 403) {
                disconnect(c)
                return "Spotify no deja usar la app a esta cuenta (403). En el panel de Spotify, abre tu app → User Management y añade tu email."
            }
        }
        return null
    }

    private fun saveTokens(c: Context, o: JSONObject) {
        val e = sp(c).edit()
            .putString("sp_access", o.getString("access_token"))
            .putLong("sp_expires", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000)
        o.optString("refresh_token").takeIf { it.isNotBlank() }?.let { e.putString("sp_refresh", it) }
        e.apply()
    }

    @Synchronized
    private fun accessToken(c: Context, forceRefresh: Boolean = false): String? {
        val tok = sp(c).getString("sp_access", null)
        if (!forceRefresh && tok != null && sp(c).getLong("sp_expires", 0) > System.currentTimeMillis() + 60_000) return tok
        val refresh = sp(c).getString("sp_refresh", null) ?: return null
        val (rc, body) = post(
            "https://accounts.spotify.com/api/token",
            "grant_type=refresh_token&refresh_token=${enc(refresh)}&client_id=${enc(clientId(c))}",
        )
        if (rc == 400) { disconnect(c); return null }
        if (rc != 200 || body == null) return null
        saveTokens(c, JSONObject(body))
        return sp(c).getString("sp_access", null)
    }

    // ------------------------------------------------------------ API

    private fun api(c: Context, url: String): Pair<Int, String?> {
        var tok = accessToken(c) ?: return 401 to null
        var r = http("GET", url, null, tok)
        if (r.first == 401) {
            tok = accessToken(c, forceRefresh = true) ?: return 401 to null
            r = http("GET", url, null, tok)
        }
        if (r.first == 429) { Thread.sleep(2000); r = http("GET", url, null, tok) }
        return r
    }

    /** Tus playlists (propias o colaborativas): las únicas que la API deja leer. */
    fun myPlaylists(c: Context): List<SpPlaylist> {
        val me = userId(c)
        val out = ArrayList<SpPlaylist>()
        var url: String? = "$API/me/playlists?limit=50"
        while (url != null) {
            val (rc, body) = api(c, url)
            if (rc != 200 || body == null) throw SpotifyError(rc, "No se pudieron leer tus playlists ($rc)")
            val o = JSONObject(body)
            val items = o.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val p = items.optJSONObject(i) ?: continue
                val owner = p.optJSONObject("owner")?.optString("id")
                if (me != null && owner != me && !p.optBoolean("collaborative")) continue
                val total = (p.optJSONObject("items") ?: p.optJSONObject("tracks"))?.optInt("total") ?: 0
                out.add(SpPlaylist(p.getString("id"), p.optString("name"), total))
            }
            url = o.optString("next").takeIf { it.startsWith("http") }
        }
        return out
    }

    fun playlistName(c: Context, id: String): String? {
        val (rc, body) = api(c, "$API/playlists/$id?fields=name")
        return if (rc == 200 && body != null) JSONObject(body).optString("name").ifBlank { null } else null
    }

    /** Canciones de una playlist por la API oficial. Lanza SpotifyError (p. ej. 403 si no es tuya). */
    fun playlistTracks(c: Context, id: String): List<SpTrack> {
        val out = ArrayList<SpTrack>()
        var url: String? = "$API/playlists/$id/items?limit=50&additional_types=track"
        while (url != null) {
            val (rc, body) = api(c, url)
            if (rc != 200 || body == null) throw SpotifyError(rc, "La API de Spotify respondió $rc")
            val o = JSONObject(body)
            val items = o.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val it = items.optJSONObject(i) ?: continue
                val t = it.optJSONObject("item") ?: it.optJSONObject("track") ?: continue
                if (t.optString("type", "track") != "track") continue
                val artists = t.optJSONArray("artists")?.let { a -> (0 until a.length()).joinToString(", ") { k -> a.getJSONObject(k).optString("name") } } ?: ""
                out.add(SpTrack(t.optString("name"), artists, t.optJSONObject("album")?.optString("name"), t.optLong("duration_ms")))
            }
            url = o.optString("next").takeIf { it.startsWith("http") }
        }
        return out
    }

    // ------------------------------------------------------------ utilidades

    /** Saca el ID de una playlist de un enlace de Spotify (también los enlaces cortos). */
    fun playlistId(link: String): String? {
        Regex("""playlist[/:]([A-Za-z0-9]{22})""").find(link)?.let { return it.groupValues[1] }
        val short = Regex("""https?://(spotify\.link|spoti\.fi)/\S+""").find(link)?.value ?: return null
        // los enlaces cortos redirigen a open.spotify.com
        return runCatching {
            val c = URL(short).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", SpotifyEmbed.UA)
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val all = c.url.toString() + " " + body
            c.disconnect()
            Regex("""playlist[/:]([A-Za-z0-9]{22})""").find(all)?.groupValues?.get(1)
        }.getOrNull()
    }

    private fun randomString(n: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val r = SecureRandom()
        return (1..n).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    private fun b64url(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun post(url: String, form: String) = http("POST", url, form, null)

    private fun http(method: String, url: String, form: String?, token: String?): Pair<Int, String?> {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.connectTimeout = 10000; c.readTimeout = 15000
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            if (form != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(form.toByteArray()) }
            }
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }
            code to body
        } catch (e: Exception) {
            -1 to null
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Vía sin claves: lee la versión pública incrustada de la playlist (open.spotify.com/embed).
 * No es oficial y puede dejar de funcionar si Spotify la cambia; suele traer hasta ~100 canciones.
 */
object SpotifyEmbed {
    const val UA = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

    fun playlist(id: String): Pair<String, List<SpTrack>>? {
        val c = URL("https://open.spotify.com/embed/playlist/$id").openConnection() as HttpURLConnection
        val html = try {
            c.connectTimeout = 10000; c.readTimeout = 15000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept-Language", "es-ES,es;q=0.9")
            if (c.responseCode != 200) return null
            c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            return null
        } finally {
            c.disconnect()
        }
        return parse(html)
    }

    /** Extrae nombre y canciones del JSON __NEXT_DATA__ de la página incrustada. */
    fun parse(html: String): Pair<String, List<SpTrack>>? {
        val m = Regex("""<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).find(html) ?: return null
        val root = runCatching { JSONObject(m.groupValues[1]) }.getOrNull() ?: return null
        val entity = findWithTrackList(root) ?: return null
        val list = entity.getJSONArray("trackList")
        val tracks = (0 until list.length()).mapNotNull { i ->
            val t = list.optJSONObject(i) ?: return@mapNotNull null
            val title = t.optString("title").ifBlank { t.optString("name") }
            if (title.isBlank()) return@mapNotNull null
            val artists = t.optString("subtitle").replace(' ', ' ').replace(Regex("""\s*,\s*"""), ", ").trim()
            SpTrack(title, artists, null, t.optLong("duration", t.optLong("duration_ms")))
        }
        val name = entity.optString("name").ifBlank { entity.optString("title") }.ifBlank { "Playlist" }
        return name to tracks
    }

    private fun findWithTrackList(o: Any?): JSONObject? {
        when (o) {
            is JSONObject -> {
                if (o.optJSONArray("trackList") != null) return o
                for (k in o.keys()) findWithTrackList(o.opt(k))?.let { return it }
            }
            is JSONArray -> for (i in 0 until o.length()) findWithTrackList(o.opt(i))?.let { return it }
        }
        return null
    }
}
