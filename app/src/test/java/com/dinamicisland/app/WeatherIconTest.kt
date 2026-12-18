package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class WeatherIconTest {
    private fun draw(code: Int, day: Boolean, size: Int = 120): Bitmap {
        val v = WeatherIconView(RuntimeEnvironment.getApplication()).apply { set(code, day); animated = false }
        v.measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, size, size)
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    /** La nube de «parcialmente nublado» de noche salía con agujeros (modo de relleno par-impar heredado de la luna). */
    @Test fun nightCloudHasNoHoles() {
        val s = 120
        for (day in listOf(true, false)) {
            val b = draw(2, day, s)
            // centro de la nube y zonas donde se solapan sus círculos
            for ((fx, fy) in listOf(0.52f to 0.50f, 0.40f to 0.58f, 0.62f to 0.58f, 0.68f to 0.60f, 0.52f to 0.66f)) {
                val px = b.getPixel((s * fx).toInt(), (s * fy).toInt())
                assertEquals("day=$day ($fx,$fy)", 0xFFF4F7FB.toInt(), px)
            }
        }
        // también después de dibujar una luna, con la misma vista reutilizada
        val v = WeatherIconView(RuntimeEnvironment.getApplication()).apply { animated = false }
        v.measure(View.MeasureSpec.makeMeasureSpec(s, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(s, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, s, s)
        for (code in listOf(0, 2, 3, 61, 2)) {
            v.set(code, false)
            val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            if (code == 2) assertEquals(0xFFF4F7FB.toInt(), b.getPixel((s * 0.52f).toInt(), (s * 0.66f).toInt()))
        }
    }

    @Test fun sheet() {
        val codes = listOf(0, 2, 3, 45, 53, 63, 73, 95)
        val cell = 120
        val out = Bitmap.createBitmap(cell * codes.size, cell * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(0xFF1C2A44.toInt())
        codes.forEachIndexed { i, code ->
            c.drawBitmap(draw(code, true, cell), (i * cell).toFloat(), 0f, null)
            c.drawBitmap(draw(code, false, cell), (i * cell).toFloat(), cell.toFloat(), null)
        }
        File("screens").mkdirs()
        File("screens/weather_icons.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
