package com.dinamicisland.app

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

data class IslandState(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val posMs: Long,
    val durMs: Long,
    val lyrics: List<LrcLine>?,
)

/** Notificación de otra app (p. ej. FotMob) mostrada dentro de la isla. */
data class IslandNotif(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val tap: (() -> Unit)?,
    /** Tarjeta propia de FotMob (gol, roja, descanso...). */
    val fot: FotCard? = null,
    /** Resumen del tiempo. */
    val wx: Forecast? = null,
    /** Aviso de Loomy (Pausa). */
    val pet: PetCard? = null,
    /** «Nuevo día de estudio» (Pausa): tarjeta con sub-islas para elegir horarios. */
    val study: StudyCard? = null,
)

/** Alto de la letra animada. */
private const val STAGE_DP = 190

interface IslandActions {
    fun prev()
    fun next()
    fun playPause()
    fun seekTo(ms: Long)
    fun onExpandedChanged(expanded: Boolean)
    fun onNotifTapped() {}
    fun onNotifDismissed() {}
    /** Deslizamiento lateral: [dx] en píxeles desde donde empezó. */
    fun onSwipe(dx: Float) {}
    fun onSwipeEnd(dx: Float, dismiss: Boolean) {}
    /** En el modo reloj se ha elegido otra píldora (hora o tiempo). */
    fun onClockPillChanged(weather: Boolean) {}
    /** Tarjeta de estudio: añadir un intervalo (null = añadido; si no, el error). */
    fun onStudyAdd(startMin: Int, endMin: Int): String? = "Pausa no está conectada"
    fun onStudyRemind(min: Int) {}
    fun onStudyFinished() {}
}

