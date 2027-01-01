package com.dinamicisland.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Analiza una playlist: lee sus canciones y comprueba cuáles tienen letra en LRCLIB. */
object PlaylistAnalyzer {
    enum class Source { API, EMBED }

    class Row(val track: SpTrack) { @Volatile var kind: LyricsKind? = null }

    class Job(val link: String) {
        @Volatile var name: String = ""
        @Volatile var source: Source? = null
        @Volatile var rows: List<Row> = emptyList()
        @Volatile var error: String? = null
        @Volatile var finished = false
        @Volatile var cancelled = false
        @Volatile var note: String? = null
        val checked = AtomicInteger(0)
        fun count(k: LyricsKind) = rows.count { it.kind == k }
    }

    @Volatile var job: Job? = null
        private set
    var listener: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private var notifyPending = false

    private fun notifyUi() {
        synchronized(this) { if (notifyPending) return; notifyPending = true }
        main.postDelayed({ synchronized(this) { notifyPending = false }; listener?.invoke() }, 150)
    }

    fun cancel() { job?.cancelled = true }

    /** Solo para las pruebas automáticas. */
    internal fun setJobForTest(j: Job?) { job = j }

    fun start(ctx: Context, link: String) {
        job?.cancelled = true
        val c = ctx.applicationContext
        val j = Job(link)
        job = j
        notifyUi()
        Thread { run(c, j) }.start()
    }

    private fun run(c: Context, j: Job) {
        val id = Spotify.playlistId(j.link)
        if (id == null) { j.error = "Ese enlace no parece de una playlist de Spotify"; j.finished = true; notifyUi(); return }

        // 1) API oficial (solo funciona con playlists tuyas o colaborativas)
        var tracks: List<SpTrack>? = null
        var apiError: SpotifyError? = null
        if (Spotify.isConnected(c)) {
            try {
                tracks = Spotify.playlistTracks(c, id)
                j.source = Source.API
                j.name = runCatching { Spotify.playlistName(c, id) }.getOrNull() ?: "Playlist"
            } catch (e: SpotifyError) {
                apiError = e
            }
        }
        // 2) vía sin claves
        if (tracks == null) {
            val emb = runCatching { SpotifyEmbed.playlist(id) }.getOrNull()
            if (emb != null && emb.second.isNotEmpty()) {
                tracks = emb.second
                j.name = emb.first
                j.source = Source.EMBED
                j.note = when {
                    apiError?.code == 403 -> "La playlist no es tuya, así que Spotify no deja leerla por la API. Se ha usado la página pública."
                    !Spotify.isConnected(c) -> "Se ha usado la página pública (sin cuenta)."
                    else -> "La API falló (${apiError?.code}); se ha usado la página pública."
                }
                if (tracks.size >= 100) j.note += " Puede que solo aparezcan las primeras ${tracks.size} canciones."
            }
        }
        if (tracks == null) {
            j.error = when {
                apiError?.code == 404 -> "No se encuentra la playlist. ¿Es pública?"
                apiError != null -> "Spotify no deja leer esta playlist (${apiError.code}) y la página pública tampoco respondió."
                else -> "No se pudo leer la playlist. Comprueba que es pública o conecta tu cuenta de Spotify."
            }
            j.finished = true; notifyUi(); return
        }
        j.rows = tracks.map { Row(it) }
        notifyUi()

        // 3) letras: 4 búsquedas a la vez
        val pool = Executors.newFixedThreadPool(4)
        for (row in j.rows) pool.execute {
            if (j.cancelled) return@execute
            val t = row.track
            val saved = LyricsStore.load(c, t.title, t.artists) != null
            var r = if (saved && !LyricsStore.stale(c, t.title, t.artists)) LyricsResult(LyricsKind.SYNCED)
            else LrcLib.lookup(t.title, t.artists, t.album, t.durationMs / 1000)
            if (saved && r.synced == null) r = LyricsResult(LyricsKind.SYNCED)
            r.synced?.let { LyricsStore.save(c, t.title, t.artists, it) }
            row.kind = r.kind
            j.checked.incrementAndGet()
            notifyUi()
        }
        pool.shutdown()
        pool.awaitTermination(30, java.util.concurrent.TimeUnit.MINUTES)
        j.finished = true
        notifyUi()
    }
}
