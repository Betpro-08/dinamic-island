package com.dinamicisland.app

import android.content.Context
import java.util.Calendar

/**
 * Notificaciones diarias de la isla: el tiempo de la mañana y el día de estudio de Pausa.
 * Cada una sale la primera vez que desbloqueas el móvil a partir de su hora. Si al desbloquear
 * hay varias pendientes, salen una detrás de otra en el orden de prioridad elegido.
 */
object Daily {
    const val WX = "wx"
    const val STUDY = "pausa"
    val ALL = listOf(WX, STUDY)

    fun title(id: String) = if (id == WX) "Tiempo de la mañana" else "Día de estudio (Pausa)"
    fun emoji(id: String) = if (id == WX) "☀" else "📚"

    fun order(c: Context): List<String> {
        val saved = Prefs.dailyOrder(c).split(',').map { it.trim() }.filter { it in ALL }.distinct()
        return saved + ALL.filter { it !in saved }
    }

    fun move(c: Context, id: String, up: Boolean) {
        val o = order(c).toMutableList()
        val i = o.indexOf(id)
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in o.indices) return
        o[i] = o[j]; o[j] = id
        Prefs.setDailyOrder(c, o.joinToString(","))
    }

    /** Hora a partir de la que sale (minutos desde las 00:00). */
    fun at(c: Context, id: String) = if (id == WX) Prefs.wxAt(c) else Prefs.pausaAt(c)

    fun enabled(c: Context, id: String) = when (id) {
        WX -> Prefs.wxIsland(c) && Prefs.wxPlace(c) != null
        else -> Prefs.pausaDaily(c) && Pausa.installed(c)
    }

    /** Hoy y a esta hora: si cambias la hora, vuelve a salir (sin límite de una al día). */
    private fun slot(c: Context, id: String) = "${Morning.today()}@${at(c, id)}"
    private fun slotKey(id: String) = if (id == WX) "wx_done_slot" else "pausa_done_slot"

    fun doneToday(c: Context, id: String) = Prefs.sp(c).getString(slotKey(id), null) == slot(c, id)

    fun markDone(c: Context, id: String) {
        val k = if (id == WX) "wx_last_day" else "pausa_last_day"
        Prefs.sp(c).edit().putString(k, Morning.today()).putString(slotKey(id), slot(c, id)).apply()
        if (id == STUDY) Prefs.setPausaSnooze(c, 0L)
    }

    /** Por qué no sale ahora (para el registro). */
    fun whyNot(c: Context, id: String, nowMin: Int = nowMin(), now: Long = System.currentTimeMillis()): String {
        val snooze = if (id == STUDY) Prefs.pausaSnooze(c) else 0L
        return when {
            !enabled(c, id) -> "desactivada"
            snooze > now -> "pospuesta con «Recuérdamelo» hasta las " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(snooze))
            nowMin < at(c, id) -> "aún no son las ${fmt(at(c, id))}"
            doneToday(c, id) -> "ya salió hoy a las ${fmt(at(c, id))}"
            else -> "toca"
        }
    }

    fun nowMin(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** Las que tocan ahora, ya en orden de prioridad. */
    fun due(c: Context, nowMin: Int = nowMin(), now: Long = System.currentTimeMillis()): List<String> = order(c).filter { id ->
        if (!enabled(c, id)) return@filter false
        val snooze = if (id == STUDY) Prefs.pausaSnooze(c) else 0L
        (snooze in 1..now) || (nowMin >= at(c, id) && !doneToday(c, id) && snooze == 0L)
    }

    fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)

    /** Próximo instante en que el reloj marca [min] (hoy, o mañana si ya ha pasado). */
    fun nextAt(min: Int, now: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, min / 60); set(Calendar.MINUTE, min % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }
}

/** Alarma a la hora de una diaria: si estás usando el móvil, sale en ese momento (aunque el sistema esté en reposo). */
class DailyAlarmReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(c: Context, i: android.content.Intent) {
        MediaListenerService.checkDaily("a su hora")
    }
}
