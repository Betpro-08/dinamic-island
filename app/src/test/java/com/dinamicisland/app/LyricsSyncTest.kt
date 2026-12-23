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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class LyricsSyncTest {
    private val lrc = LrcParser.parse("[00:10.00]Primera línea\n[00:14.00]Segunda línea\n[00:19.00]Tercera línea\n[00:23.00]Cuarta línea")
    init {
        // fotogramas de verdad: sin esto las animaciones terminan al instante
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }
    private val act = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
    private val root = FrameLayout(act).also { it.setBackgroundColor(0xFF6B7A90.toInt()); act.setContentView(it) }
    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    private fun song(title: String, pos: Long, l: List<LrcLine>? = lrc) = IslandState(title, "Artista", null, true, pos, 200_000, l)
    private fun idle(ms: Long) = repeat((ms / 16).toInt().coerceAtLeast(1)) { ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS) }
    private fun find(v: View, d: String) = ArrayList<View>().also { v.findViewsWithText(it, d, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first()
    private fun has(v: View, t: String) = ArrayList<View>().also { v.findViewsWithText(it, t, View.FIND_VIEWS_WITH_TEXT) }.isNotEmpty()
    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: IslandView, n: String) = IslandView::class.java.getDeclaredField(n).apply { isAccessible = true }.get(v) as T
    private fun line(v: IslandView) = field<KaraokeView>(v, "lCur").text
    private fun shot(name: String) {
        val b = Bitmap.createBitmap(root.width, act.dpi(420), Bitmap.Config.ARGB_8888); root.draw(Canvas(b))
        File(File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun island(pos: Long): IslandView {
        val v = IslandView(act, noop)
        root.removeAllViews()
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = act.dpi(20) })
        v.setScheme(ArtColors.fromPixels(IntArray(1024) { 0xFF7C5CFF.toInt() }), animate = false)
        v.render(song("Canción", pos)); v.appear(Layer.COMPACT); idle(1500)
        v.setExpanded(true); idle(1500)
        return v
    }

    @Test fun adjustsAndRemembersEachSong() {
        val v = island(13_800)
        val pill = field<SubPill>(v, "syncPill")
        assertEquals(View.GONE, pill.visibility)
        assertEquals("Primera línea", line(v))
        shot("letra_ajuste_0")
        find(v, "Ajustar el momento").performClick()
        for (k in 1..4) { idle(listOf(96L, 96L, 176L, 112L)[k - 1]); shot("letra_abre_$k") }
        idle(1500)
        assertTrue(v.syncOpen && pill.open)
        assertTrue("cuelga debajo de la isla", pill.top >= field<View>(v, "pill").bottom)
        find(v, "Adelantar la letra").performClick()
        assertTrue(has(v, "Letra adelantada") && has(v, "0,25 s"))
        assertEquals("con +0,25 s la segunda línea (14,0) entra a los 13,8", "Segunda línea", line(v))
        idle(500); shot("letra_ajuste_1")
        repeat(3) { find(v, "Atrasar la letra").performClick() }
        assertTrue(has(v, "Letra atrasada") && has(v, "0,50 s"))
        v.tick(14_400); assertEquals("Primera línea", line(v))
        v.tick(14_500); assertEquals("Segunda línea", line(v))

        // otra canción no hereda el ajuste, y al volver a la primera sigue guardado
        v.render(song("Otra", 14_100)); assertEquals("Segunda línea", line(v)); assertTrue(has(v, "0,00 s"))
        val again = island(14_100)
        assertEquals("Primera línea", line(again))
        assertEquals(-500L, LyricsStore.offset(act, "Canción", "Artista"))
    }

    @Test fun closesWithIslandAndWithoutLyrics() {
        val v = island(12_000)
        val pill = field<SubPill>(v, "syncPill")
        val b = find(v, "Ajustar el momento")
        b.performClick(); idle(1500)
        // cerrar y abrir a medias no da saltos
        b.performClick(); idle(150); val mid = pill.ex
        assertTrue("a medio cerrar: $mid", mid > 0f && mid < 1f)
        b.performClick(); idle(17); assertTrue("salto ${pill.ex} desde $mid", kotlin.math.abs(pill.ex - mid) < 0.35f)
        idle(1500); assertEquals(1f, pill.ex, 0.01f)
        v.setExpanded(false); idle(1500)
        assertFalse(v.syncOpen); assertEquals(View.GONE, pill.visibility)
        v.setExpanded(true); idle(1500); b.performClick(); idle(1500)
        v.render(song("Sin letra", 1_000, null)); idle(1500)
        assertFalse(v.syncOpen); assertEquals(View.GONE, b.visibility); assertEquals(View.GONE, pill.visibility)
    }
}
