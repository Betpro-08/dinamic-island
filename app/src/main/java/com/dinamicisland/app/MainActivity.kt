package com.dinamicisland.app

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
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
        @JvmStatic var animatePreview = true
        /** Pestañas de la barra inferior, en orden (7 = Tiempo). */
        private val NAV_TABS = intArrayOf(0, 1, 7, 2, 3, 4)
    }

    private lateinit var content: FrameLayout
    private val navItems = ArrayList<TextView>()
    private var tab = 0
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var detector: ModeDetector
    private var statusText: TextView? = null
    private var heroTitle: TextView? = null

    private val bgCol = 0xFF0B0B10.toInt()
    private val cardCol = 0xFF16161F.toInt()
    private val chipCol = 0xFF23233A.toInt()
    private val dimCol = 0xFF8A8A99.toInt()
    private val green = 0xFF6FE8A4.toInt()
    private val red = 0xFFFF7E98.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        detector = ModeDetector(this)
        Morning.schedulePrefetch(this)
        askNotifPermission()
        Persistent.update(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bgCol) }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(buildNav(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.setOnApplyWindowInsetsListener { v, insets ->
            val b = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            v.setPadding(0, b.top, 0, b.bottom)
            insets
        }
        setContentView(root)
        tab = savedInstanceState?.getInt("tab") ?: 0
        if (savedInstanceState == null) handleIntent(intent)
    }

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
        show(tab); ui.post(refresher)
    }
    override fun onPause() {
        super.onPause()
        PlaylistAnalyzer.listener = null
        ui.removeCallbacks(refresher)
        stopPreviewLoop()
        MediaListenerService.setPreview(false)
    }

    private val refresher = object : Runnable {
        override fun run() { refreshStatus(); ui.postDelayed(this, 1500) }
    }

    // ------------------------------------------------------------ navegación

    private fun buildNav(): View {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF111119.toInt())
            setPadding(0, dpi(8), 0, dpi(8))
        }
        listOf("◉\nInicio", "⬭\nIsla", "☀\nTiempo", "♫\nLetras", "⊘\nApps", "◐\nModos").forEachIndexed { k, s ->
            val t = TextView(this).apply {
                text = s; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setLineSpacing(0f, 1.1f)
                setOnClickListener { show(NAV_TABS[k]) }
            }
            navItems.add(t)
            nav.addView(t, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        return nav
    }

    private fun show(i: Int) {
        if (tab == 1 && i != 1) MediaListenerService.setPreview(false)
        PlaylistAnalyzer.listener = null
        lyricsUi = null
        stopPreviewLoop()
        tab = i
        val hl = when (i) { 5 -> 4; 6, 8, 9 -> 0; else -> i }
        navItems.forEachIndexed { k, t -> t.setTextColor(if (NAV_TABS[k] == hl) ACCENT2 else 0xFF777777.toInt()) }
        content.removeAllViews()
        statusText = null; heroTitle = null
        content.addView(
            when (i) { 1 -> islandTab(); 2 -> lyricsTab(); 3 -> appsTab(); 4 -> modesTab(); 5 -> gamesScreen(); 6 -> notifScreen(); 7 -> weatherTab(); 8 -> pausaScreen(); 9 -> dailyScreen(); else -> homeTab() },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT),
        )
    }

    // ------------------------------------------------------------ inicio

    private fun notifGranted(): Boolean =
        getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, MediaListenerService::class.java))

    private fun homeTab(): View {
        val col = column()
        col.addView(header("dinamic island", null))

        // tarjeta principal
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2A1F63.toInt(), 0xFF0D3A4A.toInt())).apply { cornerRadius = dp(26f) }
            setPadding(dpi(18), dpi(18), dpi(18), dpi(18))
        }
        val logo = ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }
        hero.addView(logo, LinearLayout.LayoutParams(dpi(58), dpi(58)))
        val txt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heroTitle = text("", 17f, Color.WHITE, true)
        statusText = text("", 12.5f, 0xFFC9C9E0.toInt(), false)
        txt.addView(heroTitle); txt.addView(statusText)
        hero.addView(txt, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(14) })
        hero.addView(switch(Prefs.enabled(this)) { Prefs.setEnabled(this, it); refreshStatus() })
        col.addView(hero, cardLp())

        // permisos
        col.addView(section("Permisos"))
        val perms = card()
        perms.addView(permRow("🔔", "Acceso a notificaciones", "Para leer la canción de Spotify", notifGranted()) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        perms.addView(permRow("📱", "Mostrar sobre otras apps", "Para dibujar la isla", Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        perms.addView(permRow("📊", "Acceso de uso", "Para saber qué app está abierta", ModeDetector.hasUsageAccess(this)) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        })
        col.addView(perms, cardLp())

        if (!notifGranted()) {
            val hint = card()
            val t = text(
                "Si Android dice «Ajuste restringido» al dar acceso a notificaciones: abre Información de la app → menú ⋮ (arriba a la derecha) → «Permitir ajustes restringidos», y vuelve a intentarlo.",
                13f, 0xFFFFD27A.toInt(), false,
            ).apply { setPadding(dpi(18), dpi(14), dpi(18), dpi(6)) }
            hint.addView(t)
            val b = text("Abrir información de la app  ›", 14f, ACCENT2, true).apply {
                setPadding(dpi(18), dpi(6), dpi(18), dpi(14))
                setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }
            hint.addView(b)
            col.addView(hint, cardLp())
        }

        // ajustes
        col.addView(section("Ajustes"))
        val set = card()
        set.addView(row("🎤", "Letras sincronizadas", "Letra en tiempo real (LRCLIB)", switch(Prefs.lyrics(this)) { Prefs.setLyrics(this, it) }))
        set.addView(row("📐", "Tamaño, posición y color", "Ajusta la isla a tu cámara", chev()).apply { setOnClickListener { show(1) } })
        set.addView(row("🚫", "Apps excluidas", "${Prefs.excluded(this).size} apps ocultan la isla", chev()).apply { setOnClickListener { show(3) } })
        set.addView(row("🎮", "Modos del teléfono", "Elige en qué modos se muestra", chev()).apply { setOnClickListener { show(4) } })
        set.addView(row("🔔", "Notificaciones en la isla", "FotMob y las apps que elijas", chev()).apply { setOnClickListener { show(6) } })
        set.addView(row("☀", "Tiempo", Prefs.wxPlace(this)?.name ?: "Elige tu ciudad o barrio", chev()).apply { setOnClickListener { show(7) } })
        set.addView(row("♫", "Letras de una playlist", "¿Cuántas canciones tienen letra?", chev()).apply { setOnClickListener { show(2) } })
        set.addView(row("🐾", "Pausa", "Loomy y tu día de estudio · ${Pausa.status(this).lowercase()}", chev()).apply { setOnClickListener { show(8) } })
        set.addView(row("⏰", "Notificaciones diarias", "Horas, orden de prioridad y prueba", chev()).apply { setOnClickListener { show(9) } })
        col.addView(set, cardLp())

        col.addView(text("Funciona con Spotify. Letras sincronizadas de lrclib.net.", 12f, 0xFF555566.toInt(), false).apply {
            gravity = Gravity.CENTER; setPadding(dpi(24), dpi(8), dpi(24), dpi(24))
        })
        refreshStatus()
        return scroll(col)
    }

    private fun refreshStatus() {
        val st = statusText ?: return
        val enabled = Prefs.enabled(this)
        val missing = !notifGranted() || !Settings.canDrawOverlays(this)
        heroTitle?.text = when {
            !enabled -> "Isla desactivada"
            missing -> "Faltan permisos"
            else -> "Isla activa"
        }
        st.text = when {
            !enabled -> "Actívala con el interruptor"
            missing -> "Concede los permisos de abajo"
            else -> MediaListenerService.status()?.let { "Oculta · $it" }
                ?: if (MediaListenerService.instance == null) "Esperando al servicio…" else "Mostrándose con Spotify"
        }
    }

    private fun permRow(icon: String, title: String, sub: String, ok: Boolean, action: () -> Unit): View {
        val pill = text(if (ok) "OK" else "Conceder", 11f, if (ok) green else ACCENT2, true).apply {
            setPadding(dpi(10), dpi(4), dpi(10), dpi(4))
            background = GradientDrawable().apply { cornerRadius = dp(10f); setColor(if (ok) 0x2646DC8C else 0x2600D4FF) }
        }
        return row(icon, title, sub, pill).apply { setOnClickListener { action() } }
    }

    private fun slider(label: String, min: Int, max: Int, value: Int, fmt: (Int) -> String, set: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(18), dpi(12), dpi(18), dpi(8)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val v = text(fmt(value), 13f, dimCol, false)
        top.addView(text(label, 15f, Color.WHITE, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        top.addView(v)
        box.addView(top)
        val sb = SeekBar(this).apply {
            this.max = max - min; progress = value - min
            progressTintList = ColorStateList.valueOf(ACCENT); thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(0xFF44445A.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { v.text = fmt(p + min); if (u) set(p + min) }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(sb, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(6) })
        return box
    }

    // ------------------------------------------------------------ isla

    private var previewIsland: IslandView? = null
    private var previewLoop: android.view.Choreographer.FrameCallback? = null
    private val previewT0 = android.os.SystemClock.elapsedRealtime()
    private val demoLyrics = IslandController.DEMO_LYRICS

    private fun demoArt(): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val p = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 64f, 64f, 0xFFFF6A3D.toInt(), 0xFFE0306A.toInt(), android.graphics.Shader.TileMode.CLAMP)
        }
        android.graphics.Canvas(b).drawRect(0f, 0f, 64f, 64f, p)
        return b
    }

    private fun islandTab(): View {
        val col = column()
        col.addView(header("Isla", "Tamaño, posición y color"))

        // vista previa: parte superior de un móvil con la cámara
        val art = demoArt()
        val px = IntArray(64 * 64).also { art.getPixels(it, 0, 64, 0, 0, 64, 64) }
        val demoScheme = ArtColors.fromPixels(px)
        val card = FrameLayout(this).apply {
            minimumHeight = dpi(150)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B2F6B.toInt(), 0xFF0E3D4C.toInt())).apply { cornerRadius = dp(26f) }
            clipToOutline = true
            setPadding(0, 0, 0, dpi(14))
        }
        val cam = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF050505.toInt()); setStroke(dpi(2), 0xFF222222.toInt()) } }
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
        fun relayoutPreview() {
            val sw = Prefs.widthPct(this) / 100f; val sh = Prefs.heightPct(this) / 100f
            isl.applyScale(sw, sh)
            isl.setScheme(if (Prefs.artColor(this)) demoScheme else ArtColors.DEFAULT)
            val h = (dp(34f) * sh).toInt()
            val lp = isl.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = (dpi(14) + dpi(11) / 2 - h / 2 + dpi(Prefs.offsetDp(this))).coerceAtLeast(0)
            isl.layoutParams = lp
            isl.translationX = dp(Prefs.offsetXDp(this).toFloat())
        }
        isl.render(IslandState("Vista previa", "dinamic island", art, true, 0, IslandController.DEMO_LEN, demoLyrics))
        relayoutPreview()
        col.addView(card, cardLp())
        col.addView(text(
            if (MediaListenerService.instance != null && Settings.canDrawOverlays(this))
                "Toca la isla para verla expandida. Mientras estés aquí también aparece sobre tu cámara para que la ajustes."
            else "Toca la isla para verla expandida. Concede los permisos en Inicio para verla también sobre la cámara.",
            12.5f, dimCol, false,
        ).apply { setPadding(dpi(24), 0, dpi(24), dpi(12)) })

        col.addView(section("Tamaño"))
        val size = card()
        size.addView(slider("Ancho", 70, 150, Prefs.widthPct(this), { "$it %" }) { Prefs.setWidthPct(this, it); relayoutPreview() })
        size.addView(slider("Alto", 80, 140, Prefs.heightPct(this), { "$it %" }) { Prefs.setHeightPct(this, it); relayoutPreview() })
        col.addView(size, cardLp())

        col.addView(section("Posición"))
        val pos = card()
        pos.addView(slider("Vertical", -20, 80, Prefs.offsetDp(this), { "${if (it > 0) "+" else ""}$it dp" }) { Prefs.setOffsetDp(this, it); relayoutPreview() })
        pos.addView(slider("Horizontal", -120, 120, Prefs.offsetXDp(this), { "${if (it > 0) "+" else ""}$it dp" }) { Prefs.setOffsetXDp(this, it); relayoutPreview() })
        col.addView(pos, cardLp())

        col.addView(section("Color"))
        val color = card()
        color.addView(row("🎨", "Color según la portada", "La isla toma el color principal de la foto de la canción",
            switch(Prefs.artColor(this)) { Prefs.setArtColor(this, it); relayoutPreview() }))
        col.addView(color, cardLp())

        col.addView(section("Acceso rápido"))
        val quick = card()
        quick.addView(row("📌", "Notificación fija", "Tócala en la cortina y aparece la isla sin abrir la app. Sin música enseña la hora; al tocarla, el día y el tiempo",
            switch(Prefs.persistentNotif(this)) { Prefs.setPersistentNotif(this, it); if (it) askNotifPermission(); Persistent.update(this) }))
        col.addView(quick, cardLp())

        col.addView(text("Restablecer tamaño y posición", 14f, ACCENT2, true).apply {
            gravity = Gravity.CENTER; setPadding(dpi(24), dpi(10), dpi(24), dpi(24))
            setOnClickListener { Prefs.resetGeometry(this@MainActivity); show(1) }
        })

        MediaListenerService.setPreview(true)
        startPreviewLoop()
        return scroll(col)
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

    private fun button(label: String, primary: Boolean, click: () -> Unit) = text(label, 14.5f, if (primary) Color.WHITE else ACCENT2, true).apply {
        gravity = Gravity.CENTER
        setPadding(dpi(18), dpi(12), dpi(18), dpi(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(22f)
            if (primary) setColor(ACCENT) else { setColor(0x1A00D4FF); }
        }
        setOnClickListener { click() }
    }

    private fun lyricsTab(): View {
        val col = column()
        col.addView(header("Letras", "Mira cuántas canciones de una playlist tienen letra en la isla."))

        // ---- analizar
        val ana = card()
        val pad = dpi(18)
        val input = EditText(this).apply {
            hint = "Pega el enlace de la playlist"; setHintTextColor(0xFF666677.toInt()); setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); isSingleLine = true
            background = GradientDrawable().apply { cornerRadius = dp(14f); setColor(chipCol) }
            setPadding(dpi(14), dpi(12), dpi(14), dpi(12))
            setText(pendingLink ?: PlaylistAnalyzer.job?.link ?: "")
        }
        ana.addView(input, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, pad, pad, dpi(10)) })
        ana.addView(button("Analizar", true) {
            val l = input.text.toString().trim()
            if (l.isBlank()) Toast.makeText(this, "Pega primero un enlace", Toast.LENGTH_SHORT).show()
            else { PlaylistAnalyzer.start(this, l); updateResults() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(8)) })
        ana.addView(text("También puedes ir a Spotify → playlist → Compartir → dinamic island.", 12f, dimCol, false).apply {
            setPadding(pad, dpi(2), pad, pad)
        })
        col.addView(ana, cardLp())

        // ---- resultados
        val box = card().apply { setPadding(pad, pad, pad, pad); visibility = View.GONE }
        val title = text("", 18f, Color.WHITE, true)
        val sub = text("", 12.5f, dimCol, false)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(ACCENT2); progressBackgroundTintList = ColorStateList.valueOf(0xFF33334A.toInt())
        }
        box.addView(title); box.addView(sub)
        box.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(8) })
        val statsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val stats = listOf(green to "Sincronizada", 0xFFFFD27A.toInt() to "Sin tiempos", red to "Sin letra").mapIndexed { i, (c, label) ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(chipCol) }
                setPadding(dpi(6), dpi(12), dpi(6), dpi(12))
            }
            val num = text("0", 24f, c, true).apply { gravity = Gravity.CENTER }
            tile.addView(num)
            tile.addView(text(label, 11.5f, dimCol, false).apply { gravity = Gravity.CENTER })
            statsRow.addView(tile, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dpi(8) })
            num
        }
        box.addView(statsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(14) })
        val note = text("", 12f, 0xFFFFD27A.toInt(), false).apply { setPadding(0, dpi(12), 0, 0) }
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
        col.addView(text("Las letras sincronizadas encontradas se guardan en el móvil (${LyricsStore.count(this)} guardadas) para que la isla las muestre al instante, incluso sin conexión.",
            12f, 0xFF555566.toInt(), false).apply { setPadding(dpi(24), dpi(4), dpi(24), dpi(24)) })

        PlaylistAnalyzer.listener = { updateResults() }
        updateResults()
        pendingLink = null
        return scroll(col)
    }

    private fun accountCard(): View {
        val c = card()
        val pad = dpi(18)
        fun para(s: String, color: Int = 0xFFC9C9E0.toInt(), size: Float = 13.5f) =
            text(s, size, color, false).apply { setPadding(pad, dpi(6), pad, dpi(6)); setLineSpacing(0f, 1.15f) }
        when {
            Spotify.clientId(this).isBlank() -> {
                c.addView(para("Con tu cuenta, la app lee tus playlists (y las colaborativas) por la API oficial de Spotify. Las playlists de otras personas se leen por la página pública.", dimCol, 12.5f).apply { setPadding(pad, pad, pad, dpi(6)) })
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
                val id = EditText(this).apply {
                    hint = "Client ID"; setHintTextColor(0xFF666677.toInt()); setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); isSingleLine = true
                    background = GradientDrawable().apply { cornerRadius = dp(14f); setColor(chipCol) }
                    setPadding(dpi(14), dpi(12), dpi(14), dpi(12))
                }
                c.addView(id, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(10)) })
                c.addView(button("Guardar Client ID", true) {
                    val v = id.text.toString().trim()
                    if (!Regex("[0-9a-fA-F]{32}").matches(v)) Toast.makeText(this, "El Client ID tiene 32 caracteres (letras y números)", Toast.LENGTH_LONG).show()
                    else { Spotify.setClientId(this, v); show(2) }
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, pad) })
            }
            !Spotify.isConnected(this) -> {
                c.addView(para("Client ID guardado. Ahora conecta tu cuenta: se abrirá Spotify en el navegador para que des permiso.").apply { setPadding(pad, pad, pad, dpi(10)) })
                c.addView(button("Conectar con Spotify", true) {
                    Spotify.login(this) { err ->
                        if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                        else Toast.makeText(this, "Cuenta conectada", Toast.LENGTH_SHORT).show()
                        if (tab == 2) show(2)
                    }
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, 0, pad, dpi(8)) })
                c.addView(text("Cambiar Client ID", 13f, dimCol, true).apply {
                    gravity = Gravity.CENTER; setPadding(pad, dpi(8), pad, pad)
                    setOnClickListener { Spotify.setClientId(this@MainActivity, ""); show(2) }
                })
            }
            else -> {
                c.addView(row("🟢", "Conectado", Spotify.userName(this) ?: "Cuenta de Spotify",
                    text("Desconectar", 13f, red, true).apply {
                        setPadding(dpi(10), dpi(6), dpi(10), dpi(6))
                        setOnClickListener { Spotify.disconnect(this@MainActivity); show(2) }
                    }))
            }
        }
        return c
    }

    private fun myPlaylistsCard(): View {
        val c = card()
        val loading = text("Cargando…", 13f, dimCol, false).apply { setPadding(dpi(18), dpi(14), dpi(18), dpi(14)) }
        c.addView(loading)
        Thread {
            val res = runCatching { Spotify.myPlaylists(this) }
            runOnUiThread {
                c.removeAllViews()
                res.onSuccess { list ->
                    if (list.isEmpty()) c.addView(text("No tienes playlists propias.", 13f, dimCol, false).apply { setPadding(dpi(18), dpi(14), dpi(18), dpi(14)) })
                    for (p in list) c.addView(row("♫", p.name, "${p.total} canciones", chev()).apply {
                        setOnClickListener { PlaylistAnalyzer.start(this@MainActivity, "spotify:playlist:${p.id}"); updateResults() }
                    })
                }.onFailure { e ->
                    c.addView(text(e.message ?: "Error", 13f, red, false).apply { setPadding(dpi(18), dpi(14), dpi(18), dpi(14)) })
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
            PlaylistAnalyzer.Source.API -> " · API oficial"
            PlaylistAnalyzer.Source.EMBED -> " · página pública"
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
                tx.addView(text(r.track.title, 14f, Color.WHITE, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                tx.addView(text(r.track.artists, 12f, dimCol, false).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                line.addView(tx, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(8) })
                val chip = text("…", 11f, dimCol, true).apply { setPadding(dpi(9), dpi(4), dpi(9), dpi(4)) }
                line.addView(chip)
                ui.list.addView(line)
                ui.chips.add(chip)
            }
        }
        j.rows.forEachIndexed { i, r ->
            val chip = ui.chips.getOrNull(i) ?: return@forEachIndexed
            val (label, fg, bgc) = when (r.kind) {
                LyricsKind.SYNCED -> Triple("Sincronizada", green, 0x2646DC8C)
                LyricsKind.PLAIN -> Triple("Sin tiempos", 0xFFFFD27A.toInt(), 0x26FFD27A)
                LyricsKind.NONE -> Triple("Sin letra", red, 0x26FF506E)
                LyricsKind.ERROR -> Triple("Error", red, 0x26FF506E)
                null -> Triple("…", dimCol, 0x14FFFFFF)
            }
            if (chip.text != label) {
                chip.text = label; chip.setTextColor(fg)
                chip.background = GradientDrawable().apply { cornerRadius = dp(10f); setColor(bgc) }
            }
        }
    }

    // ------------------------------------------------------------ apps

    private data class AppItem(val label: String, val pkg: String, val icon: Drawable?)

    private fun appsTab(): View = appListScreen(
        "Apps excluidas", "Cuando una de estas apps esté abierta, la isla se oculta.", back = null,
        isOn = { it in Prefs.excluded(this) }, setOn = { p, on -> Prefs.setExcluded(this, p, on) }, extra = { null },
    )

    private fun notifScreen(): View {
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val c = card()
        c.addView(row("🔔", "Notificaciones en la isla", "La isla se convierte en la notificación unos segundos",
            switch(Prefs.notifEnabled(this)) { Prefs.setNotifEnabled(this, it) }))
        c.addView(row("🌐", "Todas las apps", "Sale cualquier notificación, no solo las de la lista",
            switch(Prefs.notifAll(this)) { Prefs.setNotifAll(this, it); ui.post { show(6) } }))
        c.addView(row("🫧", "Solo en la isla", "Quita la notificación de Android (aviso emergente y barra) en cuanto sale en la isla",
            switch(Prefs.notifOnlyIsland(this)) { Prefs.setNotifOnlyIsland(this, it) }))
        c.addView(row("🌙", "Silencio con música", "Con «No molestar» y música sonando no sale ninguna notificación: ni en la isla ni en Android (sin avisos emergentes ni sonidos; siguen en la barra)",
            switch(Prefs.quietMusic(this)) { Prefs.setQuietMusic(this, it); MediaListenerService.quietSync() }))
        c.addView(row("⚪", "Transición con bolita", "Con música: se cierra a una bolita, cambia de color, muestra la notificación 3 s y vuelve a la música",
            switch(Prefs.notifBall(this)) { Prefs.setNotifBall(this, it) }))
        c.addView(slider("Velocidad de la bolita", 40, 200, Prefs.ballSpeed(this), { v ->
            when { v < 80 -> "Lenta · $v %"; v > 130 -> "Rápida · $v %"; else -> "Normal · $v %" }
        }) { Prefs.setBallSpeed(this, it) })
        c.addView(row("✨", "Probar", "Muestra una notificación de ejemplo", chev()).apply {
            setOnClickListener {
                val ok = Settings.canDrawOverlays(this@MainActivity) &&
                    MediaListenerService.testNotification(android.graphics.BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher) ?: iconBitmap())
                if (!ok) Toast.makeText(this@MainActivity, "Concede antes los permisos de Inicio", Toast.LENGTH_LONG).show()
            }
        })
        top.addView(c, cardLp())

        top.addView(section("FotMob"))
        val f = card()
        f.addView(row("⚽", "Diseño propio de FotMob", "Goles con escudos y marcador, rojas, penaltis fallados, inicio y descanso",
            switch(Prefs.fotStyle(this)) { Prefs.setFotStyle(this, it) }))
        val tests = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(12), dpi(4), dpi(12), dpi(12)) }
        for ((label, kind) in listOf("Gol" to FotKind.GOAL, "Roja" to FotKind.RED_CARD, "Penalti" to FotKind.PENALTY_MISSED,
            "Descanso" to FotKind.HALF_TIME, "Inicio" to FotKind.KICK_OFF)) {
            tests.addView(text(label, 12.5f, ACCENT2, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dpi(9), 0, dpi(9))
                background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(0x1A00D4FF) }
                setOnClickListener {
                    val ok = Settings.canDrawOverlays(this@MainActivity) && MediaListenerService.testFotmob(this@MainActivity, kind)
                    if (!ok) Toast.makeText(this@MainActivity, "Concede antes los permisos de Inicio", Toast.LENGTH_LONG).show()
                }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(3); rightMargin = dpi(3) })
        }
        f.addView(text("Probar:", 12.5f, dimCol, false).apply { setPadding(dpi(16), dpi(2), 0, 0) })
        f.addView(tests)
        f.addView(row("📋", "Últimas notificaciones de FotMob", "Tal como llegan. Si alguna no sale bien, cópialas y mándamelas", chev()).apply {
            setOnClickListener { showFotLog() }
        })
        top.addView(f, cardLp())
        top.addView(text("«Solo en la isla» borra la notificación de la barra: la verás solo en la isla y al tocarla se abre igual. " +
            "No se quitan las fijas, las llamadas, las alarmas ni las que llegan con la pantalla apagada o con la isla oculta por un modo. " +
            "Desliza la isla a un lado para quitarla; vuelve cuando abras esta app.", 12.5f, dimCol, false).apply {
            setPadding(dpi(22), dpi(2), dpi(22), dpi(6))
        })
        val all = Prefs.notifAll(this)
        top.addView(section(if (all) "Apps que NO salen en la isla" else "Apps que salen en la isla"))
        return if (all) appListScreen(
            "Notificaciones", "Salen las de todas las apps. Marca las que no quieras ver en la isla.", back = 0,
            isOn = { it in Prefs.notifMuted(this) }, setOn = { p, on -> Prefs.setNotifMuted(this, p, on) }, extra = { null },
            backLabel = "Inicio", top = top,
        ) else appListScreen(
            "Notificaciones", "Las notificaciones de estas apps aparecen en la isla. No salen las fijas (como el marcador en directo).", back = 0,
            isOn = { it in Prefs.notifApps(this) }, setOn = { p, on -> Prefs.setNotifApp(this, p, on) }, extra = { null },
            backLabel = "Inicio", top = top,
        )
    }

    private fun showFotLog() {
        val arr = runCatching { org.json.JSONArray(Prefs.fotLog(this)) }.getOrDefault(org.json.JSONArray())
        val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ev = FotmobParser.parse(o.optString("t"), o.optString("x") + "\n" + o.optString("e")) { _, _ -> null }
            sb.append("— ").append(fmt.format(java.util.Date(o.optLong("at")))).append(" · ").append(ev?.kind?.name ?: "sin reconocer").append('\n')
            sb.append("Título: ").append(o.optString("t")).append('\n')
            sb.append("Texto: ").append(o.optString("x")).append('\n')
            if (o.optString("e").isNotBlank()) sb.append("Extra: ").append(o.optString("e")).append('\n')
            sb.append('\n')
        }
        val body = sb.toString().ifBlank { "Todavía no ha llegado ninguna notificación de FotMob." }
        val tv = text(body, 12.5f, Color.WHITE, false).apply { setPadding(dpi(20), dpi(12), dpi(20), dpi(12)); setTextIsSelectable(true) }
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
        col.addView(header("Tiempo", place?.let { listOf(it.name, it.detail).filter { s -> s.isNotBlank() }.joinToString(" · ") } ?: "Elige tu ciudad o barrio"))

        // buscador
        val box = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val search = EditText(this).apply {
            hint = "🔍  Ciudad o barrio (p. ej. Chamberí)"; setHintTextColor(0xFF666677.toInt()); setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(cardCol) }
            setPadding(dpi(16), dpi(12), dpi(16), dpi(12))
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
                    if (r.isFailure) wxError = "No se pudo buscar. ¿Hay conexión?"
                    if (tab == 7) show(7)
                }
            }.start()
        }
        search.setOnEditorActionListener { _, _, _ -> doSearch(); true }
        box.addView(search, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        box.addView(button("Buscar", true) { doSearch() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = dpi(8) })
        col.addView(box, cardLp())

        // resultados
        val results = wxResults
        if (wxSearching) col.addView(text("Buscando…", 13f, dimCol, false).apply { setPadding(dpi(24), dpi(4), dpi(24), dpi(8)) })
        if (results != null) {
            val c = card()
            if (results.isEmpty()) c.addView(text(wxError ?: "No se ha encontrado ningún lugar con ese nombre.", 13.5f, dimCol, false).apply { setPadding(dpi(18), dpi(14), dpi(18), dpi(14)) })
            for (p in results) {
                c.addView(row("📍", p.name, p.detail.ifBlank { null }, chev()).apply {
                    setOnClickListener {
                        Prefs.setWxPlace(this@MainActivity, p)
                        Morning.schedulePrefetch(this@MainActivity)
                        wxResults = null; wxForecast = null; wxError = null
                        loadWeather(force = true)
                    }
                })
            }
            c.addView(text("Cancelar", 13.5f, ACCENT2, true).apply {
                setPadding(dpi(18), dpi(10), dpi(18), dpi(14)); setOnClickListener { wxResults = null; show(7) }
            })
            col.addView(c, cardLp())
        }

        if (place != null) {
            val f = wxForecast ?: Weather.cached(this, place)?.also { wxForecast = it }
            if (f == null && !wxLoading && wxError == null) loadWeather(force = false)
            if (f != null) col.addView(forecastCard(f), cardLp())
            else col.addView(text(if (wxError != null && results == null) wxError!! else "Cargando el tiempo…", 13.5f, dimCol, false).apply { setPadding(dpi(24), dpi(16), dpi(24), dpi(16)) })
            if (f != null && wxError != null) col.addView(text("Sin conexión: es la última previsión guardada.", 12f, 0xFFFFD27A.toInt(), false).apply { setPadding(dpi(24), 0, dpi(24), dpi(6)) })

            val acts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            acts.addView(button("Mostrar en la isla", true) {
                if (!Settings.canDrawOverlays(this) || MediaListenerService.instance == null) {
                    Toast.makeText(this, "Concede antes los permisos de Inicio", Toast.LENGTH_LONG).show()
                } else MediaListenerService.showWeather(this) { ok, why ->
                    if (!ok) Toast.makeText(this, "No se pudo mostrar: ${why ?: "motivo desconocido"}", Toast.LENGTH_LONG).show()
                }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(6) })
            acts.addView(button("Actualizar", false) { loadWeather(force = true) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(6) })
            col.addView(acts, cardLp())
        } else if (results == null && !wxSearching) {
            col.addView(text("Busca tu ciudad o tu barrio y elige el resultado. Cada mañana, la primera vez que desbloquees el móvil a partir de las ${Daily.fmt(Prefs.wxAt(this))}, la isla te dirá qué tiempo va a hacer.",
                13.5f, dimCol, false).apply { setPadding(dpi(24), dpi(8), dpi(24), dpi(8)) })
        }

        col.addView(section("Lluvia de Meteored"))
        col.addView(meteoredCard(place), cardLp())

        col.addView(section("En la isla"))
        val s = card()
        s.addView(row("🌅", "Resumen por la mañana", "La primera vez que desbloquees el móvil a partir de las ${Daily.fmt(Prefs.wxAt(this))} · cámbiala en Notificaciones diarias",
            switch(Prefs.wxIsland(this)) { Prefs.setWxIsland(this, it); Morning.schedulePrefetch(this); Persistent.update(this) }))
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            s.addView(row("🔋", "Permitir en segundo plano", "Sin esto, el ahorro de batería puede dormir la app por la noche y el resumen no sale al desbloquear",
                text("Permitir", 13.5f, ACCENT2, true).apply { setPadding(dpi(10), dpi(6), dpi(10), dpi(6)) }).apply {
                setOnClickListener {
                    runCatching {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    }.onFailure { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            })
        }
        val log = Morning.entries(this).takeLast(6)
        if (log.isNotEmpty()) {
            val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es"))
            s.addView(text("Último registro del resumen\n" + log.reversed().joinToString("\n") { "${fmt.format(java.util.Date(it.first))}  ${it.second}" },
                11.5f, 0xFF77778A.toInt(), false).apply { setPadding(dpi(18), dpi(6), dpi(18), dpi(14)); setLineSpacing(0f, 1.2f) })
        }
        s.addView(row("📲", "Al abrir la app", "Muestra el tiempo en la isla cada vez que entras en dinamic island",
            switch(Prefs.wxOnOpen(this)) { Prefs.setWxOnOpen(this, it) }))
        col.addView(s, cardLp())
        col.addView(text(if (Meteored.enabled(this)) "Lluvia de Meteored · temperatura de Open-Meteo · lugares de OpenStreetMap" else "Previsión de Open-Meteo · lugares de OpenStreetMap", 12f, 0xFF555566.toInt(), false).apply {
            gravity = Gravity.CENTER; setPadding(dpi(24), dpi(8), dpi(24), dpi(24))
        })
        return scroll(col)
    }

    private fun meteoredCard(place: Place?): View {
        val c = card()
        val pad = dpi(18)
        fun para(s: String, color: Int = 0xFFC9C9E0.toInt(), size: Float = 13.5f) =
            text(s, size, color, false).apply { setPadding(pad, dpi(6), pad, dpi(6)); setLineSpacing(0f, 1.15f) }
        fun lp(top: Int = 0, bottom: Int = dpi(10)) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(pad, top, pad, bottom) }
        fun input(h: String) = EditText(this).apply {
            hint = h; setHintTextColor(0xFF666677.toInt()); setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); isSingleLine = true
            background = GradientDrawable().apply { cornerRadius = dp(14f); setColor(chipCol) }
            setPadding(dpi(14), dpi(12), dpi(14), dpi(12))
        }
        if (!Meteored.enabled(this)) {
            c.addView(para("La lluvia de hoy (a qué horas, probabilidad y litros) puede salir de Meteored, los de tiempo.com. Necesitas tu propia API key, que es gratis:", dimCol, 12.5f).apply { setPadding(pad, pad, pad, dpi(6)) })
            c.addView(para("1. Abre dashboard.meteored.com y crea una cuenta.\n" +
                "2. Elige el plan «Free» de la API de previsión.\n" +
                "3. Copia tu API key y pégala aquí abajo.\n" +
                "La key se guarda solo en este móvil."))
            c.addView(button("Abrir Meteored", false) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://dashboard.meteored.com/")))
            }, lp(dpi(6)))
            val key = input("API key de Meteored").apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            c.addView(key, lp())
            mrMsg?.let { c.addView(para(it, 0xFFFF8A8A.toInt(), 12.5f)) }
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
        c.addView(row("🌧", "Meteored conectado",
            when {
                place == null -> "Elige antes tu ciudad o barrio"
                loc != null -> "Lluvia de: ${loc.name}" + (loc.label.ifBlank { null }?.let { " · $it" } ?: "")
                else -> "Buscando tu localidad en Meteored…"
            }, null))
        (mrMsg ?: Weather.mrError)?.let { c.addView(para(it, 0xFFFFD27A.toInt(), 12.5f)) }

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
        if (mrBusy) c.addView(para("Buscando…", dimCol, 12.5f))
        if (place != null && results != null) {
            val q = input("Localidad de Meteored").apply {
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
            if (results.isEmpty()) c.addView(para("Meteored no tiene ninguna localidad con ese nombre.", dimCol, 12.5f))
            for (l in results.take(8)) {
                c.addView(row(if (l.hash == loc?.hash) "✅" else "📍", l.name, l.label.ifBlank { null }, chev()).apply {
                    setOnClickListener {
                        Meteored.setLoc(this@MainActivity, place, l)
                        mrResults = null; mrMsg = null; wxForecast = null
                        loadWeather(force = true)
                    }
                })
            }
            c.addView(text("Cancelar", 13.5f, ACCENT2, true).apply {
                setPadding(pad, dpi(10), pad, dpi(4)); setOnClickListener { mrResults = null; show(7) }
            })
        }
        c.addView(text("Quitar la API key", 13f, red, true).apply {
            gravity = Gravity.CENTER; setPadding(pad, dpi(10), pad, pad)
            setOnClickListener {
                Meteored.setKey(this@MainActivity, ""); Weather.mrError = null
                mrResults = null; mrMsg = null; wxForecast = null
                loadWeather(force = true)
            }
        })
        return c
    }

    private fun loadWeather(force: Boolean) {
        val place = Prefs.wxPlace(this) ?: return
        if (wxLoading) return
        wxLoading = true
        if (force) wxError = null
        ui.post { if (tab == 7) show(7) }     // fuera de la construcción de la pestaña
        Thread {
            val r = runCatching { Weather.fetch(this, place) }
            ui.post {
                wxLoading = false
                r.onSuccess { wxForecast = it; wxError = null }.onFailure { wxError = "No se pudo cargar el tiempo. ¿Hay conexión?" }
                if (tab == 7) show(7)
            }
        }.start()
    }

    private fun forecastCard(f: Forecast): View {
        val sch = Weather.scheme(f)
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(sch.bg, sch.bg2)).apply { cornerRadius = dp(26f) }
            setPadding(dpi(20), dpi(18), dpi(20), dpi(16))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val icon = WeatherIconView(this).apply { set(f.code, f.isDay); animated = animatePreview }
        top.addView(icon, LinearLayout.LayoutParams(dpi(92), dpi(92)))
        val tc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tc.addView(text("AHORA", 11.5f, 0xCCFFFFFF.toInt(), true).apply { letterSpacing = 0.14f })
        tc.addView(text(Weather.deg(f.temp), 50f, Color.WHITE, true).apply { typeface = Typeface.create("sans-serif-black", Typeface.NORMAL); includeFontPadding = false })
        tc.addView(text(Weather.describe(f.code), 15.5f, Color.WHITE, true))
        tc.addView(text("Sensación ${Weather.deg(f.feels)}", 12.5f, 0xBFFFFFFF.toInt(), false))
        top.addView(tc, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(16) })
        c.addView(top)

        // máx / mín y resumen del día
        val day = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(14), 0, 0) }
        fun stat(label: String, value: String) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(0x1FFFFFFF) }
            setPadding(0, dpi(9), 0, dpi(9))
            addView(text(label, 11f, 0xBFFFFFFF.toInt(), true).apply { letterSpacing = 0.1f; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(text(value, 18f, Color.WHITE, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        day.addView(stat("MÁXIMA", Weather.deg(f.max)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dpi(5) })
        day.addView(stat("MÍNIMA", Weather.deg(f.min)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(5); rightMargin = dpi(5) })
        day.addView(stat("LLUVIA", "${f.dayProbMax} %"), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(5) })
        c.addView(day)

        c.addView(text((if (f.rain != null) "☂  " else "☀  ") + Weather.rainText(f), 14f, Color.WHITE, true).apply {
            background = GradientDrawable().apply { cornerRadius = dp(14f); setColor(if (f.rain != null) 0x332E8BFF else 0x24FFFFFF) }
            setPadding(dpi(14), dpi(10), dpi(14), dpi(10))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(10) })
        c.addView(text("Hoy: ${Weather.describe(f.dayCode).lowercase()}" + if (f.rainSrc == "Meteored") "  ·  lluvia de Meteored" else "", 12.5f, 0xBFFFFFFF.toInt(), false).apply { setPadding(dpi(4), dpi(8), 0, 0) })

        // próximas 24 horas
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(10), 0, 0) }
        f.hours.forEachIndexed { i, h ->
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            cell.addView(text(if (i == 0) "Ahora" else "%02d h".format(h.hour), 11.5f, 0xB3FFFFFF.toInt(), i == 0).apply { gravity = Gravity.CENTER; maxLines = 1 },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            cell.addView(WeatherIconView(this).apply { set(h.code, h.isDay); animated = false }, LinearLayout.LayoutParams(dpi(30), dpi(30)).apply { topMargin = dpi(4); bottomMargin = dpi(2) })
            cell.addView(text(Weather.deg(h.temp), 14f, Color.WHITE, true))
            cell.addView(text(if (h.prob >= 10) "${h.prob}%" else " ", 11f, 0xFF9AD4FF.toInt(), false))
            strip.addView(cell, LinearLayout.LayoutParams(dpi(58), WRAP_CONTENT))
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
        "Juegos", "Cuando uno de estos esté abierto se aplica el «Modo juego». Las apps abiertas hace poco salen arriba.", back = 4,
        isOn = { detector.isGame(it) }, setOn = { p, on -> Prefs.setGame(this, p, on) },
        extra = { p -> if (p !in Prefs.gamesAdded(this) && p !in Prefs.gamesRemoved(this) && ModeDetector.autoGame(this, p)) "detectado automáticamente" else null },
    )

    /** Lista de apps con buscador e interruptor; las activadas y las usadas hace poco salen primero. */
    private fun appListScreen(
        title: String, sub: String, back: Int?,
        isOn: (String) -> Boolean, setOn: (String, Boolean) -> Unit, extra: (String) -> String?,
        backLabel: String = "Modos", top: View? = null,
    ): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val h = header(title, sub)
        if (back != null) h.setOnClickListener { show(back) }
        if (back != null) col.addView(text("‹  $backLabel", 14f, ACCENT2, true).apply { setPadding(dpi(22), dpi(16), dpi(22), 0); setOnClickListener { show(back) } })
        col.addView(h)
        if (!ModeDetector.hasUsageAccess(this)) {
            col.addView(text("⚠ Concede «Acceso de uso» en Inicio para que esto funcione.", 13f, 0xFFFFD27A.toInt(), false).apply {
                setPadding(dpi(22), 0, dpi(22), dpi(10))
            })
        }
        val search = EditText(this).apply {
            hint = "🔍  Buscar apps"; setHintTextColor(0xFF666677.toInt()); setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); isSingleLine = true
            background = GradientDrawable().apply { cornerRadius = dp(16f); setColor(cardCol) }
            setPadding(dpi(16), dpi(12), dpi(16), dpi(12))
        }
        if (top != null) col.addView(top)
        col.addView(search, cardLp())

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
                (tx.getChildAt(1) as TextView).text = if (tags.isEmpty()) it.pkg else tags.joinToString(" · ")
                val sw = r.getChildAt(2) as Switch
                sw.setOnCheckedChangeListener(null)
                sw.isChecked = it.pkg in onSet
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
            divider = android.graphics.drawable.ColorDrawable(0); dividerHeight = dpi(8); this.adapter = adapter; isVerticalScrollBarEnabled = false
            setPadding(dpi(16), 0, dpi(16), dpi(16)); clipToPadding = false
        }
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
            }
        }.start()
        return col
    }

    private fun appRow(): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(14), dpi(10), dpi(14), dpi(10))
            background = GradientDrawable().apply { cornerRadius = dp(18f); setColor(cardCol) }
            layoutParams = AbsListView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        r.addView(ImageView(this), LinearLayout.LayoutParams(dpi(38), dpi(38)))
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(text("", 15f, Color.WHITE, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        tx.addView(text("", 11.5f, dimCol, false).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        r.addView(tx, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(14); rightMargin = dpi(8) })
        r.addView(switch(false) {})
        return r
    }

    // ------------------------------------------------------------ modos

    private fun modesTab(): View {
        val col = column()
        col.addView(header("Modos del teléfono", "¿Mostrar la isla durante cada modo?"))
        val c = card()
        detector.updateForeground()
        for (m in Mode.entries) {
            val seg = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(chipCol) }
                setPadding(dpi(3), dpi(3), dpi(3), dpi(3))
            }
            val yes = segItem("Sí"); val no = segItem("No")
            fun paint() {
                val v = Prefs.showInMode(this, m)
                style(yes, v, green, 0x3346DC8C); style(no, !v, red, 0x33FF506E)
            }
            yes.setOnClickListener { Prefs.setShowInMode(this, m, true); paint() }
            no.setOnClickListener { Prefs.setShowInMode(this, m, false); paint() }
            seg.addView(yes); seg.addView(no)
            paint()
            val trailing = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            if (detector.isActive(m)) {
                trailing.addView(text("Activo", 10.5f, ACCENT2, true).apply {
                    setPadding(dpi(8), dpi(3), dpi(8), dpi(3))
                    background = GradientDrawable().apply { cornerRadius = dp(9f); setColor(0x2600D4FF) }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dpi(8) })
            }
            trailing.addView(seg)
            c.addView(row(m.emoji, m.title, m.subtitle.ifBlank { null }, trailing, compact = true))
            if (m == Mode.GAME) {
                val n = Prefs.gamesAdded(this).size
                c.addView(row("🎯", "Elegir juegos", if (n > 0) "$n marcados a mano · y los detectados" else "Detectados automáticamente · toca para cambiar", chev(), compact = true).apply {
                    setOnClickListener { show(5) }
                })
            }
        }
        col.addView(c, cardLp())
        col.addView(text(
            "El modo juego se activa cuando hay abierto uno de tus juegos (Motorola no deja leer la lista de Moto Gametime, así que se eligen aquí). " +
                "Si el modo juego está en «Sí», la isla sale en tus juegos aunque estén a pantalla completa. " +
                "Hora de dormir se detecta por No molestar durante la noche.",
            12f, 0xFF555566.toInt(), false,
        ).apply { setPadding(dpi(24), dpi(4), dpi(24), dpi(24)) })
        return scroll(col)
    }

    private fun segItem(s: String) = text(s, 12.5f, dimCol, true).apply {
        setPadding(dpi(12), dpi(6), dpi(12), dpi(6))
    }

    private fun style(t: TextView, sel: Boolean, fg: Int, bgc: Int) {
        t.setTextColor(if (sel) fg else dimCol)
        t.background = if (sel) GradientDrawable().apply { cornerRadius = dp(9f); setColor(bgc) } else null
    }

    // ------------------------------------------------------------ Pausa y notificaciones diarias

    private fun backTo(col: LinearLayout, label: String = "Inicio", to: Int = 0) {
        col.addView(text("‹  $label", 14f, ACCENT2, true).apply { setPadding(dpi(22), dpi(16), dpi(22), 0); setOnClickListener { show(to) } })
    }

    private fun pickTime(min: Int, set: (Int) -> Unit) {
        android.app.TimePickerDialog(this, { _, h, m -> set(h * 60 + m) }, min / 60, min % 60, true).show()
    }

    private fun timeChip(min: Int) = text(Daily.fmt(min), 15f, ACCENT2, true).apply {
        setPadding(dpi(14), dpi(7), dpi(14), dpi(7))
        background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(0x1A00D4FF) }
    }

    private fun pausaScreen(): View {
        val col = column()
        backTo(col)
        col.addView(header("Pausa", "Tu app de controlar el tiempo de móvil, dentro de la isla"))

        val st = card()
        val ok = Pausa.connected(this)
        st.addView(row(if (ok) "✅" else "⚠", Pausa.status(this),
            if (ok) "Loomy y los horarios de estudio pasan por la isla" else "Instala primero esta versión de la isla y después la de Pausa", null))
        col.addView(st, cardLp())

        col.addView(section("Loomy"))
        val l = card()
        l.addView(row("🐾", "Avisos de Loomy en la isla", "Cuando cambie de ánimo, sale aquí con su salud (en vez de la isla propia de Pausa)",
            switch(Prefs.pausaPet(this)) { Prefs.setPausaPet(this, it) }))
        col.addView(l, cardLp())

        col.addView(section("Día de estudio"))
        val d = card()
        d.addView(row("📚", "Preguntar mis horarios de estudio", "La isla te pregunta cada día cuándo vas a estudiar. Cada intervalo se añade a Pausa como concentración estricta con tus apps que distraen",
            switch(Prefs.pausaDaily(this)) { Prefs.setPausaDaily(this, it); Persistent.update(this) }))
        d.addView(row("🕘", "A partir de las", "La primera vez que desbloquees el móvil desde esta hora", timeChip(Prefs.pausaAt(this))).apply {
            setOnClickListener { pickTime(Prefs.pausaAt(this@MainActivity)) { Prefs.setPausaAt(this@MainActivity, it); show(8) } }
        })
        d.addView(row("🌙", "El horario es para el día siguiente", "Úsalo si eliges la noche anterior (p. ej. a las 21:00 para mañana)",
            switch(Prefs.pausaNextDay(this)) { Prefs.setPausaNextDay(this, it) }))
        d.addView(row("✨", "Probar la tarjeta de estudio", "Sale ahora en la isla", chev()).apply {
            setOnClickListener {
                val shown = Settings.canDrawOverlays(this@MainActivity) && MediaListenerService.testStudy()
                if (!shown) Toast.makeText(this@MainActivity, "Concede antes los permisos de Inicio", Toast.LENGTH_LONG).show()
            }
        })
        col.addView(d, cardLp())
        col.addView(text(
            "Pulsa «Hora inicio» y gira el reloj: primero la hora y luego los minutos (se elige al soltar o al parar el dedo). " +
                "Después, la hora de fin. Con las dos, sale «Añadir». Si en 5 s no empiezas otro intervalo, la isla se cierra. " +
                "Cuando acaba un intervalo, Pausa lo borra solo. «Recuérdamelo» vuelve a preguntarte a la hora que elijas.",
            12.5f, dimCol, false,
        ).apply { setPadding(dpi(22), dpi(2), dpi(22), dpi(24)) })
        return scroll(col)
    }

    private fun dailyScreen(): View {
        val col = column()
        backTo(col)
        col.addView(header("Notificaciones diarias", "Salen la primera vez que desbloqueas el móvil a partir de su hora. Si cambias la hora, vuelven a salir."))

        col.addView(section("Horas"))
        val h = card()
        h.addView(row("☀", "Tiempo de la mañana", if (Daily.enabled(this, Daily.WX)) "Activado" else "Actívalo en la pestaña Tiempo", timeChip(Prefs.wxAt(this))).apply {
            setOnClickListener { pickTime(Prefs.wxAt(this@MainActivity)) { Prefs.setWxAt(this@MainActivity, it); Prefs.sp(this@MainActivity).edit().remove("wx_job_at").apply(); Morning.schedulePrefetch(this@MainActivity); MediaListenerService.rescheduleDaily(); show(9) } }
        })
        h.addView(row("📚", "Día de estudio (Pausa)", if (Daily.enabled(this, Daily.STUDY)) (if (Prefs.pausaNextDay(this)) "Para el día siguiente" else "Para ese mismo día") else "Desactivado o sin Pausa", timeChip(Prefs.pausaAt(this))).apply {
            setOnClickListener { pickTime(Prefs.pausaAt(this@MainActivity)) { Prefs.setPausaAt(this@MainActivity, it); Prefs.setPausaSnooze(this@MainActivity, 0L); MediaListenerService.rescheduleDaily(); show(9) } }
        })
        col.addView(h, cardLp())

        col.addView(section("Orden de prioridad"))
        val o = card()
        val order = Daily.order(this)
        order.forEachIndexed { i, id ->
            val arrows = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun arrow(s: String, enabled: Boolean, up: Boolean) = text(s, 16f, if (enabled) ACCENT2 else 0xFF3A3A4A.toInt(), true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = dp(10f); setColor(if (enabled) 0x1A00D4FF else 0x0DFFFFFF) }
                if (enabled) setOnClickListener { Daily.move(this@MainActivity, id, up); show(9) }
            }
            arrows.addView(arrow("▲", i > 0, true), LinearLayout.LayoutParams(dpi(38), dpi(34)))
            arrows.addView(arrow("▼", i < order.size - 1, false), LinearLayout.LayoutParams(dpi(38), dpi(34)).apply { leftMargin = dpi(6) })
            o.addView(row("${i + 1}", Daily.emoji(id) + "  " + Daily.title(id), if (i == 0) "Sale primero" else "Sale después de la anterior", arrows, compact = true))
        }
        col.addView(o, cardLp())

        val t = card()
        t.addView(row("🔋", "Mantener activa", "Hace falta para que salgan al desbloquear: si no, el móvil duerme la app. Deja una notificación fija (puedes ocultarla deslizándola)",
            switch(Prefs.keepAlive(this)) { Prefs.setKeepAlive(this, it); Persistent.update(this); KeepAliveService.sync(this) }))
        t.addView(row("✨", "Probar notificaciones diarias", "Salen ahora, una detrás de otra, en este orden", chev()).apply {
            setOnClickListener {
                val shown = Settings.canDrawOverlays(this@MainActivity) && MediaListenerService.testDaily()
                if (!shown) Toast.makeText(this@MainActivity, "Concede antes los permisos de Inicio y activa alguna", Toast.LENGTH_LONG).show()
            }
        })
        col.addView(t, cardLp())
        col.addView(text(
            "Si al desbloquear tocan varias a la vez, no se pisan: sale la primera y, cuando se cierra, la siguiente. Si estás usando el móvil justo a esa hora, sale en ese momento. «No molestar», silencio, ahorro de batería y carga no las ocultan.",
            12.5f, dimCol, false,
        ).apply { setPadding(dpi(22), dpi(2), dpi(22), dpi(24)) })
        val log = Morning.entries(this).takeLast(8)
        if (log.isNotEmpty()) {
            val fmt = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es"))
            col.addView(section("Registro"))
            val r = card()
            val sp = Prefs.sp(this)
            val hm = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es"))
            val unlock = sp.getLong("last_unlock_at", 0L).takeIf { it > 0 }?.let { hm.format(java.util.Date(it)) } ?: "ninguno todavía"
            val next = sp.getLong("daily_next_at", 0L).takeIf { it > System.currentTimeMillis() }?.let { hm.format(java.util.Date(it)) } ?: "—"
            val poll = sp.getLong("last_unlock_poll_at", 0L).takeIf { it > 0 }?.let { hm.format(java.util.Date(it)) } ?: "ninguno todavía"
            val alive = if (KeepAliveService.running) "sí" else "no"
            r.addView(text("Mantener activa funcionando: $alive\nÚltimo desbloqueo avisado por Android: $unlock\nÚltimo desbloqueo visto por la app: $poll\nPróxima comprobación: $next", 11.5f, 0xFFAAAABB.toInt(), false)
                .apply { setPadding(dpi(18), dpi(14), dpi(18), 0); setLineSpacing(0f, 1.2f) })
            r.addView(text(log.reversed().joinToString("\n") { "${fmt.format(java.util.Date(it.first))}  ${it.second}" },
                11.5f, 0xFF77778A.toInt(), false).apply { setPadding(dpi(18), dpi(14), dpi(18), dpi(14)); setLineSpacing(0f, 1.2f) })
            col.addView(r, cardLp())
        }
        return scroll(col)
    }

    // ------------------------------------------------------------ helpers de UI

    private fun dp(v: Float) = (this as android.content.Context).dp(v)
    private fun dpi(v: Int) = (this as android.content.Context).dpi(v)

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dpi(12)) }
    private fun scroll(v: View) = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(v) }

    private fun text(s: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun header(title: String, sub: String?): View {
        val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(22), dpi(22), dpi(22), dpi(14)) }
        h.addView(text(title, 26f, 0xFFF2F2F5.toInt(), true))
        if (sub != null) h.addView(text(sub, 13.5f, dimCol, false).apply { setPadding(0, dpi(4), 0, 0) })
        return h
    }

    private fun section(s: String) = text(s.uppercase(), 12f, 0xFF7C7CA0.toInt(), true).apply {
        letterSpacing = 0.08f; setPadding(dpi(26), dpi(8), dpi(26), dpi(8))
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { cornerRadius = dp(22f); setColor(cardCol) }
        setPadding(0, dpi(4), 0, dpi(4))
    }

    private fun cardLp() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
        leftMargin = dpi(16); rightMargin = dpi(16); bottomMargin = dpi(14)
    }

    private fun row(icon: String, title: String, sub: String?, trailing: View?, compact: Boolean = false): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            val v = if (compact) 10 else 13
            setPadding(dpi(16), dpi(v), dpi(16), dpi(v))
        }
        val ic = text(icon, 16f, Color.WHITE, false).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = dp(11f); setColor(chipCol) }
        }
        r.addView(ic, LinearLayout.LayoutParams(dpi(36), dpi(36)))
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tx.addView(text(title, 15f, Color.WHITE, true))
        if (sub != null) tx.addView(text(sub, 12f, dimCol, false))
        r.addView(tx, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dpi(14); rightMargin = dpi(8) })
        if (trailing != null) r.addView(trailing)
        return r
    }

    private fun chev() = text("›", 22f, 0xFF555566.toInt(), false)

    private fun switch(on: Boolean, change: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = on
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, 0xFF9A9AB0.toInt()))
        trackTintList = ColorStateList(states, intArrayOf(ACCENT, 0xFF33334A.toInt()))
        setOnCheckedChangeListener { _, c -> change(c) }
    }
}
