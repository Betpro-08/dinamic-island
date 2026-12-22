package com.dinamicisland.app

import android.app.Notification
import android.app.Person
import android.content.Context
import android.os.PowerManager

/**
 * Decide si una notificación trae algo nuevo de verdad. Las apps vuelven a publicar las mismas muchas veces:
 * al responder desde fuera, al llegar otro chat, al desbloquear...
 */
class Incoming {
    private val lastContent = HashMap<String, String>()
    /** Mensajes ya vistos (chat, hora y texto), hayan salido en la isla o no. */
    private val seen = LinkedHashSet<String>()

    /** true = es nueva. En cualquier caso queda apuntada, para que al repetirse no salga. */
    fun isNew(key: String, n: Notification, title: String, text: String): Boolean {
        val msgs = messages(n)
        val last = msgs.lastOrNull()
        if (last != null && last.timestamp > 0) {
            fun id(m: Notification.MessagingStyle.Message) = "$key|${m.timestamp}|${m.text}"
            val fresh = id(last) !in seen
            for (m in msgs) seen.add(id(m))
            while (seen.size > 1000) seen.remove(seen.first())
            return fresh && !isOwn(last, n)
        }
        // tu respuesta no se apunta: si luego vuelve el texto de antes, sigue siendo repetido
        if ((last != null && isOwn(last, n)) || repliedText(n) == text) return false
        val content = "$title\n$text"
        if (lastContent[key] == content) return false
        if (lastContent.size > 200) lastContent.clear()
        lastContent[key] = content
        return true
    }

    fun forget(key: String) { lastContent.remove(key) }

    @Suppress("DEPRECATION")
    private fun messages(n: Notification) = runCatching {
        Notification.MessagingStyle.Message.getMessagesFromBundleArray(n.extras.getParcelableArray(Notification.EXTRA_MESSAGES))
    }.getOrNull().orEmpty()

    /** Android marca lo que escribes tú con el remitente vacío o con tu propia persona. */
    @Suppress("DEPRECATION")
    private fun isOwn(m: Notification.MessagingStyle.Message, n: Notification): Boolean {
        val who = m.senderPerson ?: return true
        val me = n.extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON) ?: return false
        if (who.key != null && me.key != null) return who.key == me.key
        return who.name != null && who.name.toString() == me.name?.toString()
    }

    /** Lo último que respondiste desde la propia notificación. */
    private fun repliedText(n: Notification): String? =
        n.extras.getCharSequenceArray(Notification.EXTRA_REMOTE_INPUT_HISTORY)?.firstOrNull()?.toString()?.trim()

    companion object {
        /** Pantalla encendida y sin la pantalla de bloqueo. */
        fun unlocked(c: Context) = c.getSystemService(PowerManager::class.java).isInteractive &&
            !c.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
    }
}
