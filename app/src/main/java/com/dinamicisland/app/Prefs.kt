package com.dinamicisland.app

import android.content.Context
import android.content.SharedPreferences

/** Modos del teléfono que la app sabe detectar. */
enum class Mode(
    val key: String,
    val title: String,
    val subtitle: String,
    val emoji: String,
    val defaultShow: Boolean,
) {
    GAME("game", "Modo juego", "Moto Gametime o un juego abierto", "🎮", false),
    DND("dnd", "No molestar", "", "🌙", true),
    BEDTIME("bedtime", "Hora de dormir", "No molestar de 22:00 a 8:00", "😴", false),
    SAVER("saver", "Ahorro de batería", "", "🔋", true),
    AIRPLANE("airplane", "Modo avión", "", "✈️", true),
    SILENT("silent", "Silencio / vibración", "", "🔕", true),
    CAR("car", "Conducción / Android Auto", "", "🚗", false),
    FULLSCREEN("fullscreen", "Pantalla completa", "Vídeos, fotos, apps en horizontal", "📺", false),
    CHARGING("charging", "Cargando", "", "⚡", true),
}

object Prefs {
    private const val NAME = "dinamic_island"

    fun sp(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun enabled(c: Context) = sp(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()

    /** Mostrar u ocultar la letra en la isla (botón dentro de la isla expandida). */
    fun lyricsVisible(c: Context) = sp(c).getBoolean("lyrics_visible", true)
    fun setLyricsVisible(c: Context, v: Boolean) = sp(c).edit().putBoolean("lyrics_visible", v).apply()

    /** Letra animada (escenas) en vez de la lista de frases, con la isla abierta. Si el móvil tiene quitadas las animaciones, empieza apagada. */
    fun lyricStage(c: Context) = sp(c).getBoolean("lyrics_stage", android.animation.ValueAnimator.areAnimatorsEnabled())
    fun setLyricStage(c: Context, v: Boolean) = sp(c).edit().putBoolean("lyrics_stage", v).apply()

    fun lyrics(c: Context) = sp(c).getBoolean("lyrics", true)
    fun setLyrics(c: Context, v: Boolean) = sp(c).edit().putBoolean("lyrics", v).apply()

    /** Desplazamiento vertical en dp (-20..60). */
    fun offsetDp(c: Context) = sp(c).getInt("offset_dp", 0)
    fun setOffsetDp(c: Context, v: Int) = sp(c).edit().putInt("offset_dp", v).apply()

    /** Desplazamiento horizontal en dp (-120..120). */
    fun offsetXDp(c: Context) = sp(c).getInt("offset_x_dp", 0)
    fun setOffsetXDp(c: Context, v: Int) = sp(c).edit().putInt("offset_x_dp", v).apply()

    /** Ancho de la isla compacta en % (70..150). */
    fun widthPct(c: Context) = sp(c).getInt("width_pct", 100)
    fun setWidthPct(c: Context, v: Int) = sp(c).edit().putInt("width_pct", v).apply()

    /** Alto de la isla compacta en % (80..140). */
    fun heightPct(c: Context) = sp(c).getInt("height_pct", 100)
    fun setHeightPct(c: Context, v: Int) = sp(c).edit().putInt("height_pct", v).apply()

    /** Colorear la isla con el color de la portada. */
    /** Tema de las pantallas de la app (id de Palette). */
    fun theme(c: Context): String = sp(c).getString("app_theme", null) ?: "noche"
    fun setTheme(c: Context, v: String) = sp(c).edit().putString("app_theme", v).apply()
    fun artColor(c: Context) = sp(c).getBoolean("art_color", true)
    fun setArtColor(c: Context, v: Boolean) = sp(c).edit().putBoolean("art_color", v).apply()

    fun resetGeometry(c: Context) = sp(c).edit()
        .remove("offset_dp").remove("offset_x_dp").remove("width_pct").remove("height_pct").apply()

    fun excluded(c: Context): Set<String> = sp(c).getStringSet("excluded", emptySet()) ?: emptySet()
    fun setExcluded(c: Context, pkg: String, exclude: Boolean) {
        val s = HashSet(excluded(c))
        if (exclude) s.add(pkg) else s.remove(pkg)
        sp(c).edit().putStringSet("excluded", s).apply()
    }

    /** Juegos marcados a mano y juegos detectados que el usuario ha desmarcado. */
    fun gamesAdded(c: Context): Set<String> = sp(c).getStringSet("games_add", emptySet()) ?: emptySet()
    fun gamesRemoved(c: Context): Set<String> = sp(c).getStringSet("games_remove", emptySet()) ?: emptySet()
    fun setGame(c: Context, pkg: String, on: Boolean) {
        val add = HashSet(gamesAdded(c)); val rem = HashSet(gamesRemoved(c))
        if (on) { add.add(pkg); rem.remove(pkg) } else { add.remove(pkg); rem.add(pkg) }
        sp(c).edit().putStringSet("games_add", add).putStringSet("games_remove", rem).apply()
    }

    const val FOTMOB = "com.mobilefootie.wc2010"

    /** Notificaciones en la isla: activadas y de qué apps (FotMob por defecto). */
    fun notifEnabled(c: Context) = sp(c).getBoolean("notif_enabled", true)
    fun setNotifEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("notif_enabled", v).apply()
    fun notifApps(c: Context): Set<String> = sp(c).getStringSet("notif_apps", setOf(FOTMOB)) ?: setOf(FOTMOB)
    fun setNotifApp(c: Context, pkg: String, on: Boolean) {
        val s = HashSet(notifApps(c))
        if (on) s.add(pkg) else s.remove(pkg)
        sp(c).edit().putStringSet("notif_apps", s).apply()
    }

    /** Sustituir todas: sale cualquier app salvo las silenciadas en [notifMuted]. */
    fun notifAll(c: Context) = sp(c).getBoolean("notif_all", false)
    fun setNotifAll(c: Context, v: Boolean) = sp(c).edit().putBoolean("notif_all", v).apply()
    fun notifMuted(c: Context): Set<String> = sp(c).getStringSet("notif_muted", emptySet()) ?: emptySet()
    fun setNotifMuted(c: Context, pkg: String, muted: Boolean) {
        val s = HashSet(notifMuted(c))
        if (muted) s.add(pkg) else s.remove(pkg)
        sp(c).edit().putStringSet("notif_muted", s).apply()
    }

    /** Solo en la isla: se quita la notificación de Android (aviso emergente y barra) al mostrarla. */
    fun notifOnlyIsland(c: Context) = sp(c).getBoolean("notif_only_island", false)
    fun setNotifOnlyIsland(c: Context, v: Boolean) = sp(c).edit().putBoolean("notif_only_island", v).apply()

    /** Mantener la app activa para que se entere de los desbloqueos (diarias). */
    fun keepAlive(c: Context) = sp(c).getBoolean("keep_alive", true)
    fun setKeepAlive(c: Context, v: Boolean) = sp(c).edit().putBoolean("keep_alive", v).apply()

    /** «No molestar» con música: ninguna notificación, ni en la isla ni en Android (ver [Quiet]). */
    fun quietMusic(c: Context) = sp(c).getBoolean("quiet_music", true)
    fun setQuietMusic(c: Context, v: Boolean) = sp(c).edit().putBoolean("quiet_music", v).apply()
    fun quietRuleId(c: Context): String? = sp(c).getString("quiet_rule_id", null)
    fun setQuietRuleId(c: Context, v: String) = sp(c).edit().putString("quiet_rule_id", v).apply()

    /** Con música: cerrar a una bolita, cambiar de color, mostrar 3 s y volver a la música. */
    fun notifBall(c: Context) = sp(c).getBoolean("notif_ball", true)
    fun setNotifBall(c: Context, v: Boolean) = sp(c).edit().putBoolean("notif_ball", v).apply()

    /** Diseño propio para FotMob (marcador con escudos, roja, penalti...). */
    fun fotStyle(c: Context) = sp(c).getBoolean("fot_style", true)
    fun setFotStyle(c: Context, v: Boolean) = sp(c).edit().putBoolean("fot_style", v).apply()
    fun fotLog(c: Context): String = sp(c).getString("fot_log", "[]") ?: "[]"

    /** Velocidad de la bolita en % (50 = lenta, 100 = normal, 200 = rápida). */
    fun ballSpeed(c: Context) = sp(c).getInt("ball_speed", 100)
    fun setBallSpeed(c: Context, v: Int) = sp(c).edit().putInt("ball_speed", v).apply()

    /** Tiempo: lugar elegido, resumen en la isla y último día en que salió. */
    fun wxPlace(c: Context): Place? = runCatching { Place.fromJson(org.json.JSONObject(sp(c).getString("wx_place", null) ?: return null)) }.getOrNull()
    fun setWxPlace(c: Context, p: Place) = sp(c).edit().putString("wx_place", p.toJson().toString()).apply()
    fun wxIsland(c: Context) = sp(c).getBoolean("wx_island", true)
    fun setWxIsland(c: Context, v: Boolean) = sp(c).edit().putBoolean("wx_island", v).apply()
    /** En el modo reloj, la píldora muestra el tiempo en vez de la hora. */
    fun clockPillWeather(c: Context) = sp(c).getBoolean("clock_pill_wx", false)
    fun setClockPillWeather(c: Context, v: Boolean) = sp(c).edit().putBoolean("clock_pill_wx", v).apply()
    /** Notificación permanente para sacar la isla. */
    fun persistentNotif(c: Context) = sp(c).getBoolean("persist_notif", true)
    fun setPersistentNotif(c: Context, v: Boolean) = sp(c).edit().putBoolean("persist_notif", v).apply()
    fun wxOnOpen(c: Context) = sp(c).getBoolean("wx_open", true)
    fun setWxOnOpen(c: Context, v: Boolean) = sp(c).edit().putBoolean("wx_open", v).apply()

    fun showInMode(c: Context, m: Mode) = sp(c).getBoolean("mode_" + m.key, m.defaultShow)
    fun setShowInMode(c: Context, m: Mode, v: Boolean) = sp(c).edit().putBoolean("mode_" + m.key, v).apply()

    // ------------------------------------------------------------ notificaciones diarias y Pausa (2.8)

    /** Hora (minutos desde las 00:00) a partir de la que sale el tiempo de la mañana. */
    fun wxAt(c: Context) = sp(c).getInt("wx_at", Morning.HOUR * 60)
    fun setWxAt(c: Context, v: Int) = sp(c).edit().putInt("wx_at", v).apply()
    /** Orden de prioridad de las notificaciones diarias («wx,pausa»). */
    fun dailyOrder(c: Context): String = sp(c).getString("daily_order", "wx,pausa") ?: "wx,pausa"
    fun setDailyOrder(c: Context, v: String) = sp(c).edit().putString("daily_order", v).apply()
    /** Avisos de Loomy (Pausa) en la isla. */
    fun pausaPet(c: Context) = sp(c).getBoolean("pausa_pet", true)
    fun setPausaPet(c: Context, v: Boolean) = sp(c).edit().putBoolean("pausa_pet", v).apply()
    /** Tarjeta diaria para elegir los horarios de estudio. */
    fun pausaDaily(c: Context) = sp(c).getBoolean("pausa_daily", true)
    fun setPausaDaily(c: Context, v: Boolean) = sp(c).edit().putBoolean("pausa_daily", v).apply()
    fun pausaAt(c: Context) = sp(c).getInt("pausa_at", 21 * 60)
    fun setPausaAt(c: Context, v: Int) = sp(c).edit().putInt("pausa_at", v).apply()
    /** Los horarios que eliges son para el día siguiente. */
    fun pausaNextDay(c: Context) = sp(c).getBoolean("pausa_next_day", true)
    fun setPausaNextDay(c: Context, v: Boolean) = sp(c).edit().putBoolean("pausa_next_day", v).apply()
    /** «Recuérdamelo»: cuándo vuelve a salir la tarjeta de estudio (0 = nunca). */
    fun pausaSnooze(c: Context) = sp(c).getLong("pausa_snooze_at", 0L)
    fun setPausaSnooze(c: Context, v: Long) = sp(c).edit().putLong("pausa_snooze_at", v).apply()
}
