package com.dinamicisland.app

/** Colores de las pantallas de la app. El acento cambia con la portada que suena; el resto es fijo. */
class Palette(
    val name: String,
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
    /** Tinte del cristal de la barra sobre lo que tiene detrás. */
    fun glass(alpha: Int) = (surface and 0xFFFFFF) or (alpha shl 24)
    fun inkAlpha(alpha: Int) = (ink and 0xFFFFFF) or (alpha shl 24)

    companion object {
        private fun p(n: String, bg: Long, s: Long, l: Long, ink: Long, dim: Long, a: Long, on: Long, hero: Long, light: Boolean = false) =
            Palette(n, bg.toInt(), s.toInt(), l.toInt(), ink.toInt(), dim.toInt(), a.toInt(), on.toInt(), hero.toInt(), light)
        val ALL = listOf(
            p("1", 0xFF171C24, 0xFF252C38, 0xFF7C8799, 0xFFF1F4F8, 0xFFA7B1C0, 0xFF93C7FF, 0xFF0E1A28, 0xFF4A6C94),
            p("2", 0xFF13201C, 0xFF20312B, 0xFF76897F, 0xFFF0F5F1, 0xFFA3B5AB, 0xFFCDEB74, 0xFF18210A, 0xFF3E7560),
            p("3", 0xFF231821, 0xFF352632, 0xFF927F8D, 0xFFF8F1F5, 0xFFBDABB7, 0xFFFFA3B8, 0xFF33101C, 0xFF8A5470),
            p("4", 0xFF13203A, 0xFF203153, 0xFF7E8EB0, 0xFFF2F5FB, 0xFFA8B5CF, 0xFFFFD76A, 0xFF2B2000, 0xFF3B62AE),
            p("5", 0xFF1E1F21, 0xFF2E3033, 0xFF85888D, 0xFFF4F4F3, 0xFFAFB1B5, 0xFFF4F4F3, 0xFF1E1F21, 0xFF5C5F64),
            p("6", 0xFFF2F3F5, 0xFFE1E4E9, 0xFF757C88, 0xFF171A20, 0xFF565D69, 0xFF2C57C9, 0xFFFFFFFF, 0xFFC3D0F0, true),
        )
        /** Cabecera: la de la paleta sin música y el color de la portada cuando suena algo, sin saltos entre las dos. */
        fun heroFor(p: Palette, accent: Int): Int {
            val d = maxOf(kotlin.math.abs((accent shr 16 and 255) - (p.accent shr 16 and 255)),
                kotlin.math.abs((accent shr 8 and 255) - (p.accent shr 8 and 255)), kotlin.math.abs((accent and 255) - (p.accent and 255)))
            return androidMix(p.hero, androidMix(accent, p.bg, 0.66f), (d / 60f).coerceAtMost(1f))
        }
        var current = ALL[0]
    }
}

internal fun androidMix(a: Int, b: Int, t: Float) = android.animation.ArgbEvaluator().evaluate(t, a, b) as Int
