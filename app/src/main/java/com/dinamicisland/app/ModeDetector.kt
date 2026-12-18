package com.dinamicisland.app

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.UiModeManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import java.util.Calendar

/** Detecta qué modos del teléfono están activos y qué app está en primer plano. */
class ModeDetector(private val ctx: Context) {
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private val pm = ctx.getSystemService(PowerManager::class.java)
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val ui = ctx.getSystemService(UiModeManager::class.java)
    private val bm = ctx.getSystemService(BatteryManager::class.java)
    private val usm = ctx.getSystemService(UsageStatsManager::class.java)

    /** Lo rellena la ventana sonda de IslandController. */
    @Volatile var fullscreen = false

    var foregroundPkg: String? = null
        private set
    private var lastQuery = 0L

    fun updateForeground() {
        if (!hasUsageAccess(ctx)) return
        val now = System.currentTimeMillis()
        val from = if (lastQuery == 0L) now - 60 * 60_000 else lastQuery - 2000
        val events = usm.queryEvents(from, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) foregroundPkg = e.packageName
        }
        lastQuery = now
    }

    /** ¿Es un juego? Lo que marque el usuario manda; si no, se detecta automáticamente. */
    fun isGame(pkg: String?): Boolean {
        if (pkg == null) return false
        if (pkg in Prefs.gamesAdded(ctx)) return true
        if (pkg in Prefs.gamesRemoved(ctx)) return false
        return autoGame(ctx, pkg)
    }

    fun isActive(m: Mode): Boolean = try {
        when (m) {
            Mode.GAME -> isGame(foregroundPkg)
            Mode.DND -> dnd()
            Mode.BEDTIME -> dnd() && Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it >= 22 || it < 8 }
            Mode.SAVER -> pm.isPowerSaveMode
            Mode.AIRPLANE -> Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
            Mode.SILENT -> am.ringerMode != AudioManager.RINGER_MODE_NORMAL
            Mode.CAR -> ui.currentModeType == Configuration.UI_MODE_TYPE_CAR
            Mode.FULLSCREEN -> fullscreen ||
                ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            Mode.CHARGING -> bm.isCharging
        }
    } catch (e: Exception) {
        false
    }

    fun activeModes(): List<Mode> = Mode.entries.filter { isActive(it) }

    private fun dnd(): Boolean {
        val f = nm.currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    companion object {
        private val gameCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

        /** Motores de juego: si la app trae una de estas librerías, casi seguro que es un juego. */
        private val ENGINE_LIBS = listOf(
            "libunity.so", "libil2cpp.so", "libUE4.so", "libUnreal.so", "libcocos2dcpp.so", "libcocos2djs.so",
            "libcocos.so", "libgodot_android.so", "libg.so", "libgdx.so", "libyoyo.so", "libsdl2.so", "libmain.so",
        )

        /** Detección automática: categoría «juego» declarada o motor de juego dentro del APK. */
        fun autoGame(c: Context, pkg: String): Boolean = gameCache.getOrPut(pkg) {
            try {
                val ai = c.packageManager.getApplicationInfo(pkg, 0)
                @Suppress("DEPRECATION")
                if (ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) return@getOrPut true
                if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@getOrPut false
                hasEngine(ai)
            } catch (e: Exception) {
                false
            }
        }

        private fun hasEngine(ai: ApplicationInfo): Boolean {
            ai.nativeLibraryDir?.let { d ->
                java.io.File(d).list()?.let { files -> if (files.any { it in ENGINE_LIBS }) return true }
            }
            // librerías sin extraer: se miran dentro de los APK (base + divididos)
            val apks = listOfNotNull(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())
            for (path in apks) {
                runCatching {
                    java.util.zip.ZipFile(path).use { z ->
                        val e = z.entries()
                        while (e.hasMoreElements()) {
                            val n = e.nextElement().name
                            if (n.startsWith("lib/") && n.substringAfterLast('/') in ENGINE_LIBS) return true
                        }
                    }
                }
            }
            return false
        }

        /** Apps abiertas en las últimas horas (las más recientes primero). */
        fun recentApps(c: Context, hours: Int = 6): List<String> {
            if (!hasUsageAccess(c)) return emptyList()
            val usm = c.getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val ev = usm.queryEvents(now - hours * 3_600_000L, now)
            val e = UsageEvents.Event()
            val last = LinkedHashMap<String, Long>()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last[e.packageName] = e.timeStamp
            }
            return last.entries.sortedByDescending { it.value }.map { it.key }
        }

        fun hasUsageAccess(c: Context): Boolean {
            val ops = c.getSystemService(AppOpsManager::class.java)
            return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) ==
                AppOpsManager.MODE_ALLOWED
        }
    }
}
