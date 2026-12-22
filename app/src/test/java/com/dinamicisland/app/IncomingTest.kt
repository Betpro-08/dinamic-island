package com.dinamicisland.app

import android.app.KeyguardManager
import android.app.Notification
import android.app.Person
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/** 2.20: tus respuestas y las repetidas no salen; con el móvil bloqueado, tampoco. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IncomingTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val me = Person.Builder().setName("Yo").setKey("me").build()
    private val ana = Person.Builder().setName("Ana").setKey("ana").build()

    private fun chat(vararg m: Triple<String, Long, Person?>): Notification {
        val st = Notification.MessagingStyle(me)
        m.forEach { st.addMessage(it.first, it.second, it.third) }
        return Notification.Builder(app, "x").setSmallIcon(android.R.drawable.ic_dialog_info).setStyle(st).build()
    }
    private fun Incoming.chat(n: Notification) = isNew("k", n, "Ana", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

    @Test fun ownReplyIsNotNew() {
        val i = Incoming()
        val hola = Triple("Hola", 1000L, ana)
        assertTrue(i.chat(chat(hola)))
        assertFalse(i.chat(chat(hola, Triple("Voy", 2000L, null))))       // remitente vacío
        assertFalse(i.chat(chat(hola, Triple("Voy ya", 2500L, me))))      // remitente = tú
        assertFalse(i.chat(chat(hola)))                                   // vuelve la de antes
        i.forget("k")
        assertFalse(i.chat(chat(hola)))
        assertTrue(i.chat(chat(hola, Triple("Voy", 2000L, null), Triple("Hola", 3000L, ana))))   // mismo texto, mensaje nuevo
    }

    @Test fun replyWithoutMessagingStyle() {
        val i = Incoming()
        val n = Notification.Builder(app, "x").setSmallIcon(android.R.drawable.ic_dialog_info).setContentText("Voy")
            .setRemoteInputHistory(arrayOf("Voy")).build()
        assertFalse(i.isNew("k", n, "Ana", "Voy"))
        val p = Notification.Builder(app, "x").setSmallIcon(android.R.drawable.ic_dialog_info).build()
        assertTrue(i.isNew("k", p, "Ana", "Hola"))
        assertFalse(i.isNew("k", p, "Ana", "Hola"))
        i.forget("k")
        assertTrue(i.isNew("k", p, "Ana", "Hola"))
    }

    @Test fun lockedPhoneShowsOnlyDailies() {
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }
        val kg = shadowOf(app.getSystemService(KeyguardManager::class.java))
        val c = IslandController(app)
        kg.setKeyguardLocked(true)
        assertFalse(c.postNotification(IslandNotif("a", "com.whatsapp", "WhatsApp", "Ana", "Hola", null, null)))
        assertEquals("Móvil bloqueado", c.lastReject)
        assertTrue(c.postNotification(Pausa.studyNotif(app)))
        c.destroy()
        kg.setKeyguardLocked(false)
        val d = IslandController(app)
        assertTrue(d.postNotification(IslandNotif("a", "com.whatsapp", "WhatsApp", "Ana", "Hola", null, null)))
        d.destroy()
    }

    /** De principio a fin por el servicio: la que llega bloqueado no sale al repetirse tras desbloquear. */
    @Test fun lockedArrivalStaysOutAfterUnlock() {
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }
        Prefs.setNotifAll(app, true)
        val kg = shadowOf(app.getSystemService(KeyguardManager::class.java))
        val s = org.robolectric.Robolectric.buildService(MediaListenerService::class.java).create().get()
        val c = IslandController(app)
        MediaListenerService::class.java.getDeclaredField("controller").apply { isAccessible = true }.set(s, c)
        fun current() = IslandController::class.java.getDeclaredField("currentNotif").apply { isAccessible = true }.get(c)
        fun sbn(n: Notification) = android.service.notification.StatusBarNotification(
            "com.whatsapp", "com.whatsapp", 1, null, 1000, 0, 0, n, android.os.Process.myUserHandle(), System.currentTimeMillis())
        val hola = Triple("Hola", 1000L, ana)
        kg.setKeyguardLocked(true)
        s.onNotificationPosted(sbn(chat(hola)))
        assertEquals(null, current())
        kg.setKeyguardLocked(false)
        s.onNotificationPosted(sbn(chat(hola)))
        assertEquals(null, current())
        s.onNotificationPosted(sbn(chat(hola, Triple("¿Vienes?", 2000L, ana))))
        assertEquals("¿Vienes?", (current() as IslandNotif).text)
        c.destroy()
    }
}
