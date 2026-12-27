package com.dinamicisland.app

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import java.time.Duration
import java.util.concurrent.TimeUnit

/** 2.26: al desbloquear se toca la pantalla enseguida; el tiempo no puede quedarse en la bolita. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class MorningTouchTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private lateinit var c: IslandController

    @Before fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }
        Prefs.setWxPlace(app, Place("Chamberí", "Madrid", 40.43, -3.70)); Prefs.setWxAt(app, 0)
        c = IslandController(app)
    }

    @After fun tearDown() { c.destroy() }

    private fun <T> field(o: Any, n: String): T {
        val f = o.javaClass.getDeclaredField(n); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") return f.get(o) as T
    }
    private fun island() = field<IslandView>(c, "island")
    private fun current() = field<IslandNotif?>(c, "currentNotif")
    private fun idle(ms: Long) { var t = 0L; while (t < ms) { ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS); t += 16 } }
    private fun touchOutside() {
        val t = SystemClock.uptimeMillis()
        island().dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0))
    }
    private fun postWx(): Boolean {
        val f = Weather.parse(javaClass.classLoader!!.getResource("wx/fc.json")!!.readText(), Place("Chamberí", "Madrid", 40.43, -3.70))
        c.pendingDailyWx = true
        return c.postNotification(IslandNotif("wx", "weather", "Tiempo", "Chamberí", "", null, null, wx = f))
    }
    private fun chat(k: String) = IslandNotif(k, "com.whatsapp", "WhatsApp", "Ana", "Hola", null, null)
    private fun wxAlpha() = field<android.view.View>(island(), "notif").alpha

    /** Lo que pasaba: un toque con la bolita recién salida se llevaba el tiempo y entraba la siguiente. */
    @Test fun touchDuringBallKeepsWeather() {
        assertTrue(postWx())
        assertTrue(c.postNotification(chat("sig")))
        idle(200)
        touchOutside()
        idle(1500)
        assertNotNull("sigue el tiempo", current()?.wx)
        assertEquals("abierto del todo", 1f, wxAlpha(), 0.01f)
        touchOutside(); idle(3000)
        assertNotNull("tocar otras cosas no lo quita", current()?.wx)
        idle(8000)
        assertEquals("a los 9 s entra la siguiente", "sig", current()?.key)
    }

    /** Solo cuenta como mostrado cuando la tarjeta se ha abierto entera. */
    @Test fun doneOnlyWhenOpen() {
        assertTrue(postWx())
        idle(200)
        assertFalse(Daily.doneToday(app, Daily.WX))
        idle(1500)
        assertTrue(Daily.doneToday(app, Daily.WX))
    }

    /** Se apaga la pantalla con la bolita a medias: no se da por mostrado y queda para el próximo desbloqueo. */
    @Test fun screenOffHalfwayStaysPending() {
        assertTrue(postWx())
        idle(200)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF)); idle(50)
        assertNull(current())
        assertFalse(Daily.doneToday(app, Daily.WX))
    }

    /** Las demás notificaciones se siguen quitando tocando fuera, pero no mientras se están abriendo. */
    @Test fun otherNotificationsStillDismiss() {
        assertTrue(c.postNotification(chat("a")))
        idle(200); touchOutside(); idle(1300)
        assertEquals("a", current()?.key)
        touchOutside(); idle(50)
        assertNull(current())
    }
}
