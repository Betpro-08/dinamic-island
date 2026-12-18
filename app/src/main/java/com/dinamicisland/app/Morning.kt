package com.dinamicisland.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Resumen del tiempo por la mañana: descarga la previsión 20 min antes de su hora (5:00 por defecto) (para tenerla
 * aunque al desbloquear aún no haya red) y guarda un registro de lo que pasa.
 */
object Morning {
    private const val JOB_ID = 7105
    const val HOUR = 5

    /** Programa la descarga de madrugada (20 min antes del resumen) con red. Se puede llamar las veces que haga falta. */
    fun schedulePrefetch(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        if (Prefs.wxPlace(c) == null || !Prefs.wxIsland(c)) { js.cancel(JOB_ID); return }
        val now = Calendar.getInstance()
        val at = (now.clone() as Calendar).apply {
            // 20 minutos antes de la hora del resumen (4:40 si sale a las 5:00)
            val m = (Prefs.wxAt(c) - 20).coerceAtLeast(0)
            set(Calendar.HOUR_OF_DAY, m / 60); set(Calendar.MINUTE, m % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val pending = js.getPendingJob(JOB_ID)
        val wanted = at.timeInMillis - now.timeInMillis
        // ya hay uno para esa misma madrugada
        if (pending != null && Prefs.sp(c).getLong("wx_job_at", 0) == at.timeInMillis) return
        val info = JobInfo.Builder(JOB_ID, ComponentName(c, WxPrefetchJob::class.java))
            .setMinimumLatency(wanted)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(info) }.onSuccess { Prefs.sp(c).edit().putLong("wx_job_at", at.timeInMillis).apply() }
    }

    fun log(c: Context, msg: String) {
        val sp = Prefs.sp(c)
        val arr = runCatching { JSONArray(sp.getString("wx_log", "[]")) }.getOrDefault(JSONArray())
        arr.put(JSONObject().put("at", System.currentTimeMillis()).put("m", msg))
        val keep = JSONArray()
        for (i in maxOf(0, arr.length() - 20) until arr.length()) keep.put(arr.get(i))
        sp.edit().putString("wx_log", keep.toString()).apply()
    }

    fun entries(c: Context): List<Pair<Long, String>> = runCatching {
        val arr = JSONArray(Prefs.sp(c).getString("wx_log", "[]"))
        (0 until arr.length()).map { arr.getJSONObject(it).let { o -> o.getLong("at") to o.getString("m") } }
    }.getOrDefault(emptyList())

    fun today(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun doneToday(c: Context) = Prefs.sp(c).getString("wx_last_day", null) == today()
}

/** Descarga de madrugada: deja guardada la previsión del día. */
class WxPrefetchJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            val place = Prefs.wxPlace(app)
            if (place != null) {
                val r = runCatching { Weather.fetch(app, place) }
                Morning.log(app, if (r.isSuccess) "Previsión del día descargada" else "Descarga de madrugada fallida: ${r.exceptionOrNull()?.message}")
            }
            Prefs.sp(app).edit().remove("wx_job_at").apply()
            Morning.schedulePrefetch(app)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
