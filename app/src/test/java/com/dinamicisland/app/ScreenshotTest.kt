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

    /** Todas las pantallas de la app con los permisos concedidos: la parte de arriba y, si no cabe, el resto. */
    /** La barra como la dibuja el móvil: capas por hardware y desenfoque de verdad. */
    @Test fun glassHardware() {
        MainActivity.animatePreview = false
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val v = a.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        var res = -1
        android.view.PixelCopy.request(a.window, bmp, { res = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        org.junit.Assert.assertEquals(android.view.PixelCopy.SUCCESS, res)
        java.io.FileOutputStream(File(out, "app_hardware.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun app() {
        val app = RuntimeEnvironment.getApplication()
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
            .setNotificationListenerAccessGranted(android.content.ComponentName(app, MediaListenerService::class.java), true)
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        listOf("Calendario", "Chrome", "FotMob", "Gmail", "Instagram", "Spotify", "WhatsApp", "YouTube").forEachIndexed { i, n ->
            val pkg = "prueba." + n.lowercase()
            val info = android.content.pm.ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = n; name = n }
            pm.installPackage(android.content.pm.PackageInfo().apply { packageName = pkg; applicationInfo = info })
            pm.setApplicationIcon(pkg, android.graphics.drawable.ColorDrawable(android.graphics.Color.HSVToColor(floatArrayOf(i * 45f, 0.45f, 0.6f))))
            pm.addResolveInfoForIntent(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER),
                android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = pkg; name = "A"; applicationInfo = info; nonLocalizedLabel = n } })
        }
        MainActivity.animatePreview = false
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = a.window.decorView
        val dm = a.resources.displayMetrics
        val open = MainActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }
        fun <T : View> all(v: View, k: Class<T>): List<T> = (if (k.isInstance(v)) listOf(k.cast(v)!!) else emptyList()) +
            if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it), k) } else emptyList()
        fun shoot(name: String, scrolls: Int = 0) {
            Thread.sleep(300); ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            save(root, dm.widthPixels, dm.heightPixels, "app_$name.png", 0xFF000000.toInt())
            val sc = all(root, android.widget.ScrollView::class.java).firstOrNull() ?: return
            for (k in 1..scrolls) {
                sc.scrollTo(0, k * dm.heightPixels * 78 / 100)
                save(root, dm.widthPixels, dm.heightPixels, "app_${name}_${k + 1}.png", 0xFF000000.toInt())
            }
        }
        shoot("isla", 1)
        // con otra portada: así queda la app cuando suena una canción azul
        val tint = MainActivity::class.java.getDeclaredMethod("applyAccent", Int::class.javaPrimitiveType).apply { isAccessible = true }
        val warm = MainActivity::class.java.getDeclaredField("accent").apply { isAccessible = true }.getInt(a)
        tint.invoke(a, ArtColors.fromPixels(IntArray(1024) { 0xFF2F6BFF.toInt() }).accent); open.invoke(a, 6); shoot("avisos_azul"); tint.invoke(a, warm); open.invoke(a, 0)
        val bar = all(root, GlassBar::class.java).single()
        fun nav(label: String) { val hit = ArrayList<View>(); bar.findViewsWithText(hit, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION); hit.first().performClick() }
        nav("Avisos"); shoot("avisos", 1)
        val j = PlaylistAnalyzer.Job("https://open.spotify.com/playlist/x")
        j.name = "Noches de verano"; j.source = PlaylistAnalyzer.Source.API
        val kinds = listOf(LyricsKind.SYNCED, LyricsKind.SYNCED, LyricsKind.PLAIN, LyricsKind.SYNCED, LyricsKind.NONE, LyricsKind.SYNCED, null)
        j.rows = kinds.mapIndexed { i, k -> PlaylistAnalyzer.Row(SpTrack("Canción ${i + 1}", "Artista ${i + 1}", null, 200_000)).apply { kind = k } }
        j.checked.set(6)
        PlaylistAnalyzer.setJobForTest(j)
        nav("Música"); shoot("musica", 1)
        PlaylistAnalyzer.setJobForTest(null)
        for ((t, n) in listOf(3 to "excluidas", 4 to "modos", 5 to "juegos", 8 to "pausa", 9 to "diarios", 10 to "apps")) { open.invoke(a, t); shoot(n) }
        a.onBackPressed()
        check(all(root, TextView::class.java).any { it.text == "Transición con bolita" }) { "atrás debe volver a Avisos" }
    }

    /** Las mismas pantallas con cada paleta, para compararlas. */
    @Test fun palettes() {
        val app = RuntimeEnvironment.getApplication()
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
            .setNotificationListenerAccessGranted(android.content.ComponentName(app, MediaListenerService::class.java), true)
        MainActivity.animatePreview = false
        val before = Palette.current
        val open = MainActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }
        for (p in Palette.ALL) {
            Palette.current = p
            val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            val dm = a.resources.displayMetrics
            for ((t, n) in listOf(0 to "isla", 6 to "avisos", 7 to "tiempo", 4 to "modos")) {
                open.invoke(a, t); Thread.sleep(300)
                save(a.window.decorView, dm.widthPixels, dm.heightPixels, "pal_${p.name}_$n.png", p.bg)
            }
        }
        Palette.current = before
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
        Morning.log(app, "Día de estudio (desbloqueo)")
        Morning.log(app, "Día de estudio mostrado en la isla")
        val i = android.content.Intent(app, MainActivity::class.java).putExtra("tab", 9)
        val a = Robolectric.buildActivity(MainActivity::class.java, i).setup().get()
        val dm = a.resources.displayMetrics
        save(a.window.decorView, dm.widthPixels, dm.heightPixels * 13 / 10, "app_daily.png", 0xFF0B0B10.toInt())
    }
}
