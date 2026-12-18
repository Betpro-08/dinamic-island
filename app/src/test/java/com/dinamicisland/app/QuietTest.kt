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
}
