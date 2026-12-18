package com.dinamicisland.app

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class BallSequenceTest {
    private val out = File(System.getProperty("user.dir"), "../../screens/ball").apply { mkdirs() }
    private var swiped: Pair<Float, Boolean>? = null
    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
        override fun onSwipeEnd(dx: Float, dismiss: Boolean) { swiped = dx to dismiss }
    }

    @Test fun sequence() {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(act)
        act.setContentView(root)
        val v = IslandView(act, noop)
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = act.dpi(16) })
        v.setScheme(ArtColors.Scheme(0xFF3A2470.toInt(), 0xFF1C1238.toInt(), 0xFFB79CFF.toInt(), 0xFF7CE0FF.toInt()), animate = false)
        v.render(IslandState("Luces de Neón", "Aurora Vega", null, true, 16_500, 218_000, null))
        ShadowLooper.idleMainLooper()
        org.junit.Assert.assertTrue("attached", v.isAttachedToWindow)
        val frames = ArrayList<Bitmap>()
        val w = act.resources.displayMetrics.widthPixels
        val h = act.dpi(150)
        fun snap() {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { drawColor(0xFF101018.toInt()); root.draw(this) }
            frames.add(b)
        }
        fun run(ms: Long, every: Long) { var t = 0L; while (t < ms) { ShadowLooper.idleMainLooper(every, java.util.concurrent.TimeUnit.MILLISECONDS); snap(); t += every } }

        v.appear(Layer.COMPACT)
        run(900, 60)
        val n = IslandNotif("k", "x", "FotMob", "⚽ ¡Gol! Local 2 - 1 Visitante", "Delantero 78'", null, null)
        v.morph(Layer.NOTIF, viaBall = true, atBall = {
            v.setNotifContent(n)
            v.setScheme(ArtColors.Scheme(0xFF14532D.toInt(), 0xFF0A2A17.toInt(), 0xFF7CFFB0.toInt(), 0xFF3DDC84.toInt()), durationMs = 380)
        })
        run(1300, 60)
        assertEquals(Layer.NOTIF, v.layer)
        v.morph(Layer.COMPACT, viaBall = true)
        run(1300, 60)
        assertEquals(Layer.COMPACT, v.layer)
        var done = false
        v.disappear { done = true }
        run(700, 60)
        org.junit.Assert.assertTrue(done)

        // tira de fotogramas
        val cols = 6
        val rows = (frames.size + cols - 1) / cols
        val sheet = Bitmap.createBitmap(w * cols / 2, h * rows / 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        frames.forEachIndexed { i, b ->
            c.drawBitmap(Bitmap.createScaledBitmap(b, w / 2, h / 2, true), (i % cols) * w / 2f, (i / cols) * h / 2f, null)
        }
        File(out, "sequence.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
