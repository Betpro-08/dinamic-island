package com.dinamicisland.app

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** La isla recién añadida aún no está conectada a la ventana cuando se le pide aparecer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppearDetachedTest {
    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    private fun field(v: IslandView, name: String): View =
        IslandView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(v) as View

    @Test fun weatherCardVisibleWhenAppearingBeforeAttach() {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(act)
        act.setContentView(root)
        ShadowLooper.idleMainLooper()
        val f = Forecast(Place("Chamberí", "Madrid", 40.4, -3.7), "2026-12-16", 10, 5.0, 3.0, 0, true, 10.0, -2.0, 0, 0, 0.0,
            (10..33).map { WxHour(it % 24, 5.0, 0, 0.0, 0, true) }, null)
        val v = IslandView(act, noop)
        // como en el controlador: se rellena y se pide aparecer justo al añadir la ventana
        v.setNotifContent(IslandNotif("wx", "weather", "Tiempo", "Chamberí", "", null, null, wx = f))
        v.appear(Layer.NOTIF)
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(Layer.NOTIF, v.layer)
        assertEquals(1f, field(v, "notif").alpha, 0.01f)
        assertEquals(1f, field(v, "wTemp").alpha, 0.01f)
        assertEquals(1f, field(v, "wRain").alpha, 0.01f)
        assertEquals(1f, field(v, "wIcon").alpha, 0.01f)
    }
}
