package com.dinamicisland.app

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * Mantiene la app despierta en segundo plano para que Android le avise de cada desbloqueo.
 * Sin esto, el móvil congela la app y el aviso de desbloqueo no le llega hasta que la abres,
 * así que las notificaciones diarias no salían al desbloquear.
 * Usa la notificación fija de la isla (si la tienes) o una mínima.
 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!wanted(this)) { running = false; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); Persistent.update(this); return START_NOT_STICKY }
        runCatching {
            startForeground(Persistent.ID, Persistent.build(this, keepAlive = true), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            running = true
        }.onFailure { running = false; stopSelf() }
        return START_STICKY
    }

    /** El aviso de desbloqueo también llega aquí, por si al servicio de la isla no le llega. */
    private val unlock = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_USER_PRESENT) MediaListenerService.onUnlock("aviso del sistema")
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(unlock, android.content.IntentFilter(Intent.ACTION_USER_PRESENT), RECEIVER_EXPORTED)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlock) }
        running = false
        super.onDestroy()
    }

    companion object {
        @Volatile var running = false

        /** Hace falta si hay alguna diaria activada (y no lo has quitado en los ajustes). */
        fun wanted(c: Context) = Prefs.keepAlive(c) && Daily.ALL.any { Daily.enabled(c, it) }

        /** Arranca, actualiza o para el servicio según los ajustes. */
        fun sync(c: Context) {
            if (wanted(c) || running) runCatching { c.startForegroundService(Intent(c, KeepAliveService::class.java)) }
        }
    }
}

/** Tras reiniciar el móvil vuelve a ponerse en marcha. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) KeepAliveService.sync(c)
    }
}
