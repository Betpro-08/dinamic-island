package com.dinamicisland.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Choreographer
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import java.net.URL
import java.util.concurrent.Executors

/** Gestiona la ventana flotante de la isla y decide cuándo mostrarla. */
class IslandController(base: Context) : IslandActions {
    private val ctx: Context = base.createWindowContext(
        base.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null,
    )
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val power = ctx.getSystemService(PowerManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    /** Aparte: el color no espera a que se busque la letra por internet. */
    private val colorIo = Executors.newSingleThreadExecutor()
    val detector = ModeDetector(ctx)

    private var media: MediaController? = null
    private var meta: MediaMetadata? = null
    private var state: PlaybackState? = null
    private var art: Bitmap? = null
    private var colors = ArtColors.DEFAULT
    private var preview = false
    private val previewStart = SystemClock.elapsedRealtime()
    private var trackKey: String? = null
    private var lyrics: List<LrcLine>? = null
    private val lyricsCache = object : LinkedHashMap<String, List<LrcLine>?>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<LrcLine>?>) = size > 40
    }
    private var pausedAt = 0L
    /** Cuándo cambió la canción: entre dos canciones Spotify a veces pausa un instante y no hay que ocultar la isla. */
    private var trackChangedAt = 0L
    /** Portada de la canción anterior, que se mantiene un momento si la nueva aún no ha llegado. */
    private val artTimeout = Runnable { if (artPending) { artPending = false; art = null; render() } }
    private var artPending = false
    private val notifQueue = ArrayDeque<IslandNotif>()
    private var currentNotif: IslandNotif? = null
    private val endNotif = Runnable { finishNotif() }
    private var lastInteraction = 0L
    /** Estaba desplegada cuando llegó la notificación: al acabar vuelve a desplegarse. */
    private var resumeExpanded = false
    /** Se ha pedido la isla desde la notificación permanente: sin música enseña la hora. */
    var clockOn = false
        private set
    private var clockWx: Forecast? = null
    private var clockWxLoading = false

    private var island: IslandView? = null
    private var islandLp: WindowManager.LayoutParams? = null
    private var shown = false
    private var shownAt = 0L
    /** La ventana está puesta (puede estar desapareciendo con su animación). */
    private var attached = false
    private var notifScheme = ArtColors.DEFAULT
    private var swipeAnim: android.animation.ValueAnimator? = null
    private var probe: View? = null
    private var cutoutCenterY = -1
    private var policyRunning = false
    private var frameRunning = false

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "lyrics") { trackKey = null; onMetadata(meta) }
        if (key == "offset_dp" || key == "offset_x_dp" || key == "width_pct" || key == "height_pct") applyGeometry()
        if (key == "art_color") updateColors()
        if (key == "ball_speed") island?.ballSpeed = Prefs.ballSpeed(ctx) / 100f
        evaluate()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                clockOn = false     // se pide de nuevo cada vez
                // con la pantalla apagada los temporizadores se paran: si no se olvidan, saldrían al encenderla
                pendingUpdate = null
                notifQueue.removeAll { !isDaily(it) }
                // el tiempo que no llegó a abrirse no se da por mostrado: saldrá al volver a desbloquear
                val unseen = currentNotif?.wx != null && pendingDailyWx
                if (currentNotif != null && (!isDaily(currentNotif) || unseen)) { main.removeCallbacks(endNotif); currentNotif = null; resumeExpanded = false }
                removeNow()         // no se ve: sin animación, que se quedaría a medias
                if (currentNotif == null && notifQueue.isNotEmpty()) notifQueue.clear()
            }
            evaluate()
        }
    }

    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(m: MediaMetadata?) = onMetadata(m)
        override fun onPlaybackStateChanged(s: PlaybackState?) = onState(s)
        override fun onSessionDestroyed() = setController(null)
    }

    init {
        Prefs.sp(ctx).registerOnSharedPreferenceChangeListener(prefsListener)
        ctx.registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }, Context.RECEIVER_NOT_EXPORTED)
    }

    fun destroy() {
        setController(null)
        main.removeCallbacksAndMessages(null)
        currentNotif = null; notifQueue.clear(); clockOn = false
        removeNow(); removeProbe()
        Prefs.sp(ctx).unregisterOnSharedPreferenceChangeListener(prefsListener)
        runCatching { ctx.unregisterReceiver(screenReceiver) }
        io.shutdownNow(); colorIo.shutdownNow()
    }

    // ------------------------------------------------------------ media

    fun setController(mc: MediaController?) {
        if (mc?.sessionToken == media?.sessionToken) return
        media?.unregisterCallback(cb)
        media = mc
        if (mc == null) {
            meta = null; state = null; trackKey = null; lyrics = null; art = null
            if (preview) render() else evaluate()      // si hay una notificación puesta, sigue
            return
        }
        mc.registerCallback(cb, main)
        onMetadata(mc.metadata)
        onState(mc.playbackState)
        startPolicy()
    }

    private fun onMetadata(m: MediaMetadata?) {
        meta = m
        if (m == null) { evaluate(); return }
        val title = m.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
        val album = m.getString(MediaMetadata.METADATA_KEY_ALBUM)
        val dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val key = "$title|$artist|${dur / 1000}"
        val newArt = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val sameSong = key.substringBeforeLast('|') == trackKey?.substringBeforeLast('|')
        if (newArt != null) { artPending = false; main.removeCallbacks(artTimeout); art = newArt }
        else if (!sameSong && art != null) {
            // Spotify suele mandar la canción y luego su portada: se deja la anterior hasta que llegue
            // (así la portada pasa directamente de una a otra, sin un fogonazo de color en medio)
            artPending = true
            main.removeCallbacks(artTimeout); main.postDelayed(artTimeout, 2500)
        }
        updateColors()
        if (newArt == null) {
            val uri = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: m.getString(MediaMetadata.METADATA_KEY_ART_URI)
            if (uri != null && uri.startsWith("http")) io.execute {
                val b = runCatching { URL(uri).openStream().use { BitmapFactory.decodeStream(it) } }.getOrNull()
                main.post { if (trackKey == key && b != null) { artPending = false; main.removeCallbacks(artTimeout); art = b; updateColors(); render() } }
            }
        }
        if (key != trackKey) {
            if (trackKey != null && !sameSong) trackChangedAt = SystemClock.elapsedRealtime()
            trackKey = key
            lyrics = null
            if (Prefs.lyrics(ctx) && title.isNotBlank()) {
                if (lyricsCache.containsKey(key)) lyrics = lyricsCache[key]
                else io.execute {
                    fun show(l: List<LrcLine>?) = main.post {
                        lyricsCache[key] = l
                        if (trackKey == key) { lyrics = l; render() }
                    }
                    // la guardada sale al instante; si no tiene tiempos por palabra, se buscan mientras suena
                    val saved = LyricsStore.load(ctx, title, artist)
                    if (saved != null) show(saved)
                    if (saved == null || LyricsStore.stale(ctx, title, artist)) {
                        val l = runCatching {
                            val r = LrcLib.lookup(title, artist, album, dur / 1000)
                            r.synced?.let { LyricsStore.save(ctx, title, artist, it) }
                            r.synced?.let { LrcParser.parse(it) }?.takeIf { it.isNotEmpty() }
                        }.getOrNull()
                        if (saved == null || l?.any { it.real } == true) show(l)
                    }
                }
            }
        }
        render()
        evaluate()
    }

    /** Color de la portada para la app. Entre dos canciones se mantiene el anterior hasta que llega la nueva portada. */
    fun coverAccent(): Int? = if (meta != null && colors != ArtColors.DEFAULT && Prefs.artColor(ctx)) colors.accent else null

    /** Título, artista y portada de lo que suena, para la vista previa de la app. */
    fun song(): Triple<String, String, Bitmap>? {
        val m = meta ?: return null
        val b = art?.takeIf { !it.isRecycled } ?: return null
        return Triple(m.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(), m.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), b)
    }

    private fun updateColors() {
        val b = art
        if (!Prefs.artColor(ctx)) { colors = ArtColors.DEFAULT; if (island?.clockMode != true && currentNotif == null) island?.setScheme(colors); return }
        // Spotify a veces manda la canción antes que su portada: mantenemos el color actual hasta que llegue
        if (b == null || b.isRecycled) return
        colorIo.execute {
            val sch = runCatching {
                val small = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 32, 32, true)
                val px = IntArray(32 * 32)
                small.getPixels(px, 0, 32, 0, 0, 32, 32)
                ArtColors.fromPixels(px)
            }.getOrDefault(ArtColors.DEFAULT)
            main.post { if (art === b) { colors = sch; if (island?.clockMode != true && currentNotif == null) island?.setScheme(sch) } }
        }
    }

    /** Vista previa desde los ajustes: muestra la isla aunque no suene nada. */
    fun setPreview(on: Boolean) {
        if (preview == on) return
        preview = on
        if (on && Settings.canDrawOverlays(ctx)) ensureProbe()
        if (on) startPolicy()
        evaluate()
        if (!on && media == null) removeProbe()
        render()
    }

    private fun onState(s: PlaybackState?) {
        val wasPlaying = isPlaying()
        state = s
        if (wasPlaying && !isPlaying()) {
            pausedAt = SystemClock.elapsedRealtime()
            main.postDelayed({ evaluate() }, PAUSE_HIDE_MS + 50)
            main.postDelayed({ evaluate() }, SKIP_GRACE_MS + 50)
        }
        render()
        evaluate()
    }

    private fun isPlaying() = when (state?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
        PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM, PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING -> true
        else -> false
    }

    private fun position(): Long {
        val s = state ?: return 0
        var p = s.position
        if (s.state == PlaybackState.STATE_PLAYING && s.lastPositionUpdateTime > 0) {
            p += ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
        }
        val d = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        return if (d > 0) p.coerceIn(0, d) else p.coerceAtLeast(0)
    }

    // ------------------------------------------------------------ política

    private val policyTick = object : Runnable {
        override fun run() {
            if (media == null && !preview && currentNotif == null && !clockOn) { policyRunning = false; return }
            evaluate()
            main.postDelayed(this, if (power.isInteractive) 500 else 5000)
        }
    }

    private fun startPolicy() {
        if (policyRunning) return
        policyRunning = true
        main.post(policyTick)
    }

    /** ¿Por qué no se muestra? null = se muestra. Lo usa también la pantalla de inicio. */
    fun hiddenReason(): String? {
        if (!Prefs.enabled(ctx)) return "Isla desactivada"
        if (!Settings.canDrawOverlays(ctx)) return "Falta el permiso de mostrar sobre otras apps"
        if (preview) return null
        return blockedReason(currentNotif != null, daily = isDaily(currentNotif))
    }

    /** Reglas comunes; con [forNotif] no hace falta música y Spotify abierto no la oculta. */
    /** ¿Por qué no hay isla de música? null = hay música que enseñar. */
    private fun musicReason(): String? {
        if (media == null || meta == null) return "Spotify no está reproduciendo"
        if (swipedAway) return "Quitada deslizando (vuelve al abrir la app)"
        // en pausa se oculta (salvo si está expandida, para poder darle a play otra vez)
        val musicExpanded = island?.isExpanded == true && island?.clockMode != true
        val now = SystemClock.elapsedRealtime()
        // justo al cambiar de canción se da más margen: Spotify pausa un instante entre una y otra
        val wait = if (now - trackChangedAt < SKIP_GRACE_MS) SKIP_GRACE_MS else PAUSE_HIDE_MS
        if (!isPlaying() && now - pausedAt > wait && !musicExpanded) return "En pausa"
        return null
    }

    /** Sin música y pedida desde la notificación: la isla enseña la hora. */
    private fun wantsClock() = clockOn && !preview && musicReason() != null

    /** Las diarias (tiempo y día de estudio) las programas tú: no las ocultan los modos «tranquilos». */
    private fun isDaily(n: IslandNotif?) = n != null && (n.wx != null || n.study != null)

    private fun blockedReason(forNotif: Boolean, daily: Boolean = false): String? {
        val clock = wantsClock()
        if (!forNotif && !clock) musicReason()?.let { return it }
        if (!power.isInteractive) return "Pantalla apagada"
        detector.updateForeground()
        val fg = detector.foregroundPkg
        if (!forNotif && !clock && fg == SPOTIFY) return "Spotify está abierto"
        if (fg != null && fg in Prefs.excluded(ctx)) return "App excluida abierta"
        val active = detector.activeModes()
        // Un juego siempre va a pantalla completa: si el modo juego dice «Sí», manda sobre «Pantalla completa»
        val gameShows = Mode.GAME in active && Prefs.showInMode(ctx, Mode.GAME)
        val blocking = active.firstOrNull { !Prefs.showInMode(ctx, it) && !(gameShows && it == Mode.FULLSCREEN) && !(daily && it in DAILY_IGNORES) }
        if (blocking != null) return "Modo activo: ${blocking.title}"
        return null
    }

    /** Desde cuándo hay motivo para enseñar la música (0 = no lo hay). */
    private var musicSince = 0L
    private val settle = Runnable { evaluate() }

    /**
     * La isla de música espera a que la situación se asiente antes de abrirse: Spotify pasa un instante por
     * «cargando», o la app de delante tarda en saberse, y la isla empezaba a abrirse para cerrarse enseguida.
     */
    private fun settled(): Boolean {
        if (shown || preview || currentNotif != null || wantsClock()) return true
        if (state?.state != PlaybackState.STATE_PLAYING) { musicSince = 0; return false }
        val now = SystemClock.elapsedRealtime()
        if (musicSince == 0L) musicSince = now
        val left = MUSIC_SETTLE_MS - (now - musicSince)
        main.removeCallbacks(settle)
        if (left > 0) main.postDelayed(settle, left)
        return left <= 0
    }

    fun evaluate() {
        // siempre puesta: así se sabe si hay pantalla completa antes de abrir la isla, no después
        if (Prefs.enabled(ctx) && Settings.canDrawOverlays(ctx)) ensureProbe()
        val why = hiddenReason()
        if (why == null) { if (settled()) show() } else {
            musicSince = 0
            val early = shown && power.isInteractive && SystemClock.elapsedRealtime() - shownAt < FALSE_START_MS
            hide()
            // después de cerrar: guardar el registro vuelve a llamar aquí (prefsListener)
            if (early) Morning.log(ctx, "⚠ La isla se cerró nada más abrirse: $why")
        }
        syncClockMode()
        // con música sonando, desplegada se queda hasta que toques fuera;
        // en pausa sí se recoge sola al rato (y entonces se oculta)
        island?.let {
            if (it.isExpanded && !it.clockMode && !isPlaying() && SystemClock.elapsedRealtime() - lastInteraction > AUTO_COLLAPSE_MS) it.setExpanded(false)
        }
    }

    // ------------------------------------------------------------ ventanas

    private fun ensureProbe() {
        if (probe != null) return
        val v = View(ctx)
        v.setOnApplyWindowInsetsListener { _, insets ->
            detector.fullscreen = !insets.isVisible(WindowInsets.Type.statusBars())
            val r = insets.displayCutout?.boundingRectTop
            val cy = if (r != null && !r.isEmpty) r.centerY() else -1
            if (cy != cutoutCenterY) { cutoutCenterY = cy; applyGeometry() }
            main.post { evaluate() }
            insets
        }
        val lp = WindowManager.LayoutParams(
            1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        if (runCatching { wm.addView(v, lp) }.isSuccess) probe = v
    }

    private fun removeProbe() {
        probe?.let { runCatching { wm.removeViewImmediate(it) } }
        probe = null
    }

    private fun statusBarHeight(): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else ctx.dpi(28)
    }

    private fun islandY(): Int {
        val compactH = (ctx.dp(34f) * Prefs.heightPct(ctx) / 100f).toInt()
        val center = if (cutoutCenterY > 0) cutoutCenterY else statusBarHeight() / 2
        return (center - compactH / 2 + ctx.dpi(Prefs.offsetDp(ctx))).coerceAtLeast(0)
    }

    private fun applyGeometry() {
        val v = island ?: return
        v.applyScale(Prefs.widthPct(ctx) / 100f, Prefs.heightPct(ctx) / 100f)
        islandLp?.let { lp ->
            lp.y = islandY()
            lp.x = ctx.dpi(Prefs.offsetXDp(ctx))
            if (shown) runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    private fun show() {
        if (shown) return
        val v = island ?: IslandView(ctx, this).also { island = it }
        v.ballSpeed = Prefs.ballSpeed(ctx) / 100f
        if (!attached) {
            v.applyScale(Prefs.widthPct(ctx) / 100f, Prefs.heightPct(ctx) / 100f)
            v.setClockWeather(clockWx)
            v.setClockMode(wantsClock())
            v.setScheme(if (currentNotif != null) notifScheme else baseScheme(), animate = false)
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = islandY()
                x = ctx.dpi(Prefs.offsetXDp(ctx))
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                title = "dinamic island"
            }
            islandLp = lp
            if (runCatching { wm.addView(v, lp) }.isFailure) return
            attached = true
        }
        shown = true
        shownAt = SystemClock.elapsedRealtime()
        v.alpha = 1f
        render()
        // nace como una bolita en el centro y se abre
        val notifNow = currentNotif != null
        v.appear(if (notifNow) Layer.NOTIF else Layer.COMPACT) { if (notifNow) currentNotif?.let { onShown(it); restartNotifTimer(durFor(it, false)) } }
        startFrames()
    }

    private fun hide() {
        if (!shown) return
        shown = false
        val v = island ?: return
        v.disappear { if (!shown) removeNow() }
    }

    /** Quita la ventana al momento. */
    private fun removeNow() {
        swipeAnim?.cancel()
        val v = island ?: return
        shown = false
        v.reset()
        if (attached) runCatching { wm.removeViewImmediate(v) }
        attached = false
        v.alpha = 1f
        islandLp?.x = ctx.dpi(Prefs.offsetXDp(ctx))
    }

    // ------------------------------------------------------------ deslizar para quitar

    override fun onSwipe(dx: Float) {
        val v = island ?: return
        val lp = islandLp ?: return
        if (!attached) return
        swipeAnim?.cancel()
        lp.x = ctx.dpi(Prefs.offsetXDp(ctx)) + dx.toInt()
        v.alpha = (1f - kotlin.math.abs(dx) / (ctx.resources.displayMetrics.widthPixels * 0.6f)).coerceIn(0.15f, 1f)
        runCatching { wm.updateViewLayout(v, lp) }
    }

    override fun onSwipeEnd(dx: Float, dismiss: Boolean) {
        val v = island ?: return
        val lp = islandLp ?: return
        val base = ctx.dpi(Prefs.offsetXDp(ctx))
        val sw = ctx.resources.displayMetrics.widthPixels
        val to = if (dismiss) (if (dx < 0) -sw else sw).toFloat() else 0f
        val fromA = v.alpha
        swipeAnim?.cancel()
        swipeAnim = android.animation.ValueAnimator.ofFloat(dx, to).apply {
            duration = if (dismiss) 220 else 300
            interpolator = if (dismiss) android.view.animation.AccelerateInterpolator(1.2f) else android.view.animation.OvershootInterpolator(1.4f)
            addUpdateListener {
                if (!attached) return@addUpdateListener
                val x = it.animatedValue as Float
                lp.x = base + x.toInt()
                v.alpha = if (dismiss) fromA * (1 - it.animatedFraction) else fromA + (1 - fromA) * it.animatedFraction
                runCatching { wm.updateViewLayout(v, lp) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: android.animation.Animator) { cancelled = true }
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (cancelled || !dismiss) return
                    val wasNotif = currentNotif != null && island?.notifShowing == true
                    removeNow()
                    if (wasNotif) {
                        // solo se quita esa notificación; la música vuelve a salir como bolita
                        main.removeCallbacks(endNotif)
                        currentNotif = null
                        if (notifQueue.isNotEmpty()) nextNotif() else evaluate()
                    } else if (clockOn && musicReason() != null) {
                        clockOn = false          // el reloj se quita sin tocar la música
                        evaluate()
                    } else {
                        swipedAway = true
                        evaluate()
                    }
                }
            })
            start()
        }
    }

    // ------------------------------------------------------------ refresco

    /** Avanza la letra en cada fotograma de la pantalla (60/120 Hz) mientras suena. */
    private val frameCb = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!shown || !power.isInteractive || !(isPlaying() || preview && media == null)) { frameRunning = false; return }
            island?.tick(currentPos())
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startFrames() {
        if (frameRunning || !shown) return
        frameRunning = true
        Choreographer.getInstance().postFrameCallback(frameCb)
    }

    private fun currentPos(): Long =
        if (media == null && preview) (SystemClock.elapsedRealtime() - previewStart) % DEMO_LEN else position()

    private fun render() {
        val v = island ?: return
        if (!shown) return
        val m = meta
        if (m == null) {
            if (!preview) return
            v.render(IslandState("Vista previa", "dinamic island", null, true, currentPos(), DEMO_LEN, DEMO_LYRICS))
        } else {
            v.render(
                IslandState(
                    title = m.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
                    artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
                    art = art,
                    playing = isPlaying(),
                    posMs = position(),
                    durMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION),
                    lyrics = if (Prefs.lyrics(ctx)) lyrics else null,
                ),
            )
        }
        startFrames()
    }

    // ------------------------------------------------------------ notificaciones

    /**
     * Llega una notificación de una app elegida. Devuelve true si va a salir en la isla
     * (solo entonces se puede quitar la de Android).
     */
    /** Por qué no se pudo mostrar la última notificación (para el diagnóstico). */
    var lastReject: String? = null
        private set

    fun postNotification(n: IslandNotif): Boolean {
        lastReject = when {
            !Prefs.enabled(ctx) -> "Isla desactivada"
            // el resumen del tiempo no depende de «notificaciones en la isla»
            n.wx == null && n.pet == null && n.study == null && !Prefs.notifEnabled(ctx) -> "Notificaciones en la isla desactivadas"
            // «No molestar» con música: silencio total (el resumen del tiempo y el día de estudio sí salen)
            n.wx == null && n.study == null && Quiet.now(ctx) -> "No molestar con música"
            !Settings.canDrawOverlays(ctx) -> "Falta el permiso de mostrar sobre otras apps"
            !power.isInteractive -> "Pantalla apagada"
            !isDaily(n) && !Incoming.unlocked(ctx) -> "Móvil bloqueado"
            else -> null
        }
        if (lastReject != null) return false
        detector.updateForeground()
        if (detector.foregroundPkg == n.pkg) { lastReject = "Ya estás en esa app"; return false }
        // el instalador y las pantallas de permisos tapan las ventanas de otras apps: no se vería
        if (isDaily(n) && detector.foregroundPkg?.let { "packageinstaller" in it || "permissioncontroller" in it } == true) {
            lastReject = "Instalador abierto (no se vería)"; return false
        }
        blockedReason(true, daily = isDaily(n))?.let { lastReject = it; return false }   // app excluida o modo que la oculta
        notifQueue.removeAll { it.key == n.key }
        if (currentNotif?.key == n.key) {                     // actualización de la que se está viendo
            currentNotif = n
            pendingUpdate = n
            main.removeCallbacks(applyUpdate)
            applyUpdate.run()
            return true
        }
        notifQueue.addLast(n)
        while (notifQueue.size > 3) notifQueue.removeFirst()
        if (currentNotif == null) nextNotif()
        return currentNotif === n || notifQueue.contains(n)   // false si al final no se pudo abrir
    }

    /** Cambio de contenido de la notificación que se ve. Si aún se está abriendo, espera: no se corta la animación. */
    private var pendingUpdate: IslandNotif? = null
    private val applyUpdate: Runnable = object : Runnable {
        override fun run() {
            val n = pendingUpdate ?: return
            val v = island
            if (v == null || currentNotif !== n) { pendingUpdate = null; return }
            if (v.busy) { main.postDelayed(this, 60); return }
            pendingUpdate = null
            v.setNotifContent(n)
            if (v.notifShowing) v.morph(Layer.NOTIF, viaBall = false)
            restartNotifTimer(durFor(n, blockedReason(false) == null))
        }
    }

    private fun nextNotif() {
        val n = notifQueue.removeFirstOrNull()
        if (n == null) { currentNotif = null; evaluate(); return }
        currentNotif = n
        notifScheme = schemeFor(n)
        startPolicy()
        val v = island ?: IslandView(ctx, this).also { island = it }
        if (!shown) {
            // no había isla: aparece directamente como bolita que se abre a la notificación
            v.setNotifContent(n)
            if (attached) v.setScheme(notifScheme, durationMs = 300)
            evaluate()
            if (!shown) { lastReject = hiddenReason() ?: "No se pudo abrir la ventana"; currentNotif = null; notifQueue.clear(); evaluate(); return }
            restartNotifTimer(durFor(n, false) + 1500)       // por si acaso; se reinicia al terminar de abrirse
            return
        }
        val musicOn = blockedReason(false) == null
        if (v.isExpanded) { resumeExpanded = true; v.notifyCollapsedForNotif() }
        if (Prefs.notifBall(ctx)) {
            // se cierra a la bolita, cambia de color, se abre con la notificación
            v.morph(Layer.NOTIF, viaBall = true, atBall = {
                v.setNotifContent(n)
                v.setScheme(notifScheme, durationMs = ballColorMs())
            }) { onShown(n); restartNotifTimer(durFor(n, musicOn)) }
            restartNotifTimer(durFor(n, musicOn) + 3500)
        } else {
            v.setScheme(notifScheme)
            v.showNotif(n, animate = true)
            onShown(n)
            restartNotifTimer(durFor(n, false))
        }
    }

    /** ¿Hay una diaria puesta o esperando turno? */
    fun hasDaily() = isDaily(currentNotif) || notifQueue.any { isDaily(it) }

    /** Diarias pendientes: solo se dan por hechas cuando la tarjeta se ha abierto entera. */
    var pendingDailyStudy = false
    var pendingDailyWx = false

    private fun onShown(n: IslandNotif) {
        if (n.study != null && pendingDailyStudy) {
            pendingDailyStudy = false
            Daily.markDone(ctx, Daily.STUDY)
            Morning.log(ctx, "Día de estudio mostrado en la isla")
        }
        if (n.wx != null && pendingDailyWx) {
            pendingDailyWx = false
            Daily.markDone(ctx, Daily.WX)
            Morning.log(ctx, "Tiempo mostrado en la isla")
        }
    }

    /** Cuánto se ve: el tiempo tiene más que leer; con música y bolita, 3 s. */
    private fun durFor(n: IslandNotif?, musicOn: Boolean): Long = when {
        n?.study != null -> STUDY_MS        // se cierra sola con su animación; esto es solo un tope
        n?.wx != null -> WX_MS
        musicOn && Prefs.notifBall(ctx) -> BALL_NOTIF_MS
        else -> NOTIF_MS
    }

    private fun ballColorMs() = (380 * 100L / Prefs.ballSpeed(ctx).coerceAtLeast(25))

    private fun restartNotifTimer(ms: Long) {
        main.removeCallbacks(endNotif)
        main.postDelayed(endNotif, ms)
    }

    private fun finishNotif() {
        main.removeCallbacks(endNotif)
        val old = currentNotif ?: return
        if ((old.wx != null && pendingDailyWx) || (old.study != null && pendingDailyStudy)) {
            Morning.log(ctx, "${old.app}: se cerró antes de abrirse del todo, se reintenta")
            MediaListenerService.instance?.retryDaily()
        }
        currentNotif = null
        val v = island
        if (notifQueue.isNotEmpty()) { nextNotif(); return }
        val back = resumeExpanded
        resumeExpanded = false
        if (v != null && shown && blockedReason(false) == null) {
            if (back) {
                // vuelve a la isla desplegada, como la dejaste
                touch()
                if (Prefs.notifBall(ctx)) v.morph(Layer.EXPANDED, viaBall = true, atBall = { v.setClockMode(wantsClock()); v.setScheme(baseScheme(), durationMs = ballColorMs()); render() })
                else { v.setClockMode(wantsClock()); v.setScheme(baseScheme()); v.morph(Layer.EXPANDED, viaBall = false) }
                onExpandedChanged(true)
            } else if (Prefs.notifBall(ctx)) {
                // vuelve a la bolita, recupera el color de la canción y se abre a la música
                v.morph(Layer.COMPACT, viaBall = true, atBall = { v.setClockMode(wantsClock()); v.setScheme(baseScheme(), durationMs = ballColorMs()); render() })
            } else {
                v.setClockMode(wantsClock())
                v.hideNotif()
                v.setScheme(baseScheme())
            }
        } else {
            evaluate()   // sin música: la isla se cierra a la bolita y desaparece
        }
    }

    private fun schemeFor(n: IslandNotif): ArtColors.Scheme {
        n.fot?.let { return Crests.scheme(it.color) }
        n.wx?.let { return Weather.scheme(it) }
        if (n.study != null) return STUDY_SCHEME
        n.pet?.let { return petScheme(it.color) }
        val b = n.icon
        if (!Prefs.artColor(ctx) || b == null) return colors
        return runCatching {
            val small = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 32, 32, true)
            val px = IntArray(32 * 32)
            small.getPixels(px, 0, 32, 0, 0, 32, 32)
            ArtColors.fromPixels(px)
        }.getOrDefault(colors)
    }

    override fun onNotifTapped() {
        if (currentNotif?.study != null) return        // la de estudio se maneja con sus botones
        val n = currentNotif
        n?.tap?.invoke()
        notifQueue.clear()
        finishNotif()
    }

    /**
     * Tocar fuera durante la notificación: la quita y la isla vuelve a su tamaño normal.
     * Las diarias no: salen al desbloquear, justo cuando se está tocando la pantalla. Tampoco una que aún se está abriendo.
     */
    override fun onNotifDismissed() {
        if (isDaily(currentNotif) || island?.busy == true) return        // se quitan deslizando a un lado
        resumeExpanded = false; finishNotif()
    }

    // ------------------------------------------------------------ Pausa

    override fun onStudyAdd(startMin: Int, endMin: Int): String? {
        val card = currentNotif?.study ?: return "La tarjeta ya no está"
        return Pausa.tryAdd(ctx, card, startMin, endMin)
    }

    override fun onStudyRemind(min: Int) {
        val at = Daily.nextAt(min)
        Prefs.setPausaSnooze(ctx, at)
        MediaListenerService.instance?.scheduleDailyCheck(at)
    }

    override fun onStudyFinished() {
        if (currentNotif?.study == null) return
        resumeExpanded = false
        finishNotif()
    }

    /** Ha llegado la imagen de Loomy: si la tarjeta de estudio está abierta, se pone. */
    fun petUpdated(b: Bitmap?) {
        if (currentNotif?.study != null) island?.setStudyPet(b)
    }

    private fun petScheme(color: Int): ArtColors.Scheme {
        fun mix(a: Int, b: Int, f: Float) = android.graphics.Color.rgb(
            (android.graphics.Color.red(a) * (1 - f) + android.graphics.Color.red(b) * f).toInt(),
            (android.graphics.Color.green(a) * (1 - f) + android.graphics.Color.green(b) * f).toInt(),
            (android.graphics.Color.blue(a) * (1 - f) + android.graphics.Color.blue(b) * f).toInt(),
        )
        return ArtColors.Scheme(mix(color, 0xFF101014.toInt(), 0.62f), mix(color, 0xFF060608.toInt(), 0.86f), color, mix(color, 0xFFFFFFFF.toInt(), 0.4f))
    }

    // ------------------------------------------------------------ acciones

    override fun prev() { touch(); media?.transportControls?.skipToPrevious() }
    override fun next() { touch(); media?.transportControls?.skipToNext() }
    override fun playPause() {
        touch()
        val tc = media?.transportControls ?: return
        if (isPlaying()) tc.pause() else tc.play()
    }
    override fun seekTo(ms: Long) { touch(); media?.transportControls?.seekTo(ms) }
    override fun onExpandedChanged(expanded: Boolean) { touch() }
    private fun touch() { lastInteraction = SystemClock.elapsedRealtime() }

    // ------------------------------------------------------------ reloj (notificación permanente)

    /** Tocar la notificación permanente: saca la isla (la música si suena; si no, la hora). */
    fun summon() {
        swipedAway = false
        clockOn = true
        loadClockWeather(force = false)
        startPolicy()
        if (Settings.canDrawOverlays(ctx)) ensureProbe()
        evaluate()
    }

    private val clockScheme = ArtColors.Scheme(0xFF1F1F2B.toInt(), 0xFF09090E.toInt(), 0xFFB79CFF.toInt(), 0xFF7CE0FF.toInt())

    /** Colores de la isla cuando no hay notificación: los de la canción o los del reloj. */
    private fun baseScheme(): ArtColors.Scheme {
        if (!wantsClock()) return colors
        val f = clockWx
        return if (Prefs.clockPillWeather(ctx) && f != null) Weather.scheme(f) else clockScheme
    }

    /** Cambia entre música y reloj pasando por la bolita. */
    private fun syncClockMode() {
        val v = island ?: return
        if (!shown || currentNotif != null) return
        val want = wantsClock()
        if (v.clockMode == want) return
        v.morph(Layer.COMPACT, viaBall = true, atBall = {
            v.setClockMode(want)
            v.setScheme(baseScheme(), durationMs = ballColorMs())
            render()
        })
    }

    private fun loadClockWeather(force: Boolean) {
        val place = Prefs.wxPlace(ctx) ?: return
        if (clockWx == null) clockWx = Weather.cached(ctx, place)?.takeIf { it.date == Morning.today() }
        island?.setClockWeather(clockWx)
        val age = System.currentTimeMillis() - Prefs.sp(ctx).getLong("wx_cache_at", 0)
        if (clockWxLoading || (!force && clockWx != null && age < 30 * 60_000L)) return
        clockWxLoading = true
        io.execute {
            val f = runCatching { Weather.fetch(ctx, place) }.getOrNull()
            main.post {
                clockWxLoading = false
                if (f != null) clockWx = f
                island?.setClockWeather(clockWx)
                if (island?.clockMode == true && currentNotif == null) island?.setScheme(baseScheme())
            }
        }
    }

    override fun onClockPillChanged(weather: Boolean) {
        touch()
        if (weather && clockWx == null) {
            if (Prefs.wxPlace(ctx) == null) {
                android.widget.Toast.makeText(ctx, "Elige tu ciudad en la pestaña Tiempo de dinamic island", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            loadClockWeather(force = true)
            return
        }
        if (island?.clockMode == true && currentNotif == null) island?.setScheme(baseScheme(), durationMs = 900)
    }

    companion object {
        /** Modos que no ocultan las diarias (sí las ocultan juego, coche, pantalla completa y apps excluidas). */
        val DAILY_IGNORES = setOf(Mode.DND, Mode.BEDTIME, Mode.SILENT, Mode.SAVER, Mode.AIRPLANE, Mode.CHARGING)
        const val SPOTIFY = "com.spotify.music"
        const val PAUSE_HIDE_MS = 700L
        const val MUSIC_SETTLE_MS = 500L
        const val FALSE_START_MS = 1_200L
        const val SKIP_GRACE_MS = 2500L
        const val AUTO_COLLAPSE_MS = 10_000L
        const val DEMO_LEN = 24_000L
        const val NOTIF_MS = 6_000L
        /** Tiempo que se ve la notificación cuando interrumpe a la música con la bolita. */
        const val BALL_NOTIF_MS = 3_000L
        const val WX_MS = 9_000L
        const val STUDY_MS = 20 * 60_000L
        val STUDY_SCHEME = ArtColors.Scheme(0xFF1E1E21.toInt(), 0xFF111113.toInt(), ACCENT, ACCENT2)
        /** La isla se ha quitado deslizando; vuelve al abrir la app. */
        @Volatile var swipedAway = false
        val DEMO_LYRICS = LrcParser.parse(
            "[00:00.50]Así se verá la letra\n[00:05.00]avanzando con la canción\n" +
                "[00:10.00]ajusta el tamaño y la posición\n[00:15.50]hasta que encaje con tu cámara\n[00:20.50]♪",
        )
    }
}
