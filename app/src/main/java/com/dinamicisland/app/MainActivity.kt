package com.dinamicisland.app

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

class MainActivity : Activity() {
    companion object {
        /** Solo se desactiva en las pruebas automáticas. */
        // frases inventadas para el probador
        private const val SCENE_LEN = 6600L
        private const val SCENE_DEMO = "[00:00.10]<00:00.100>Te <00:00.380>busco <00:00.900>entre <00:01.300>la <00:01.480>gente\n" +
            "[00:03.30]<00:03.300>y <00:03.480>el <00:03.650>mundo <00:04.250>se <00:04.480>detiene"
        @JvmStatic var animatePreview = true
        /** Pestañas de la barra, en orden: Isla, Avisos, Tiempo y Música. */
        private val NAV_TABS = intArrayOf(0, 6, 7, 2)
        /** Color de la app cuando no suena nada. */
    }

    private lateinit var content: GlassSource
    private var tab = 0
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var detector: ModeDetector
    private var statusText: TextView? = null
    private var heroTitle: TextView? = null

    private var pal = Palette.ALL[0]
    private val surface get() = pal.surface
    private val dimCol get() = pal.dim
    private val green get() = pal.green
    private val red get() = pal.red
    private val yellow get() = pal.yellow

    /** Color de la canción que suena; sin música, el de la paleta. */
    private var accent = pal.accent
    private var accentGoal = pal.accent
    private var accentAnim: android.animation.ValueAnimator? = null
    private val tints = ArrayList<(Int) -> Unit>()

