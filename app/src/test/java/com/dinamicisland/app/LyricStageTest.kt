package com.dinamicisland.app

import android.app.Activity
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class LyricStageTest {
    // frases inventadas para la prueba
    private val lrc = LrcParser.parse("""
        [00:08.00]Te doy mi corazón entero
        [00:12.00]y tú me miras de lejos
        [00:16.00]Esta noche no hay nadie
        [00:20.00]solo queda la luna
        [00:24.00]Llueve sobre la ciudad
        [00:28.00]y el fuego no se apaga
        [00:32.00]Vamos juntos hasta el mar
        [00:36.00]que el sol nos espera
        [00:40.00]
        [00:50.00]Baila conmigo despacio
    """.trimIndent())
    init {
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
    private val art: Bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 300f, 300f, 0xFF123A8C.toInt(), 0xFF7A3FD0.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 300f, 300f, p)
        p.shader = null; p.color = 0xFFF2C14E.toInt(); c.drawCircle(195f, 110f, 48f, p); p.color = 0xFF0C1330.toInt(); c.drawRect(0f, 205f, 300f, 300f, p)
    }
    private fun idle(ms: Long) = repeat((ms / 16).toInt().coerceAtLeast(1)) { ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS) }
    private fun find(v: View, t: String) = ArrayList<View>().also { v.findViewsWithText(it, t, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first()
    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: Any, n: String) = v.javaClass.getDeclaredField(n).apply { isAccessible = true }.get(v) as T
    private fun shot(name: String, h: Int = 440) {
        val b = Bitmap.createBitmap(root.width, act.dpi(h), Bitmap.Config.ARGB_8888); root.draw(Canvas(b))
        File(File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun island(pos: Long): IslandView {
        val v = IslandView(act, noop)
        root.removeAllViews()
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = act.dpi(20) })
        val px = IntArray(90000); art.getPixels(px, 0, 300, 0, 0, 300, 300)
        v.setScheme(ArtColors.fromPixels(px), animate = false)
        v.render(IslandState("Canción de prueba", "Artista", art, true, pos, 60_000, lrc)); v.appear(Layer.COMPACT); idle(1500)
        v.setExpanded(true); idle(1500)
        return v
    }
    /** Reproduce de [from] a [to] fotograma a fotograma. */
    private fun play(v: IslandView, from: Long, to: Long) { var t = from; while (t < to) { idle(16); v.tick(t); t += 16 } }

    @Test fun scenesAndEffects() {
        val v = island(1000)
        val stage = field<LyricStage>(v, "stage")
        val seen = HashSet<Scene>()
        play(v, 3000, 4000); assertEquals(Scene.VINYL, stage.current()!!.scene); shot("escena_disco")
        // cada escena con una frase distinta
        val at = listOf(9500L, 17200L, 25600L, 30000L, 34500L, 37800L, 52000L)
        val names = listOf("corazon", "noche", "lluvia", "fuego", "mar", "sol", "baila")
        val scenes = listOf(Scene.SPLIT, Scene.GLOW, Scene.HORIZON, Scene.BOKEH, Scene.DOTS, Scene.GLOW, Scene.SPLIT)
        val segs = LyricStage::class.java.getDeclaredField("segs").apply { isAccessible = true }
        val plan = StagePlan.build(lrc, 60_000, 1)
        segs.set(stage, plan.map { s -> val k = at.indexOfFirst { it in s.start until s.end }; if (k < 0 || s.line == null) s else Segment(s.start, s.end, scenes[k], s.line) })
        for (k in at.indices) {
            play(v, at[k] - 1200, at[k]); seen.add(stage.current()!!.scene); shot("escena_" + names[k])
        }
        assertEquals(5, seen.size)
    }

    /** 2.29: los seis efectos nuevos, cada uno sobre una escena. */
    @Test fun newEffects() {
        val l = LrcParser.parse("[00:02.00]Todo se ha roto\n[00:06.00]Te traigo flores\n[00:10.00]Me lleva el viento\n[00:14.00]Toda la ciudad\n[00:18.00]Se va el tiempo\n[00:22.00]Hoy hay fiesta")
        val v = island(1000); v.render(IslandState("Otra de prueba", "Artista", art, true, 1000, 26_000, l)); idle(1200)
        val sc = listOf(Scene.GLOW, Scene.SPLIT, Scene.BOKEH, Scene.HORIZON, Scene.GLOW, Scene.SPLIT)
        val st = field<LyricStage>(v, "stage"); val segs = LyricStage::class.java.getDeclaredField("segs").apply { isAccessible = true }
        fun plan(f: (Int) -> Scene) { var n = 0; segs.set(st, StagePlan.build(l, 26_000, 1).map { if (it.line == null) it else Segment(it.start, it.end, f(n++), it.line) }) }
        plan { sc[it] }
        for (k in 0..5) { play(v, 2000L + k * 4000, 5000L + k * 4000); assertNotNull(st.current()!!.line!!.theme); shot("efecto_$k") }
        plan { Scene.DOTS }
        for (k in listOf(1, 3)) { play(v, 2000L + k * 4000, 5000L + k * 4000); shot("efecto_claro_$k") }
    }

    @Test fun buttonSwitchesToListAndIsRemembered() {
        val v = island(9000)
        val stage = field<LyricStage>(v, "stage"); val box = field<View>(v, "lyricsBox")
        assertEquals(View.VISIBLE, stage.visibility); assertEquals(View.INVISIBLE, box.visibility)
        find(v, "Ver la letra en lista").performClick()
        idle(200); shot("escena_cambio"); idle(600)
        assertEquals(View.INVISIBLE, stage.visibility); assertEquals(1f, box.alpha, 0f); shot("escena_lista")
        assertFalse(Prefs.lyricStage(act))
        find(v, "Ver la letra animada").performClick(); idle(800)
        assertEquals(1f, stage.alpha, 0f); assertTrue(Prefs.lyricStage(act))
    }

    @Test fun planCoversTheSong() {
        for (seed in 1L..40L) {
            val p = StagePlan.build(lrc, 60_000, seed)
            assertEquals(0L, p.first().start); assertEquals(60_000L, p.last().end)
            for (k in 1 until p.size) assertEquals("sin huecos", p[k - 1].end, p[k].start)
            assertEquals("en la pausa vuelve el disco", Scene.VINYL, p.first { 45_000L in it.start until it.end }.scene)
            val l = p.filter { it.line != null }
            for (k in 2 until l.size) assertFalse("no más de dos frases seguidas", l[k].scene == l[k - 1].scene && l[k].scene == l[k - 2].scene)
            for (s in l) assertTrue(s.line!!.starts.all { it in s.start until s.end } && s.line!!.starts.toList() == s.line!!.starts.sorted())
        }
        // cantado muy deprisa: la frase entera, no palabra a palabra
        val rap = LrcParser.parse("[00:01.00]uno dos tres cuatro cinco seis siete ocho nueve diez\n[00:02.50]once doce trece catorce quince dieciséis diecisiete")
        for (sd in 1L..30L) assertTrue(StagePlan.build(rap, 10_000, sd).first { it.line != null }.scene.whole)
        // baraja: en las primeras escenas salen todas las formas
        val long = LrcParser.parse((0 until 30).joinToString("\n") { "[%02d:%02d.00]te busco entre la gente".format(it * 4 / 60, it * 4 % 60) })
        for (sd in 1L..20L) {
            val sc = StagePlan.build(long, 124_000, sd).filter { it.line != null }.map { it.scene }
            assertEquals(Scene.lyric.toSet(), sc.take(Scene.lyric.size).toSet()); for (k in 1 until sc.size) assertNotEquals(sc[k - 1], sc[k])
        }
    }

    @Test fun wordsHaveMeaning() {
        assertEquals(LyricTheme.LOVE, LyricThemes.of("¡Corazón,")); assertEquals(LyricTheme.LOVE, LyricThemes.of("heart's")); assertEquals(LyricTheme.LOVE, LyricThemes.of("cora,"))
        assertEquals(LyricTheme.RAIN, LyricThemes.of("Lluvia")); assertNull(LyricThemes.of("mesa"))
        fun es(t: String) = StagePlan.build(LrcParser.parse("[00:01.00]de la que no me\n[00:05.00]$t"), 9000, 1).last { it.line != null }.line!!.theme
        assertEquals(LyricTheme.LOVE, es("Yo te quiero a ti")); assertNull(es("Quiero irme de aquí"))
        assertEquals(LyricTheme.SUN, es("Por la mañana temprano")); assertNull(es("Mañana me voy"))
        assertEquals(LyricTheme.SUN, es("Es de día")); assertNull(es("Un día más")); assertNull(es("Hace días que no"))
        assertEquals(LyricTheme.NIGHT, es("Volver a soñar")); assertEquals("ñ en dos piezas", LyricTheme.NIGHT, es("Volver a son\u0303ar")); assertNull(es("Va a sonar el móvil"))
        assertEquals(LyricTheme.FIRE, es("Todo en llamas")); assertNull(es("Por qué no me llamas"))
        assertNull(LyricThemes.of("blue")); assertNull(LyricThemes.of("blues"))
        assertEquals("frase en inglés en una canción en español", LyricTheme.RAIN, es("and you in the rain"))
        // los dos idiomas a la vez, en la misma frase
        assertEquals(LyricTheme.LOVE, es("Dame tu love otra vez")); assertEquals(LyricTheme.LOVE, es("give me your corazón"))
        assertEquals(LyricTheme.SEA, es("Down by the sea")); assertNull("no es el mar", es("Lo que sea, o sea, no seas así"))
        for ((t, th) in listOf("Se me ha roto el alma" to LyricTheme.BROKEN, "Un ramo de flores" to LyricTheme.FLOWERS, "Me lleva el viento" to LyricTheme.WIND,
            "Las calles vacías" to LyricTheme.CITY, "Se acaba el tiempo" to LyricTheme.CLOCK, "We came to party" to LyricTheme.PARTY)) assertEquals(t, th, es(t))
    }
}
