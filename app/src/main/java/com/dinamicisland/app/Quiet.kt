package com.dinamicisland.app

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ZenPolicy

/**
 * «No molestar» + música = silencio total.
 *
 * Si «No molestar» está activado y suena música, no sale ninguna notificación:
 * - en la isla: [MediaListenerService] e [IslandController.postNotification] las descartan ([now]);
 * - en Android: se enciende una regla propia de «No molestar» («Música sonando») que solo deja pasar
 *   alarmas y multimedia y quita los avisos emergentes. Así tampoco suenan ni aparecen las excepciones
 *   de «No molestar» (contactos o apps permitidas). Las notificaciones siguen en la barra.
 * Al parar la música (o al quitar «No molestar» antes de que empiece) la regla se apaga sola.
 */
object Quiet {
    private val RULE_URI: Uri = Uri.parse("condition://com.dinamicisland.app/quiet_music")
    @Volatile private var active = false

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun dndOn(c: Context): Boolean = runCatching {
        val f = nm(c).currentInterruptionFilter
        f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }.getOrDefault(false)

    fun musicOn(c: Context): Boolean = runCatching { c.getSystemService(AudioManager::class.java).isMusicActive }.getOrDefault(false)

    /** ¿Hay que callar las notificaciones ahora mismo? */
    fun now(c: Context): Boolean = Prefs.quietMusic(c) && musicOn(c) && dndOn(c)

    /** Enciende o apaga la regla según la música y «No molestar». */
    fun sync(c: Context, music: Boolean = musicOn(c)) {
        // con la regla ya encendida, «No molestar» lo pone ella: se mantiene mientras haya música
        val want = Prefs.quietMusic(c) && music && (active || dndOn(c))
        if (want != active) setActive(c, want)
    }

    fun setActive(c: Context, on: Boolean) {
        val nm = nm(c)
        if (!runCatching { nm.isNotificationPolicyAccessGranted }.getOrDefault(false)) { active = false; return }
        val id = ruleId(c) ?: run { active = false; return }
        runCatching {
            nm.setAutomaticZenRuleState(id, Condition(RULE_URI, "Música sonando", if (on) Condition.STATE_TRUE else Condition.STATE_FALSE))
            active = on
        }.onFailure { active = false }
    }

    private fun ruleId(c: Context): String? = runCatching {
        val nm = nm(c)
        Prefs.quietRuleId(c)?.takeIf { nm.getAutomaticZenRule(it) != null }?.let { return it }
        val policy = ZenPolicy.Builder()
            .disallowAllSounds().allowAlarms(true).allowMedia(true)
            .showPeeking(false).showFullScreenIntent(false).showLights(false).showInAmbientDisplay(false)
            .build()
        val rule = AutomaticZenRule(
            "Música sonando", null, ComponentName(c, MainActivity::class.java), RULE_URI, policy,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY, true,
        )
        nm.addAutomaticZenRule(rule).also { Prefs.setQuietRuleId(c, it) }
    }.getOrNull()
}
