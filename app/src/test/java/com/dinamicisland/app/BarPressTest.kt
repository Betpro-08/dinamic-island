package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BarPressTest {
    /** Al pulsar una pestaña no aparece ningún halo alrededor de la marca de cristal. */
    @Test fun pressingDrawsNoHalo() {
        MainActivity.animatePreview = false
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        ShadowLooper.idleMainLooper()
        fun find(v: View): GlassBar? = v as? GlassBar ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val bar = find(a.window.decorView)!!
        val item = ArrayList<View>().also { bar.findViewsWithText(it, "Isla", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first()
        org.junit.Assert.assertFalse("la onda se sale de la marca", item.foreground is android.graphics.drawable.RippleDrawable || item.background != null)
        item.isPressed = true; ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals("se encoge al pulsar", 0.9f, item.scaleX, 0.01f)
        val b = Bitmap.createBitmap(item.width, item.height, Bitmap.Config.ARGB_8888)
        item.draw(Canvas(b))
        for (y in 0 until a.dpi(6)) for (x in 0 until b.width) assertEquals("nada fuera de la marca", 0, b.getPixel(x, y))
        item.isPressed = false; ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals("vuelve a su tamaño", 1f, item.scaleX, 0.01f)
    }

    /** Una previsión de hace seis horas se considera vieja; una de hace diez minutos, no. */
    @Test fun oldForecastIsStale() {
        val c = org.robolectric.RuntimeEnvironment.getApplication(); val now = 1_800_000_000_000L
        fun at(min: Long) { Prefs.sp(c).edit().putLong("wx_cache_at", now - min * 60_000).commit() }
        at(360); org.junit.Assert.assertTrue(Weather.stale(c, now))
        at(10); org.junit.Assert.assertFalse(Weather.stale(c, now))
    }
}
