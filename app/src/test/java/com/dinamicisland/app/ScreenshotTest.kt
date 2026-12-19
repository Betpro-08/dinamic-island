package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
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
class ScreenshotTest {
    @org.junit.Before fun frames() {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        MainActivity.animatePreview = false
    }

    private val out = File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }

    private fun art(): Bitmap {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = android.graphics.Paint()
        p.shader = android.graphics.LinearGradient(0f, 0f, 300f, 300f, 0xFFFF6A3D.toInt(), 0xFF7C5CFF.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 300f, 300f, p)
        return b
    }

    private val lrc = LrcParser.parse(
        """
        [00:10.00]La ciudad se apaga lenta
        [00:14.00]Y bailamos bajo luces de neón
        [00:19.00]Nadie sabe dónde vamos
        [00:23.00]pero el ritmo sabe el camino
        """.trimIndent(),
    )

    private fun save(v: View, w: Int, h: Int, name: String, bg: Int = 0xFF1A1A2E.toInt()) {
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(bg); v.draw(c)
        File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val noop = object : IslandActions {
        override fun prev() {}
        override fun next() {}
        override fun playPause() {}
        override fun seekTo(ms: Long) {}
        override fun onExpandedChanged(expanded: Boolean) {}
    }

    @Test fun island() {
        val ctx = RuntimeEnvironment.getApplication()
        val dm = ctx.resources.displayMetrics
        val w = dm.widthPixels
        fun host(v: View) = FrameLayout(ctx).apply { addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER_HORIZONTAL).apply { topMargin = ctx.dpi(20) }) }

        val px = IntArray(300 * 300).also { art().getPixels(it, 0, 300, 0, 0, 300, 300) }
        val sch = ArtColors.fromPixels(px)
        val v1 = IslandView(ctx, noop)
        v1.setScheme(sch, animate = false)
        v1.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 16_500, 218_000, lrc))
        save(host(v1), w, ctx.dpi(80), "island_compact_lyrics.png")

        val v2 = IslandView(ctx, noop)
        v2.render(IslandState("Mar de Fondo", "Los Satélites", null, true, 16_500, 218_000, null))
        save(host(v2), w, ctx.dpi(80), "island_compact_title.png")
        val v2b = IslandView(ctx, noop)
        v2b.render(IslandState("Lluvia", "Nube", null, true, 16_500, 218_000, null))
        save(host(v2b), w, ctx.dpi(80), "island_compact_short_title.png")

        val v3 = IslandView(ctx, noop)
        v3.setScheme(sch, animate = false)
        v3.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 16_500, 218_000, lrc))
        v3.setExpanded(true, animate = false)
        v3.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 16_500, 218_000, lrc))
        save(host(v3), w, ctx.dpi(420), "island_expanded.png")

        val logo = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF00985F.toInt()) }
        val nv = IslandView(ctx, noop)
        val px2 = IntArray(120 * 120).also { logo.getPixels(it, 0, 120, 0, 0, 120, 120) }
        nv.setScheme(ArtColors.fromPixels(px2), animate = false)
        nv.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 16_500, 218_000, lrc))
        nv.showNotif(IslandNotif("k", "com.mobilefootie.wc2010", "FotMob", "⚽ ¡Gol! Local 2 - 1 Visitante", "Delantero 78' · Asistencia del centrocampista", logo, null), animate = false)
        save(host(nv), w, ctx.dpi(160), "island_notification.png")

        Prefs.setLyricsVisible(ctx, false)
        val v4 = IslandView(ctx, noop)
        v4.setScheme(sch, animate = false)
        v4.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 16_500, 218_000, lrc))
        v4.setExpanded(true, animate = false)
        save(host(v4), w, ctx.dpi(300), "island_expanded_nolyrics.png")
        val v5 = IslandView(ctx, noop)
        v5.setScheme(sch, animate = false)
        v5.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 16_500, 218_000, lrc))
        save(host(v5), w, ctx.dpi(80), "island_compact_hidden.png")
        Prefs.setLyricsVisible(ctx, true)
        val v6 = IslandView(ctx, noop)
        v6.setScheme(sch, animate = false)
        v6.render(IslandState("Luces de Neón", "Aurora Vega", art(), true, 21_000, 218_000, lrc))
        save(host(v6), w, ctx.dpi(80), "island_compact_short.png")
    }

    @Test fun app() {
        val ctl = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = ctl.get()
        val root = a.window.decorView
        val dm = a.resources.displayMetrics
        save(root, dm.widthPixels, dm.heightPixels, "app_home.png", 0xFF0B0B10.toInt())
        fun nav(label: String) {
            fun find(v: View): TextView? = when {
                v is TextView && v.text.toString().endsWith(label) -> v
                v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
                else -> null
            }
            find(root)!!.performClick()
            ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        nav("Modos"); save(root, dm.widthPixels, dm.heightPixels, "app_modes.png", 0xFF0B0B10.toInt())
        val j = PlaylistAnalyzer.Job("https://open.spotify.com/playlist/x")
        j.name = "Noches de verano"; j.source = PlaylistAnalyzer.Source.API
        val kinds = listOf(LyricsKind.SYNCED, LyricsKind.SYNCED, LyricsKind.PLAIN, LyricsKind.SYNCED, LyricsKind.NONE, LyricsKind.SYNCED, null)
        j.rows = kinds.mapIndexed { i, k -> PlaylistAnalyzer.Row(SpTrack("Canción ${i + 1}", "Artista ${i + 1}", null, 200_000)).apply { kind = k } }
        j.checked.set(6)
        PlaylistAnalyzer.setJobForTest(j)
        nav("Letras"); save(root, dm.widthPixels, dm.heightPixels, "app_letras.png", 0xFF0B0B10.toInt())
        PlaylistAnalyzer.setJobForTest(null)
        nav("Isla"); save(root, dm.widthPixels, dm.heightPixels, "app_island.png", 0xFF0B0B10.toInt())
        nav("Apps"); Thread.sleep(500); ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        save(root, dm.widthPixels, dm.heightPixels, "app_apps.png", 0xFF0B0B10.toInt())
    }

    @Test fun notifSettings() {
        val i = android.content.Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra("tab", 6)
        val a = Robolectric.buildActivity(MainActivity::class.java, i).setup().get()
        val dm = a.resources.displayMetrics
        save(a.window.decorView, dm.widthPixels, dm.heightPixels, "app_notif.png", 0xFF0B0B10.toInt())
    }

    @Test fun dailySettings() {
        val app = RuntimeEnvironment.getApplication()
        Prefs.sp(app).edit().remove("wx_log").apply()
        Morning.log(app, "📚 Día de estudio (desbloqueo)")
        Morning.log(app, "📚 Día de estudio mostrado en la isla")
        val i = android.content.Intent(app, MainActivity::class.java).putExtra("tab", 9)
        val a = Robolectric.buildActivity(MainActivity::class.java, i).setup().get()
        val dm = a.resources.displayMetrics
        save(a.window.decorView, dm.widthPixels, dm.heightPixels * 13 / 10, "app_daily.png", 0xFF0B0B10.toInt())
    }
}
