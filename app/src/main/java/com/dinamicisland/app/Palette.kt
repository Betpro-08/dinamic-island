package com.dinamicisland.app

import android.content.Context
import android.graphics.Color

/** Un tema de las pantallas de la app. El acento cambia con la portada que suena; el resto es fijo. */
class Palette(
    /** Se guarda en los ajustes: no cambiarlo. */
    val id: String,
    val label: String,
    val style: Int,
    val bg: Int, val surface: Int, val line: Int,
    val ink: Int, val dim: Int,
    val accent: Int, val onAccent: Int,
    /** Cabecera de la pestaña Isla cuando no suena nada. */
    val hero: Int,
    val light: Boolean = false,
) {
    val green = if (light) 0xFF1F7A45.toInt() else 0xFF8FD9A8.toInt()
    val red = if (light) 0xFFB3362C.toInt() else 0xFFFF9A92.toInt()
    val yellow = if (light) 0xFF855800.toInt() else 0xFFF0C674.toInt()
    /** Opacidad de la marca de la pestaña elegida. */
    val mark = if (light) 0x1C else 0x24

    /** Cabecera: la fija sin música y el color de la portada cuando suena algo, sin saltos entre las dos. */
    fun heroFor(c: Int): Int {
        val d = intArrayOf(16, 8, 0).maxOf { kotlin.math.abs((c shr it and 255) - (accent shr it and 255)) }
        return mix(hero, mix(c, bg, 0.66f), (d / 60f).coerceAtMost(1f))
    }

    /** Color de portada aclarado (u oscurecido en el tema claro) lo justo para que se lea un botón y destaque en la barra. */
    fun readable(c: Int): Int {
        var t = 0f; var r = c
        while (contrast(r, onAccent) < 6f && t < 1f) { t += 0.04f; r = mix(c, ink, t) }
        return r
    }

    companion object {
        val ALL = listOf(
            Palette("noche", "Noche", R.style.Tema_Noche, 0xFF171C24.toInt(), 0xFF252C38.toInt(), 0xFF7C8799.toInt(), 0xFFF1F4F8.toInt(), 0xFFA7B1C0.toInt(), 0xFF93C7FF.toInt(), 0xFF0E1A28.toInt(), 0xFF4A6C94.toInt()),
            Palette("bosque", "Bosque", R.style.Tema_Bosque, 0xFF13201C.toInt(), 0xFF20312B.toInt(), 0xFF76897F.toInt(), 0xFFF0F5F1.toInt(), 0xFFA3B5AB.toInt(), 0xFFCDEB74.toInt(), 0xFF18210A.toInt(), 0xFF3E7560.toInt()),
            Palette("ciruela", "Ciruela", R.style.Tema_Ciruela, 0xFF231821.toInt(), 0xFF352632.toInt(), 0xFF927F8D.toInt(), 0xFFF8F1F5.toInt(), 0xFFBDABB7.toInt(), 0xFFFFA3B8.toInt(), 0xFF33101C.toInt(), 0xFF8A5470.toInt()),
            Palette("marino", "Marino", R.style.Tema_Marino, 0xFF13203A.toInt(), 0xFF203153.toInt(), 0xFF7E8EB0.toInt(), 0xFFF2F5FB.toInt(), 0xFFA8B5CF.toInt(), 0xFFFFD76A.toInt(), 0xFF2B2000.toInt(), 0xFF3B62AE.toInt()),
            Palette("gris", "Gris", R.style.Tema_Gris, 0xFF1E1F21.toInt(), 0xFF2E3033.toInt(), 0xFF85888D.toInt(), 0xFFF4F4F3.toInt(), 0xFFAFB1B5.toInt(), 0xFFF4F4F3.toInt(), 0xFF1E1F21.toInt(), 0xFF5C5F64.toInt()),
            Palette("claro", "Claro", R.style.Tema_Claro, 0xFFF2F3F5.toInt(), 0xFFE1E4E9.toInt(), 0xFF757C88.toInt(), 0xFF171A20.toInt(), 0xFF565D69.toInt(), 0xFF2C57C9.toInt(), 0xFFFFFFFF.toInt(), 0xFFC3D0F0.toInt(), light = true),
        )

        fun of(c: Context): Palette = Prefs.theme(c).let { id -> ALL.firstOrNull { it.id == id } } ?: ALL[0]

        fun alpha(c: Int, a: Int) = (c and 0xFFFFFF) or (a shl 24)

        fun contrast(a: Int, b: Int): Float {
            val x = Color.luminance(a); val y = Color.luminance(b)
            return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
        }

        fun mix(a: Int, b: Int, t: Float) = android.animation.ArgbEvaluator().evaluate(t, a, b) as Int
    }
}
