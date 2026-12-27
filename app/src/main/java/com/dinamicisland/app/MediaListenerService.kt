package com.dinamicisland.app

import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Servicio de acceso a notificaciones: nos permite leer la sesión multimedia de Spotify
 * (canción, portada, posición) y controlarla.
 */
class MediaListenerService : NotificationListenerService() {
    private var msm: MediaSessionManager? = null
    private var controller: IslandController? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // las que ya estaban puestas no son nuevas
        runCatching { activeNotifications?.forEach { s -> textsOf(s.notification).let { (t, x) -> incoming.isNew(s.key, s.notification, t, x) } } }
        val c = IslandController(this)
        controller = c
        instance = this
        registerReceiver(unlockReceiver, android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_USER_PRESENT); addAction(android.content.Intent.ACTION_SCREEN_ON)
        }, RECEIVER_EXPORTED)   // son avisos protegidos del sistema: ninguna otra app puede mandarlos
        // justo después de actualizar la app suele seguir delante la pantalla del instalador, que tapa la isla:
        // en ese caso se espera un poco (o al próximo desbloqueo)
        val updatedAgo = System.currentTimeMillis() - runCatching { packageManager.getPackageInfo(packageName, 0).lastUpdateTime }.getOrDefault(0L)
        main.postDelayed({ maybeDaily(if (updatedAgo < 3 * 60_000L) "tras actualizar" else "servicio iniciado") },
            if (updatedAgo < 3 * 60_000L) 30_000L else 1500L)
        scheduleNextDaily()
        getSystemService(android.media.AudioManager::class.java).registerAudioPlaybackCallback(playback, main)
        quietCheck()
        Morning.schedulePrefetch(this)
        Persistent.update(this)
        val m = getSystemService(MediaSessionManager::class.java)
        msm = m
        val me = ComponentName(this, MediaListenerService::class.java)
        runCatching {
            m.addOnActiveSessionsChangedListener(sessionsListener, me)
            pick(m.getActiveSessions(me))
        }
    }

    override fun onListenerDisconnected() {
        cleanup()
        // que Android nos vuelva a conectar (si no, no nos enteraríamos de los desbloqueos)
        runCatching { requestRebind(ComponentName(this, MediaListenerService::class.java)) }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        runCatching { getSystemService(android.media.AudioManager::class.java).unregisterAudioPlaybackCallback(playback) }
        main.removeCallbacks(quietOff); main.removeCallbacks(quietTick)
        Quiet.setActive(this, false)
        runCatching { unregisterReceiver(unlockReceiver) }
        main.removeCallbacks(wxRetry); main.removeCallbacks(dailyCheck); main.removeCallbacks(afterUnlock); main.removeCallbacks(unlockPoll); unlockPolling = false; wxBusy = false
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessionsListener) }
        controller?.destroy()
        controller = null
        if (instance === this) instance = null
    }

    // ------------------------------------------------------------ «No molestar» con música

    /** Al empezar la música se calla todo al momento; al pararla se espera un poco (cambios de canción). */
    private val quietOff = Runnable { Quiet.sync(this) }
    private val playback = object : android.media.AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<android.media.AudioPlaybackConfiguration>?) = quietCheck()
    }

    /** Mientras está puesta, se revisa cada poco por si has quitado tu «No molestar» (Android no siempre avisa). */
    private val quietTick: Runnable = object : Runnable {
        override fun run() {
            if (!Quiet.isActive(this@MediaListenerService)) return
            if (getSystemService(android.os.PowerManager::class.java).isInteractive) quietCheck()
            main.postDelayed(this, 15_000)
        }
    }

    private fun quietCheck() {
        main.removeCallbacks(quietOff)
        if (Quiet.musicOn(this)) Quiet.sync(this, true) else main.postDelayed(quietOff, QUIET_OFF_DELAY)
        if (Quiet.isActive(this)) { main.removeCallbacks(quietTick); main.postDelayed(quietTick, 15_000) }
    }

    override fun onInterruptionFilterChanged(interruptionFilter: Int) {
        super.onInterruptionFilterChanged(interruptionFilter)
        quietCheck()
    }

    // ------------------------------------------------------------ notificaciones de otras apps

    private val incoming = Incoming()
    private val removedByUs = HashSet<String>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val c = controller ?: return
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val all = Prefs.notifAll(this)
        if (all) { if (pkg in Prefs.notifMuted(this)) return } else if (pkg !in Prefs.notifApps(this)) return
        val n = sbn.notification ?: return
        // fuera: marcador en directo y otras fijas, resúmenes de grupo
        if ((n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY)) != 0) return
        // fuera: música (Spotify ya sale en la isla), llamadas, alarmas, descargas y avisos del sistema
        if (n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        if (n.category in SKIP_CATEGORIES) return
        // fuera: las silenciosas y las que «No molestar» está ocultando
        val r = Ranking()
        if (currentRanking?.getRanking(sbn.key, r) == true) {
            if (r.importance in 1 until android.app.NotificationManager.IMPORTANCE_DEFAULT) return
            if (!r.matchesInterruptionFilter()) return
        }
        val ex = n.extras
        val (title, text) = textsOf(n)
        if (title.isBlank() && text.isBlank()) return
        // repetidas (publicada otra vez sin nada nuevo) y tus propias respuestas
        if (!incoming.isNew(sbn.key, n, title, text)) {
            // la misma otra vez: si la habíamos quitado nosotros, se vuelve a quitar sin repetirla en la isla
            if (sbn.key in removedByUs && Prefs.notifOnlyIsland(this) && sbn.isClearable) runCatching { cancelNotification(sbn.key) }
            return
        }
        // solo las que llegan con el móvil desbloqueado; las demás quedan apuntadas y no salen luego
        if (!Incoming.unlocked(this)) { removedByUs.remove(sbn.key); return }
        if (Quiet.now(this)) { removedByUs.remove(sbn.key); return }   // «No molestar» con música: nada en la isla

        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName)
        val icon = runCatching { n.getLargeIcon()?.loadDrawable(this)?.let { toBitmap(it) } }.getOrNull()
            ?: runCatching { toBitmap(packageManager.getApplicationIcon(sbn.packageName)) }.getOrNull()
        val pi = n.contentIntent
        val autoCancel = (n.flags and Notification.FLAG_AUTO_CANCEL) != 0
        val onlyIsland = Prefs.notifOnlyIsland(this)
        val key = sbn.key
        val clearable = sbn.isClearable
        fun deliver(fot: FotCard?) {
            val cc = controller ?: return
            val accepted = cc.postNotification(
                IslandNotif(
                    key = key, pkg = pkg, app = app,
                    title = title.ifBlank { app }, text = if (title.isBlank()) "" else text, icon = icon,
                    tap = pi?.let { { open(it); if (autoCancel && !onlyIsland) runCatching { cancelNotification(key) } } },
                    fot = fot,
                ),
            )
            // «Solo en la isla»: se quita la de Android (también su aviso emergente) en cuanto sale en la isla
            if (accepted && onlyIsland && clearable) {
                removedByUs.add(key)
                if (removedByUs.size > 200) removedByUs.clear()
                runCatching { cancelNotification(key) }
            }
        }
        if (pkg == Prefs.FOTMOB) {
            val extra = listOfNotNull(
                ex.getCharSequence(Notification.EXTRA_SUB_TEXT), ex.getCharSequence(Notification.EXTRA_SUMMARY_TEXT),
                ex.getCharSequence(Notification.EXTRA_INFO_TEXT),
            ).joinToString("\n")
            logFotmob(title, text, extra, n.getLargeIcon() != null)
            if (Prefs.fotStyle(this)) {
                val ev = FotmobParser.parse(title, if (extra.isBlank()) text else "$text\n$extra") { h, a -> scores[scoreKey(h, a)] }
                if (ev != null) {
                    rememberScore(ev)
                    // los escudos pueden tardar un poco la primera vez (luego quedan guardados)
                    io.execute {
                        val card = runCatching { FotCards.build(this, ev, network = true) }.getOrNull()
                        main.post { deliver(card) }
                    }
                    return
                }
            }
        }
        deliver(null)
    }

    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()

    // ------------------------------------------------------------ tiempo de la mañana

    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            // con bloqueo esperamos al desbloqueo; sin bloqueo vale con encender la pantalla
            if (i.action == android.content.Intent.ACTION_SCREEN_ON &&
                getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) return
            wxRetries = 0
            Prefs.sp(c).edit().putLong("last_unlock_at", System.currentTimeMillis()).apply()
            Persistent.update(c)          // por si la quitaste deslizando
            // justo al desbloquear Android aún puede decir que está bloqueado (animación de desbloqueo): se espera un poco
            unlockTries = 0
            main.removeCallbacks(afterUnlock)
            main.postDelayed(afterUnlock, 700)
        }
    }

    private var unlockPolling = false
    private val unlockPoll: Runnable = object : Runnable {
        override fun run() {
            if (Daily.due(this@MediaListenerService).isEmpty()) { unlockPolling = false; return }
            val locked = !getSystemService(android.os.PowerManager::class.java).isInteractive ||
                getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
            if (locked) { main.postDelayed(this, 1500); return }
            unlockPolling = false
            Prefs.sp(this@MediaListenerService).edit().putLong("last_unlock_poll_at", System.currentTimeMillis()).apply()
            maybeDaily("desbloqueo")
        }
    }

    internal var unlockTries = 0
    internal val afterUnlock: Runnable = object : Runnable {
        override fun run() {
            val locked = !getSystemService(android.os.PowerManager::class.java).isInteractive ||
                getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
            if (locked && unlockTries++ < 8) { main.postDelayed(this, 600); return }
            if (locked) Morning.log(this@MediaListenerService, "Desbloqueo detectado, pero Android sigue diciendo que está bloqueado")
            maybeDaily("desbloqueo")
        }
    }

    private var wxBusy = false
    private var wxRetries = 0
    private val wxRetry = Runnable { maybeDaily("reintento") }
    fun retryDaily() { main.removeCallbacks(wxRetry); main.postDelayed(wxRetry, 30_000) }
    private val dailyCheck = Runnable { maybeDaily("a su hora") }

    /**
     * Notificaciones diarias: cada una sale la primera vez que desbloqueas el móvil a partir de su hora
     * (el tiempo a las 5:00, el día de estudio de Pausa a la que elijas). Si tocan varias a la vez,
     * salen una detrás de otra en el orden de prioridad de los ajustes.
     */
    internal fun maybeDaily(why: String) {
        if (wxBusy) return
        val locked = !getSystemService(android.os.PowerManager::class.java).isInteractive ||
            getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
        if (locked) {
            if (Daily.due(this).isNotEmpty()) {
                if (why == "a su hora") Morning.log(this, "Es la hora, pero el móvil está bloqueado: sale al desbloquear")
                // por si el aviso de desbloqueo no llega: se mira cada poco si ya está desbloqueado
                if (!unlockPolling) { unlockPolling = true; main.postDelayed(unlockPoll, 1500) }
            }
            return
        }
        val due = Daily.due(this)
        if (due.isEmpty()) {
            if (why == "a su hora" || why == "hora cambiada") Daily.order(this).filter { Daily.enabled(this, it) }.forEach {
                Morning.log(this, "${Daily.title(it)}: no sale (${Daily.whyNot(this, it)})")
            }
            scheduleNextDaily(); return
        }
        // con una diaria puesta (o a medio abrir) no se vuelve a pedir lo mismo: se mira luego
        if (controller?.hasDaily() == true) { retryDaily(); return }
        if (Daily.STUDY in due) Morning.log(this, "Día de estudio ($why)")
        wxBusy = true
        main.removeCallbacks(wxRetry)
        if (Daily.WX in due) Morning.log(this, "Tiempo de la mañana ($why)")
        // deja que termine la animación del desbloqueo antes de abrir la isla
        main.postDelayed({ runDaily(due, 0, force = false) }, 1200)
    }

    /** Muestra [list] en orden: cada una se pone en la cola de la isla cuando la anterior ya está puesta. */
    private fun runDaily(list: List<String>, i: Int, force: Boolean) {
        if (i >= list.size) { wxBusy = false; if (!force) scheduleNextDaily(); return }
        when (list[i]) {
            Daily.WX -> {
                controller?.pendingDailyWx = !force
                showWeather(this) { ok, reason ->
                    if (ok) {
                        wxRetries = 0
                        if (force) Morning.log(this, "Prueba: mostrado en la isla")
                    } else {
                        controller?.pendingDailyWx = false
                        Morning.log(this, "Tiempo: no se pudo mostrar (${reason ?: "motivo desconocido"})")
                        // se reintenta solo mientras sigas con el móvil (y en el próximo desbloqueo)
                        if (!force && wxRetries++ < 10) main.postDelayed(wxRetry, 30_000)
                    }
                    runDaily(list, i + 1, force)
                }
            }
            else -> {
                controller?.pendingDailyStudy = !force
                val ok = post(Pausa.studyNotif(this))
                if (!ok) {
                    controller?.pendingDailyStudy = false
                    val why = controller?.lastReject ?: "El servicio de la isla no está activo"
                    Morning.log(this, "Día de estudio: no se pudo mostrar ($why)")
                    // como el tiempo: se reintenta mientras sigas con el móvil, y en el próximo desbloqueo
                    if (!force && wxRetries++ < 10) main.postDelayed(wxRetry, 30_000)
                }
                runDaily(list, i + 1, force)
            }
        }
    }

    /** «Recuérdamelo»: vuelve a mirar las diarias a esa hora (y en cada desbloqueo). */
    fun scheduleDailyCheck(at: Long) {
        main.removeCallbacks(dailyCheck)
        main.postDelayed(dailyCheck, (at - System.currentTimeMillis()).coerceAtLeast(1000L) + 500L)
    }

    /**
     * Si estás usando el móvil justo a la hora de una diaria, sale sin tener que bloquear y desbloquear.
     * (Si la pantalla está apagada no pasa nada: sale al desbloquear.)
     */
    fun scheduleNextDaily() {
        val now = System.currentTimeMillis()
        val next = Daily.ALL.filter { Daily.enabled(this, it) }.mapNotNull { id ->
            val snooze = if (id == Daily.STUDY) Prefs.pausaSnooze(this) else 0L
            if (snooze > now) snooze else Daily.nextAt(Daily.at(this, id), now)
        }.minOrNull() ?: return
        scheduleDailyCheck(next)
        Prefs.sp(this).edit().putLong("daily_next_at", next).apply()
        // también con una alarma del sistema: el temporizador interno se para si el móvil entra en reposo
        runCatching {
            val pi = android.app.PendingIntent.getBroadcast(this, 7, android.content.Intent(this, DailyAlarmReceiver::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            getSystemService(android.app.AlarmManager::class.java).setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, next + 1000, pi)
        }
    }

    /** Pone una notificación propia en la isla. */
    fun post(n: IslandNotif): Boolean = controller?.postNotification(n) ?: false

    internal val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Guarda las últimas notificaciones de FotMob tal cual llegan (para ajustar el lector). */
    private fun logFotmob(title: String, text: String, extra: String, largeIcon: Boolean) {
        val sp = Prefs.sp(this)
        val arr = runCatching { org.json.JSONArray(sp.getString("fot_log", "[]")) }.getOrDefault(org.json.JSONArray())
        val o = org.json.JSONObject().put("t", title).put("x", text).put("e", extra).put("i", largeIcon)
            .put("at", System.currentTimeMillis())
        val out = org.json.JSONArray().put(o)
        for (i in 0 until minOf(arr.length(), 19)) out.put(arr.get(i))
        sp.edit().putString("fot_log", out.toString()).apply()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key !in removedByUs) incoming.forget(sbn.key)
    }

    private fun textsOf(n: Notification): Pair<String, String> {
        val ex = n.extras
        return ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty() to
            (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
    }

    /** Abre la app en una pestaña (al tocar la tarjeta del tiempo). */
    fun openApp(tab: Int) {
        val i = android.content.Intent(this, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("tab", tab).putExtra("from_island", true)
        open(PendingIntent.getActivity(this, tab, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    /** Abre la notificación (como si la tocaras en la barra de notificaciones). */
    private fun open(pi: PendingIntent) {
        runCatching {
            val opts = if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
            } else null
            pi.send(this, 0, null, null, null, null, opts)
        }
    }

    private fun toBitmap(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val w = d.intrinsicWidth.takeIf { it > 0 } ?: 128
        val h = d.intrinsicHeight.takeIf { it > 0 } ?: 128
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        d.setBounds(0, 0, w, h); d.draw(cv)
        return b
    }

    private fun pick(list: List<MediaController>?) {
        controller?.setController(list?.firstOrNull { it.packageName == IslandController.SPOTIFY })
    }

    companion object {
        private const val QUIET_OFF_DELAY = 4000L
        /** Tras cambiar el ajuste: encender o apagar ya la regla de silencio. */
        fun quietSync() { instance?.let { Quiet.sync(it) } }
        @Volatile var instance: MediaListenerService? = null
        /** Color de la portada que suena, o null sin música o con «Color según la portada» apagado. */
        fun coverAccent(): Int? = instance?.controller?.coverAccent()
        fun song(): Triple<String, String, android.graphics.Bitmap>? = instance?.controller?.song()
        fun status(): String? = instance?.controller?.hiddenReason()
        fun setPreview(on: Boolean) { instance?.controller?.setPreview(on) }

        /** Notificación de prueba desde los ajustes. Devuelve false si el servicio no está activo. */
        fun testNotification(icon: Bitmap?): Boolean {
            val c = instance?.controller ?: return false
            c.postNotification(
                IslandNotif(
                    key = "test-" + System.currentTimeMillis(), pkg = "test", app = "Prueba",
                    title = "⚽ ¡Gol! Local 2 - 1 Visitante",
                    text = "Así se verán tus notificaciones en la isla. Toca fuera para cerrarla.", icon = icon, tap = null,
                ),
            )
            return true
        }
        /** Al abrir la app vuelve la isla que se quitó deslizando. */
        /** Toque en la notificación fija. */
        fun summon() { instance?.controller?.summon() }

        /** Botón de prueba: todas las diarias activas, en su orden, aunque ya hayan salido hoy. */
        fun testDaily(): Boolean {
            val s = instance ?: return false
            val list = Daily.order(s).filter { Daily.enabled(s, it) }
            if (list.isEmpty()) return false
            s.runDaily(list, 0, force = true)
            return true
        }

        /** Desbloqueo avisado desde otro sitio (servicio que la mantiene activa). */
        fun onUnlock(src: String) {
            val s = instance ?: return
            Prefs.sp(s).edit().putLong("last_unlock_at", System.currentTimeMillis()).apply()
            s.unlockTries = 0; s.main.removeCallbacks(s.afterUnlock)
            s.main.postDelayed(s.afterUnlock, 700)
        }

        /** Comprobar ahora si toca alguna diaria (alarma, al abrir la app...). */
        fun checkDaily(why: String) { instance?.let { s -> s.main.post { s.maybeDaily(why) } } }

        /** Tras cambiar una hora en los ajustes. */
        fun rescheduleDaily() {
            val s = instance ?: return
            s.scheduleNextDaily()
            // si la nueva hora ya ha pasado, sale enseguida
            s.main.postDelayed({ s.maybeDaily("hora cambiada") }, 1500)
        }

        fun testStudy(): Boolean = instance?.post(Pausa.studyNotif(instance!!)) ?: false

        fun petUpdated(b: android.graphics.Bitmap?) { instance?.controller?.petUpdated(b) }

        fun restoreIsland() {
            if (!IslandController.swipedAway) return
            IslandController.swipedAway = false
            instance?.controller?.evaluate()
        }

        private val SKIP_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM,
            Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE, Notification.CATEGORY_SYSTEM,
            Notification.CATEGORY_STATUS, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_STOPWATCH,
        )

        /**
         * Descarga el tiempo del lugar elegido y lo muestra en la isla. Si no hay red usa el
         * guardado de hoy. [done] dice si llegó a mostrarse.
         */
        fun showWeather(ctx: android.content.Context, done: ((Boolean, String?) -> Unit)? = null) {
            val app = ctx.applicationContext
            val place = Prefs.wxPlace(app) ?: run { done?.invoke(false, "No hay lugar elegido"); return }
            Thread {
                // al desbloquear la red puede tardar unos segundos en volver
                waitForNetwork(app, 12_000)
                var f: Forecast? = null
                var err: String? = null
                for (attempt in 0 until 3) {
                    val r = runCatching { Weather.fetch(app, place) }
                    f = r.getOrNull()
                    if (f != null) break
                    err = r.exceptionOrNull()?.message
                    Thread.sleep(2500)
                }
                // sin red: la previsión de hoy que se descargó de madrugada
                if (f == null) f = Weather.cached(app, place)?.takeIf { it.date == Morning.today() }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    val c = instance?.controller
                    val fc = f
                    if (c == null) { done?.invoke(false, "El servicio de la isla no está activo"); return@post }
                    if (fc == null) { done?.invoke(false, "Sin conexión y sin previsión guardada de hoy (${err ?: "?"})"); return@post }
                    val tap = { instance?.openApp(7) ; Unit }
                    val ok = c.postNotification(IslandNotif("wx", "weather", "Tiempo", fc.place.name, "", null, tap, wx = fc))
                    done?.invoke(ok, if (ok) null else c.lastReject)
                }
            }.start()
        }

        private fun waitForNetwork(c: android.content.Context, maxMs: Long) {
            val cm = c.getSystemService(android.net.ConnectivityManager::class.java) ?: return
            val end = System.currentTimeMillis() + maxMs
            while (System.currentTimeMillis() < end) {
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                if (caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                Thread.sleep(500)
            }
        }

        /** Último marcador de cada partido (para saber quién marca cuando la notificación no lo dice). */
        private val scores = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()
        private fun scoreKey(h: String, a: String) = FotmobParser.norm(h) + "|" + FotmobParser.norm(a)
        private fun rememberScore(e: FotEvent) {
            if (e.home != null && e.away != null && e.homeScore != null && e.awayScore != null) scores[scoreKey(e.home, e.away)] = e.homeScore to e.awayScore
        }

        /** Notificación de prueba con el diseño de FotMob. */
        fun testFotmob(ctx: android.content.Context, kind: FotKind): Boolean {
            val c = instance?.controller ?: return false
            val ev = when (kind) {
                FotKind.GOAL -> FotEvent(kind, "Real Madrid", "FC Barcelona", 2, 1, "Vinícius Júnior  78'", true)
                FotKind.RED_CARD -> FotEvent(kind, "Real Madrid", "FC Barcelona", 2, 1, "Ronald Araújo  64'", null)
                FotKind.PENALTY_MISSED -> FotEvent(kind, "Real Madrid", "FC Barcelona", 2, 1, "Robert Lewandowski  81'", null)
                FotKind.HALF_TIME -> FotEvent(kind, "Real Madrid", "FC Barcelona", 1, 1, null, null)
                else -> FotEvent(FotKind.KICK_OFF, "Real Madrid", "FC Barcelona", 0, 0, null, null)
            }
            val app = ctx.applicationContext
            Thread {
                val card = runCatching { FotCards.build(app, ev, network = true) }.getOrNull()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    c.postNotification(IslandNotif("test-fot-" + System.currentTimeMillis(), "test", "FotMob", "FotMob", "", null, null, card))
                }
            }.start()
            return true
        }

        fun activeModes(): List<Mode> = instance?.controller?.detector?.activeModes() ?: emptyList()
    }
}
