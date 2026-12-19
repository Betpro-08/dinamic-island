package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.LocalDate

/** 2.8: conexión con Pausa (avisos de Loomy, día de estudio) y notificaciones diarias. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class PausaTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val out = File(System.getProperty("user.dir"), "../../screens/pausa").apply { mkdirs() }

    private fun loomy(name: String): Bitmap = javaClass.getResourceAsStream("/pausa/$name.png")!!.use { BitmapFactory.decodeStream(it) }

    private var added: Pair<Int, Int>? = null
    private val actions = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
        override fun onStudyAdd(startMin: Int, endMin: Int): String? { added = startMin to endMin; return null }
    }

    private fun host(v: View) = FrameLayout(ctx).apply {
        (v.parent as? ViewGroup)?.removeView(v)
        addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_HORIZONTAL).apply { topMargin = ctx.dpi(14) })
    }

    private fun save(v: View, h: Int, name: String, idleMs: Long = 3000) {
        ShadowLooper.idleMainLooper(idleMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        val w = ctx.resources.displayMetrics.widthPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(0xFF15151C.toInt()); v.draw(c)
        File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun petCards() {
        val list = listOf(
            Triple("loomy_happy", "Loomy está feliz", "Llevas 1 h 10 min de 3 h hoy") to (86 to 0xFF5FCFA0.toInt()),
            Triple("loomy_sad", "Loomy está triste", "Te estás acercando a tu límite de hoy.") to (41 to 0xFFF2C46D.toInt()),
        )
        for ((i, e) in list.withIndex()) {
            val (t, hc) = e
            val v = IslandView(ctx, actions)
            val c = hc.second
            v.setScheme(ArtColors.Scheme(mix(c, 0xFF101014.toInt(), 0.62f), mix(c, 0xFF060608.toInt(), 0.86f), c, c), animate = false)
            val pet = loomy(t.first)
            v.showNotif(IslandNotif("pausa:pet", Pausa.PKG, "Pausa", t.second, t.third, pet, null, pet = PetCard(pet, hc.first, c)), animate = false)
            save(host(v), ctx.dpi(150), "pet_$i.png")
        }
    }

    private fun mix(a: Int, b: Int, f: Float) = android.graphics.Color.rgb(
        (android.graphics.Color.red(a) * (1 - f) + android.graphics.Color.red(b) * f).toInt(),
        (android.graphics.Color.green(a) * (1 - f) + android.graphics.Color.green(b) * f).toInt(),
        (android.graphics.Color.blue(a) * (1 - f) + android.graphics.Color.blue(b) * f).toInt(),
    )

    private fun studyView(): IslandView {
        val v = IslandView(ctx, actions)
        v.setScheme(IslandController.STUDY_SCHEME, animate = false)
        v.showNotif(IslandNotif(Pausa.STUDY_KEY, "pausa.study", "Pausa", "Nuevo día de estudio", "", null, null,
            study = StudyCard(LocalDate.now().plusDays(1), true, loomy("loomy_happy"))), animate = false)
        return v
    }

    @Test fun studyFlow() {
        val h = ctx.dpi(760)
        // 1. recién abierta
        val v = studyView()
        save(host(v), ctx.dpi(330), "study_1.png", idleMs = 500)
        val s = v.studyUi
        // 2. pulsas «Hora inicio»: reloj de las horas
        s.tapTime(1)
        s.dial.set(false, 16, 0, false)
        save(host(v), h, "study_2_horas.png")
        // 3. eliges las 16: pasa a los minutos
        s.picked(16)
        s.dial.set(true, 16, 30, false)
        save(host(v), h, "study_3_minutos.png")
        // 4. inicio elegido: se abre el fin
        s.picked(30)
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(16 * 60 + 30, s.start)
        assertEquals(2, s.editing)
        s.dial.set(false, 18, 0, false); s.picked(18)
        s.dial.set(true, 18, 30, false); s.picked(30)
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(18 * 60 + 30, s.end)
        s.touched()   // (al tocar la tarjeta vuelven a contar los 5 s)
        save(host(v), ctx.dpi(400), "study_4_anadir.png", idleMs = 500)
        // 5. Añadir: se manda y se vacía para otro intervalo
        s.add()
        assertEquals(16 * 60 + 30 to 18 * 60 + 30, added)
        assertNull(s.start)
        save(host(v), ctx.dpi(330), "study_5_anadido.png", idleMs = 600)
        // 6. a los 5 s sin tocar «Hora inicio»: las sub-islas suben a la isla y dice «¡Listo!»
        save(host(v), ctx.dpi(170), "study_6_listo.png", idleMs = 3000)
    }

    @Test fun settings() {
        MainActivity.animatePreview = false
        for ((tab, name) in listOf(8 to "ajustes_pausa.png", 9 to "ajustes_diarias.png")) {
            val a = org.robolectric.Robolectric.buildActivity(MainActivity::class.java, android.content.Intent().putExtra("tab", tab)).setup().get()
            val root = a.window.decorView
            val dm = a.resources.displayMetrics
            ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
            root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            val b = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(0xFF0B0B10.toInt()); root.draw(c)
            File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun intervals() {
        val day = LocalDate.of(2026, 12, 19)
        val (a, b) = Pausa.interval(day, 23 * 60, 60)
        assertEquals(2 * 3_600_000L, b - a)      // pasa la medianoche
        val card = StudyCard(day, true, null)
        val now = Pausa.interval(day, 20 * 60, 21 * 60).first
        assertEquals("El inicio y el fin no pueden ser la misma hora", Pausa.tryAdd(ctx, card, 600, 600, now))
        assertEquals("Ese horario ya ha pasado", Pausa.tryAdd(ctx, card, 8 * 60, 10 * 60, now))
        // sin Pausa instalada no se manda
        assertNotNull(Pausa.tryAdd(ctx, card, 21 * 60, 22 * 60, now))
    }

    @Test fun dailyOrderAndDue() {
        val c = ctx
        Prefs.setWxPlace(c, Place("Chamberí", "Madrid", 40.43, -3.7))
        Prefs.setPausaDaily(c, true)
        // sin Pausa instalada, solo el tiempo
        assertEquals(listOf(Daily.WX), Daily.due(c, nowMin = 21 * 60 + 5))
        assertEquals(listOf(Daily.WX, Daily.STUDY), Daily.order(c))
        Daily.move(c, Daily.STUDY, up = true)
        assertEquals(listOf(Daily.STUDY, Daily.WX), Daily.order(c))
        // antes de su hora no sale
        Prefs.setWxAt(c, 7 * 60)
        assertTrue(Daily.due(c, nowMin = 6 * 60).isEmpty())
        Daily.markDone(c, Daily.WX)
        assertTrue(Daily.due(c, nowMin = 8 * 60).isEmpty())
    }
}
