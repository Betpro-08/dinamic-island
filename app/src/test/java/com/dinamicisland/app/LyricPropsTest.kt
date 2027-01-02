package com.dinamicisland.app

import android.app.Activity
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

/** Pistola, coche, caballo, reloj de oro, cigarro y banderas. Frases inventadas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class LyricPropsTest {
    private val act = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val out = File(System.getProperty("user.dir"), "../../screens").apply { mkdirs() }
    private fun stage(text: String, scene: Scene, accent: Int = 0xFF3A6FE0.toInt()) = LyricStage(act).apply {
        layout(0, 0, act.dpi(367), act.dpi(190)); setColors(ArtColors.fromPixels(IntArray(1024) { accent })); setDemo(LrcParser.parse("[00:00.10]$text"), 4200, scene)
    }
    private fun LyricStage.run(from: Long, to: Long) { var t = from; while (t < to) { ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS); step(t); t += 16 } }
    private fun shot(v: View, name: String) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun drawings() {
        val p = listOf("Guarda la pistola" to LyricTheme.GUN, "Súbete a mi coche" to LyricTheme.CAR, "Corre como un caballo" to LyricTheme.HORSE, "Brilla mi Rolex" to LyricTheme.WATCH, "Apaga ese cigarro" to LyricTheme.SMOKE)
        val sc = listOf(Scene.SPOT, Scene.HORIZON, Scene.DOTS, Scene.TUNNEL, Scene.NEON)
        for ((k, x) in p.withIndex()) for (q in 0..1) {
            val v = stage(x.first.replace("Brilla", "Mira"), if (q == 0) Scene.GLOW else sc[(k + 1) % 5], if (q == 0) 0xFF3A6FE0.toInt() else 0xFFB0484E.toInt())
            v.run(0, 2500); assertEquals(x.second, v.current()!!.line!!.theme); shot(v, "dibujo_${x.second}_$q")
        }
    }

    @Test fun partyDrawings() {
        val p = listOf("Cuenta mi dinero" to LyricTheme.MONEY, "Luces en la disco" to LyricTheme.DISCO, "Ponme una copa" to LyricTheme.DRINK, "Saca el champán" to LyricTheme.CHAMPAGNE, "Gracias a Dios" to LyricTheme.HEAVEN,
            "Hazme una foto" to LyricTheme.PHOTO, "Eres una diabla" to LyricTheme.DEVIL, "Cuatro diamantes" to LyricTheme.DIAMOND)
        val sc = listOf(Scene.SPOT, Scene.LIQUID, Scene.DOTS, Scene.POSTER, Scene.NEON, Scene.HORIZON)
        for ((k, x) in p.withIndex()) for (q in 0..1) {
            val v = stage(x.first, if (q == 0) Scene.GLOW else sc[k % 6], if (q == 0) 0xFF3A6FE0.toInt() else 0xFFB0484E.toInt())
            v.run(0, 2500); val s = v.current()!!; assertEquals(x.second, s.line!!.theme); shot(v, "fiesta_${k}_$q")
            if (q == 0) {               // el dibujo solo, sin letra
                val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF171B26.toInt()); v.props(Canvas(b), x.second, s, 1f, 0xFFBFD0F7.toInt())
                File(out, "suelto_$k.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Test fun bottleOfChampagne() { val v = stage("Abre la botella de champán", Scene.GLOW); v.run(0, 2500); assertEquals(LyricTheme.CHAMPAGNE, v.current()!!.line!!.theme) }

    @Test fun redHearts() {
        for ((k, sc) in listOf(Scene.GLOW, Scene.DOTS, Scene.POSTER, Scene.NEON).withIndex()) {
            val v = stage(if (k == 3) "Me lo has roto" else "Dame tu cora", sc, if (k == 2) 0xFFC0303A.toInt() else 0xFF3A6FE0.toInt())
            v.run(0, 2600); assertEquals(if (k == 3) LyricTheme.BROKEN else LyricTheme.LOVE, v.current()!!.line!!.theme); shot(v, "corazon_$k")
        }
    }

    @Test fun flags() {
        val names = mapOf("pr" to "PR", "es" to "España", "co" to "Colombia", "mx" to "México", "ar" to "Argentina", "do" to "Dominicana", "cu" to "Cuba", "ve" to "Venezuela", "us" to "USA", "cl" to "Chile", "pe" to "Perú", "ec" to "Ecuador", "uy" to "Uruguay",
            "pa" to "Panamá", "cr" to "Costa Rica", "br" to "Brasil", "it" to "Italia", "fr" to "Francia", "pt" to "Portugal", "de" to "Alemania", "en" to "Inglaterra", "jp" to "Japón", "ma" to "Marruecos", "jm" to "Jamaica", "kr" to "Corea")
        assertEquals(LyricFlags.codes, names.keys)
        val sc = listOf(Scene.GLOW, Scene.LIQUID, Scene.POSTER, Scene.DOTS, Scene.NEON)
        for ((k, x) in names.entries.withIndex()) { val v = stage("Vengo de ${x.value}", sc[k % 5]); v.run(0, 2600); assertEquals(x.key, v.current()!!.line!!.flags.last()); shot(v, "bandera_${x.key}") }
        // dos países en la misma frase
        val v = stage("Colombia y Puerto Rico", Scene.SPOT); v.run(0, 2500)
        assertEquals(listOf("co", null, "pr", "pr"), v.current()!!.line!!.flags.toList())
    }

    @Test fun words() {
        fun f(t: String): String? { val w = t.split(" "); return w.indices.firstNotNullOfOrNull { LyricFlags.of(w[it], w.getOrNull(it - 1), w.getOrNull(it + 1)) } }
        for ((t, c) in listOf("desde Puerto Rico" to "pr", "soy de PR" to "pr", "P.R. en la casa" to "pr", "toda boricua" to "pr", "voy a Costa Rica" to "cr", "made in USA" to "us", "los Estados Unidos" to "us",
            "ella usa tacones" to null, "el puerto viejo" to null, "qué comida rica" to null, "viva España" to "es", "mi mexicana" to "mx", "mi china" to null, "cuban link" to null)) assertEquals(t, c, f(t))
        fun th(t: String): LyricTheme? { val w = t.split(" "); return w.indices.firstNotNullOfOrNull { LyricThemes.of(w[it], w.getOrNull(it - 1), w.getOrNull(it + 1)) } }
        for ((t, x) in listOf("Costa Rica" to LyricTheme.FLAG, "por la costa" to LyricTheme.SEA, "pegó un tiro" to LyricTheme.GUN, "me tiro al suelo" to null, "se arma la grande" to null, "el arma" to LyricTheme.GUN,
            "un Richard Mille" to LyricTheme.WATCH, "mi reloj" to LyricTheme.CLOCK, "another shot" to null, "I drive alone" to LyricTheme.CAR, "fumando solo" to LyricTheme.SMOKE,
            "un Don Julio" to LyricTheme.DRINK, "en julio" to null, "ven bebé" to null, "Black Label" to LyricTheme.DRINK, "un Moët" to LyricTheme.CHAMPAGNE, "qué frío el hielo" to LyricTheme.SNOW, "fuego lento" to LyricTheme.FIRE, "en la discoteca" to LyricTheme.DISCO,
            "I got rich" to LyricTheme.MONEY, "on the dancefloor" to LyricTheme.DISCO, "one more drink" to LyricTheme.DRINK, "taking shots" to LyricTheme.DRINK, "shots fired" to null, "pop champagne" to LyricTheme.CHAMPAGNE, "thank the Lord" to LyricTheme.HEAVEN,
            "take a picture" to LyricTheme.PHOTO, "dance with the devil" to LyricTheme.MUSIC, "the devil inside" to LyricTheme.DEVIL, "gold chains" to LyricTheme.DIAMOND, "en el Bentley" to LyricTheme.CAR, "un Rolls Royce" to LyricTheme.CAR)) assertEquals(t, x, th(t))
    }
}
