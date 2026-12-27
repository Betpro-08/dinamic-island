package com.dinamicisland.app

import android.app.NotificationManager
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings

/** 2.9: «No molestar» + música = ninguna notificación. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class QuietTest {
    @Test fun dndWithMusicSilencesNotifications() {
        val app = RuntimeEnvironment.getApplication()
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }
        val nm = app.getSystemService(NotificationManager::class.java)
        val am = shadowOf(app.getSystemService(AudioManager::class.java))
        val c = IslandController(app)
        fun notif() = IslandNotif("n${System.nanoTime()}", "com.whatsapp", "WhatsApp", "Ana", "Hola", null, null)

        // música sin «No molestar»: sí sale
        am.setIsMusicActive(true)
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertFalse(Quiet.now(app))
        assertTrue(c.postNotification(notif()))
        ShadowLooper.idleMainLooper(10, java.util.concurrent.TimeUnit.SECONDS)

        // «No molestar» sin música: sí sale (lo que deje pasar No molestar)
        am.setIsMusicActive(false)
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        assertFalse(Quiet.now(app))

        // «No molestar» con música: nada
        am.setIsMusicActive(true)
        assertTrue(Quiet.now(app))
        assertFalse(c.postNotification(notif()))
        assertEquals("No molestar con música", c.lastReject)

        // se puede desactivar en ajustes
        Prefs.setQuietMusic(app, false)
        assertFalse(Quiet.now(app))
        Prefs.setQuietMusic(app, true)
        c.destroy()
    }

    /** 2.10: la diaria de estudio sale aunque «No molestar» oculte la isla, y solo se da por hecha al verse. */
    @Test fun dailyStudyIgnoresQuietModes() {
        val app = RuntimeEnvironment.getApplication()
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }
        Prefs.setShowInMode(app, Mode.DND, false)
        Prefs.sp(app).edit().remove("pausa_done_slot").apply()
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        val c = IslandController(app)
        // una notificación normal la oculta «No molestar»...
        assertFalse(c.postNotification(IslandNotif("n1", "com.whatsapp", "WhatsApp", "Ana", "Hola", null, null)))
        assertEquals("Modo activo: No molestar", c.lastReject)
        // ...pero la del día de estudio sale, y al abrirse se marca como hecha
        assertFalse(Daily.doneToday(app, Daily.STUDY))
        c.pendingDailyStudy = true
        assertTrue(c.postNotification(Pausa.studyNotif(app)))
        assertFalse("la bolita aún no cuenta (2.26)", Daily.doneToday(app, Daily.STUDY))
        ShadowLooper.idleMainLooper(10, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(Daily.doneToday(app, Daily.STUDY))
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        c.destroy()
    }

    /** 2.11: si cambias la hora, vuelve a salir (sin límite de una al día). */
    @Test fun changingTimeRearmsDaily() {
        val app = RuntimeEnvironment.getApplication()
        Prefs.setPausaDaily(app, true)
        Prefs.setPausaSnooze(app, 0L)
        Prefs.setPausaAt(app, 600)
        Daily.markDone(app, Daily.STUDY)
        assertTrue(Daily.doneToday(app, Daily.STUDY))
        Prefs.setPausaAt(app, 650)
        assertFalse(Daily.doneToday(app, Daily.STUDY))
        Prefs.setPausaAt(app, 600)
        assertTrue(Daily.doneToday(app, Daily.STUDY))
        Prefs.sp(app).edit().remove("pausa_done_slot").apply()
    }

    /** 2.18: la regla se quita en cuanto deja de cumplirse una condición (también tras reiniciarse la app). */
    @Test fun ruleTurnsOffWhenConditionsEnd() {
        val app = RuntimeEnvironment.getApplication()
        val am = shadowOf(app.getSystemService(AudioManager::class.java))
        Prefs.setQuietMusic(app, true)
        // se había quedado puesta (p. ej. la app se cerró con música): sin música se quita
        Prefs.sp(app).edit().putBoolean("quiet_active", true).apply()
        am.setIsMusicActive(false)
        Quiet.sync(app)
        assertFalse(Quiet.isActive(app))
        // ajuste apagado: tampoco
        Prefs.sp(app).edit().putBoolean("quiet_active", true).apply()
        am.setIsMusicActive(true)
        Prefs.setQuietMusic(app, false)
        Quiet.sync(app)
        assertFalse(Quiet.isActive(app))
        Prefs.setQuietMusic(app, true)
        am.setIsMusicActive(false)
    }
}
