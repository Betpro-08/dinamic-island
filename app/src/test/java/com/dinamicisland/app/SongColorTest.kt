package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** 2.21: la isla coge el color de la portada con el primer aviso de cada canción. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SongColorTest {
    @Test fun firstMetadataGivesColors() {
        val app = RuntimeEnvironment.getApplication()
        Prefs.sp(app).edit().putBoolean("lyrics", false).apply()
        val c = IslandController(app)
        fun colors() = c.javaClass.getDeclaredField("colors").apply { isAccessible = true }.get(c) as ArtColors.Scheme
        fun expected(color: Int) = ArtColors.fromPixels(IntArray(1024) { color })
        fun song(t: String, color: Int) {
            val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            val m = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, t)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, b).build()
            c.javaClass.getDeclaredMethod("onMetadata", MediaMetadata::class.java).apply { isAccessible = true }.invoke(c, m)
            // el color se calcula en otro hilo: se espera a que llegue
            for (i in 1..200) { Thread.sleep(20); ShadowLooper.idleMainLooper(); if (colors() == expected(color)) break }
        }
        song("A", Color.RED)
        assertNotEquals(ArtColors.DEFAULT, colors())
        assertEquals(expected(Color.RED), colors())
        song("B", Color.BLUE)
        assertEquals(expected(Color.BLUE), colors())
        // la app se tiñe con el mismo color y lo suelta cuando se apaga «Color según la portada»
        assertEquals(expected(Color.BLUE).accent, c.coverAccent())
        assertEquals("B", c.song()?.first)
        Prefs.setArtColor(app, false)
        assertEquals(null, c.coverAccent())
        c.destroy()
    }
}
