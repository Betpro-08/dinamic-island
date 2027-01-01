package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** El probador de formas de la app (2.31). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class SceneTryTest {
    private fun idle(ms: Long) = repeat((ms / 16).toInt()) { ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS) }
    private fun <T : View> all(v: View, k: Class<T>): List<T> = (if (k.isInstance(v)) listOf(k.cast(v)!!) else emptyList()) +
        if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it), k) } else emptyList()
    private fun shot(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File(File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun tryEveryScene() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        MainActivity.animatePreview = true
        try {
            val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
            MainActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(a, 11)
            idle(400)
            val root = a.window.decorView
            val stage = all(root, LyricStage::class.java).single()
            fun label(t: String) = all(root, android.widget.TextView::class.java).first { it.text.toString() == t }
            for (s in Scene.lyric) {
                label(s.label).performClick(); idle(1000)
                assertEquals(s, stage.current()!!.scene); shot(stage, "forma_${s.name}_1")
                if (s == Scene.NEON) shot(root, "probador")
                idle(900); shot(stage, "forma_${s.name}_2")
            }
            label("Verlas todas seguidas").performClick(); idle(300)
            assertEquals(Scene.lyric[0], stage.current()!!.scene); idle(7000)
            assertEquals("pasa sola a la siguiente", Scene.lyric[1], stage.current()!!.scene)
            label("Parar")
            a.onBackPressed(); idle(400); label("Letras sincronizadas")
        } finally { MainActivity.animatePreview = false }
    }
}
