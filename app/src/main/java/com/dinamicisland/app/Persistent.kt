package com.dinamicisland.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Notificación fija en la cortina: al tocarla aparece la isla sin abrir la app. */
object Persistent {
    const val CHANNEL = "isla_fija"
    const val ID = 4242

    fun update(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        // si la app se mantiene activa, la notificación fija es la de ese servicio
        if (KeepAliveService.wanted(c)) { KeepAliveService.sync(c); return }
        if (!Prefs.persistentNotif(c)) { nm.cancel(ID); return }
        if (!nm.areNotificationsEnabled()) return
        if (nm.activeNotifications.any { it.id == ID }) return
        runCatching { nm.notify(ID, build(c)) }
    }

    private fun channel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Isla siempre a mano", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Notificación fija: tócala para que aparezca la isla"
                setShowBadge(false)
                enableVibration(false); setSound(null, null)
            })
        }
    }

    fun build(c: Context, keepAlive: Boolean = false): Notification {
        channel(c)
        val tap = PendingIntent.getActivity(
            c, 1, Intent(c, SummonActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (!keepAlive || Prefs.persistentNotif(c)) "Toca para mostrar la isla" else "Atenta al desbloqueo para tus notificaciones diarias"
        return Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_island)
            .setContentTitle("dinamic island")
            .setContentText(text)
            .setContentIntent(tap)
            .setOngoing(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setColor(0xFF7C5CFF.toInt())
            .build()
    }
}

/** Sin pantalla: recibe el toque de la notificación fija, saca la isla y se cierra. */
class SummonActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val svc = MediaListenerService.instance
        if (svc == null || !android.provider.Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Abre dinamic island y concede los permisos en la pestaña Isla", Toast.LENGTH_LONG).show()
        } else {
            // un momento para que se recoja la cortina y se vea cómo se abre la isla
            android.os.Handler(mainLooper).postDelayed({ MediaListenerService.summon() }, 280)
        }
        finish()
        overridePendingTransition(0, 0)
    }
}
