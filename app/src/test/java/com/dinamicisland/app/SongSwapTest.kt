package com.dinamicisland.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** 2.19: cambio de canción suave (fotogramas de la transición para revisarla). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class SongSwapTest {
    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    private fun art(c1: Int, c2: Int) = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
        val cv = Canvas(this); cv.drawColor(c1)
        cv.drawCircle(40f, 24f, 18f, android.graphics.Paint().apply { color = c2 })
    }

    @Test fun frames() {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(act); act.setContentView(root)
        val v = IslandView(act, noop)
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
        v.render(IslandState("Noches de verano", "Artista Uno", art(0xFF1E3A8A.toInt(), Color.YELLOW), true, 190_000, 200_000, null))
        v.appear(Layer.COMPACT)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        v.setExpanded(true)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        v.tick(190_000)
        val out = File(System.getProperty("user.dir"), "../../screens/cancion").apply { mkdirs() }
        val w = act.resources.displayMetrics.widthPixels
        val h = act.resources.displayMetrics.densityDpi * 2   // ~ la isla desplegada
        val frames = ArrayList<Bitmap>()
        fun grab() {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(0xFF15151C.toInt()); root.draw(c)
            frames.add(b)
        }
        grab()
        // nueva canción (la portada llega un poco después, como hace Spotify)
        v.render(IslandState("Otra canción", "Artista Dos", art(0xFF7F1D1D.toInt(), Color.WHITE), true, 0, 210_000, null))
        for (ms in listOf(80L, 160L, 260L, 420L)) {
            ShadowLooper.idleMainLooper(if (frames.size == 1) ms else ms - listOf(80L, 160L, 260L, 420L)[frames.size - 2], TimeUnit.MILLISECONDS)
            v.tick(0); grab()
        }
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS); v.tick(1000); grab()
        // tira con todos los fotogramas
        val strip = Bitmap.createBitmap(w, h * frames.size, Bitmap.Config.ARGB_8888)
        val sc = Canvas(strip)
        frames.forEachIndexed { i, b -> sc.drawBitmap(b, 0f, (i * h).toFloat(), null) }
        File(out, "transicion.png").outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
