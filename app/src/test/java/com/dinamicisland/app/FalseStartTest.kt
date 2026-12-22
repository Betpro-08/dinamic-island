package com.dinamicisland.app

import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.PowerManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import java.util.concurrent.TimeUnit

/** 2.20: la isla no empieza a abrirse para nada. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FalseStartTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private lateinit var c: IslandController

    @Before fun setUp() {
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }
        c = IslandController(app)
    }

    @After fun tearDown() { c.destroy() }

    private fun <T> field(o: Any, n: String): T {
        val f = o.javaClass.getDeclaredField(n); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(o) as T
    }
    private fun shown() = field<Boolean>(c, "shown")
    private fun island() = field<IslandView>(c, "island")
    private fun gen() = field<Int>(island(), "gen")
    private fun idle(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun notif(key: String, text: String = "Hola") = IslandNotif(key, "com.whatsapp", "WhatsApp", "Ana", text, null, null)
    private fun screen(on: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(on)
        app.sendBroadcast(Intent(if (on) Intent.ACTION_SCREEN_ON else Intent.ACTION_SCREEN_OFF))
        idle(0)
    }

    /** Se apaga la pantalla con una notificación puesta: al encenderla no vuelve a salir. */
    @Test fun screenOffForgetsNotification() {
        assertTrue(c.postNotification(notif("a")))
        idle(100)
        screen(false)
        screen(true)
        assertFalse(shown())
    }

    /** La misma notificación publicada otra vez mientras se abre no reinicia la animación. */
    @Test fun updateWhileOpeningDoesNotRestart() {
        assertTrue(c.postNotification(notif("a")))
        val g = gen()
        assertTrue(c.postNotification(notif("a", "Hola, ¿vienes?")))
        assertEquals(g, gen())
        idle(3000)
        assertTrue(shown())
        assertEquals("Hola, ¿vienes?", field<android.widget.TextView>(island(), "nText").text.toString())
    }

    private fun session(): MediaSession = MediaSession(app, "t")
    private fun state(s: Int) = PlaybackState.Builder().setState(s, 0, 1f).build()

    /** Spotify se cierra justo cuando se abre una notificación: no la interrumpe. */
    @Test fun musicEndingDoesNotCloseNotification() {
        val s = session()
        c.setController(MediaController(app, s.sessionToken))
        assertTrue(c.postNotification(notif("a")))
        idle(0)
        val g = gen()
        c.setController(null)
        assertTrue(shown())
        assertEquals(g, gen())
        s.release()
    }

    /** Spotify «suena» un instante y vuelve a pausa: la isla no llega a asomar. */
    @Test fun shortMusicBlipDoesNotOpen() {
        // la letra pide fotogramas sin parar: que avancen con el reloj o la prueba no acaba nunca
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val s = session()
        c.setController(MediaController(app, s.sessionToken))
        fun call(n: String, t: Class<*>, v: Any) { c.javaClass.getDeclaredMethod(n, t).apply { isAccessible = true }.invoke(c, v) }
        call("onMetadata", MediaMetadata::class.java, MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "X").build())
        call("onState", PlaybackState::class.java, state(PlaybackState.STATE_BUFFERING))
        assertFalse(shown())
        idle(200)
        call("onState", PlaybackState::class.java, state(PlaybackState.STATE_PAUSED))
        idle(100)
        assertFalse(shown())
        idle(3000)
        assertFalse(shown())
        // sonando de verdad sí sale
        call("onState", PlaybackState::class.java, state(PlaybackState.STATE_PLAYING))
        idle(1200)
        assertNull(c.hiddenReason())
        assertTrue(shown())
        s.release()
    }
}