/** Qué muestra la isla: compacta (música), expandida (música) o una notificación. */
enum class Layer { COMPACT, EXPANDED, NOTIF }

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class IslandView(ctx: Context, private val actions: IslandActions) : FrameLayout(ctx) {

    private val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.BLACK, Color.BLACK))
    private var scheme = ArtColors.DEFAULT
    private var shown = ArtColors.DEFAULT
    private var colorAnim: ValueAnimator? = null
    private var lastIndex = Int.MIN_VALUE
    private var lastSecond = -1L
    private val pill = FrameLayout(ctx).apply {
        background = bg
        clipToOutline = true
        elevation = 0f
    }

    // --- compacta ---
    private val compact = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val cArt = RoundArtView(ctx)
    private val cText = KaraokeView(ctx, 12.5f, false)
    private val cWave = WaveView(ctx)

    // --- expandida ---
    private val expanded = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val eArt = RoundArtView(ctx)
    private val eTitle = TextView(ctx)
    private val eArtist = TextView(ctx)
    private val eWave = WaveView(ctx)
    private val lyricsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    /** Recorta el bloque de letra para poder plegarlo/desplegarlo suavemente. */
    private val lyricsClip = FrameLayout(ctx).apply { clipChildren = true; clipToPadding = true }
    private val bLyrics = ImageView(ctx)
    private val bLyricsBg = GradientDrawable().apply { shape = GradientDrawable.OVAL }
    private var lyricsOn = Prefs.lyricsVisible(ctx)
    private val stage = LyricStage(ctx)
    private val bStage = ImageView(ctx)
    private var stageOn = Prefs.lyricStage(ctx)
    private var stageFrac = if (stageOn) 1f else 0f      // 0 = lista de frases, 1 = letra animada
    private var stageAnim: ValueAnimator? = null

    // --- ajuste de la letra: botón de reloj y píldora − / + debajo de la isla ---
    private val bSync = ImageView(ctx)
    private val bSyncBg = GradientDrawable().apply { shape = GradientDrawable.OVAL }
    private val syncPill = SubPill(ctx, Color.BLACK)
    private val syncLabel = TextView(ctx)
    private val syncValue = TextView(ctx)
    private val syncMinus = ImageView(ctx)
    private val syncPlus = ImageView(ctx)
    var syncOpen = false
        private set
    /** Lo que se adelanta (+) o se atrasa (−) la letra de esta canción, en ms. */
    private var lyricsOffset = 0L
    private var lastPos = 0L
    private var lyricsFrac = 0f          // 0 = letra plegada, 1 = letra visible
    private var lyricsAnim: ValueAnimator? = null
    private val lPrev = KaraokeView(ctx, 14f, false).apply { baseColor = 0x66FFFFFF }
    private val lCur = KaraokeView(ctx, 17f, true)
    private val lNext = KaraokeView(ctx, 14f, false).apply { baseColor = 0x66FFFFFF }
    private val lNext2 = KaraokeView(ctx, 14f, false).apply { baseColor = 0x33FFFFFF }
    private val bar = ProgressView(ctx)
    private val tPos = TextView(ctx)
    private val tDur = TextView(ctx)
    private val bPrev = ImageView(ctx)
    private val bPlay = ImageView(ctx)
    private val bNext = ImageView(ctx)

    // --- notificación ---
    private val notif = FrameLayout(ctx)
    private val notifRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    // --- FotMob: marcador (gol, inicio, descanso, final) ---
    private val match = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    private val mHomeCrest = CrestView(ctx)
    private val mAwayCrest = CrestView(ctx)
    private val mHomeName = TextView(ctx)
    private val mAwayName = TextView(ctx)
    private val mLabel = TextView(ctx)
    private val mScoreRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private val mHomeScore = TextView(ctx)
    private val mDash = TextView(ctx)
    private val mAwayScore = TextView(ctx)
    private val mScorer = TextView(ctx)
    private val mDetail = TextView(ctx)
    private var scoringView: View? = null

    // --- FotMob: evento con jugador (roja, penalti fallado) ---
    private val event = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val evIcon = ImageView(ctx)
    private val evIconBg = GradientDrawable().apply { shape = GradientDrawable.OVAL }
    private val evText = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val evLabel = TextView(ctx)
    private val evPlayer = TextView(ctx)
    private val evSub = TextView(ctx)
    private var enterAnim: ValueAnimator? = null

    // --- tiempo ---
    private val wx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val wIcon = WeatherIconView(ctx)
    private val wPlace = TextView(ctx)
    private val wTemp = TextView(ctx)
    private val wCond = TextView(ctx)
    private val wFeels = TextView(ctx)
    private val wMaxMin = TextView(ctx)
    private val wRain = TextView(ctx)
    private val wHours = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private var wTempTo = 0
    private var wTempFrom = 0

    // --- reloj (sin música) ---
    /** La isla muestra la hora (o el tiempo) en vez de la música. */
    var clockMode = false
        private set
    private var clockWx: Forecast? = null
    private val cClock = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private val ckIcon = WeatherIconView(ctx).apply { animated = false }
    private val ckText = TextView(ctx)
    private val clockExp = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    private val ceTime = TextView(ctx)
    private val ceDate = TextView(ctx)
    private val ceWx = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val ceWxIcon = WeatherIconView(ctx)
    private val ceWxText = TextView(ctx)
    private val ceWxRain = TextView(ctx)
    private val ceSegTime = TextView(ctx)
    private val ceSegWx = TextView(ctx)
    private var musicExpViews: List<View> = emptyList()
    private val clockTick = object : Runnable {
        override fun run() {
            if (!clockMode) return
            updateClock()
            postDelayed(this, 1000 - System.currentTimeMillis() % 1000 + 20)
        }
    }

    // --- Pausa: aviso de Loomy ---
    private val pet = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val pImg = ImageView(ctx)
    private val pCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val pApp = TextView(ctx)
    private val pTitle = TextView(ctx)
    private val pText = TextView(ctx)
    private val pBar = HealthBar(ctx)
    private val pPct = TextView(ctx)

    // --- Pausa: nuevo día de estudio (cabecera en la isla y sub-islas debajo) ---
    private val studyHost = object : StudyHost {
        override fun studyAdd(startMin: Int, endMin: Int) = actions.onStudyAdd(startMin, endMin)
        override fun studyRemind(min: Int) = actions.onStudyRemind(min)
        override fun studyFinished() = actions.onStudyFinished()
        override fun studyAbsorb() = gulp()
        override fun studyPillCenter() = pill.top + pill.height / 2f
    }
    private val study = StudyUi(ctx, studyHost)
    private var gulpAnim: ValueAnimator? = null

    private val nIcon = RoundArtView(ctx)
    private val nApp = TextView(ctx)
    private val nTitle = TextView(ctx)
    private val nText = TextView(ctx)
    var layer = Layer.COMPACT
        private set
    val notifShowing get() = layer == Layer.NOTIF
    val isExpanded get() = layer == Layer.EXPANDED
    /** Hay una transición en marcha (la píldora no se redimensiona por su cuenta). */
    private var morphing = false
    /** Se está abriendo, cerrando o transformando. */
    val busy get() = morphing
    private var gen = 0

    // deslizar a un lado para quitarla
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var tracking = false
    private var vt: VelocityTracker? = null

    private var anim: ValueAnimator? = null
    /** Velocidad de la bolita (1 = normal, 2 = el doble de rápida). */
    var ballSpeed = 1f
    private fun bd(ms: Long) = (ms / ballSpeed.coerceIn(0.25f, 4f)).toLong()
    private var last: IslandState? = null
    private var dragging = false
    private var compactW = 0          // ancho máximo (el de los ajustes)
    private var compactCurW = 0       // ancho actual de la isla compacta
    private var compactTargetW = 0
    private var widthAnim: ValueAnimator? = null
    private var compactH = 0
    private var expandedW = 0

    init {
        addView(pill, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        pill.addView(compact)
        pill.addView(expanded)
        pill.addView(notif)
        notif.visibility = GONE
        notif.alpha = 0f
        expanded.alpha = 0f
        expanded.visibility = GONE

        compact.addView(cArt)
        compact.addView(cText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        compact.addView(cWave)

        // cabecera expandida
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        for (t in listOf(eTitle, eArtist)) { t.maxLines = 1; t.ellipsize = TextUtils.TruncateAt.END }
        eTitle.setTextColor(Color.WHITE); eTitle.typeface = Typeface.DEFAULT_BOLD; eTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        eArtist.setTextColor(0xFFAAAAAA.toInt()); eArtist.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        col.addView(eTitle); col.addView(eArtist)
        head.addView(eArt, LinearLayout.LayoutParams(ctx.dpi(52), ctx.dpi(52)))
        head.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(12); rightMargin = ctx.dpi(8) })
        bLyrics.setImageResource(R.drawable.ic_lyrics)
        bLyrics.background = bLyricsBg
        bLyrics.setPadding(ctx.dpi(8), ctx.dpi(8), ctx.dpi(8), ctx.dpi(8))
        bLyrics.contentDescription = "Mostrar u ocultar la letra"
        bLyrics.setOnClickListener { toggleLyrics() }
        bSync.setImageResource(R.drawable.ic_lyrics_sync)
        bSync.background = bSyncBg
        bSync.setPadding(ctx.dpi(8), ctx.dpi(8), ctx.dpi(8), ctx.dpi(8))
        bSync.contentDescription = "Ajustar el momento de la letra"
        bSync.stateListAnimator = pressAnimator()
        bSync.visibility = GONE
        bSync.setOnClickListener { actions.onExpandedChanged(true); setSyncOpen(!syncOpen, animate = true) }
        head.addView(bSync, LinearLayout.LayoutParams(ctx.dpi(36), ctx.dpi(36)).apply { rightMargin = ctx.dpi(8) })
        head.addView(bLyrics, LinearLayout.LayoutParams(ctx.dpi(36), ctx.dpi(36)).apply { rightMargin = ctx.dpi(12) })
        head.addView(eWave, LinearLayout.LayoutParams(ctx.dpi(20), ctx.dpi(16)))
        head.setOnClickListener { setExpanded(false) }
        expanded.addView(head)

        val gap = ctx.dpi(3)
        for (v in listOf(lPrev, lCur, lNext, lNext2)) {
            v.setPadding(0, gap, 0, gap)
            lyricsBox.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        lyricsBox.setOnClickListener { setExpanded(false) }
        lyricsBox.setPadding(0, ctx.dpi(12), 0, ctx.dpi(8))
        lyricsClip.addView(lyricsBox, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP))
        stage.setOnClickListener { setExpanded(false) }
        lyricsClip.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, ctx.dpi(STAGE_DP), Gravity.TOP).apply { topMargin = ctx.dpi(12) })
        bStage.background = android.graphics.drawable.InsetDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x99000000.toInt()) }, ctx.dpi(7))
        bStage.setPadding(ctx.dpi(14), ctx.dpi(14), ctx.dpi(14), ctx.dpi(14))
        bStage.stateListAnimator = pressAnimator()
        bStage.setOnClickListener { toggleStage() }
        lyricsClip.addView(bStage, FrameLayout.LayoutParams(ctx.dpi(46), ctx.dpi(46), Gravity.BOTTOM or Gravity.END))
        paintStageButton()
        expanded.addView(lyricsClip, LinearLayout.LayoutParams(MATCH_PARENT, 0))
        for (v in listOf(cText, lPrev, lCur, lNext, lNext2)) v.center = true

        expanded.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(6) })
        val times = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (t in listOf(tPos, tDur)) { t.setTextColor(0xFF999999.toInt()); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f) }
        times.addView(tPos, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        tDur.gravity = Gravity.END
        times.addView(tDur, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        expanded.addView(times, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { leftMargin = ctx.dpi(4); rightMargin = ctx.dpi(4) })

        val ctrls = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        bPrev.setImageResource(R.drawable.ic_prev); bNext.setImageResource(R.drawable.ic_next)
        for (b in listOf(bPrev, bNext)) {
            b.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            b.setPadding(ctx.dpi(8), ctx.dpi(8), ctx.dpi(8), ctx.dpi(8))
        }
        bPlay.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        bPlay.setColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        bPlay.setPadding(ctx.dpi(13), ctx.dpi(13), ctx.dpi(13), ctx.dpi(13))
        ctrls.addView(bPrev, LinearLayout.LayoutParams(ctx.dpi(48), ctx.dpi(48)))
        ctrls.addView(bPlay, LinearLayout.LayoutParams(ctx.dpi(54), ctx.dpi(54)).apply { leftMargin = ctx.dpi(34); rightMargin = ctx.dpi(34) })
        ctrls.addView(bNext, LinearLayout.LayoutParams(ctx.dpi(48), ctx.dpi(48)))
        expanded.addView(ctrls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(4) })

        bPrev.setOnClickListener { actions.prev() }
        bNext.setOnClickListener { actions.next() }
        bPlay.setOnClickListener { actions.playPause() }
        bar.onDrag = { f -> dragging = true; last?.let { tPos.text = fmt((f * it.durMs).toLong()) } }
        bar.onSeek = { f -> dragging = false; last?.let { actions.seekTo((f * it.durMs).toLong()) } }

        compact.setOnClickListener { setExpanded(true) }

        // tarjeta de notificación
        val nCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        nApp.setTextColor(0xB3FFFFFF.toInt()); nApp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        nTitle.setTextColor(Color.WHITE); nTitle.typeface = Typeface.DEFAULT_BOLD; nTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        nText.setTextColor(0xE6FFFFFF.toInt()); nText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        nApp.maxLines = 1; nTitle.maxLines = 1; nText.maxLines = 2
        for (t in listOf(nApp, nTitle, nText)) t.ellipsize = TextUtils.TruncateAt.END
        nCol.addView(nApp); nCol.addView(nTitle); nCol.addView(nText)
        notifRow.addView(nIcon, LinearLayout.LayoutParams(ctx.dpi(46), ctx.dpi(46)))
        notifRow.addView(nCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(14) })
        notifRow.setPadding(ctx.dpi(14), ctx.dpi(14), ctx.dpi(20), ctx.dpi(14))
        notif.addView(notifRow, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        buildMatch(ctx)
        buildEvent(ctx)
        buildWeather(ctx)
        buildPet(ctx)
        notif.addView(study.head, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(study.subs, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        buildSync(ctx)
        clipChildren = false; clipToPadding = false
        notif.isClickable = true
        notif.setOnClickListener { actions.onNotifTapped() }
        setOnTouchListener { _, e ->
            when {
                e.actionMasked != MotionEvent.ACTION_OUTSIDE -> false
                notifShowing -> { actions.onNotifDismissed(); true }
                isExpanded -> { setExpanded(false); true }
                else -> false
            }
        }
        buildClock(ctx)
        applyScale(1f, 1f)
    }

    /**
     * Sin letra (o con la letra oculta) la isla compacta se ajusta al nombre de la canción;
     * con letra usa el ancho completo. El cambio de ancho es animado.
     */
    private fun updateCompactWidth(animate: Boolean) {
        val target = if (clockMode) {
            cClock.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(compactH, MeasureSpec.EXACTLY))
            (compact.paddingLeft + compact.paddingRight + cClock.measuredWidth + context.dp(10f)).toInt()
                .coerceIn((compactH * 2.3f).toInt(), compactW.coerceAtLeast((compactH * 2.3f).toInt()))
        } else if (lastIndex == -2) {
            val c = context
            val textW = cText.textWidth(cText.text) + cText.paddingLeft + cText.paddingRight
            val artLp = cArt.layoutParams as LinearLayout.LayoutParams
            val waveLp = cWave.layoutParams as LinearLayout.LayoutParams
            val chrome = compact.paddingLeft + compact.paddingRight + artLp.width + artLp.rightMargin + waveLp.width + waveLp.leftMargin
            (chrome + textW + c.dp(4f)).toInt().coerceIn((compactH * 3.2f).toInt(), compactW)
        } else compactW
        if (target == compactTargetW && (widthAnim?.isRunning == true || compactCurW == target)) return
        compactTargetW = target
        widthAnim?.cancel()
        if (!animate || !isAttachedToWindow || isExpanded || morphing) { setCompactWidth(target); return }
        val from = compactCurW
        widthAnim = ValueAnimator.ofInt(from, target).apply {
            duration = 450
            interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { setCompactWidth(it.animatedValue as Int) }
            start()
        }
    }

    private fun setCompactWidth(w: Int) {
        compactCurW = w
        val lp = compact.layoutParams
        if (lp.width != w) { lp.width = w; compact.layoutParams = lp }
        if (layer == Layer.COMPACT && !morphing) sizePill(w, compactH, compactH / 2f)
    }

    /** [sw] escala de ancho y [sh] escala de alto de la isla compacta (1 = 100 %). */
    fun applyScale(sw: Float, sh: Float) {
        val c = context
        compactH = (c.dp(34f) * sh).toInt()
        compactW = (c.dp(230f) * sw).toInt()
        val dm = c.resources.displayMetrics
        expandedW = minOf(dm.widthPixels - c.dpi(16), c.dpi(400))
        val artS = (compactH * 0.76f).toInt()
        val pad = ((compactH - artS) / 2)
        compact.setPadding(pad, 0, (c.dp(12f) * sw.coerceAtMost(1.2f)).toInt(), 0)
        compactCurW = compactW; compactTargetW = compactW
        compact.layoutParams = FrameLayout.LayoutParams(compactW, compactH, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        cArt.layoutParams = LinearLayout.LayoutParams(artS, artS).apply { rightMargin = (compactH * 0.26f).toInt() }
        cText.setTextSizePx(c.sp(12.5f) * sh)
        ckText.setTextSize(TypedValue.COMPLEX_UNIT_PX, c.sp(13.5f) * sh)
        val ci = (compactH * 0.62f).toInt()
        ckIcon.layoutParams = LinearLayout.LayoutParams(ci, ci).apply { rightMargin = (compactH * 0.14f).toInt() }
        cWave.layoutParams = LinearLayout.LayoutParams((compactH * 0.47f).toInt(), (compactH * 0.38f).toInt()).apply { leftMargin = (compactH * 0.18f).toInt() }
        val p = c.dpi(18)
        expanded.setPadding(p, c.dpi(16), p, c.dpi(14))
        expanded.layoutParams = FrameLayout.LayoutParams(expandedW, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        (study.subs.layoutParams as? LayoutParams)?.let { it.width = expandedW; study.subs.layoutParams = it }
        syncPill.layoutParams = (syncPill.layoutParams as LayoutParams).apply { width = expandedW - c.dpi(112) }
        gen++; anim?.cancel(); morphing = false
        pill.scaleX = 1f; pill.scaleY = 1f; pill.alpha = 1f
        setLayerInstant(layer)
        if (lastIndex == -2) { lastIndex = Int.MIN_VALUE; last?.let { tick(it.posMs) } }
        // la píldora compacta tiene más margen a la derecha (por la portada): el reloj se centra igual
        cClock.translationX = (compact.paddingRight - compact.paddingLeft) / 2f
        if (clockMode) updateCompactWidth(animate = false)
    }

    /**
     * Colores de la isla sacados de la portada. La transición parte siempre del color que se ve
     * en ese momento (aunque haya otra a medias) y mezcla en espacio lineal, sin pasar por tonos sucios.
     */
    fun setScheme(target: ArtColors.Scheme, animate: Boolean = true, durationMs: Long = 1400) {
        if (target == scheme) return
        scheme = target
        colorAnim?.cancel()
        if (!animate || !isAttachedToWindow) { applyColors(target); return }
        val from = shown
        val ev = android.animation.ArgbEvaluator()
        colorAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener {
                val f = it.animatedValue as Float
                applyColors(
                    ArtColors.Scheme(
                        ev.evaluate(f, from.bg, target.bg) as Int, ev.evaluate(f, from.bg2, target.bg2) as Int,
                        ev.evaluate(f, from.accent, target.accent) as Int, ev.evaluate(f, from.accent2, target.accent2) as Int,
                    ),
                )
            }
            start()
        }
    }

    private fun applyColors(c: ArtColors.Scheme) {
        shown = c
        bg.colors = intArrayOf(c.bg, c.bg2)
        cWave.setColors(c.accent2, c.accent); eWave.setColors(c.accent2, c.accent)
        bar.setColors(c.accent, c.accent2)
        stage.setColors(c)
        bPlay.setColorFilter(c.bg2, PorterDuff.Mode.SRC_IN)
        if (lyricsOn) bLyrics.setColorFilter(c.bg2, PorterDuff.Mode.SRC_IN)
        if (syncOpen) bSync.setColorFilter(c.bg2, PorterDuff.Mode.SRC_IN)
        syncPill.color = c.bg
    }

    private fun measureExpanded(): Int {
        expanded.measure(
            MeasureSpec.makeMeasureSpec(expandedW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return expanded.measuredHeight
    }

    private fun sizePill(w: Int, h: Int, radius: Float) {
        bg.cornerRadius = radius
        val cur = pill.layoutParams as LayoutParams
        if (cur.width == w && cur.height == h) { pill.invalidate(); return }
        val lp = pill.layoutParams as LayoutParams
        lp.width = w; lp.height = h
        pill.layoutParams = lp
        placeSubs(h)
    }

    /** Las sub-islas cuelgan justo debajo de la isla. */
    private fun placeSubs(h: Int) {
        val top = h + context.dpi(10)
        for (v in listOf(study.subs, syncPill)) {
            val lp = v.layoutParams as? LayoutParams ?: continue
            if (lp.topMargin != top) { lp.topMargin = top; v.layoutParams = lp }
        }
    }

    /** La isla se «traga» una sub-isla: un latido corto. */
    private fun gulp() {
        gulpAnim?.cancel()
        gulpAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240
            addUpdateListener {
                if (morphing) return@addUpdateListener
                val k = 1f + 0.05f * kotlin.math.sin(Math.PI * (it.animatedValue as Float)).toFloat()
                pill.scaleX = k; pill.scaleY = k
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (!morphing) { pill.scaleX = 1f; pill.scaleY = 1f } }
            })
            start()
        }
    }

    private fun measureNotif(): Int {
        notif.measure(
            MeasureSpec.makeMeasureSpec(expandedW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return notif.measuredHeight
    }

    // ------------------------------------------------------------ transiciones

    private fun viewOf(l: Layer): View = when (l) {
        Layer.COMPACT -> compact
        Layer.EXPANDED -> expanded
        Layer.NOTIF -> notif
    }

    private data class Size(val w: Int, val h: Int, val r: Float)

    private fun sizeOf(l: Layer): Size = when (l) {
        Layer.COMPACT -> Size(compactTargetW, compactH, compactH / 2f)
        Layer.EXPANDED -> Size(expandedW, measureExpanded(), context.dp(34f))
        Layer.NOTIF -> Size(expandedW, measureNotif(), context.dp(30f))
    }

    private fun ballSize() = Size(compactH, compactH, compactH / 2f)

    /** Deja visible solo [l], sin animación. */
    private fun setLayerInstant(l: Layer) {
        layer = l
        for (k in Layer.entries) {
            val v = viewOf(k)
            if (k == l) { v.visibility = VISIBLE; v.alpha = 1f }
            else { v.alpha = 0f; if (v !== compact) v.visibility = GONE }
        }
        val sz = sizeOf(l)
        sizePill(sz.w, sz.h, sz.r)
    }

    /** Vuelve al estado de reposo (compacta) al quitar la ventana. */
    fun reset() {
        gen++; anim?.cancel(); enterAnim?.cancel(); morphing = false
        study.hideSubsNow(); setSyncOpen(false, animate = false)
        pill.scaleX = 1f; pill.scaleY = 1f; pill.alpha = 1f
        if (layer == Layer.EXPANDED) actions.onExpandedChanged(false)
        setLayerInstant(Layer.COMPACT)
    }

    /** Anima la píldora hasta [to]; [fade] recibe la fracción lineal (0..1) en cada fotograma. */
    private fun animatePill(
        g: Int, to: () -> Size, dur: Long, interp: android.animation.TimeInterpolator,
        fade: (Float) -> Unit, end: () -> Unit,
    ) {
        val fromW = pill.layoutParams.width.takeIf { it > 0 } ?: compactCurW
        val fromH = pill.layoutParams.height.takeIf { it > 0 } ?: compactH
        val fromR = bg.cornerRadius
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dur
            interpolator = interp
            addUpdateListener {
                if (g != gen) return@addUpdateListener
                val f = it.animatedValue as Float
                val t = to()
                val h = lerp(fromH, t.h, f).coerceAtLeast(minOf(compactH / 2, t.h))
                val w = lerp(fromW, t.w, f).coerceAtLeast(minOf(compactH / 2, t.w))
                sizePill(w, h, (fromR + (t.r - fromR) * f).coerceAtMost(minOf(w, h) / 2f))
                fade(it.animatedFraction)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (g == gen) end() }
            })
            start()
        }
    }

    private fun visibleLayers() = listOf(compact, expanded, notif).filter { it.visibility == VISIBLE && it.alpha > 0f }

    /** La píldora se cierra hasta ser una bolita, apagando lo que muestre. */
    private fun toBall(g: Int, end: () -> Unit) {
        val out = visibleLayers()
        val start = out.map { it.alpha }
        animatePill(g, { ballSize() }, bd(300), android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f), { lin ->
            out.forEachIndexed { i, v -> v.alpha = start[i] * (1 - lin / 0.55f).coerceIn(0f, 1f) }
        }) {
            for (v in listOf(compact, expanded, notif)) v.alpha = 0f
            end()
        }
    }

    /** Desde la bolita se abre a [to]. */
    private fun fromBall(g: Int, to: Layer, done: (() -> Unit)?) {
        val inc = viewOf(to)
        inc.visibility = VISIBLE
        inc.alpha = 0f
        val fixed = if (to == Layer.COMPACT) null else sizeOf(to)
        if (to == Layer.NOTIF) startNotifEnter(bd(150))
        animatePill(g, { fixed ?: sizeOf(to) }, bd(480), OvershootInterpolator(0.75f), { lin ->
            inc.alpha = ((lin - 0.35f) / 0.65f).coerceIn(0f, 1f)
        }) { finish(to); done?.invoke() }
    }

    private fun finish(to: Layer) {
        morphing = false
        pill.scaleX = 1f; pill.scaleY = 1f; pill.alpha = 1f
        setLayerInstant(to)
        // nunca dejar la tarjeta vacía: si su entrada no está en marcha, se muestra entera
        if (to == Layer.NOTIF && enterAnim?.isRunning != true) notifEnter(1f)
        // tarjeta de estudio: con la isla ya abierta salen sus sub-islas
        if (to == Layer.NOTIF && study.active && study.head.visibility == VISIBLE) study.showSubs(isAttachedToWindow)
    }

    /**
     * Cambia lo que muestra la isla. Con [viaBall] se cierra a una bolita, [atBall] se ejecuta
     * con la bolita vacía (cambio de color y de contenido) y vuelve a abrirse ya con lo nuevo.
     */
    fun morph(to: Layer, viaBall: Boolean, animate: Boolean = true, atBall: (() -> Unit)? = null, done: (() -> Unit)? = null) {
        val g = ++gen
        anim?.cancel()
        widthAnim?.cancel()
        val from = layer
        layer = to
        morphing = true
        pill.scaleX = 1f; pill.scaleY = 1f
        gulpAnim?.cancel()
        if (to != Layer.NOTIF || viaBall) study.hideSubsNow()
        if (to != Layer.EXPANDED) setSyncOpen(false, animate)
        if (to == Layer.COMPACT) setCompactWidth(compactTargetW)
        if (!animate || !isAttachedToWindow) {
            atBall?.invoke(); finish(to); if (to == Layer.NOTIF) { enterAnim?.cancel(); notifEnter(1f) }; done?.invoke(); return
        }
        if (viaBall) {
            toBall(g) {
                atBall?.invoke()
                // la bolita late suave mientras cambia de color
                anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = bd(380)
                    addUpdateListener {
                        if (g != gen) return@addUpdateListener
                        val k = 1f + 0.12f * kotlin.math.sin(Math.PI * (it.animatedValue as Float)).toFloat()
                        pill.scaleX = k; pill.scaleY = k
                    }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(a: android.animation.Animator) {
                            if (g == gen) { pill.scaleX = 1f; pill.scaleY = 1f; fromBall(g, to, done) }
                        }
                    })
                    start()
                }
            }
            return
        }
        atBall?.invoke()
        val inc = viewOf(to)
        val out = visibleLayers().filter { it !== inc }
        val outStart = out.map { it.alpha }
        inc.visibility = VISIBLE
        val inStart = if (from == to) inc.alpha else 0f
        val target = if (to == Layer.COMPACT) null else sizeOf(to)
        val cur = pill.layoutParams
        val t0 = target ?: sizeOf(to)
        val grow = t0.h > cur.height || t0.w > cur.width
        if (to == Layer.NOTIF) startNotifEnter(120)
        animatePill(
            g, { target ?: sizeOf(to) }, if (grow) 440 else 340,
            if (grow) OvershootInterpolator(0.85f) else DecelerateInterpolator(1.6f),
            { lin ->
                out.forEachIndexed { i, v -> v.alpha = outStart[i] * (1 - lin / 0.35f).coerceIn(0f, 1f) }
                inc.alpha = maxOf(inStart, ((lin - 0.3f) / 0.7f).coerceIn(0f, 1f))
            },
        ) { finish(to); done?.invoke() }
    }

    /** Aparece: una bolita en el centro que crece y se abre a [to]. */
    fun appear(to: Layer, done: (() -> Unit)? = null) {
        if (!isAttachedToWindow) {
            // la ventana se acaba de añadir y aún no está conectada: se espera para animar desde la bolita
            val g0 = ++gen
            anim?.cancel(); widthAnim?.cancel()
            layer = to
            morphing = true
            for (v in listOf(compact, expanded, notif)) v.alpha = 0f
            pill.alpha = 0f
            addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    removeOnAttachStateChangeListener(this)
                    if (g0 == gen) appear(to, done)
                }
                override fun onViewDetachedFromWindow(v: View) {}
            })
            return
        }
        val g = ++gen
        anim?.cancel(); widthAnim?.cancel()
        layer = to
        morphing = true
        if (to == Layer.COMPACT) setCompactWidth(compactTargetW)
        for (v in listOf(compact, expanded, notif)) v.alpha = 0f
        val b = ballSize()
        sizePill(b.w, b.h, b.r)
        pill.scaleX = 0f; pill.scaleY = 0f; pill.alpha = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = bd(300)
            interpolator = OvershootInterpolator(2.2f)
            addUpdateListener {
                if (g != gen) return@addUpdateListener
                val f = it.animatedValue as Float
                pill.scaleX = f; pill.scaleY = f
                pill.alpha = (it.animatedFraction * 2.5f).coerceAtMost(1f)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (g == gen) { pill.scaleX = 1f; pill.scaleY = 1f; pill.alpha = 1f; fromBall(g, to, done) }
                }
            })
            start()
        }
    }

    /** Desaparece: se cierra a una bolita que se encoge hasta desaparecer. */
    fun disappear(done: () -> Unit) {
        val g = ++gen
        anim?.cancel(); widthAnim?.cancel()
        morphing = true
        study.hideSubsNow(); setSyncOpen(false, animate = true)
        if (!isAttachedToWindow) { done(); return }
        toBall(g) {
            anim = ValueAnimator.ofFloat(1f, 0f).apply {
                duration = bd(220)
                interpolator = android.view.animation.AccelerateInterpolator(1.4f)
                addUpdateListener {
                    if (g != gen) return@addUpdateListener
                    val f = it.animatedValue as Float
                    pill.scaleX = f; pill.scaleY = f; pill.alpha = f
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a: android.animation.Animator) { if (g == gen) done() }
                })
                start()
            }
        }
    }

    /** Rellena la tarjeta de notificación (sin cambiar lo que se ve). */
    fun setNotifContent(n: IslandNotif) {
        nIcon.setBitmap(n.icon)
        nApp.text = "${n.app} · ahora"
        nTitle.text = n.title
        nText.text = n.text
        nText.visibility = if (n.text.isBlank()) GONE else VISIBLE
        val f = n.fot
        val e = f?.event
        val scoreCard = e != null && e.home != null && e.away != null &&
            e.kind in setOf(FotKind.GOAL, FotKind.KICK_OFF, FotKind.HALF_TIME, FotKind.SECOND_HALF, FotKind.EXTRA_TIME, FotKind.PENALTIES, FotKind.FULL_TIME)
        val eventCard = e != null && !scoreCard && (e.kind == FotKind.RED_CARD || e.kind == FotKind.PENALTY_MISSED)
        val weather = n.wx != null
        val petCard = n.pet != null && !weather
        val studyCard = n.study != null
        val own = weather || petCard || studyCard
        notifRow.visibility = if (scoreCard || eventCard || own) GONE else VISIBLE
        match.visibility = if (scoreCard && !own) VISIBLE else GONE
        event.visibility = if (eventCard && !own) VISIBLE else GONE
        wx.visibility = if (weather && !studyCard) VISIBLE else GONE
        pet.visibility = if (petCard && !studyCard) VISIBLE else GONE
        if (studyCard) { study.head.visibility = VISIBLE; study.bind(n.study!!) } else study.clear()
        if (studyCard) Unit
        else if (weather) fillWeather(n.wx!!) else if (petCard) fillPet(n) else if (scoreCard) fillMatch(f!!) else if (eventCard) fillEvent(f!!)
        notif.layoutParams = FrameLayout.LayoutParams(expandedW, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        if (!notifShowing) notifEnter(0f)
    }

    // ------------------------------------------------------------ tarjetas de FotMob

    private fun buildMatch(ctx: Context) {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun side(crest: CrestView, name: TextView) = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(crest, LinearLayout.LayoutParams(ctx.dpi(54), ctx.dpi(54)))
            name.setTextColor(0xD9FFFFFF.toInt()); name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            name.maxLines = 1; name.ellipsize = TextUtils.TruncateAt.END; name.gravity = Gravity.CENTER
            addView(name, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(5) })
        }
        mLabel.setTextColor(0xCCFFFFFF.toInt()); mLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        mLabel.typeface = Typeface.DEFAULT_BOLD; mLabel.letterSpacing = 0.14f; mLabel.gravity = Gravity.CENTER
        for (t in listOf(mHomeScore, mDash, mAwayScore)) {
            t.setTextColor(Color.WHITE); t.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36f); t.includeFontPadding = false
        }
        mDash.text = "-"; mDash.setPadding(ctx.dpi(10), 0, ctx.dpi(10), 0)
        mScoreRow.addView(mHomeScore); mScoreRow.addView(mDash); mScoreRow.addView(mAwayScore)
        val center = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(mLabel)
            addView(mScoreRow, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(2) })
        }
        row.addView(side(mHomeCrest, mHomeName), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(center, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = ctx.dpi(6); rightMargin = ctx.dpi(6) })
        row.addView(side(mAwayCrest, mAwayName), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        match.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        mScorer.setTextColor(Color.WHITE); mScorer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        mScorer.typeface = Typeface.DEFAULT_BOLD; mScorer.gravity = Gravity.CENTER
        mScorer.maxLines = 1; mScorer.ellipsize = TextUtils.TruncateAt.END
        match.addView(mScorer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(8) })
        mDetail.setTextColor(0xBFFFFFFF.toInt()); mDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        mDetail.gravity = Gravity.CENTER; mDetail.maxLines = 1; mDetail.ellipsize = TextUtils.TruncateAt.END
        match.addView(mDetail, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(1) })
        match.setPadding(ctx.dpi(14), ctx.dpi(16), ctx.dpi(14), ctx.dpi(16))
        match.visibility = GONE
        notif.addView(match, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun buildEvent(ctx: Context) {
        evIcon.background = evIconBg
        evIcon.setPadding(ctx.dpi(6), ctx.dpi(6), ctx.dpi(6), ctx.dpi(6))
        evLabel.setTextColor(0xCCFFFFFF.toInt()); evLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        evLabel.typeface = Typeface.DEFAULT_BOLD; evLabel.letterSpacing = 0.14f
        evPlayer.setTextColor(Color.WHITE); evPlayer.typeface = Typeface.DEFAULT_BOLD; evPlayer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        evSub.setTextColor(0xCCFFFFFF.toInt()); evSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        for (t in listOf(evLabel, evPlayer, evSub)) { t.maxLines = 1; t.ellipsize = TextUtils.TruncateAt.END }
        evText.addView(evLabel); evText.addView(evPlayer); evText.addView(evSub)
        event.addView(evIcon, LinearLayout.LayoutParams(ctx.dpi(58), ctx.dpi(58)))
        event.addView(evText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(16) })
        event.setPadding(ctx.dpi(14), ctx.dpi(14), ctx.dpi(20), ctx.dpi(14))
        event.visibility = GONE
        notif.addView(event, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun fillMatch(f: FotCard) {
        val e = f.event
        mHomeCrest.setBitmap(f.homeCrest); mAwayCrest.setBitmap(f.awayCrest)
        mHomeName.text = e.home; mAwayName.text = e.away
        mLabel.text = when (e.kind) {
            FotKind.GOAL -> "¡GOL!"
            FotKind.KICK_OFF -> "INICIO"
            FotKind.HALF_TIME -> "DESCANSO"
            FotKind.SECOND_HALF -> "SEGUNDA PARTE"
            FotKind.EXTRA_TIME -> "PRÓRROGA"
            FotKind.PENALTIES -> "PENALTIS"
            FotKind.FULL_TIME -> "FINAL"
            else -> ""
        }
        val hasScore = e.homeScore != null && e.awayScore != null
        mHomeScore.text = e.homeScore?.toString() ?: ""
        mAwayScore.text = e.awayScore?.toString() ?: ""
        mDash.text = if (hasScore) "-" else "vs"
        mDash.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (hasScore) 36f else 22f)
        val goal = e.kind == FotKind.GOAL
        mHomeScore.alpha = if (goal && e.scoringHome == false) 0.7f else 1f
        mAwayScore.alpha = if (goal && e.scoringHome == true) 0.7f else 1f
        scoringView = if (!goal) null else when (e.scoringHome) { true -> mHomeScore; false -> mAwayScore; null -> null }
        val scorer = if (goal) e.player else null
        mScorer.text = scorer?.let { "⚽  $it" } ?: ""
        mScorer.visibility = if (scorer.isNullOrBlank()) GONE else VISIBLE
        val det = if (goal) e.detail?.replaceFirstChar { it.uppercase() } else null
        mDetail.text = det ?: ""
        mDetail.visibility = if (det.isNullOrBlank() || mScorer.visibility == GONE) GONE else VISIBLE
    }

    private fun fillEvent(f: FotCard) {
        val e = f.event
        val red = e.kind == FotKind.RED_CARD
        evIcon.setImageResource(if (red) R.drawable.ic_red_card else R.drawable.ic_penalty_missed)
        evIconBg.setColor(if (red) 0xF2FFFFFF.toInt() else 0x2EFFFFFF)
        evLabel.text = if (red) "TARJETA ROJA" else "PENALTI FALLADO"
        evPlayer.text = e.player ?: listOfNotNull(e.home, e.away).joinToString(" - ").ifBlank { "FotMob" }
        val sub = when {
            e.home != null && e.away != null && e.homeScore != null && e.awayScore != null -> "${e.home}  ${e.homeScore} - ${e.awayScore}  ${e.away}"
            e.home != null && e.away != null -> "${e.home} - ${e.away}"
            else -> ""
        }
        evSub.text = listOfNotNull(e.detail?.replaceFirstChar { it.uppercase() }, sub.ifBlank { null }).joinToString(" · ")
        evSub.visibility = if (evSub.text.isBlank() || e.player == null) GONE else VISIBLE
    }

    /** Entrada escalonada del contenido de la tarjeta (escudos desde los lados, marcador que salta). */
    private fun startNotifEnter(delay: Long) {
        enterAnim?.cancel()
        notifEnter(0f)
        enterAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delay
            duration = 720
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { notifEnter(it.animatedValue as Float) }
            start()
        }
    }

    private fun ease(p: Float) = 1f - (1f - p.coerceIn(0f, 1f)).let { it * it * it }
    private fun seg(p: Float, a: Float, b: Float) = ((p - a) / (b - a)).coerceIn(0f, 1f)

    private fun notifEnter(p: Float) {
        val d = context.dp(26f)
        if (match.visibility == VISIBLE) {
            val c = ease(seg(p, 0f, 0.7f))
            for ((v, sgn) in listOf(mHomeCrest to -1f, mAwayCrest to 1f, mHomeName to -1f, mAwayName to 1f)) {
                v.translationX = sgn * (1f - c) * d
            }
            mHomeCrest.alpha = c; mAwayCrest.alpha = c
            mHomeName.alpha = ease(seg(p, 0.2f, 0.8f)); mAwayName.alpha = mHomeName.alpha
            val s = seg(p, 0.1f, 0.75f)
            val k = 0.6f + 0.4f * ease(s) + 0.14f * kotlin.math.sin(Math.PI * s).toFloat()
            mScoreRow.scaleX = k; mScoreRow.scaleY = k; mScoreRow.alpha = ease(seg(p, 0.1f, 0.4f))
            mLabel.alpha = ease(seg(p, 0.05f, 0.45f)); mLabel.translationY = (1f - ease(seg(p, 0.05f, 0.5f))) * -d * 0.4f
            // el número del equipo que marca da un salto extra
            for (v in listOf(mHomeScore, mAwayScore)) { v.scaleX = 1f; v.scaleY = 1f }
            scoringView?.let {
                val q = seg(p, 0.55f, 1f)
                val z = 1f + 0.35f * kotlin.math.sin(Math.PI * q).toFloat()
                it.pivotX = it.width / 2f; it.pivotY = it.height / 2f
                it.scaleX = z; it.scaleY = z
            }
            val t = ease(seg(p, 0.45f, 1f))
            mScorer.alpha = t; mScorer.translationY = (1f - t) * d * 0.35f
            val t2 = ease(seg(p, 0.6f, 1f))
            mDetail.alpha = t2; mDetail.translationY = (1f - t2) * d * 0.3f
        }
        if (wx.visibility == VISIBLE) weatherEnter(p)
        if (pet.visibility == VISIBLE) petEnter(p)
        if (study.head.visibility == VISIBLE) study.enter(p)
        if (event.visibility == VISIBLE) {
            val c = seg(p, 0f, 0.7f)
            val k = 0.4f + 0.6f * ease(c) + 0.12f * kotlin.math.sin(Math.PI * c).toFloat()
            evIcon.scaleX = k; evIcon.scaleY = k; evIcon.alpha = ease(seg(p, 0f, 0.3f))
            evIcon.rotation = -28f * (1f - ease(c))
            val t = ease(seg(p, 0.2f, 0.9f))
            evText.alpha = t; evText.translationX = (1f - t) * d * 0.6f
        }
    }

    /** La isla se transforma directamente en la tarjeta de la notificación. */
    fun showNotif(n: IslandNotif, animate: Boolean) {
        if (isExpanded) actions.onExpandedChanged(false)
        setNotifContent(n)
        morph(Layer.NOTIF, viaBall = false, animate = animate)
    }

    /** Avisa de que deja de estar desplegada porque entra una notificación. */
    fun notifyCollapsedForNotif() { if (isExpanded) actions.onExpandedChanged(false) }

    /** Vuelve de la tarjeta a la isla compacta de la música. */
    fun hideNotif(animate: Boolean = true) {
        if (!notifShowing) return
        morph(Layer.COMPACT, viaBall = false, animate = animate)
    }

    fun setExpanded(exp: Boolean, animate: Boolean = true) {
        if (exp == isExpanded || notifShowing) return
        actions.onExpandedChanged(exp)
        morph(if (exp) Layer.EXPANDED else Layer.COMPACT, viaBall = false, animate = animate)
    }

    // ------------------------------------------------------------ deslizar para quitar

    private fun canSwipe() = !morphing && (layer == Layer.COMPACT || layer == Layer.NOTIF)

    private fun track(e: MotionEvent) {
        // coordenadas absolutas: la ventana se mueve mientras arrastras
        val c = MotionEvent.obtain(e)
        c.setLocation(e.rawX, e.rawY)
        vt?.addMovement(c)
        c.recycle()
    }

    private fun startTracking(e: MotionEvent) {
        downX = e.rawX; downY = e.rawY
        swiping = false
        tracking = true
        vt?.recycle()
        vt = VelocityTracker.obtain()
        track(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && study.active) study.touched()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (canSwipe()) startTracking(e) else tracking = false
            MotionEvent.ACTION_MOVE -> if (tracking) {
                track(e)
                val dx = e.rawX - downX
                if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(e.rawY - downY) * 1.3f) {
                    swiping = true
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tracking = false
        }
        return false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // a los lados de la píldora de la letra ya es «fuera»: recoge la isla
                if (syncOpen && isExpanded && e.y > pill.bottom && (e.x < syncPill.left || e.x > syncPill.right)) { setExpanded(false); return true }
                if (!canSwipe()) return false
                startTracking(e); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                track(e)
                val dx = e.rawX - downX
                if (!swiping && kotlin.math.abs(dx) > slop) swiping = true
                if (swiping) actions.onSwipe(dx)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!tracking) return false
                tracking = false
                track(e)
                val dx = e.rawX - downX
                if (swiping) {
                    val t = vt
                    t?.computeCurrentVelocity(1000)
                    val vx = t?.xVelocity ?: 0f
                    val fast = kotlin.math.abs(vx) > context.dp(900f) && kotlin.math.sign(vx) == kotlin.math.sign(dx)
                    val far = kotlin.math.abs(dx) > pill.width * 0.4f
                    actions.onSwipeEnd(dx, e.actionMasked == MotionEvent.ACTION_UP && (fast || far))
                }
                swiping = false
                vt?.recycle(); vt = null
                return true
            }
        }
        return false
    }

    private fun lerp(a: Int, b: Int, f: Float) = (a + (b - a) * f).toInt()

    /** Actualiza todo lo que cambia con la canción o el estado de reproducción. */
    fun render(s: IslandState) {
        val prevState = last
        last = s
        cArt.setBitmap(s.art); eArt.setBitmap(s.art)
        cWave.setPlaying(s.playing); eWave.setPlaying(s.playing)
        bPlay.setImageResource(if (s.playing) R.drawable.ic_pause else R.drawable.ic_play)
        val artistLine = if (s.artist.isNotBlank()) "${s.artist} · Spotify" else "Spotify"
        val songChanged = prevState != null && prevState.title != s.title
        if (songChanged && isAttachedToWindow) {
            // otra canción: el título y el artista se cambian con un fundido suave, y la barra vuelve al inicio deslizándose
            swapText(eTitle, s.title, 0); swapText(eArtist, artistLine, 40)
            barFrom = bar.fraction; barAnimAt = android.os.SystemClock.uptimeMillis()
        } else {
            if (eTitle.text.toString() != s.title) eTitle.text = s.title
            if (eArtist.text.toString() != artistLine) eArtist.text = artistLine
        }
        val durText = fmt(s.durMs)
        if (tDur.text.toString() != durText) tDur.text = durText
        val lyricsChanged = prevState?.lyrics !== s.lyrics || prevState?.title != s.title
        if (lyricsChanged) lastIndex = Int.MIN_VALUE
        if (prevState?.title != s.title || prevState.artist != s.artist) { lyricsOffset = LyricsStore.offset(context, s.title, s.artist); paintSync() }
        stage.setSong(s.lyrics, s.durMs, prevState != null && (prevState.title != s.title || prevState.artist != s.artist))
        stage.setArt(s.art)
        // la opción también está en la app
        Prefs.lyricStage(context).let { if (it != stageOn) { stageOn = it; paintStageButton(); animateStage(animate = false) } }
        updateSyncButton()
        bLyrics.visibility = if (s.lyrics == null) GONE else VISIBLE
        updateLyricsButton()
        animateLyrics(showLyrics(), animate = prevState != null)
        tick(s.posMs)
    }

    private var barFrom = 0f
    private var barAnimAt = 0L

    /** Cambio de texto con fundido: sale hacia arriba y entra desde abajo. */
    private fun swapText(tv: TextView, t: String, delay: Long) {
        if (tv.text.toString() == t) return
        val d = context.dp(6f)
        tv.animate().cancel()
        tv.animate().alpha(0f).translationY(-d).setStartDelay(delay).setDuration(150)
            .setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 1f, 1f))
            .withEndAction {
                tv.text = t
                tv.translationY = d
                tv.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(260)
                    .setInterpolator(android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)).start()
            }.start()
    }

    /** Se llama en cada fotograma: avanza la letra y la barra de forma continua. */
    fun tick(posMs: Long) {
        val s = last ?: return
        lastPos = posMs
        val lyrPos = posMs + lyricsOffset
        val lyr = if (lyricsOn) s.lyrics else null
        if (lyr == null) {
            val t = if (s.artist.isNotBlank()) "${s.title} · ${s.artist}" else s.title
            if (lastIndex != -2 || cText.text != t) {
                lastIndex = -2
                cText.set(t, 1f, false)
                updateCompactWidth(animate = true)
            }
        } else {
            if (stageFrac > 0f && expanded.visibility == VISIBLE) stage.step(lyrPos)
            val i = LrcParser.indexAt(lyr, lyrPos)
            fun line(k: Int) = if (k in lyr.indices) lyr[k].text.ifBlank { "♪" } else ""
            val p = if (i >= 0) LrcParser.progressAt(lyr, i, lyrPos) else 0f
            val cur = if (i >= 0) line(i) else "♪"
            val karaoke = i >= 0 && cur != "♪"
            if (i != lastIndex) {
                val wasTitle = lastIndex == -2
                lastIndex = i
                if (wasTitle || compactTargetW != compactW) updateCompactWidth(animate = true)
                cText.set(if (i < 0) s.title else cur, p, karaoke)
                lPrev.set(line(i - 1), 0f, false)
                lCur.set(cur, p, karaoke)
                lNext.set(line(i + 1), 0f, false)
                lNext2.set(line(i + 2), 0f, false)
            } else {
                cText.set(cText.text, p, karaoke)
                lCur.set(cur, p, karaoke)
            }
        }
        if (!dragging) {
            val target = if (s.durMs > 0) posMs.toFloat() / s.durMs else 0f
            val k = (android.os.SystemClock.uptimeMillis() - barAnimAt) / 420f
            bar.fraction = if (k < 1f) {
                val e = 1f - (1f - k) * (1f - k) * (1f - k)      // sale rápido y frena suave
                barFrom + (target - barFrom) * e
            } else target
            val sec = posMs / 1000
            if (sec != lastSecond) { lastSecond = sec; tPos.text = fmt(posMs) }
        }
    }

    private fun showLyrics() = lyricsOn && last?.lyrics != null

    private fun toggleLyrics() {
        lyricsOn = !lyricsOn
        Prefs.setLyricsVisible(context, lyricsOn)
        actions.onExpandedChanged(true)       // cuenta como interacción (no se recoge sola)
        updateLyricsButton(); updateSyncButton()
        lastIndex = Int.MIN_VALUE             // la línea compacta pasa a título / letra con su transición
        last?.let { tick(it.posMs) }
        animateLyrics(showLyrics(), animate = true)
    }

    private fun updateLyricsButton() {
        bLyricsBg.setColor(if (lyricsOn) Color.WHITE else 0x26FFFFFF)
        bLyrics.setColorFilter(if (lyricsOn) shown.bg2 else 0xCCFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
    }

    // ------------------------------------------------------------ ajuste de la letra

    private fun buildSync(ctx: Context) {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(ctx.dpi(6), 0, ctx.dpi(6), 0) }
        fun button(b: ImageView, icon: Int, label: String, step: Long) {
            b.setImageResource(icon)
            b.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x26FFFFFF) }
            b.setPadding(ctx.dpi(11), ctx.dpi(11), ctx.dpi(11), ctx.dpi(11))
            b.contentDescription = label
            b.stateListAnimator = pressAnimator()
            b.setOnClickListener { shiftLyrics(step) }
            row.addView(b, LinearLayout.LayoutParams(ctx.dpi(46), ctx.dpi(46)))
        }
        button(syncMinus, R.drawable.ic_minus, "Atrasar la letra 0,25 segundos", -LyricsStore.OFFSET_STEP)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
        syncLabel.setTextColor(0xD9FFFFFF.toInt()); syncLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        syncValue.setTextColor(Color.WHITE); syncValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        syncValue.typeface = Typeface.DEFAULT_BOLD; syncValue.fontFeatureSettings = "tnum"
        for (t in listOf(syncLabel, syncValue)) { t.gravity = Gravity.CENTER; t.maxLines = 1; t.includeFontPadding = false; col.addView(t, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        (syncValue.layoutParams as LinearLayout.LayoutParams).topMargin = ctx.dpi(3)
        row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        button(syncPlus, R.drawable.ic_plus, "Adelantar la letra 0,25 segundos", LyricsStore.OFFSET_STEP)
        syncPill.addView(row, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        syncPill.hideNow()
        // el margen de abajo deja sitio al rebote: la ventana acaba justo donde acaba la píldora
        addView(syncPill, LayoutParams(ctx.dpi(260), ctx.dpi(58), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ctx.dpi(10) })
        paintSync()
    }

    /** Se guarda con cada toque, solo para esta canción. */
    private fun shiftLyrics(step: Long) {
        val s = last ?: return
        actions.onExpandedChanged(true)
        val v = (lyricsOffset + step).coerceIn(-LyricsStore.OFFSET_MAX, LyricsStore.OFFSET_MAX)
        if (v == lyricsOffset) return
        lyricsOffset = v
        LyricsStore.setOffset(context, s.title, s.artist, v)
        paintSync()
        tick(lastPos)
    }

    private fun paintSync() {
        syncLabel.text = when { lyricsOffset > 0 -> "Letra adelantada"; lyricsOffset < 0 -> "Letra atrasada"; else -> "Letra sin ajustar" }
        syncValue.text = "%.2f s".format(java.util.Locale("es", "ES"), kotlin.math.abs(lyricsOffset) / 1000f)
        syncMinus.imageAlpha = if (lyricsOffset <= -LyricsStore.OFFSET_MAX) 90 else 255
        syncPlus.imageAlpha = if (lyricsOffset >= LyricsStore.OFFSET_MAX) 90 else 255
    }

    /** El botón solo está cuando se ve una letra que ajustar. */
    private fun updateSyncButton() {
        bSync.visibility = if (showLyrics()) VISIBLE else GONE
        if (!showLyrics()) setSyncOpen(false, animate = true)
        bSyncBg.setColor(if (syncOpen) Color.WHITE else 0x26FFFFFF)
        bSync.setColorFilter(if (syncOpen) shown.bg2 else 0xCCFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
    }

    private fun setSyncOpen(open: Boolean, animate: Boolean) {
        val anim = animate && isAttachedToWindow
        if (open == syncOpen) { if (!open && !anim) syncPill.hideNow(); return }
        if (open && (!isExpanded || !showLyrics())) return
        syncOpen = open
        updateSyncButton()
        placeSubs(pill.layoutParams.height)
        when {
            open -> if (anim) syncPill.reopen() else syncPill.showNow()
            anim -> syncPill.disappear()
            else -> syncPill.hideNow()
        }
    }

    /** Pliega o despliega el bloque de letra; la isla expandida cambia de alto a la vez. */
    private fun animateLyrics(show: Boolean, animate: Boolean) {
        val target = if (show) 1f else 0f
        if (lyricsFrac == target && lyricsAnim?.isRunning != true) { applyLyricsFrac(target); return }
        if (lyricsAnim?.isRunning == true && lyricsTarget == target) return
        lyricsAnim?.cancel()
        if (!animate || !isAttachedToWindow) { applyLyricsFrac(target); return }
        val from = lyricsFrac
        lyricsTarget = target
        lyricsAnim = ValueAnimator.ofFloat(from, target).apply {
            duration = 480
            interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { applyLyricsFrac(it.animatedValue as Float) }
            start()
        }
    }

    private var lyricsTarget = -1f

    /** Cambia entre la letra animada y la lista; se recuerda. */
    private fun toggleStage() {
        stageOn = !stageOn
        Prefs.setLyricStage(context, stageOn)
        actions.onExpandedChanged(true)
        paintStageButton()
        last?.let { tick(lastPos) }
        animateStage(animate = true)
    }

    private fun paintStageButton() {
        bStage.setImageResource(if (stageOn) R.drawable.ic_lyrics_list else R.drawable.ic_lyrics_stage)
        bStage.contentDescription = if (stageOn) "Ver la letra en lista" else "Ver la letra animada"
    }

    private fun animateStage(animate: Boolean) {
        val target = if (stageOn) 1f else 0f
        stageAnim?.cancel()
        if (!animate || !isAttachedToWindow) { stageFrac = target; applyLyricsFrac(lyricsFrac); return }
        stageAnim = ValueAnimator.ofFloat(stageFrac, target).apply {
            duration = 420
            interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { stageFrac = it.animatedValue as Float; applyLyricsFrac(lyricsFrac) }
            start()
        }
    }

    private fun applyLyricsFrac(f: Float) {
        lyricsFrac = f
        val inner = expandedW - expanded.paddingLeft - expanded.paddingRight
        lyricsBox.measure(
            MeasureSpec.makeMeasureSpec(inner.coerceAtLeast(1), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val lp = lyricsClip.layoutParams
        val listH = lyricsBox.measuredHeight.toFloat()
        lp.height = ((listH + (context.dp(STAGE_DP + 18f) - listH) * stageFrac) * f).toInt()
        lyricsClip.layoutParams = lp
        val shownA = ((f - 0.25f) / 0.75f).coerceIn(0f, 1f)
        lyricsBox.alpha = shownA * (1f - stageFrac * 2f).coerceIn(0f, 1f)
        lyricsBox.translationY = -(1f - f) * context.dp(10f)
        lyricsBox.visibility = if (stageFrac < 1f) VISIBLE else INVISIBLE
        stage.alpha = shownA * (stageFrac * 2f - 1f).coerceIn(0f, 1f)
        stage.translationY = lyricsBox.translationY
        stage.visibility = if (stageFrac > 0f) VISIBLE else INVISIBLE
        bStage.alpha = shownA
        if (isExpanded && !morphing) sizePill(expandedW, measureExpanded(), context.dp(34f))
    }

    private fun fmt(ms: Long): String {
        val t = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(t / 60, t % 60)
    }
    // ------------------------------------------------------------ reloj

    private fun buildClock(ctx: Context) {
        ckText.setTextColor(Color.WHITE)
        ckText.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        ckText.includeFontPadding = false
        ckText.maxLines = 1
        ckText.letterSpacing = 0.02f
        cClock.addView(ckIcon)
        cClock.addView(ckText)
        cClock.visibility = GONE
        compact.addView(cClock, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))

        musicExpViews = (0 until expanded.childCount).map { expanded.getChildAt(it) }
        ceTime.setTextColor(Color.WHITE)
        ceTime.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        ceTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46f)
        ceTime.includeFontPadding = false
        ceTime.gravity = Gravity.CENTER
        ceDate.setTextColor(0xD9FFFFFF.toInt()); ceDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        ceDate.gravity = Gravity.CENTER
        clockExp.addView(ceTime, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(2) })
        clockExp.addView(ceDate, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(4) })

        // el tiempo de ahora, en una línea
        val wcol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        ceWxText.setTextColor(Color.WHITE); ceWxText.typeface = Typeface.DEFAULT_BOLD; ceWxText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        ceWxRain.setTextColor(0xCCFFFFFF.toInt()); ceWxRain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        for (t in listOf(ceWxText, ceWxRain)) { t.maxLines = 1; t.ellipsize = TextUtils.TruncateAt.END }
        wcol.addView(ceWxText); wcol.addView(ceWxRain)
        ceWx.addView(ceWxIcon, LinearLayout.LayoutParams(ctx.dpi(34), ctx.dpi(34)))
        ceWx.addView(wcol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(10) })
        ceWx.background = GradientDrawable().apply { cornerRadius = ctx.dp(16f); setColor(0x1FFFFFFF) }
        ceWx.setPadding(ctx.dpi(12), ctx.dpi(8), ctx.dpi(12), ctx.dpi(8))
        ceWx.visibility = GONE
        clockExp.addView(ceWx, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(14) })

        // elegir la píldora: hora o tiempo
        val seg = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        seg.background = GradientDrawable().apply { cornerRadius = ctx.dp(20f); setColor(0x1AFFFFFF) }
        seg.setPadding(ctx.dpi(4), ctx.dpi(4), ctx.dpi(4), ctx.dpi(4))
        for ((v, label) in listOf(ceSegTime to "🕐  Hora", ceSegWx to "☀  Tiempo")) {
            v.text = label; v.gravity = Gravity.CENTER; v.typeface = Typeface.DEFAULT_BOLD
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            v.setPadding(0, ctx.dpi(9), 0, ctx.dpi(9))
            seg.addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        ceSegTime.setOnClickListener { pickPill(false) }
        ceSegWx.setOnClickListener { pickPill(true) }
        clockExp.addView(seg, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(14) })

        // tocar la hora o el día la recoge
        for (v in listOf(ceTime, ceDate)) v.setOnClickListener { setExpanded(false) }
        ceWx.setOnClickListener { setExpanded(false) }
        clockExp.visibility = GONE
        expanded.addView(clockExp, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun weatherPill() = Prefs.clockPillWeather(context) && clockWx != null

    /** Pasa de la música al reloj (o al revés). Llamar con la isla en compacta o desde la bolita. */
    fun setClockMode(on: Boolean) {
        if (on == clockMode) { if (on) updateClock(); return }
        if (isExpanded) actions.onExpandedChanged(false)
        clockMode = on
        for (v in listOf(cArt, cText, cWave)) v.visibility = if (on) GONE else VISIBLE
        cClock.visibility = if (on) VISIBLE else GONE
        for (v in musicExpViews) v.visibility = if (on) GONE else VISIBLE
        clockExp.visibility = if (on) VISIBLE else GONE
        removeCallbacks(clockTick)
        if (on) { updateClock(); post(clockTick) }
        else { lastIndex = Int.MIN_VALUE; last?.let { tick(it.posMs) } }
        updateCompactWidth(animate = false)
        if (layer == Layer.EXPANDED && !morphing) sizePill(expandedW, measureExpanded(), context.dp(34f))
    }

    /** El tiempo para la píldora y el panel del reloj. */
    fun setClockWeather(f: Forecast?) {
        clockWx = f
        if (clockMode) updateClock()
    }

    private fun pickPill(weather: Boolean) {
        if (weather && clockWx == null) { actions.onClockPillChanged(true); return }   // aún sin datos: los pide
        Prefs.setClockPillWeather(context, weather)
        updateClock()
        actions.onClockPillChanged(weather)
        setExpanded(false)
    }

    private val timeFmt get() = java.text.SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", java.util.Locale("es", "ES"))

    private fun updateClock() {
        val now = java.util.Date()
        val time = timeFmt.format(now)
        val f = clockWx
        val wxPill = weatherPill()
        val pillText = if (wxPill && f != null) Weather.deg(f.temp) else time
        ckIcon.visibility = if (wxPill) VISIBLE else GONE
        if (f != null) ckIcon.set(f.code, f.isDay)
        if (ckText.text.toString() != pillText) {
            ckText.text = pillText
            updateCompactWidth(animate = true)
        }
        if (ceTime.text.toString() != time) ceTime.text = time
        val date = java.text.SimpleDateFormat("EEEE, d 'de' MMMM", java.util.Locale("es", "ES")).format(now)
            .replaceFirstChar { it.uppercase() }
        if (ceDate.text.toString() != date) ceDate.text = date
        if (f != null) {
            ceWx.visibility = VISIBLE
            ceWxIcon.set(f.code, f.isDay)
            ceWxText.text = "${Weather.deg(f.temp)} · ${Weather.describe(f.code)} · ↑${Weather.deg(f.max)} ↓${Weather.deg(f.min)}"
            ceWxRain.text = f.place.name + " · " + Weather.rainText(f)
        } else ceWx.visibility = GONE
        fun segStyle(v: TextView, on: Boolean) {
            v.background = if (on) GradientDrawable().apply { cornerRadius = context.dp(16f); setColor(Color.WHITE) } else null
            v.setTextColor(if (on) shown.bg2.let { if (it == Color.BLACK) 0xFF111118.toInt() else it } else 0xE6FFFFFF.toInt())
        }
        segStyle(ceSegTime, !wxPill); segStyle(ceSegWx, wxPill)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (clockMode) { removeCallbacks(clockTick); post(clockTick) }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(clockTick)
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------ tarjeta del tiempo

    private fun buildWeather(ctx: Context) {
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(wIcon, LinearLayout.LayoutParams(ctx.dpi(68), ctx.dpi(68)))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        wPlace.setTextColor(0xCCFFFFFF.toInt()); wPlace.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        wPlace.typeface = Typeface.DEFAULT_BOLD; wPlace.letterSpacing = 0.12f; wPlace.maxLines = 1; wPlace.ellipsize = TextUtils.TruncateAt.END
        col.addView(wPlace)
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        wTemp.setTextColor(Color.WHITE); wTemp.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        wTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f); wTemp.includeFontPadding = false
        mid.addView(wTemp)
        val cc = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        wCond.setTextColor(Color.WHITE); wCond.typeface = Typeface.DEFAULT_BOLD; wCond.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        wFeels.setTextColor(0xBFFFFFFF.toInt()); wFeels.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        for (t in listOf(wCond, wFeels)) { t.maxLines = 1; t.ellipsize = TextUtils.TruncateAt.END }
        cc.addView(wCond); cc.addView(wFeels)
        mid.addView(cc, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(12) })
        col.addView(mid)
        wMaxMin.setTextColor(0xE6FFFFFF.toInt()); wMaxMin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); wMaxMin.typeface = Typeface.DEFAULT_BOLD
        col.addView(wMaxMin, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(2) })
        top.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(14) })
        wx.addView(top)
        wRain.setTextColor(Color.WHITE); wRain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        wRain.background = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(0x24FFFFFF) }
        wRain.setPadding(ctx.dpi(12), ctx.dpi(7), ctx.dpi(12), ctx.dpi(7))
        wRain.maxLines = 2; wRain.ellipsize = TextUtils.TruncateAt.END
        wx.addView(wRain, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(12) })
        wx.addView(wHours, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(10) })
        wx.setPadding(ctx.dpi(16), ctx.dpi(14), ctx.dpi(18), ctx.dpi(14))
        wx.visibility = GONE
        notif.addView(wx, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun fillWeather(f: Forecast) {
        val c = context
        wIcon.set(f.code, f.isDay)
        wPlace.text = (f.place.name + " · ahora").uppercase()
        wTempTo = Math.round(f.temp).toInt()
        wTempFrom = wTempTo - 6
        wTemp.text = "$wTempTo°"
        wCond.text = Weather.describe(f.code)
        wFeels.text = "Sensación ${Weather.deg(f.feels)}"
        wMaxMin.text = "↑ ${Weather.deg(f.max)}    ↓ ${Weather.deg(f.min)}"
        wRain.text = (if (f.rain != null) "☂  " else "☀  ") + Weather.rainText(f)
        wHours.removeAllViews()
        // las próximas horas, de 2 en 2
        for (h in f.hours.drop(1).filterIndexed { i, _ -> i % 2 == 0 }.take(6)) {
            val cell = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            cell.addView(TextView(c).apply { text = "%02dh".format(h.hour); setTextColor(0xB3FFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f) })
            cell.addView(WeatherIconView(c).apply { set(h.code, h.isDay); animated = false }, LinearLayout.LayoutParams(c.dpi(24), c.dpi(24)).apply { topMargin = c.dpi(2) })
            cell.addView(TextView(c).apply { text = Weather.deg(h.temp); setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f) })
            cell.addView(TextView(c).apply {
                text = if (h.prob >= 20) "${h.prob}%" else " "
                setTextColor(0xFF9AD4FF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            })
            wHours.addView(cell, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
    }

    private fun weatherEnter(p: Float) {
        val d = context.dp(22f)
        val c = seg(p, 0f, 0.6f)
        val k = 0.5f + 0.5f * ease(c) + 0.12f * kotlin.math.sin(Math.PI * c).toFloat()
        wIcon.scaleX = k; wIcon.scaleY = k; wIcon.alpha = ease(seg(p, 0f, 0.3f))
        // la temperatura «sube» hasta la actual
        val tp = ease(seg(p, 0.1f, 0.7f))
        wTemp.text = "${Math.round(wTempFrom + (wTempTo - wTempFrom) * tp)}°"
        for ((i, v) in listOf(wPlace, wTemp, wCond, wFeels, wMaxMin).withIndex()) {
            val t = ease(seg(p, 0.08f + i * 0.05f, 0.6f + i * 0.05f))
            v.alpha = t; v.translationX = (1f - t) * d * 0.6f
        }
        val r = ease(seg(p, 0.35f, 0.8f))
        wRain.alpha = r; wRain.translationY = (1f - r) * d * 0.4f
        for (i in 0 until wHours.childCount) {
            val t = ease(seg(p, 0.45f + i * 0.06f, 0.75f + i * 0.05f))
            val v = wHours.getChildAt(i)
            v.alpha = t; v.translationY = (1f - t) * d * 0.5f
        }
    }

    // ------------------------------------------------------------ Pausa: aviso de Loomy

    private fun buildPet(ctx: Context) {
        pet.addView(pImg, LinearLayout.LayoutParams(ctx.dpi(76), ctx.dpi(76)))
        pApp.setTextColor(0xCCFFFFFF.toInt()); pApp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        pApp.typeface = Typeface.DEFAULT_BOLD; pApp.letterSpacing = 0.12f
        pTitle.setTextColor(Color.WHITE); pTitle.typeface = Typeface.DEFAULT_BOLD; pTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
        pText.setTextColor(0xE6FFFFFF.toInt()); pText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        pTitle.maxLines = 1; pText.maxLines = 2
        for (t in listOf(pApp, pTitle, pText)) t.ellipsize = TextUtils.TruncateAt.END
        pCol.addView(pApp); pCol.addView(pTitle); pCol.addView(pText)
        val hb = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hb.addView(pBar, LinearLayout.LayoutParams(0, ctx.dpi(8), 1f))
        pPct.setTextColor(Color.WHITE); pPct.typeface = Typeface.DEFAULT_BOLD; pPct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        hb.addView(pPct, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = ctx.dpi(10) })
        pCol.addView(hb, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ctx.dpi(8) })
        pet.addView(pCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ctx.dpi(12) })
        pet.setPadding(ctx.dpi(12), ctx.dpi(12), ctx.dpi(20), ctx.dpi(14))
        pet.visibility = GONE
        notif.addView(pet, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun fillPet(n: IslandNotif) {
        val p = n.pet ?: return
        pImg.setImageBitmap(p.pet)
        pApp.text = "PAUSA · AHORA"
        pTitle.text = n.title
        pText.text = n.text
        pText.visibility = if (n.text.isBlank()) GONE else VISIBLE
        val hasHealth = p.health >= 0
        (pBar.parent as View).visibility = if (hasHealth) VISIBLE else GONE
        pBar.value = p.health.coerceIn(0, 100) / 100f
        pBar.color = p.color
        pPct.text = "${p.health} %"
    }

    private fun petEnter(p: Float) {
        val d = context.dp(22f)
        // Loomy entra dando un saltito
        val c = seg(p, 0f, 0.6f)
        val k = 0.35f + 0.65f * ease(c) + 0.16f * kotlin.math.sin(Math.PI * c).toFloat()
        pImg.scaleX = k; pImg.scaleY = k; pImg.alpha = ease(seg(p, 0f, 0.25f))
        pImg.translationY = -d * 0.5f * kotlin.math.sin(Math.PI * seg(p, 0.25f, 0.8f)).toFloat()
        for ((i, v) in listOf(pApp, pTitle, pText).withIndex()) {
            val t = ease(seg(p, 0.1f + i * 0.07f, 0.6f + i * 0.07f))
            v.alpha = t; v.translationX = (1f - t) * d * 0.6f
        }
        val b = ease(seg(p, 0.4f, 1f))
        pBar.frac = b
        pPct.alpha = ease(seg(p, 0.5f, 0.9f))
    }

    /** La tarjeta de estudio ya tiene la imagen de Loomy que acaba de mandar Pausa. */
    fun setStudyPet(b: Bitmap?) = study.setPet(b)
    val studyEditing get() = study.editing
    internal val studyUi get() = study

    /** Cierre especial de la tarjeta de estudio (p. ej. desde las pruebas). */
    fun closeStudy() = study.specialClose()
}
