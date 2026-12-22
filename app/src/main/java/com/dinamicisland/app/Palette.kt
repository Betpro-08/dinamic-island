package com.dinamicisland.app

/** Colores de las pantallas de la app: azul noche. El acento cambia con la portada que suena; el resto es fijo. */
object Palette {
    const val bg = 0xFF171C24.toInt()
    const val surface = 0xFF252C38.toInt()
    const val line = 0xFF7C8799.toInt()
    const val ink = 0xFFF1F4F8.toInt()
    const val dim = 0xFFA7B1C0.toInt()
    const val accent = 0xFF93C7FF.toInt()
    const val onAccent = 0xFF0E1A28.toInt()
    const val green = 0xFF8FD9A8.toInt()
    const val red = 0xFFFF9A92.toInt()
    const val yellow = 0xFFF0C674.toInt()
    /** Cabecera de la pestaña Isla cuando no suena nada. */
    const val hero = 0xFF4A6C94.toInt()

    fun alpha(c: Int, a: Int) = (c and 0xFFFFFF) or (a shl 24)

    /** Cabecera: la fija sin música y el color de la portada cuando suena algo, sin saltos entre las dos. */
    fun heroFor(c: Int): Int {
        val d = intArrayOf(16, 8, 0).maxOf { kotlin.math.abs((c shr it and 255) - (accent shr it and 255)) }
        return mix(hero, mix(c, bg, 0.66f), (d / 60f).coerceAtMost(1f))
    }

    /** Color de portada aclarado lo justo para que se lea el texto de un botón y destaque en la barra. */
    fun readable(c: Int): Int {
        var t = 0f; var r = c
        while (contrast(r, onAccent) < 6f && t < 1f) { t += 0.04f; r = mix(c, ink, t) }
        return r
    }

    fun contrast(a: Int, b: Int): Float {
        val x = android.graphics.Color.luminance(a); val y = android.graphics.Color.luminance(b)
        return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
    }

    fun mix(a: Int, b: Int, t: Float) = android.animation.ArgbEvaluator().evaluate(t, a, b) as Int
}
