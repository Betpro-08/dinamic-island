package com.dinamicisland.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Tarjeta de la mascota de Pausa (Loomy): imagen, salud y color de su ánimo. */
data class PetCard(val pet: Bitmap?, val health: Int, val color: Int)

/** Tarjeta de «Nuevo día de estudio»: los intervalos se añaden a Pausa para [day]. */
data class StudyCard(val day: LocalDate, val tomorrow: Boolean, val pet: Bitmap?)

/**
 * Conexión con Pausa (la app de controlar el tiempo de móvil). Son apps separadas con firmas distintas:
 * el permiso POST_ISLAND es de tipo knownSigner y solo lo tienen esta app y Pausa (por la huella de su certificado).
 *
 * - Pausa → isla: [ACTION_POST] llega a [PausaReceiver] (avisos de Loomy y su imagen).
 * - Isla → Pausa: [ACTION_ADD_STUDY] (un intervalo de estudio) y [ACTION_PET_REQUEST] (pedir la imagen de Loomy).
 */
object Pausa {
    const val PKG = "com.pausa.app"
    const val PERM = "com.dinamicisland.app.permission.POST_ISLAND"
    const val ACTION_POST = "com.dinamicisland.app.action.POST"
    const val ACTION_ADD_STUDY = "com.pausa.app.action.ADD_STUDY"
    const val ACTION_PET_REQUEST = "com.pausa.app.action.PET_REQUEST"
    const val STUDY_KEY = "pausa:study"

    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(PKG, 0) }.isSuccess

    /** Pausa está instalada y tiene el permiso (está firmada con su clave y se instaló después que esta versión). */
    fun connected(c: Context) = installed(c) && c.packageManager.checkPermission(PERM, PKG) == PackageManager.PERMISSION_GRANTED

    fun status(c: Context): String = when {
        !installed(c) -> "Pausa no está instalada"
        !connected(c) -> "Actualiza Pausa (o reinstálala) para conectarla"
        else -> "Conectada"
    }

    private fun petFile(c: Context) = File(c.filesDir, "pausa_pet.png")

    /** Última imagen de Loomy que mandó Pausa. */
    fun pet(c: Context): Bitmap? = runCatching { BitmapFactory.decodeFile(petFile(c).path) }.getOrNull()

    fun savePet(c: Context, png: ByteArray) { runCatching { petFile(c).writeBytes(png) } }

    private fun send(c: Context, i: Intent): Boolean {
        if (!connected(c)) return false
        i.setPackage(PKG)
        return runCatching { c.sendBroadcast(i, PERM) }.isSuccess
    }

    /** Pide a Pausa la imagen actual de Loomy (contesta con un [ACTION_POST] silencioso). */
    fun requestPet(c: Context) = send(c, Intent(ACTION_PET_REQUEST))

    /** Manda a Pausa un intervalo de estudio (concentración estricta con tus apps que distraen). */
    fun addStudy(c: Context, startMs: Long, endMs: Long) =
        send(c, Intent(ACTION_ADD_STUDY).putExtra("start", startMs).putExtra("end", endMs))

    /** Día para el que se piden los intervalos: hoy, o mañana si así está en los ajustes. */
    fun targetDay(c: Context): Pair<LocalDate, Boolean> {
        val tomorrow = Prefs.pausaNextDay(c)
        return (if (tomorrow) LocalDate.now().plusDays(1) else LocalDate.now()) to tomorrow
    }

    /** Del día y las horas (minutos desde las 00:00) a instantes; si el fin es antes del inicio, pasa la medianoche. */
    fun interval(day: LocalDate, startMin: Int, endMin: Int): Pair<Long, Long> {
        val z = ZoneId.systemDefault()
        val base = day.atStartOfDay(z)
        val s = base.plusMinutes(startMin.toLong()).toInstant().toEpochMilli()
        val e = (if (endMin > startMin) base else base.plusDays(1)).plusMinutes(endMin.toLong()).toInstant().toEpochMilli()
        return s to e
    }

    /** Comprueba el intervalo y lo manda. Devuelve un error para enseñarlo, o null si ha ido bien. */
    fun tryAdd(c: Context, card: StudyCard, startMin: Int, endMin: Int, now: Long = System.currentTimeMillis()): String? {
        if (startMin == endMin) return "El inicio y el fin no pueden ser la misma hora"
        val (s, e) = interval(card.day, startMin, endMin)
        if (e <= now) return "Ese horario ya ha pasado"
        if (!connected(c)) return status(c)
        return if (addStudy(c, maxOf(s, now), e)) null else "No se pudo enviar a Pausa"
    }

    fun studyNotif(c: Context): IslandNotif {
        val (day, tomorrow) = targetDay(c)
        requestPet(c)
        return IslandNotif(STUDY_KEY, "pausa.study", "Pausa", "Nuevo día de estudio", "", null, null,
            study = StudyCard(day, tomorrow, pet(c)))
    }

    /** Aviso de Loomy que manda Pausa. */
    fun petNotif(c: Context, i: Intent): IslandNotif? {
        val png = i.getByteArrayExtra("icon")
        val bmp = png?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
        val title = i.getStringExtra("title") ?: return null
        return IslandNotif(i.getStringExtra("key") ?: "pausa:pet", PKG, "Pausa", title, i.getStringExtra("text").orEmpty(), bmp,
            tap = { runCatching { c.startActivity(c.packageManager.getLaunchIntentForPackage(PKG)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit },
            pet = PetCard(bmp, i.getIntExtra("health", -1), i.getIntExtra("color", ACCENT)))
    }
}

/** Entrada pública para Pausa. Protegida por POST_ISLAND: solo Pausa (o esta misma app) puede mandar. */
class PausaReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Pausa.ACTION_POST) return
        i.getByteArrayExtra("icon")?.let {
            Pausa.savePet(c, it)
            MediaListenerService.petUpdated(BitmapFactory.decodeByteArray(it, 0, it.size))
        }
        if (i.getBooleanExtra("silent", false)) return
        if (!Prefs.pausaPet(c)) return
        val n = Pausa.petNotif(c, i) ?: return
        MediaListenerService.instance?.post(n)
    }
}
