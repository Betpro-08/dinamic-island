package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class WeatherTest {
    private fun res(n: String) = javaClass.classLoader!!.getResource("wx/$n")!!.readText()
    private val place = Place("Chamberí", "Madrid, Comunidad de Madrid", 40.4345, -3.7038)

    /** La misma respuesta real, pero con lluvia de 14:00 a 17:59. */
    private fun rainy(): String {
        val o = JSONObject(res("fc.json"))
        val h = o.getJSONObject("hourly")
        val p = h.getJSONArray("precipitation_probability"); val mm = h.getJSONArray("precipitation"); val c = h.getJSONArray("weather_code")
        for (i in 14..17) { p.put(i, 70); mm.put(i, 0.8); c.put(i, 61) }
        o.getJSONObject("current").put("weather_code", 61).put("time", o.getJSONObject("current").getString("time").substringBefore('T') + "T09:15")
        o.getJSONObject("daily").getJSONArray("weather_code").put(0, 61)
        o.getJSONObject("daily").getJSONArray("precipitation_probability_max").put(0, 70)
        return o.toString()
    }

    @Test fun parsesRealForecast() {
        val f = Weather.parse(res("fc.json"), place)
        assertEquals("2026-12-16", f.date)
        assertEquals(10, f.nowHour)
        assertEquals(0, f.code)
        assertEquals(24, f.hours.size)
        assertEquals(10, f.hours[0].hour)
        assertTrue(f.max >= f.min)
    }

    @Test fun rainWindow() {
        val f = Weather.parse(rainy(), place)
        val r = f.rain!!
        // lluvia de prueba por la tarde + la lluvia real que trae la previsión por la noche
        assertEquals(listOf(14 to 17, 22 to 23), r.windows); assertEquals(75, r.maxProb)
        assertTrue(Weather.rainText(f), Weather.rainText(f).startsWith("Lluvia de 14:00 a 18:00 y de 22:00 a 00:00 · 75 %"))
        val real = Weather.parse(res("fc.json"), place)
        assertEquals(listOf(22 to 23), real.rain!!.windows)
        val dry = Weather.rainOf(listOf(WxHour(12, 9.0, 0, 0.0, 0, true)))
        assertNull(dry)
    }

    @Test fun rainOnlyCountsRestOfDay() {
        assertNull(Weather.rainOf(listOf(WxHour(20, 5.0, 10, 0.0, 3, false), WxHour(21, 5.0, 0, 0.0, 3, false))))
        assertNotNull(Weather.rainOf(listOf(WxHour(20, 5.0, 10, 0.2, 3, false))))
    }

    @Test fun searchParsersAndMerge() {
        val a = Weather.parseOpenMeteo(res("geo.json"))
        val b = Weather.parseNominatim(res("nom.json"))
        assertEquals("Chamberí", a[0].name)
        assertEquals("Chamberí", b[0].name)
        assertTrue(b[0].detail.startsWith("Madrid"))
        val m = Weather.merge(b, a)
        assertEquals(1, m.count { it.name == "Chamberí" && it.lat in 40.3..40.6 })   // el de Madrid, sin repetir
        assertEquals(1, m.count { it.name == "Chamberí" && it.lat in 40.9..41.0 })   // el de Salamanca (dos resultados juntos)
    }

    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    @Test fun shots() {
        val ctx = RuntimeEnvironment.getApplication()
        val out = File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }
        val w = ctx.resources.displayMetrics.widthPixels
        val h = ctx.dpi(260)
        val list = listOf(Weather.parse(res("fc.json"), place), Weather.parse(rainy(), place))
        val sheet = Bitmap.createBitmap(w, h * list.size, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet)
        list.forEachIndexed { i, f ->
            val v = IslandView(ctx, noop)
            v.setScheme(Weather.scheme(f), animate = false)
            v.showNotif(IslandNotif("wx", "weather", "Tiempo", f.place.name, "", null, null, wx = f), animate = false)
            val host = FrameLayout(ctx).apply { addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = ctx.dpi(12) }) }
            ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            host.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { drawColor(0xFF101018.toInt()); host.draw(this) }
            sc.drawBitmap(b, 0f, (i * h).toFloat(), null)
        }
        File(out, "weather_island.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // pestaña Tiempo con la previsión guardada (lluvia)
        MainActivity.animatePreview = false
        Prefs.setWxPlace(ctx, place)
        Prefs.sp(ctx).edit().putString("wx_cache", JSONObject().put("place", place.toJson()).put("body", rainy()).toString()).commit()
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val m = MainActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }
        m.invoke(act, 7)
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        val root = act.window.decorView
        val H = ctx.resources.displayMetrics.heightPixels
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, H)
        val b = Bitmap.createBitmap(w, H, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { root.draw(this) }
        File(out, "app_weather.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