    private lateinit var root: FrameLayout
    private lateinit var bar: GlassBar
    private lateinit var barLp: FrameLayout.LayoutParams
    private var navInset = 0
    private var scroller: ViewGroup? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        pal = Palette.of(this); setTheme(pal.style); accent = pal.accent; accentGoal = accent
        super.onCreate(savedInstanceState)
        detector = ModeDetector(this)
        Morning.schedulePrefetch(this)
        askNotifPermission()
        Persistent.update(this)
        root = FrameLayout(this)
        content = GlassSource(this)
        root.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        barLp = FrameLayout.LayoutParams(MATCH_PARENT, dpi(64), Gravity.BOTTOM).apply { setMargins(dpi(18), 0, dpi(18), dpi(14)) }
        buildBar()
        root.setOnApplyWindowInsetsListener { _, insets ->
            val b = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            val ime = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
            // con el teclado abierto la barra se aparta para no tapar lo que escribes
            content.setPadding(0, b.top, 0, ime)
            bar.visibility = if (ime > 0) View.GONE else View.VISIBLE
            navInset = b.bottom
            barLp.bottomMargin = dpi(14) + b.bottom; bar.layoutParams = barLp
            scroller?.let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, barSpace()) }
            insets
        }
        setContentView(root)
        syncSystemBars()
        tab = savedInstanceState?.getInt("tab") ?: 0
        if (savedInstanceState == null) handleIntent(intent)
    }

    /** Hueco al final de cada pantalla para que la barra flotante no tape lo último. */
    private fun barSpace() = dpi(64 + 14 + 22) + navInset

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Enlaces compartidos desde Spotify («Compartir → dinamic island») y vuelta del inicio de sesión. */
    private fun handleIntent(i: Intent?) {
        when {
            i?.action == Intent.ACTION_SEND -> {
                val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
                tab = 2
                if (Regex("playlist[/:]|spotify\\.link/|spoti\\.fi/").containsMatchIn(text)) {
                    pendingLink = text
                    PlaylistAnalyzer.start(this, text)
                } else {
                    Toast.makeText(this, "Comparte el enlace de una playlist de Spotify", Toast.LENGTH_LONG).show()
                }
            }
            i?.action == Intent.ACTION_VIEW && i.data?.scheme == "dinamicisland" -> tab = 2
            i?.hasExtra("tab") == true -> { tab = i.getIntExtra("tab", 0); if (content.childCount > 0) show(tab) }
        }
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("tab", tab) }

    override fun onResume() {
        super.onResume()
        MediaListenerService.restoreIsland()      // si la quitaste deslizando, vuelve
        MediaListenerService.checkDaily("al abrir la app")
        KeepAliveService.sync(this)
        MediaListenerService.coverAccent()?.let(pal::readable)?.let { accentGoal = it; applyAccent(it) }
        show(tab); ui.post(refresher)
    }
    override fun onPause() {
        super.onPause()
        PlaylistAnalyzer.listener = null
        ui.removeCallbacks(refresher)
        stopPreviewLoop()
        endLivePreview()
    }

    private val refresher = object : Runnable {
        override fun run() { refreshStatus(); followCover(); refreshPreview(); ui.postDelayed(this, 1500) }
    }

    // ------------------------------------------------------------ navegación

    /** Pantalla a la que se vuelve desde [i], o null si es una de las cuatro pestañas. */
    private fun parentOf(i: Int): Int? = when (i) { 3, 4 -> 0; 5 -> 4; 11 -> 2; 8, 9, 10 -> 6; else -> null }

    private fun show(target: Int) {
        val i = if (target == 1) 0 else target      // la antigua pestaña «Isla» es ahora la primera
        endLivePreview()
        PlaylistAnalyzer.listener = null
        lyricsUi = null
        stopPreviewLoop()
        val same = tab == i && content.childCount > 0
        val keepScroll = if (same) (content.getChildAt(0) as? ScrollView)?.scrollY ?: 0 else 0
        val deeper = parentOf(i) == tab
        tab = i
        var root = i
        while (parentOf(root) != null) root = parentOf(root)!!
        bar.select(NAV_TABS.indexOf(root), animate = animatePreview)
        content.removeAllViews()
        statusText = null; heroTitle = null; scroller = null
        tints.clear()
        val v = when (i) {
            2 -> lyricsTab(); 3 -> appsTab(); 4 -> modesTab(); 5 -> gamesScreen(); 6 -> alertsTab(); 7 -> weatherTab()
            8 -> pausaScreen(); 9 -> dailyScreen(); 10 -> notifAppsScreen(); 11 -> scenesScreen(); else -> homeTab()
        }
        content.addView(v, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (same) { if (keepScroll > 0) v.post { v.scrollTo(0, keepScroll) } }
        else if (animatePreview && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            // entra desde abajo al cambiar de pestaña y desde la derecha al entrar en un apartado
            v.alpha = 0f
            if (deeper) v.translationX = dp(28f) else v.translationY = dp(14f)
            v.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(260)
                .setInterpolator(android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f)).start()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val p = parentOf(tab)
        @Suppress("DEPRECATION")
        when { p != null -> show(p); tab != 0 -> show(0); else -> super.onBackPressed() }
    }

    /** Pide el color de la portada y, si ha cambiado, tiñe la app poco a poco. */
    private fun followCover() {
        val goal = MediaListenerService.coverAccent()?.let(pal::readable) ?: pal.accent
        if (goal == accentGoal) return
        accentGoal = goal
        accentAnim?.cancel()
        if (!animatePreview || !android.animation.ValueAnimator.areAnimatorsEnabled()) { applyAccent(goal); return }
        accentAnim = android.animation.ValueAnimator.ofArgb(accent, goal).apply {
            duration = 700
            addUpdateListener { applyAccent(it.animatedValue as Int) }
            start()
        }
    }

    private fun applyAccent(c: Int) { accent = c; bar.accent = c; for (t in tints) t(c) }
    private fun tinted(f: (Int) -> Unit) { tints.add(f); f(accent) }

    // ------------------------------------------------------------ isla

    private fun notifGranted(): Boolean =
        getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, MediaListenerService::class.java))

    private fun homeTab(): View {
        val col = column()
        col.addView(previewCard(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(22), dpi(4), dpi(22), dpi(10)) }
        val txt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heroTitle = text("", 30f, pal.ink, false).apply { typeface = Type.bold(this@MainActivity) }
        statusText = text("", 14f, dimCol, false).apply { setPadding(0, dpi(2), 0, 0) }
        txt.addView(heroTitle); txt.addView(statusText)
        head.addView(txt, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(12) })
        head.addView(switch(Prefs.enabled(this)) { Prefs.setEnabled(this, it); refreshStatus() }.apply { contentDescription = "Isla activa" })
        col.addView(head)

        // los permisos van arriba solo mientras falte alguno
        val perms = listOf(
            Perm("Acceso a notificaciones", "Para leer la canción de Spotify", notifGranted()) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            Perm("Mostrar sobre otras apps", "Para dibujar la isla", Settings.canDrawOverlays(this)) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) },
            Perm("Acceso de uso", "Para saber qué app está abierta", ModeDetector.hasUsageAccess(this)) { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
        )
        if (perms.any { !it.ok }) {
            col.addView(section("Faltan permisos"))
            for (p in perms.filter { !it.ok }) col.addView(permRow(p))
            if (!notifGranted()) {
                col.addView(note("Si Android dice «Ajuste restringido», abre la información de la app, toca el menú ⋮ de arriba a la derecha, elige «Permitir ajustes restringidos» y vuelve a intentarlo."))
                col.addView(button("Abrir información de la app", false) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }, padLp())
            }
        }

        col.addView(section("Tamaño y posición"))
        fun live(set: (Int) -> Unit): (Int) -> Unit = { set(it); relayoutPreview(); livePreview() }
        col.addView(slider("Ancho", 70, 150, Prefs.widthPct(this), { "$it %" }, live { Prefs.setWidthPct(this, it) }))
        col.addView(slider("Alto", 80, 140, Prefs.heightPct(this), { "$it %" }, live { Prefs.setHeightPct(this, it) }))
        col.addView(slider("Vertical", -20, 80, Prefs.offsetDp(this), { "${if (it > 0) "+" else ""}$it dp" }, live { Prefs.setOffsetDp(this, it) }))
        col.addView(slider("Horizontal", -120, 120, Prefs.offsetXDp(this), { "${if (it > 0) "+" else ""}$it dp" }, live { Prefs.setOffsetXDp(this, it) }))
        col.addView(note("Mientras mueves un control, la isla aparece también sobre tu cámara."))
        col.addView(button("Restablecer tamaño y posición", false) { Prefs.resetGeometry(this); show(0) }, padLp())

        col.addView(section("Aspecto"))
        col.addView(themePicker())
        col.addView(row(0, "Color según la portada", "La isla y esta app toman el color de la canción",
            switch(Prefs.artColor(this)) { Prefs.setArtColor(this, it); relayoutPreview(); followCover() }))
        col.addView(row(0, "Notificación fija", "Tócala en la cortina para sacar la isla. Sin música enseña la hora",
            switch(Prefs.persistentNotif(this)) { Prefs.setPersistentNotif(this, it); if (it) askNotifPermission(); Persistent.update(this) }))

        col.addView(section("Cuándo se muestra"))
        val n = Prefs.excluded(this).size
        col.addView(link(R.drawable.g_excluidas, "Apps excluidas", when (n) { 0 -> "Ninguna oculta la isla"; 1 -> "1 app oculta la isla"; else -> "$n apps ocultan la isla" }, 3))
        col.addView(link(R.drawable.g_modos, "Modos del teléfono", "Se muestra en ${Mode.entries.count { Prefs.showInMode(this, it) }} de ${Mode.entries.size} modos", 4))

        if (perms.all { it.ok }) {
            col.addView(section("Permisos"))
            for (p in perms) col.addView(permRow(p))
        }
        refreshStatus()
        startPreviewLoop()
        return scroll(col)
    }

    private fun buildBar() {
        root.setBackgroundColor(pal.bg)
        bar = GlassBar(this, pal, content, listOf(
            R.drawable.g_isla to "Isla", R.drawable.g_avisos to "Avisos", R.drawable.g_tiempo to "Tiempo", R.drawable.g_musica to "Música",
        )) { show(NAV_TABS[it]) }
        bar.accent = accent
        root.addView(bar, 1, barLp)
    }

    // ------------------------------------------------------------ temas

    /** Los temas como círculos con su fondo y su color; el elegido lleva un borde. */
    private fun themePicker(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(22), dpi(10), dpi(22), dpi(6)) }
        box.addView(text("Tema", 16.5f, pal.ink, true))
        box.addView(text("Fondo y color de esta app. Con música, el color sale de la portada", 14f, dimCol, false).apply { setPadding(0, dpi(2), 0, dpi(12)) })
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (p in Palette.ALL) {
            val on = p === pal
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; isFocusable = true
                setPadding(0, dpi(4), 0, dpi(6)); foreground = ripple(14f)
                contentDescription = "Tema ${p.label}"; isSelected = on
                setOnClickListener { chooseTheme(p) }
            }
            cell.addView(ThemeDot(this, p, pal, on), LinearLayout.LayoutParams(dpi(46), dpi(46)))
            cell.addView(text(p.label, 12.5f, if (on) pal.ink else dimCol, on).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dpi(6), 0, 0) })
            r.addView(cell, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        // los círculos llegan a los márgenes de la pantalla aunque cada celda sea más ancha
        box.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { leftMargin = -dpi(8); rightMargin = -dpi(8) })
        return box
    }

    /** Cambia de tema con un fundido: una foto de la pantalla anterior se desvanece sobre la nueva. */
    private fun chooseTheme(p: Palette) {
        if (p === pal || themeBusy) return
        Prefs.setTheme(this, p.id)
        if (!animatePreview || !android.animation.ValueAnimator.areAnimatorsEnabled() || root.width == 0) { applyTheme(p); return }
        themeBusy = true
        val shot = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
        val at = IntArray(2).also { root.getLocationInWindow(it) }
        val area = android.graphics.Rect(at[0], at[1], at[0] + root.width, at[1] + root.height)
        val done = { ok: Boolean ->
            themeBusy = false
            if (!isDestroyed) {
                val veil = if (ok) ImageView(this).apply { setImageBitmap(shot); scaleType = ImageView.ScaleType.FIT_XY } else null
                if (veil != null) root.addView(veil, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                applyTheme(p)
                veil?.animate()?.alpha(0f)?.setDuration(320)?.setInterpolator(android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f))
                    ?.withEndAction { root.removeView(veil) }?.start()
            }
        }
        runCatching { android.view.PixelCopy.request(window, area, shot, { done(it == android.view.PixelCopy.SUCCESS) }, ui) }.onFailure { done(false) }
    }

    private var themeBusy = false

    private fun applyTheme(p: Palette) {
        pal = p
        setTheme(p.style)      // cursor y ventanas emergentes
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(p.bg))
        accentAnim?.cancel()
        accent = MediaListenerService.coverAccent()?.let(p::readable) ?: p.accent; accentGoal = accent
        val visible = bar.visibility
        root.removeView(bar)
        buildBar(); bar.visibility = visible
        syncSystemBars()
        show(tab)
    }

    /** Hora y batería en oscuro sobre el tema claro, y la ventana de arranque con el mismo fondo. */
    private fun syncSystemBars() {
        val both = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (pal.light) both else 0, both)
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setSplashScreenTheme(pal.style)
    }

    private fun refreshStatus() {
        val st = statusText ?: return
        val enabled = Prefs.enabled(this)
        val missing = !notifGranted() || !Settings.canDrawOverlays(this)
        heroTitle?.text = when {
            !enabled -> "Isla apagada"
            missing -> "Isla sin permisos"
            else -> "Isla activa"
        }
        st.text = when {
            !enabled -> "Enciéndela con el interruptor"
            missing -> "Concede los permisos de abajo para verla"
            else -> MediaListenerService.status()?.let { "Oculta: ${it.replaceFirstChar { c -> c.lowercase() }}" }
                ?: if (MediaListenerService.instance == null) "Esperando a que Android la arranque" else "Se muestra con Spotify"
        }
    }

    private class Perm(val title: String, val sub: String, val ok: Boolean, val open: () -> Unit)

    private fun permRow(p: Perm): View {
        val end = if (p.ok) text("Concedido", 14f, dimCol, false) else pill("Conceder")
        return row(0, p.title, p.sub, end).apply { setOnClickListener { p.open() } }
    }

    private fun slider(label: String, min: Int, max: Int, value: Int, fmt: (Int) -> String, set: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(22), dpi(10), dpi(22), dpi(2)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val v = text(fmt(value), 15f, dimCol, false).apply { fontFeatureSettings = "tnum" }
        top.addView(text(label, 16f, pal.ink, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        top.addView(v)
        box.addView(top)
        val sb = SeekBar(this).apply {
            this.max = max - min; progress = value - min; contentDescription = label
            setPadding(dpi(10), 0, dpi(10), 0); splitTrack = false
            thumb = GradientDrawable().apply { shape = GradientDrawable.OVAL; setSize(dpi(22), dpi(22)); setColor(pal.ink) }
            thumbOffset = dpi(11)
            progressBackgroundTintList = ColorStateList.valueOf(pal.dim)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { v.text = fmt(p + min); if (u) set(p + min) }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        tinted { sb.progressTintList = ColorStateList.valueOf(it) }
        box.addView(sb, LinearLayout.LayoutParams(MATCH_PARENT, dpi(48)).apply { leftMargin = -dpi(4); rightMargin = -dpi(4) })
        return box
    }

    private var previewIsland: IslandView? = null
    private var previewLoop: android.view.Choreographer.FrameCallback? = null
    private val previewT0 = android.os.SystemClock.elapsedRealtime()
    private val demoLyrics = IslandController.DEMO_LYRICS

    private fun demoArt(): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 64f, 64f, Palette.mix(pal.accent, pal.hero, 0.8f), pal.hero, android.graphics.Shader.TileMode.CLAMP)
        }
        android.graphics.Canvas(b).drawRect(0f, 0f, 64f, 64f, p)
        return b
    }

    private var relayoutPreview: () -> Unit = {}
    private var refreshPreview: () -> Unit = {}
    private var previewSong: String? = null

    /** La isla real aparece sobre la cámara mientras ajustas y se va al rato de soltar. */
    private var live = false
    private val liveOff = Runnable { endLivePreview() }
    private fun livePreview() {
        if (!live) { live = true; MediaListenerService.setPreview(true) }
        ui.removeCallbacks(liveOff); ui.postDelayed(liveOff, 4000)
    }
    private fun endLivePreview() {
        ui.removeCallbacks(liveOff)
        if (live) { live = false; MediaListenerService.setPreview(false) }
    }

    /** Parte de arriba de un móvil con la cámara y la isla a tamaño real. */
    private fun previewCard(): View {
        var scheme = ArtColors.DEFAULT
        val card = FrameLayout(this).apply { minimumHeight = dpi(176); setPadding(0, dpi(18), 0, dpi(24)) }
        // el fondo se funde con el de la app: la isla se ve recortada sobre el color de la canción
        tinted {
            val top = pal.heroFor(it)
            card.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, Palette.mix(top, pal.bg, 0.45f), pal.bg))
        }
        val cam = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF050505.toInt()); setStroke(dpi(2), 0xFF2A2725.toInt()) } }
        card.addView(cam, FrameLayout.LayoutParams(dpi(11), dpi(11), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dpi(14) })
        val isl = IslandView(this, object : IslandActions {
            override fun prev() {}
            override fun next() {}
            override fun playPause() {}
            override fun seekTo(ms: Long) {}
            override fun onExpandedChanged(expanded: Boolean) {}
        })
        previewIsland = isl
        card.addView(isl, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        relayoutPreview = {
            val sw = Prefs.widthPct(this) / 100f; val sh = Prefs.heightPct(this) / 100f
            isl.applyScale(sw, sh)
            isl.setScheme(if (Prefs.artColor(this)) scheme else ArtColors.DEFAULT)
            val h = (dp(34f) * sh).toInt()
            val lp = isl.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = (dpi(14) + dpi(11) / 2 - h / 2 + dpi(Prefs.offsetDp(this))).coerceAtLeast(0)
            isl.layoutParams = lp
            isl.translationX = dp(Prefs.offsetXDp(this).toFloat())
        }
        previewSong = null
        refreshPreview = {
            val song = MediaListenerService.song()
            if (previewSong == null || song?.first != previewSong) {
                previewSong = song?.first ?: ""
                val art = song?.third ?: demoArt()
                val small = android.graphics.Bitmap.createScaledBitmap(art.copy(android.graphics.Bitmap.Config.ARGB_8888, false), 32, 32, true)
                scheme = ArtColors.fromPixels(IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) })
                isl.render(if (song == null) IslandState("Vista previa", "dinamic island", art, true, 0, IslandController.DEMO_LEN, demoLyrics)
                    else IslandState(song.first, song.second, art, true, 0, IslandController.DEMO_LEN, null))
                relayoutPreview()
            }
        }
        refreshPreview()
        card.addView(text("Toca la isla para abrirla", 14f, pal.ink, false), FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        return card
    }


    private fun startPreviewLoop() {
        if (!animatePreview) return
        val cb = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(t: Long) {
                previewIsland?.tick((android.os.SystemClock.elapsedRealtime() - previewT0) % IslandController.DEMO_LEN)
                if (previewLoop === this) android.view.Choreographer.getInstance().postFrameCallback(this)
            }
        }
        previewLoop = cb
        android.view.Choreographer.getInstance().postFrameCallback(cb)
    }

    private fun stopPreviewLoop() {
        previewLoop?.let { android.view.Choreographer.getInstance().removeFrameCallback(it) }
        previewLoop = null
        previewIsland = null
        refreshPreview = {}; relayoutPreview = {}
    }

    // ------------------------------------------------------------ letras de playlists

    private var pendingLink: String? = null
    private var lyricsUi: LyricsUi? = null

    private class LyricsUi(
        val box: LinearLayout,
        val title: TextView,
        val sub: TextView,
        val bar: ProgressBar,
        val stats: List<TextView>,
        val note: TextView,
        val list: LinearLayout,
    ) {
        var builtFor: PlaylistAnalyzer.Job? = null
        var builtRows = 0
        val chips = ArrayList<TextView>()
    }

    private fun button(label: String, primary: Boolean, click: () -> Unit) = text(label, 16f, if (primary) pal.onAccent else pal.ink, true).apply {
        gravity = Gravity.CENTER; minHeight = dpi(50); isFocusable = true
        setPadding(dpi(20), dpi(12), dpi(20), dpi(12))
        val shape = GradientDrawable().apply { cornerRadius = dp(16f); setColor(surface) }
        background = shape; foreground = ripple(16f)
        if (primary) tinted { shape.setColor(it) }
        setOnClickListener { click() }
    }

    /** Etiqueta con forma de botón al final de una fila. */
    private fun pill(label: String) = text(label, 15f, pal.ink, true).apply {
        setPadding(dpi(14), dpi(8), dpi(14), dpi(8))
        background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(surface) }
    }

    private fun field(h: String) = EditText(this).apply {
        hint = h; contentDescription = h; setHintTextColor(dimCol); setTextColor(pal.ink)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); isSingleLine = true; typeface = Type.regular(this@MainActivity)
        minHeight = dpi(50)
        background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(surface); setStroke(dpi(1), pal.line) }
        setPadding(dpi(16), dpi(12), dpi(16), dpi(12))
    }

    private fun lyricsTab(): View {
        val col = column()
        col.addView(header("Música", "La isla sigue la canción de Spotify y su letra, línea a línea."))

        col.addView(row(0, "Letras sincronizadas", "Las busca en lrclib.net y las guarda en el móvil. Tienes ${LyricsStore.count(this)} guardadas",
            switch(Prefs.lyrics(this)) { Prefs.setLyrics(this, it) }))
        col.addView(row(0, "Letra animada", "Al abrir la isla, cada frase entra sobre un fondo con los colores de la portada",
            switch(Prefs.lyricStage(this)) { Prefs.setLyricStage(this, it) }))
        col.addView(link(0, "Probar las formas", "Mira las ${Scene.lyric.size} maneras en que puede salir la letra", 11))

        // ---- analizar
        col.addView(section("Letras de una playlist"))
        val ana = card()
        val pad = dpi(22)
        val input = field("Enlace de la playlist").apply {
            setText(pendingLink ?: PlaylistAnalyzer.job?.link ?: "")
        }
        ana.addView(input, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, dpi(6), pad, dpi(10)) })
        ana.addView(button("Ver qué canciones tienen letra", true) {
            val l = input.text.toString().trim()
            if (l.isBlank()) Toast.makeText(this, "Pega primero un enlace", Toast.LENGTH_SHORT).show()
            else { PlaylistAnalyzer.start(this, l); updateResults() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(8)) })
        ana.addView(text("También puedes abrir la playlist en Spotify, tocar Compartir y elegir dinamic island.", 14f, dimCol, false).apply {
            setPadding(pad, dpi(4), pad, dpi(4))
        })
        col.addView(ana, cardLp())

        // ---- resultados
        val box = card().apply { setPadding(pad, dpi(16), pad, 0); visibility = View.GONE }
        val title = text("", 20f, pal.ink, true)
        val sub = text("", 14f, dimCol, false)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressBackgroundTintList = ColorStateList.valueOf(pal.dim)
        }
        tinted { bar.progressTintList = ColorStateList.valueOf(it) }
        box.addView(title); box.addView(sub)
        box.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(8) })
        val statsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val stats = listOf(green to "Sincronizada", yellow to "Sin tiempos", red to "Sin letra").mapIndexed { i, (c, label) ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            val num = text("0", 34f, c, true)
            tile.addView(num)
            tile.addView(text(label, 14f, dimCol, false))
            statsRow.addView(tile, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dpi(8) })
            num
        }
        box.addView(statsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(14) })
        val note = text("", 14f, yellow, false).apply { setPadding(0, dpi(12), 0, 0) }
        box.addView(note)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(10) })
        col.addView(box, cardLp())
        lyricsUi = LyricsUi(box, title, sub, bar, stats, note, list)

        // ---- cuenta de Spotify
        col.addView(section("Cuenta de Spotify"))
        col.addView(accountCard(), cardLp())
        if (Spotify.isConnected(this)) {
            col.addView(section("Tus playlists"))
            col.addView(myPlaylistsCard(), cardLp())
        }

        PlaylistAnalyzer.listener = { updateResults() }
        updateResults()
        pendingLink = null
        return scroll(col)
    }

    /** Probador: cada forma de la letra animada, suelta o todas seguidas, con los colores de lo que suena. */
    private fun scenesScreen(): View {
        val col = column()
        backTo(col, 2)
        col.addView(header("Formas de la letra", "Toca una para verla. En una canción se van turnando solas."))
        val all = Scene.lyric
        val demo = LrcParser.parse(SCENE_DEMO)
        val stage = LyricStage(this)
        val art = MediaListenerService.song()?.third ?: demoArt()
        val small = android.graphics.Bitmap.createScaledBitmap(art.copy(android.graphics.Bitmap.Config.ARGB_8888, false), 32, 32, true)
        stage.setArt(art)
        stage.setColors(ArtColors.fromPixels(IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }))
        col.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, dpi(190)).apply { setMargins(dpi(22), dpi(4), dpi(22), 0) })
        val name = text("", 20f, pal.ink, true).apply { setPadding(dpi(22), dpi(14), dpi(22), dpi(6)) }
        col.addView(name)

        val chips = ArrayList<Pair<TextView, GradientDrawable>>()
        var at = 0
        var chain = false
        var t0 = 0L
        var playAll: TextView? = null
        fun paint() {
            name.text = "${all[at].label} · ${at + 1} de ${all.size}"
            for ((k, ch) in chips.withIndex()) {
                val on = k == at
                ch.second.setColor(if (on) accent else surface); ch.first.setTextColor(if (on) pal.onAccent else pal.ink); ch.first.isSelected = on
            }
            playAll?.text = if (chain) "Parar" else "Verlas todas seguidas"
        }
        fun pick(k: Int) { at = k; t0 = android.os.SystemClock.uptimeMillis(); stage.setDemo(demo, SCENE_LEN, all[k]); paint() }

        val both = button("", true) { chain = !chain; if (chain) pick(0) else paint() }
        playAll = both
        col.addView(both, padLp())
        for (r in all.indices step 3) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in r until r + 3) {
                val lp = LinearLayout.LayoutParams(0, dpi(48), 1f).apply { if (k > r) leftMargin = dpi(8) }
                if (k !in all.indices) { line.addView(View(this), lp); continue }
                val shape = GradientDrawable().apply { cornerRadius = dp(14f) }
                val ch = text(all[k].label, 14f, pal.ink, true).apply {
                    gravity = Gravity.CENTER; isFocusable = true; maxLines = 1; background = shape; foreground = ripple(14f)
                    setOnClickListener { chain = false; pick(k) }
                }
                chips.add(ch to shape)
                line.addView(ch, lp)
            }
            col.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dpi(22), dpi(8), dpi(22), 0) })
        }
        tinted { paint() }
        pick(0)

        val frame = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(t: Long) {
                if (!stage.isAttachedToWindow || previewLoop !== this) return
                val p = android.os.SystemClock.uptimeMillis() - t0
                if (p < SCENE_LEN) stage.step(p) else pick(if (chain) (at + 1) % all.size else at)
                android.view.Choreographer.getInstance().postFrameCallback(this)
            }
        }
        // mismo bucle que la vista previa: se para al salir de la pantalla o de la app
        if (animatePreview) { previewLoop = frame; ui.post { if (previewLoop === frame) android.view.Choreographer.getInstance().postFrameCallback(frame) } }
        else stage.step(1700)
        return scroll(col)
    }

    private fun accountCard(): View {
        val c = card()
        val pad = dpi(22)
        fun para(s: String, color: Int = pal.ink, size: Float = 15f) =
            text(s, size, color, false).apply { setPadding(pad, dpi(6), pad, dpi(6)); setLineSpacing(0f, 1.15f) }
        when {
            Spotify.clientId(this).isBlank() -> {
                c.addView(para("Con tu cuenta, la app lee tus playlists (y las colaborativas) por la API oficial de Spotify. Las playlists de otras personas se leen por la página pública.", dimCol, 14f).apply { setPadding(pad, dpi(4), pad, dpi(6)) })
                c.addView(para("1. Abre developer.spotify.com/dashboard en el navegador e inicia sesión con tu cuenta de Spotify Premium.\n" +
                    "2. Pulsa «Create app». Pon cualquier nombre y descripción.\n" +
                    "3. En «Redirect URIs» añade exactamente:\n    ${Spotify.REDIRECT}\n" +
                    "4. En «Which API/SDKs are you planning to use?» marca «Web API», acepta y guarda.\n" +
                    "5. Copia el «Client ID» de tu app y pégalo aquí abajo."))
                c.addView(button("Copiar Redirect URI", false) {
                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Redirect URI", Spotify.REDIRECT))
                    Toast.makeText(this, "Copiada", Toast.LENGTH_SHORT).show()
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, dpi(6), pad, dpi(6)) })
                c.addView(button("Abrir el panel de Spotify", false) {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developer.spotify.com/dashboard")))
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(10)) })
                val id = field("Client ID")
                c.addView(id, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(10)) })
                c.addView(button("Guardar Client ID", true) {
                    val v = id.text.toString().trim()
                    if (!Regex("[0-9a-fA-F]{32}").matches(v)) Toast.makeText(this, "El Client ID tiene 32 caracteres (letras y números)", Toast.LENGTH_LONG).show()
                    else { Spotify.setClientId(this, v); show(2) }
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, pad) })
            }
            !Spotify.isConnected(this) -> {
                c.addView(para("Client ID guardado. Ahora conecta tu cuenta: se abrirá Spotify en el navegador para que des permiso.").apply { setPadding(pad, dpi(4), pad, dpi(10)) })
                c.addView(button("Conectar con Spotify", true) {
                    Spotify.login(this) { err ->
                        if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                        else Toast.makeText(this, "Cuenta conectada", Toast.LENGTH_SHORT).show()
                        if (tab == 2) show(2)
                    }
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(8)) })
                c.addView(button("Cambiar Client ID", false) { Spotify.setClientId(this, ""); show(2) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, 0) })
            }
            else -> {
                c.addView(row(0, "Conectado", Spotify.userName(this) ?: "Cuenta de Spotify",
                    pill("Desconectar").apply {
                        setOnClickListener { Spotify.disconnect(this@MainActivity); show(2) }
                    }))
            }
        }
        return c
    }

    private fun myPlaylistsCard(): View {
        val c = card()
        val loading = note("Cargando tus playlists…")
        c.addView(loading)
        Thread {
            val res = runCatching { Spotify.myPlaylists(this) }
            runOnUiThread {
                c.removeAllViews()
                res.onSuccess { list ->
                    if (list.isEmpty()) c.addView(note("Esta cuenta no tiene playlists propias. Pega arriba el enlace de cualquier otra."))
                    for (p in list) c.addView(row(0, p.name, "${p.total} canciones", chev()).apply {
                        setOnClickListener { PlaylistAnalyzer.start(this@MainActivity, "spotify:playlist:${p.id}"); updateResults() }
                    })
                }.onFailure { e ->
                    c.addView(note("No se pudieron leer tus playlists: ${e.message ?: "error desconocido"}. Vuelve a abrir esta pestaña para reintentarlo.").apply { setTextColor(red) })
                }
            }
        }.start()
        return c
    }

    private fun updateResults() {
        val ui = lyricsUi ?: return
        val j = PlaylistAnalyzer.job
        if (j == null) { ui.box.visibility = View.GONE; return }
        ui.box.visibility = View.VISIBLE
        if (j.error != null) {
            ui.title.text = "No se pudo analizar"
            ui.sub.text = j.error
            ui.bar.visibility = View.GONE
            (ui.stats[0].parent.parent as View).visibility = View.GONE
            ui.note.visibility = View.GONE
            ui.list.removeAllViews()
            return
        }
        (ui.stats[0].parent.parent as View).visibility = View.VISIBLE
        val total = j.rows.size
        val done = j.checked.get()
        ui.title.text = j.name.ifBlank { "Leyendo la playlist…" }
        val synced = j.count(LyricsKind.SYNCED)
        ui.sub.text = when {
            total == 0 -> "Leyendo canciones…"
            !j.finished -> "Buscando letras… $done de $total"
            else -> "$synced de $total canciones tienen letra sincronizada (${if (total > 0) synced * 100 / total else 0} %)"
        } + when (j.source) {
            PlaylistAnalyzer.Source.API -> ". Leído con la API oficial"
            PlaylistAnalyzer.Source.EMBED -> ". Leído de la página pública"
            null -> ""
        }
        ui.bar.visibility = if (j.finished) View.GONE else View.VISIBLE
        ui.bar.isIndeterminate = total == 0
        ui.bar.max = total.coerceAtLeast(1); ui.bar.progress = done
        ui.stats[0].text = synced.toString()
        ui.stats[1].text = j.count(LyricsKind.PLAIN).toString()
        ui.stats[2].text = (j.count(LyricsKind.NONE) + j.count(LyricsKind.ERROR)).toString()
        ui.note.text = j.note ?: ""
        ui.note.visibility = if (j.note == null) View.GONE else View.VISIBLE

        if (ui.builtFor !== j || ui.builtRows != total) {
            ui.builtFor = j; ui.builtRows = total
            ui.list.removeAllViews(); ui.chips.clear()
            for (r in j.rows) {
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(8), 0, dpi(8)) }
                val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                tx.addView(text(r.track.title, 16f, pal.ink, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                tx.addView(text(r.track.artists, 14f, dimCol, false).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                line.addView(tx, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(8) })
                val chip = text("…", 14f, dimCol, false)
                line.addView(chip)
                ui.list.addView(line)
                ui.chips.add(chip)
            }
        }
        j.rows.forEachIndexed { i, r ->
            val chip = ui.chips.getOrNull(i) ?: return@forEachIndexed
            val (label, fg) = when (r.kind) {
                LyricsKind.SYNCED -> ("Sincronizada" to green)
                LyricsKind.PLAIN -> ("Sin tiempos" to yellow)
                LyricsKind.NONE -> ("Sin letra" to red)
                LyricsKind.ERROR -> ("Error" to red)
                null -> ("…" to dimCol)
            }
            if (chip.text != label) {
                chip.text = label; chip.setTextColor(fg)
            }
        }
    }

    // ------------------------------------------------------------ avisos

    private data class AppItem(val label: String, val pkg: String, val icon: Drawable?)

    private fun appsTab(): View = appListScreen(
        "Apps excluidas", "Mientras una de estas apps esté abierta, la isla se oculta.", back = 0,
        isOn = { it in Prefs.excluded(this) }, setOn = { p, on -> Prefs.setExcluded(this, p, on) }, extra = { null },
    )

    private fun needPermissions() = Toast.makeText(this, "Antes concede los permisos en la pestaña Isla", Toast.LENGTH_LONG).show()

    private fun alertsTab(): View {
        val col = column()
        col.addView(header("Avisos", "La isla se convierte en la notificación unos segundos y vuelve a la música."))

        col.addView(row(0, "Notificaciones en la isla", null, switch(Prefs.notifEnabled(this)) { Prefs.setNotifEnabled(this, it) }))
        val apps = if (Prefs.notifAll(this)) "Todas" + Prefs.notifMuted(this).size.let { if (it > 0) " menos $it" else "" }
            else Prefs.notifApps(this).size.let { if (it == 0) "Ninguna elegida" else if (it == 1) "1 elegida" else "$it elegidas" }
        col.addView(row(0, "Apps que salen", apps, chev()).apply { setOnClickListener { show(10) } })
        col.addView(row(0, "Solo en la isla", "La quita de la barra de Android en cuanto sale aquí. No afecta a llamadas, alarmas ni avisos fijos",
            switch(Prefs.notifOnlyIsland(this)) { Prefs.setNotifOnlyIsland(this, it) }))
        col.addView(row(0, "Silencio con música", "Con «No molestar» y música sonando no salta ningún aviso, ni en la isla ni en Android. Quedan en la barra",
            switch(Prefs.quietMusic(this)) { Prefs.setQuietMusic(this, it); MediaListenerService.quietSync() }))
        col.addView(row(0, "Transición con bolita", "Con música, la isla se encoge a una bolita antes de enseñar el aviso",
            switch(Prefs.notifBall(this)) { Prefs.setNotifBall(this, it) }))
        col.addView(slider("Velocidad de la bolita", 40, 200, Prefs.ballSpeed(this), { v ->
            when { v < 80 -> "Lenta, $v %"; v > 130 -> "Rápida, $v %"; else -> "Normal, $v %" }
        }) { Prefs.setBallSpeed(this, it) })
        col.addView(button("Enviar un aviso de prueba", true) {
            val ok = Settings.canDrawOverlays(this) &&
                MediaListenerService.testNotification(android.graphics.BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher) ?: iconBitmap())
            if (!ok) needPermissions()
        }, padLp())

        col.addView(section("Cada día"))
        col.addView(row(R.drawable.g_tiempo, "Tiempo de la mañana", if (Daily.enabled(this, Daily.WX)) "Al desbloquear a partir de esta hora" else "Apagado. Se enciende en la pestaña Tiempo", timeChip(Prefs.wxAt(this))).apply {
            setOnClickListener { pickTime(Prefs.wxAt(this@MainActivity)) { setWxTime(it); show(6) } }
        })
        col.addView(row(R.drawable.g_libro, "Día de estudio", if (Daily.enabled(this, Daily.STUDY)) (if (Prefs.pausaNextDay(this)) "Pregunta por el día siguiente" else "Pregunta por ese mismo día") else "Apagado. Se enciende en Pausa", timeChip(Prefs.pausaAt(this))).apply {
            setOnClickListener { pickTime(Prefs.pausaAt(this@MainActivity)) { setStudyTime(it); show(6) } }
        })
        col.addView(link(R.drawable.g_reloj, "Orden, prueba y registro", "Cuál sale primero y qué ha pasado con cada uno", 9))
        col.addView(link(R.drawable.g_loomy, "Pausa", "Loomy y tu día de estudio. ${Pausa.status(this)}", 8))

        col.addView(section("FotMob"))
        col.addView(row(0, "Diseño propio de FotMob", "Goles con escudos y marcador, rojas, penaltis fallados, inicio y descanso",
            switch(Prefs.fotStyle(this)) { Prefs.setFotStyle(this, it) }))
        col.addView(note("Toca una jugada para verla en la isla:"))
        val tests = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(22), dpi(4), dpi(22), dpi(8)) }
        for ((label, kind) in listOf("Gol" to FotKind.GOAL, "Roja" to FotKind.RED_CARD, "Penalti" to FotKind.PENALTY_MISSED,
            "Descanso" to FotKind.HALF_TIME, "Inicio" to FotKind.KICK_OFF)) {
            tests.addView(pill(label).apply {
                gravity = Gravity.CENTER; minHeight = dpi(48); foreground = ripple(12f)
                setOnClickListener {
                    val ok = Settings.canDrawOverlays(this@MainActivity) && MediaListenerService.testFotmob(this@MainActivity, kind)
                    if (!ok) needPermissions()
                }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dpi(8) })
        }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tests) })
        col.addView(row(0, "Últimas notificaciones de FotMob", "Tal como llegan. Si una sale mal, cópialas y mándamelas", chev()).apply { setOnClickListener { showFotLog() } })

        col.addView(section("Qué se queda en Android"))
        col.addView(note("Los avisos que llegan con la pantalla apagada o con la isla oculta por un modo no salen aquí. Desliza la isla a un lado para quitarla: vuelve cuando abras esta app."))
        return scroll(col)
    }

    private fun setWxTime(min: Int) {
        Prefs.setWxAt(this, min); Prefs.sp(this).edit().remove("wx_job_at").apply()
        Morning.schedulePrefetch(this); MediaListenerService.rescheduleDaily()
    }

    private fun setStudyTime(min: Int) { Prefs.setPausaAt(this, min); Prefs.setPausaSnooze(this, 0L); MediaListenerService.rescheduleDaily() }

    private fun notifAppsScreen(): View {
        val all = Prefs.notifAll(this)
        val top = row(0, "Todas las apps", if (all) "Abajo, las que no quieres ver" else "Abajo, las que quieres ver",
            switch(all) { Prefs.setNotifAll(this, it); ui.post { show(10) } })
        return if (all) appListScreen(
            "Apps que salen", "Salen todas menos las que enciendas en esta lista.", back = 6,
            isOn = { it in Prefs.notifMuted(this) }, setOn = { p, on -> Prefs.setNotifMuted(this, p, on) }, extra = { null }, top = top,
        ) else appListScreen(
            "Apps que salen", "Solo salen las que enciendas. Los avisos fijos, como el marcador en directo, no.", back = 6,
            isOn = { it in Prefs.notifApps(this) }, setOn = { p, on -> Prefs.setNotifApp(this, p, on) }, extra = { null }, top = top,
        )
    }

    private fun showFotLog() {
        val arr = runCatching { org.json.JSONArray(Prefs.fotLog(this)) }.getOrDefault(org.json.JSONArray())
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ev = FotmobParser.parse(o.optString("t"), o.optString("x") + "\n" + o.optString("e")) { _, _ -> null }
            sb.append(fmt.format(java.util.Date(o.optLong("at")))).append(" · ").append(ev?.kind?.name ?: "sin reconocer").append('\n')
            sb.append("Título: ").append(o.optString("t")).append('\n')
            sb.append("Texto: ").append(o.optString("x")).append('\n')
            if (o.optString("e").isNotBlank()) sb.append("Extra: ").append(o.optString("e")).append('\n')
            sb.append('\n')
        }
        val body = sb.toString().ifBlank { "Todavía no ha llegado ninguna notificación de FotMob." }
        val tv = text(body, 12.5f, pal.ink, false).apply { setPadding(dpi(20), dpi(12), dpi(20), dpi(12)); setTextIsSelectable(true) }
        android.app.AlertDialog.Builder(this)
            .setTitle("Notificaciones de FotMob")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Copiar") { _, _ ->
                val cm = getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("FotMob", body))
                Toast.makeText(this, "Copiado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ------------------------------------------------------------ tiempo

    private var wxForecast: Forecast? = null
    private var wxTriedAt = 0L
    private var wxLoading = false
    private var wxError: String? = null
    private var wxResults: List<Place>? = null
    private var wxSearching = false
    private var mrResults: List<MrLoc>? = null
    private var mrBusy = false
    private var mrMsg: String? = null

    private fun weatherTab(): View {
        val col = column()
        val place = Prefs.wxPlace(this)
        col.addView(header("Tiempo", place?.let { listOf(it.name, it.detail).filter { s -> s.isNotBlank() }.joinToString(", ") } ?: "Elige tu ciudad o tu barrio"))

        // buscador
        val box = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val search = field("Ciudad o barrio").apply {
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        fun doSearch() {
            val q = search.text.toString().trim()
            if (q.length < 2 || wxSearching) return
            wxSearching = true; wxResults = null; wxError = null
            (getSystemService(android.view.inputmethod.InputMethodManager::class.java)).hideSoftInputFromWindow(search.windowToken, 0)
            show(7)
            Thread {
                val r = runCatching { Weather.search(q) }
                ui.post {
                    wxSearching = false
                    wxResults = r.getOrNull() ?: emptyList()
                    if (r.isFailure) wxError = "No se pudo buscar. Revisa la conexión y vuelve a intentarlo."
                    if (tab == 7) show(7)
                }
            }.start()
        }
        search.setOnEditorActionListener { _, _, _ -> doSearch(); true }
        box.addView(search, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        box.addView(button("Buscar", false) { doSearch() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dpi(8) })
        col.addView(box, padLp())

        // resultados
        val results = wxResults
        if (wxSearching) col.addView(note("Buscando…"))
        if (results != null) {
            val c = card()
            if (results.isEmpty()) c.addView(note(wxError ?: "Ningún lugar se llama así. Prueba con el municipio."))
            for (p in results) {
                c.addView(row(R.drawable.g_lugar, p.name, p.detail.ifBlank { null }, chev()).apply {
                    setOnClickListener {
                        Prefs.setWxPlace(this@MainActivity, p)
                        Morning.schedulePrefetch(this@MainActivity)
                        wxResults = null; wxForecast = null; wxError = null
                        loadWeather(force = true)
                    }
                })
            }
            c.addView(button("Cancelar la búsqueda", false) { wxResults = null; show(7) }, padLp())
            col.addView(c, cardLp())
        }

        if (place != null) {
            val f = wxForecast ?: Weather.cached(this, place)?.also { wxForecast = it }
            if (f == null && !wxLoading && wxError == null) loadWeather(force = false)
            // la guardada es vieja: se enseña mientras llega la nueva, sin repetir el intento a cada momento
            else if (f != null && Weather.stale(this) && android.os.SystemClock.elapsedRealtime() - wxTriedAt > 60_000L) loadWeather(force = false, quiet = true)
            if (f != null) col.addView(forecastCard(f), cardLp())
            else col.addView(note(if (wxError != null && results == null) wxError!! else "Cargando la previsión…"))
            if (f != null && wxError != null) col.addView(note("Sin conexión. Esta es la última previsión guardada.").apply { setTextColor(yellow) })

            val acts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            acts.addView(button("Mostrar en la isla", true) {
                if (!Settings.canDrawOverlays(this) || MediaListenerService.instance == null) {
                    needPermissions()
                } else MediaListenerService.showWeather(this) { ok, why ->
                    if (!ok) Toast.makeText(this, "No se pudo mostrar: ${why ?: "motivo desconocido"}", Toast.LENGTH_LONG).show()
                }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(6) })
            acts.addView(button("Actualizar", false) { loadWeather(force = true) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(6) })
            col.addView(acts, padLp())
        } else if (results == null && !wxSearching) {
            col.addView(note("Busca tu ciudad o tu barrio y elige el resultado. Cada mañana, la primera vez que desbloquees el móvil a partir de las ${Daily.fmt(Prefs.wxAt(this))}, la isla te dirá qué tiempo va a hacer."))
        }

        col.addView(section("Lluvia de Meteored"))
        col.addView(meteoredCard(place), cardLp())

        col.addView(section("Resumen en la isla"))
        val s = card()
        s.addView(row(0, "Cada mañana", "Al desbloquear a partir de las ${Daily.fmt(Prefs.wxAt(this))}. La hora se cambia en Avisos",
            switch(Prefs.wxIsland(this)) { Prefs.setWxIsland(this, it); Morning.schedulePrefetch(this); Persistent.update(this) }))
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            s.addView(row(0, "Permitir en segundo plano", "Sin esto, el ahorro de batería puede dormir la app por la noche y el resumen no sale", pill("Permitir")).apply {
                setOnClickListener {
                    runCatching {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    }.onFailure { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            })
        }
        s.addView(row(0, "Al abrir la app", "Enseña el tiempo cada vez que entras en dinamic island",
            switch(Prefs.wxOnOpen(this)) { Prefs.setWxOnOpen(this, it) }))
        val log = Morning.entries(this).takeLast(6)
        if (log.isNotEmpty()) s.addView(note("Últimos resúmenes\n" + logText(log)))
        col.addView(s, cardLp())
        col.addView(note(if (Meteored.enabled(this)) "Lluvia de Meteored, temperatura de Open-Meteo y lugares de OpenStreetMap." else "Previsión de Open-Meteo y lugares de OpenStreetMap."))
        return scroll(col)
    }

    private fun meteoredCard(place: Place?): View {
        val c = card()
        val pad = dpi(22)
        fun para(s: String, color: Int = pal.ink, size: Float = 15f) =
            text(s, size, color, false).apply { setPadding(pad, dpi(6), pad, dpi(6)); setLineSpacing(0f, 1.15f) }
        fun lp(top: Int = 0, bottom: Int = dpi(10)) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, top, pad, bottom) }
        if (!Meteored.enabled(this)) {
            c.addView(para("La lluvia de hoy (a qué horas, probabilidad y litros) puede salir de Meteored, los de tiempo.com. Necesitas tu propia API key, que es gratis:", dimCol, 14f).apply { setPadding(pad, dpi(4), pad, dpi(6)) })
            c.addView(para("1. Abre dashboard.meteored.com y crea una cuenta.\n" +
                "2. Elige el plan «Free» de la API de previsión.\n" +
                "3. Copia tu API key y pégala aquí abajo.\n" +
                "La key se guarda solo en este móvil."))
            c.addView(button("Abrir Meteored", false) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://dashboard.meteored.com/")))
            }, lp(dpi(6)))
            val key = field("API key de Meteored").apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            c.addView(key, lp())
            mrMsg?.let { c.addView(para(it, red, 14f)) }
            c.addView(button(if (mrBusy) "Comprobando…" else "Guardar API key", true) {
                val v = key.text.toString().trim()
                if (mrBusy) return@button
                if (v.length < 8) { Toast.makeText(this, "Pega la API key completa", Toast.LENGTH_LONG).show(); return@button }
                mrBusy = true; mrMsg = null; show(7)
                Thread {
                    val r = runCatching { Meteored.search("Madrid", v) }
                    ui.post {
                        mrBusy = false
                        if (r.isSuccess) {
                            Meteored.setKey(this, v)
                            Toast.makeText(this, "Meteored conectado", Toast.LENGTH_SHORT).show()
                            wxForecast = null; loadWeather(force = true)
                        } else mrMsg = r.exceptionOrNull()?.message ?: "No se pudo comprobar la key"
                        if (tab == 7) show(7)
                    }
                }.start()
            }, lp(bottom = pad))
            return c
        }

        val loc = place?.let { Meteored.loc(this, it) }
        c.addView(row(R.drawable.g_paraguas, "Meteored conectado",
            when {
                place == null -> "Elige antes tu ciudad o barrio"
                loc != null -> "Lluvia de: ${loc.name}" + (loc.label.ifBlank { null }?.let { ", $it" } ?: "")
                else -> "Buscando tu localidad en Meteored…"
            }, null))
        (mrMsg ?: Weather.mrError)?.let { c.addView(para(it, yellow, 14f)) }

        val results = mrResults
        if (place != null && results == null) {
            c.addView(button("Cambiar la localidad de Meteored", false) {
                if (mrBusy) return@button
                mrBusy = true; mrMsg = null; show(7)
                Thread {
                    val r = runCatching { Meteored.search(place.name, Meteored.key(this)) }
                    ui.post {
                        mrBusy = false
                        mrResults = r.getOrNull() ?: emptyList()
                        if (r.isFailure) mrMsg = r.exceptionOrNull()?.message
                        if (tab == 7) show(7)
                    }
                }.start()
            }, lp(dpi(4)))
        }
        if (mrBusy) c.addView(para("Buscando…", dimCol, 14f))
        if (place != null && results != null) {
            val q = field("Localidad de Meteored").apply {
                setText(place.name)
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            }
            fun again() {
                val s = q.text.toString().trim()
                if (s.length < 2 || mrBusy) return
                mrBusy = true; show(7)
                Thread {
                    val r = runCatching { Meteored.search(s, Meteored.key(this)) }
                    ui.post {
                        mrBusy = false
                        mrResults = r.getOrNull() ?: emptyList()
                        mrMsg = r.exceptionOrNull()?.message
                        if (tab == 7) show(7)
                    }
                }.start()
            }
            q.setOnEditorActionListener { _, _, _ -> again(); true }
            c.addView(q, lp(dpi(6), dpi(4)))
            if (results.isEmpty()) c.addView(para("Meteored no tiene ninguna localidad con ese nombre.", dimCol, 14f))
            for (l in results.take(8)) {
                c.addView(row(if (l.hash == loc?.hash) R.drawable.g_ok else R.drawable.g_lugar, l.name, l.label.ifBlank { null }, chev()).apply {
                    setOnClickListener {
                        Meteored.setLoc(this@MainActivity, place, l)
                        mrResults = null; mrMsg = null; wxForecast = null
                        loadWeather(force = true)
                    }
                })
            }
            c.addView(button("Dejar la localidad como está", false) { mrResults = null; show(7) }, lp(dpi(6)))
        }
        c.addView(button("Quitar la API key", false) {
            Meteored.setKey(this, ""); Weather.mrError = null
            mrResults = null; mrMsg = null; wxForecast = null
            loadWeather(force = true)
        }, lp())
        return c
    }

    private fun loadWeather(force: Boolean, quiet: Boolean = false) {
        val place = Prefs.wxPlace(this) ?: return
        if (wxLoading) return
        wxLoading = true; wxTriedAt = android.os.SystemClock.elapsedRealtime()
        if (force) wxError = null
        if (!quiet) ui.post { if (tab == 7) show(7) }     // fuera de la construcción de la pestaña
        Thread {
            val r = runCatching { Weather.fetch(this, place) }
            ui.post {
                wxLoading = false
                r.onSuccess { wxForecast = it; wxError = null }.onFailure { wxError = "No se pudo cargar la previsión. Revisa la conexión y toca Actualizar." }
                // si estás escribiendo una ciudad no se redibuja la pantalla: perderías el texto
                if (tab == 7 && !(quiet && currentFocus is EditText)) show(7)
            }
        }.start()
    }

    private fun forecastCard(f: Forecast): View {
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(22), dpi(6), dpi(22), 0) }
        val tc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tc.addView(text(Weather.deg(f.temp), 76f, pal.ink, false).apply { typeface = Type.medium(this@MainActivity); includeFontPadding = false; letterSpacing = -0.03f })
        tc.addView(text(Weather.describe(f.code), 19f, pal.ink, true).apply { setPadding(0, dpi(6), 0, 0) })
        tc.addView(text("Sensación de ${Weather.deg(f.feels)}", 15f, dimCol, false))
        top.addView(tc, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        top.addView(WeatherIconView(this).apply { onLight = pal.light; set(f.code, f.isDay); animated = animatePreview }, LinearLayout.LayoutParams(dpi(124), dpi(124)))
        c.addView(top)

        c.addView(text(Weather.rainText(f).replace(" · ", ", "), 17f, pal.ink, true).apply { setPadding(dpi(22), dpi(18), dpi(22), dpi(4)) })
        c.addView(text("Hoy, ${Weather.describe(f.dayCode).lowercase()}. Máxima ${Weather.deg(f.max)}, mínima ${Weather.deg(f.min)}" +
            (if (f.dayProbMax > 0) " y lluvia al ${f.dayProbMax}\u00A0%." else "."), 15f, dimCol, false).apply { setPadding(dpi(22), 0, dpi(22), dpi(6)) })

        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(12), dpi(12), dpi(12), dpi(4)) }
        f.hours.forEachIndexed { i, h ->
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            cell.addView(text(if (i == 0) "Ahora" else "%02d h".format(h.hour), 13f, if (i == 0) pal.ink else dimCol, i == 0).apply { gravity = Gravity.CENTER; maxLines = 1 },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            cell.addView(WeatherIconView(this).apply { onLight = pal.light; set(h.code, h.isDay); animated = false }, LinearLayout.LayoutParams(dpi(34), dpi(34)).apply { topMargin = dpi(6); bottomMargin = dpi(4) })
            cell.addView(text(Weather.deg(h.temp), 16f, pal.ink, true).apply { gravity = Gravity.CENTER })
            cell.addView(text(if (h.prob >= 10) "${h.prob} %" else " ", 13f, dimCol, false).apply { gravity = Gravity.CENTER })
            strip.addView(cell, LinearLayout.LayoutParams(dpi(60), WRAP_CONTENT))
        }
        c.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        return c
    }

    private fun askNotifPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && Prefs.persistentNotif(this) &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 77)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 77) Persistent.update(this)
    }

    /** Lo abrió una persona (no la vuelta de unos ajustes que lanzó la propia app). */
    private var selfLaunched = false
    override fun startActivity(intent: Intent?) { selfLaunched = true; super.startActivity(intent) }
    override fun startActivity(intent: Intent?, options: Bundle?) { selfLaunched = true; super.startActivity(intent, options) }

    override fun onStart() {
        super.onStart()
        val fromIsland = intent?.getBooleanExtra("from_island", false) == true
        if (!selfLaunched && !fromIsland && Prefs.wxOnOpen(this) && Prefs.wxPlace(this) != null && !animatePreviewDisabledForTests()) {
            ui.postDelayed({ MediaListenerService.showWeather(this) }, 350)
        }
        selfLaunched = false
        intent?.removeExtra("from_island")
    }

    private fun animatePreviewDisabledForTests() = !animatePreview

    private fun iconBitmap(): android.graphics.Bitmap {
        val d = packageManager.getApplicationIcon(packageName)
        val b = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 128, 128); d.draw(android.graphics.Canvas(b))
        return b
    }

    private fun gamesScreen(): View = appListScreen(
        "Juegos", "Con uno de estos abierto se aplica el modo juego. Los abiertos hace poco salen arriba.", back = 4,
        isOn = { detector.isGame(it) }, setOn = { p, on -> Prefs.setGame(this, p, on) },
        extra = { p -> if (p !in Prefs.gamesAdded(this) && p !in Prefs.gamesRemoved(this) && ModeDetector.autoGame(this, p)) "detectado automáticamente" else null },
    )

    /** Lista de apps con buscador e interruptor; las activadas y las usadas hace poco salen primero. */
    private fun appListScreen(
        title: String, sub: String, back: Int,
        isOn: (String) -> Boolean, setOn: (String, Boolean) -> Unit, extra: (String) -> String?,
        top: View? = null,
    ): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        backTo(col, back)
        col.addView(header(title, sub))
        if (!ModeDetector.hasUsageAccess(this)) {
            col.addView(note("Concede «Acceso de uso» en la pestaña Isla para que esto funcione.").apply { setTextColor(yellow) })
        }
        val search = field("Buscar una app")
        if (top != null) col.addView(top)
        col.addView(search, padLp())

        val all = ArrayList<AppItem>()
        val shown = ArrayList<AppItem>()
        val onSet = HashSet<String>()
        val extras = HashMap<String, String?>()
        var recent: List<String> = emptyList()
        fun resort() {
            val q = search.text.toString()
            val rank = recent.withIndex().associate { it.value to it.index }
            shown.clear()
            shown.addAll(
                all.filter { q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true) }
                    .sortedWith(compareBy<AppItem>({ it.pkg !in onSet }, { rank[it.pkg] ?: Int.MAX_VALUE }, { it.label.lowercase() })),
            )
        }
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int) = shown[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
                val it = shown[p]
                val r = (convert as? LinearLayout) ?: appRow()
                (r.getChildAt(0) as ImageView).setImageDrawable(it.icon)
                val tx = r.getChildAt(1) as LinearLayout
                (tx.getChildAt(0) as TextView).text = it.label
                val tags = listOfNotNull(extras[it.pkg], if (it.pkg in recent.take(8)) "abierta hace poco" else null)
                (tx.getChildAt(1) as TextView).text = if (tags.isEmpty()) it.pkg else tags.joinToString(", ").replaceFirstChar { c -> c.uppercase() }
                val sw = r.getChildAt(2) as Switch
                sw.setOnCheckedChangeListener(null)
                sw.isChecked = it.pkg in onSet; sw.contentDescription = it.label
                sw.setOnCheckedChangeListener { _, c ->
                    setOn(it.pkg, c)
                    if (c) onSet.add(it.pkg) else onSet.remove(it.pkg)
                    extras[it.pkg] = extra(it.pkg)
                    notifyDataSetChanged()
                }
                r.setOnClickListener { sw.toggle() }
                return r
            }
        }
        val list = ListView(this).apply {
            divider = android.graphics.drawable.ColorDrawable(0); dividerHeight = 0; this.adapter = adapter; isVerticalScrollBarEnabled = false
            setPadding(0, 0, 0, barSpace()); clipToPadding = false
        }
        scroller = list
        list.emptyView = note("Cargando tus apps…").also { col.addView(it) }
        col.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { resort(); adapter.notifyDataSetChanged() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val items = pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != packageName }
                .map { AppItem(it.loadLabel(pm).toString(), it.packageName, it.loadIcon(pm)) }
            val rec = runCatching { ModeDetector.recentApps(this) }.getOrDefault(emptyList())
            val on = items.filter { isOn(it.pkg) }.map { it.pkg }
            val ex = items.associate { it.pkg to extra(it.pkg) }
            runOnUiThread {
                all.addAll(items); recent = rec; onSet.addAll(on); extras.putAll(ex)
                resort()
                adapter.notifyDataSetChanged()
                (list.emptyView as TextView).text = if (items.isEmpty()) "Android no ha dado la lista de apps. Sal y vuelve a entrar." else "Ninguna app coincide con lo que buscas."
            }
        }.start()
        return col
    }

    private fun appRow(): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(22), dpi(10), dpi(22), dpi(10)); minimumHeight = dpi(60)
            layoutParams = AbsListView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        r.addView(ImageView(this), LinearLayout.LayoutParams(dpi(38), dpi(38)))
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(text("", 16.5f, pal.ink, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        tx.addView(text("", 14f, dimCol, false).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        r.addView(tx, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(14); rightMargin = dpi(8) })
        r.addView(switch(false) {})
        return r
    }

    // ------------------------------------------------------------ modos

    private fun modesTab(): View {
        val col = column()
        backTo(col, 0)
        col.addView(header("Modos del teléfono", "Enciende los modos en los que quieres ver la isla."))
        detector.updateForeground()
        for (m in Mode.entries) {
            val icon = when (m) {
                Mode.GAME -> R.drawable.g_mando; Mode.DND -> R.drawable.g_luna; Mode.BEDTIME -> R.drawable.g_dormir
                Mode.SAVER -> R.drawable.g_bateria; Mode.AIRPLANE -> R.drawable.g_avion; Mode.SILENT -> R.drawable.g_silencio
                Mode.CAR -> R.drawable.g_coche; Mode.FULLSCREEN -> R.drawable.g_completa; Mode.CHARGING -> R.drawable.g_rayo
            }
            val sub = listOfNotNull(if (detector.isActive(m)) "Activo ahora" else null, m.subtitle.ifBlank { null }).joinToString(". ").ifBlank { null }
            col.addView(row(icon, m.title, sub, switch(Prefs.showInMode(this, m)) { Prefs.setShowInMode(this, m, it) }))
            if (m == Mode.GAME) {
                val n = Prefs.gamesAdded(this).size
                col.addView(link(R.drawable.g_diana, "Elegir juegos", if (n > 0) "$n marcados a mano y los detectados" else "Se detectan solos. Toca para cambiarlos", 5))
            }
        }
        col.addView(note("El modo juego se activa con uno de tus juegos abierto. Motorola no deja leer la lista de Moto Gametime, por eso se eligen aquí. " +
            "Con ese modo encendido, la isla sale en tus juegos aunque estén a pantalla completa."))
        col.addView(note("La hora de dormir se reconoce porque «No molestar» está activo de noche."))
        return scroll(col)
    }

    // ------------------------------------------------------------ Pausa y avisos diarios

    private fun backTo(col: LinearLayout, to: Int) {
        val label = when (to) { 0 -> "Isla"; 2 -> "Música"; 4 -> "Modos"; else -> "Avisos" }
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(48)
            setPadding(dpi(14), dpi(8), dpi(20), 0); contentDescription = "Volver a $label"; isFocusable = true
            setOnClickListener { show(to) }
        }
        b.addView(ImageView(this).apply { setImageResource(R.drawable.g_atras); setColorFilter(pal.ink) }, LinearLayout.LayoutParams(dpi(24), dpi(24)))
        b.addView(text(label, 16f, pal.ink, true).apply { setPadding(dpi(4), 0, 0, 0) })
        col.addView(b, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }

    private fun pickTime(min: Int, set: (Int) -> Unit) {
        android.app.TimePickerDialog(this, { _, h, m -> set(h * 60 + m) }, min / 60, min % 60, true).show()
    }

    private fun timeChip(min: Int) = pill(Daily.fmt(min)).apply { fontFeatureSettings = "tnum" }

    private fun pausaScreen(): View {
        val col = column()
        backTo(col, 6)
        val ok = Pausa.connected(this)
        col.addView(header("Pausa", if (ok) "Conectada. Loomy y tus horarios de estudio pasan por la isla."
            else Pausa.status(this) + ". Instala primero esta versión de la isla y después la de Pausa."))

        col.addView(row(0, "Avisos de Loomy", "Cuando cambia de ánimo sale aquí con su salud, en vez de en la isla propia de Pausa",
            switch(Prefs.pausaPet(this)) { Prefs.setPausaPet(this, it) }))

        col.addView(section("Día de estudio"))
        col.addView(row(0, "Preguntar mis horarios", "Cada intervalo se añade a Pausa como concentración estricta con tus apps que distraen",
            switch(Prefs.pausaDaily(this)) { Prefs.setPausaDaily(this, it); Persistent.update(this) }))
        col.addView(row(0, "A partir de las", "Pregunta la primera vez que desbloquees desde esta hora", timeChip(Prefs.pausaAt(this))).apply {
            setOnClickListener { pickTime(Prefs.pausaAt(this@MainActivity)) { Prefs.setPausaAt(this@MainActivity, it); show(8) } }
        })
        col.addView(row(0, "Es para el día siguiente", "Si lo eliges la noche anterior, por ejemplo a las 21:00",
            switch(Prefs.pausaNextDay(this)) { Prefs.setPausaNextDay(this, it) }))
        col.addView(button("Probar la tarjeta de estudio", true) {
            if (!(Settings.canDrawOverlays(this) && MediaListenerService.testStudy())) needPermissions()
        }, padLp())

        col.addView(section("Cómo se elige un horario"))
        col.addView(note("Pulsa «Hora inicio» y gira el reloj: primero la hora y luego los minutos. Se elige al soltar o al parar el dedo. Repite con la hora de fin y toca «Añadir»."))
        col.addView(note("Si en 5 segundos no empiezas otro intervalo, la isla se cierra. «Recuérdamelo» vuelve a preguntarte a la hora que elijas. Cuando acaba un intervalo, Pausa lo borra sola."))
        return scroll(col)
    }

    private fun dailyScreen(): View {
        val col = column()
        backTo(col, 6)
        col.addView(header("Avisos diarios", "Salen la primera vez que desbloqueas el móvil a partir de su hora. Si cambias la hora, vuelven a salir."))

        col.addView(section("Cuál sale primero"))
        val order = Daily.order(this)
        order.forEachIndexed { i, id ->
            val arrows = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun arrow(icon: Int, enabled: Boolean, up: Boolean) = ImageView(this).apply {
                setImageResource(icon); setColorFilter(pal.ink); scaleType = ImageView.ScaleType.CENTER; isEnabled = enabled; imageAlpha = if (enabled) 255 else 90
                contentDescription = (if (up) "Subir " else "Bajar ") + Daily.title(id)
                background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(surface) }
                if (enabled) { foreground = ripple(12f); setOnClickListener { Daily.move(this@MainActivity, id, up); show(9) } }
            }
            arrows.addView(arrow(R.drawable.g_arriba, i > 0, true), LinearLayout.LayoutParams(dpi(48), dpi(48)))
            arrows.addView(arrow(R.drawable.g_abajo, i < order.size - 1, false), LinearLayout.LayoutParams(dpi(48), dpi(48)).apply { leftMargin = dpi(8) })
            col.addView(row(if (id == Daily.WX) R.drawable.g_tiempo else R.drawable.g_libro, Daily.title(id), "${if (i == 0) "Primero" else "Después"}, desde las ${Daily.fmt(Daily.at(this, id))}", arrows))
        }
        col.addView(note("Si al desbloquear tocan los dos, el segundo espera a que se cierre el primero. «No molestar», silencio, ahorro de batería y carga no los ocultan."))
        col.addView(button("Probar los avisos diarios", true) {
            val shown = Settings.canDrawOverlays(this) && MediaListenerService.testDaily()
            if (!shown) Toast.makeText(this, "Enciende algún aviso diario y concede los permisos en la pestaña Isla", Toast.LENGTH_LONG).show()
        }, padLp())

        col.addView(section("Fiabilidad"))
        col.addView(row(0, "Mantener activa", "Sin esto, el móvil duerme la app y no salen al desbloquear. Deja una notificación fija que puedes ocultar deslizándola",
            switch(Prefs.keepAlive(this)) { Prefs.setKeepAlive(this, it); Persistent.update(this); KeepAliveService.sync(this) }))

        val log = Morning.entries(this).takeLast(8)
        if (log.isNotEmpty()) {
            val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es"))
            col.addView(section("Registro"))
            val sp = Prefs.sp(this)
            fun at(key: String) = sp.getLong(key, 0L).takeIf { it > 0 }?.let { fmt.format(java.util.Date(it)) } ?: "ninguno todavía"
            val next = sp.getLong("daily_next_at", 0L).takeIf { it > System.currentTimeMillis() }?.let { fmt.format(java.util.Date(it)) } ?: "sin programar"
            col.addView(note(logText(log)))
            col.addView(note("Mantener activa funcionando: ${if (KeepAliveService.running) "sí" else "no"}\nÚltimo desbloqueo avisado por Android: ${at("last_unlock_at")}\n" +
                "Último desbloqueo visto por la app: ${at("last_unlock_poll_at")}\nPróxima comprobación: $next"))
        }
        return scroll(col)
    }

    /** El registro guarda símbolos antiguos (☀ 📚): aquí se enseña solo el texto. */
    private fun logText(log: List<Pair<Long, String>>): String {
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es"))
        return log.reversed().joinToString("\n") { "${fmt.format(java.util.Date(it.first))}  ${it.second.replace(Regex("[\\p{So}\\p{Cs}\\uFE0F]"), "").trim()}" }
    }

    // ------------------------------------------------------------ helpers de UI

    private fun dp(v: Float) = (this as android.content.Context).dp(v)
    private fun dpi(v: Int) = (this as android.content.Context).dpi(v)

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun scroll(v: View) = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false; clipToPadding = false; setPadding(0, 0, 0, barSpace()); addView(v); scroller = this
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color)
        typeface = if (bold) Type.medium(this@MainActivity) else Type.regular(this@MainActivity)
        setLineSpacing(0f, 1.08f)
    }

    private fun header(title: String, sub: String?): View {
        val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(22), dpi(18), dpi(22), dpi(12)) }
        h.addView(text(title, 30f, pal.ink, true).apply { typeface = Type.bold(this@MainActivity) })
        if (sub != null) h.addView(text(sub, 15f, dimCol, false).apply { setPadding(0, dpi(4), 0, 0) })
        return h
    }

    private fun section(s: String) = text(s, 20f, pal.ink, true).apply {
        typeface = Type.bold(this@MainActivity); setPadding(dpi(22), dpi(30), dpi(22), dpi(6)); isAccessibilityHeading = true
    }

    private fun note(s: String) = text(s, 14f, dimCol, false).apply { setPadding(dpi(22), dpi(6), dpi(22), dpi(8)); setLineSpacing(0f, 1.18f) }

    /** Agrupa filas. Sin caja: separan los espacios y los títulos. */
    private fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun cardLp() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    private fun padLp() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dpi(22), dpi(10), dpi(22), dpi(6)) }

    private fun ripple(r: Float) = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Palette.alpha(pal.ink, 0x33)), null,
        GradientDrawable().apply { cornerRadius = dp(r); setColor(pal.ink) })

    /** Fila: icono opcional (0 = sin icono), título, explicación y control. Tocarla acciona su interruptor. */
    private fun row(icon: Int, title: String, sub: String?, trailing: View?): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dpi(56)
            setPadding(dpi(22), dpi(10), dpi(22), dpi(10)); foreground = ripple(0f)
        }
        if (icon != 0) r.addView(ImageView(this).apply { setImageResource(icon); setColorFilter(pal.ink); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            LinearLayout.LayoutParams(dpi(26), dpi(26)).apply { rightMargin = dpi(16) })
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(text(title, 16.5f, pal.ink, true))
        if (sub != null) tx.addView(text(sub, 14f, dimCol, false).apply { setPadding(0, dpi(2), 0, 0) })
        r.addView(tx, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(14) })
        if (trailing != null) r.addView(trailing)
        if (trailing is Switch) { trailing.contentDescription = title; r.setOnClickListener { trailing.toggle() } }
        return r
    }

    private fun link(icon: Int, title: String, sub: String?, to: Int) = row(icon, title, sub, chev()).apply { setOnClickListener { show(to) } }

    private fun chev() = ImageView(this).apply {
        setImageResource(R.drawable.g_chevron); setColorFilter(dimCol); layoutParams = LinearLayout.LayoutParams(dpi(20), dpi(20))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun switch(on: Boolean, change: (Boolean) -> Unit) = Switch(this).apply {
        val checked = intArrayOf(android.R.attr.state_checked)
        fun states(a: Drawable, b: Drawable) = android.graphics.drawable.StateListDrawable().apply { addState(checked, a); addState(intArrayOf(), b); setExitFadeDuration(160); setEnterFadeDuration(160) }
        val onTrack = GradientDrawable().apply { cornerRadius = dp(14f); setSize(dpi(52), dpi(28)) }
        val offTrack = GradientDrawable().apply { cornerRadius = dp(14f); setSize(dpi(52), dpi(28)); setColor(surface); setStroke(dpi(2), pal.line) }
        thumbDrawable = KnobDrawable(dpi(28), dp(9.5f), pal.onAccent, pal.dim)
        trackDrawable = states(onTrack, offTrack)
        tinted { onTrack.setColor(it) }
        isChecked = on
        setOnCheckedChangeListener { _, c -> change(c) }
    }
}
