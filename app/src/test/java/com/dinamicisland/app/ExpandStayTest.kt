package com.dinamicisland.app

import android.app.Activity
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class ExpandStayTest {
    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    private fun ev(action: Int) = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, 5f, 900f, 0)

    @Test fun staysExpandedUntilOutsideTap() {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(act); act.setContentView(root)
        val v = IslandView(act, noop)
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
        v.render(IslandState("Canción", "Artista", null, true, 10_000, 200_000, null))
        v.appear(Layer.COMPACT)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        v.setExpanded(true)
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS)        // pasa un minuto sin tocarla
        assertEquals(Layer.EXPANDED, v.layer)
        v.dispatchTouchEvent(ev(MotionEvent.ACTION_OUTSIDE))
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(Layer.COMPACT, v.layer)

        // tras una notificación vuelve a desplegarse pasando por la bolita
        v.setExpanded(true); ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        v.morph(Layer.NOTIF, viaBall = true, atBall = { v.setNotifContent(IslandNotif("k", "x", "App", "Hola", "", null, null)) })
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS)
        assertEquals(Layer.NOTIF, v.layer)
        v.morph(Layer.EXPANDED, viaBall = true)
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS)
        assertEquals(Layer.EXPANDED, v.layer)
    }
}
