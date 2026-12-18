package com.dinamicisland.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class ClockTest {
    private fun res(n: String) = javaClass.classLoader!!.getResource("wx/$n")!!.readText()
    private var pill: Boolean? = null
    private val acts = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
        override fun onClockPillChanged(weather: Boolean) { pill = weather }
    }

    @Test fun clockIsland() {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(act); act.setContentView(root)
        val v = IslandView(act, acts)
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = act.dpi(12) })
        val dark = ArtColors.Scheme(0xFF1F1F2B.toInt(), 0xFF09090E.toInt(), 0xFFB79CFF.toInt(), 0xFF7CE0FF.toInt())
        v.setScheme(dark, animate = false)
        val f = Weather.parse(res("fc.json"), Place("Chamberí", "Madrid", 40.43, -3.70))
        v.setClockWeather(f)
        v.setClockMode(true)
        v.appear(Layer.COMPACT)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        val w = act.resources.displayMetrics.widthPixels
        val shots = ArrayList<Bitmap>()
        fun snap(h: Int) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { drawColor(0xFF6B7A90.toInt()); root.draw(this) }
            shots.add(b)
        }
        val compactW = v.getChildAt(0).width
        assertTrue("la hora cabe en una píldora estrecha: $compactW", compactW < act.dpi(140))
        snap(act.dpi(70))

        v.setExpanded(true)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(Layer.EXPANDED, v.layer)
        snap(act.dpi(330))

        // cambiar a la píldora del tiempo
        val wxBtn = findText(v, "☀  Tiempo")!!
        wxBtn.performClick()
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(true, pill)
        assertTrue(Prefs.clockPillWeather(act))
        assertEquals(Layer.COMPACT, v.layer)
        v.setScheme(Weather.scheme(f), animate = false)
        snap(act.dpi(70))
        v.setExpanded(true)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        snap(act.dpi(330))
        findText(v, "🕐  Hora")!!.performClick()
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertFalse(Prefs.clockPillWeather(act))

        // vuelve la música: la isla deja la hora
        v.setClockMode(false)
        v.render(IslandState("Canción", "Artista", null, true, 1000, 200_000, null))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertFalse(v.clockMode)

        val h = shots.sumOf { it.height }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var y = 0f
        Canvas(out).apply { for (b in shots) { drawBitmap(b, 0f, y, null); y += b.height } }
        File("screens").mkdirs()
        File("screens/clock_island.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun findText(v: View, t: String): View? {
        if (v is android.widget.TextView && v.text.toString() == t) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), t)?.let { return it }
        return null
    }

    @Test fun summonShowsClockWithoutMusic() {
        val app = RuntimeEnvironment.getApplication()
        ShadowSettings.setCanDrawOverlays(true)
        Mode.entries.forEach { Prefs.setShowInMode(app, it, true) }   // en el emulador de tests todo parece pantalla completa
        val c = IslandController(app)
        assertTrue(c.hiddenReason() != null)        // sin música no hay isla
        c.summon()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertTrue(c.clockOn)
        assertEquals(null, c.hiddenReason())
        c.destroy()
    }
}
