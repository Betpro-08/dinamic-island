package com.dinamicisland.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MorningPostTest {
    private fun res(n: String) = javaClass.classLoader!!.getResource("wx/$n")!!.readText()

    @Test fun weatherShowsEvenWithIslandNotificationsOff() {
        val app = RuntimeEnvironment.getApplication()
        ShadowSettings.setCanDrawOverlays(true)
        Prefs.sp(app).edit().putBoolean("notif_enabled", false).apply()
        val c = IslandController(app)
        val f = Weather.parse(res("fc.json"), Place("Chamberí", "Madrid", 40.43, -3.70))
        val other = IslandNotif("n1", "com.whatsapp", "WhatsApp", "Ana", "Hola", null, null)
        assertFalse(c.postNotification(other))
        assertEquals("Notificaciones en la isla desactivadas", c.lastReject)
        assertTrue(c.postNotification(IslandNotif("wx", "weather", "Tiempo", "Chamberí", "", null, null, wx = f)))
        ShadowLooper.idleMainLooper()
        c.destroy()
    }

    @Test fun reportsWhyWhenOverlayMissing() {
        val app = RuntimeEnvironment.getApplication()
        ShadowSettings.setCanDrawOverlays(false)
        val c = IslandController(app)
        val f = Weather.parse(res("fc.json"), Place("Chamberí", "Madrid", 40.43, -3.70))
        assertFalse(c.postNotification(IslandNotif("wx", "weather", "Tiempo", "Chamberí", "", null, null, wx = f)))
        assertEquals("Falta el permiso de mostrar sobre otras apps", c.lastReject)
        c.destroy()
    }
}
