package com.dinamicisland.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Saca de la portada un color principal y lo adapta para la isla (fondo oscuro legible + acento claro). */
object ArtColors {
    data class Scheme(val bg: Int, val bg2: Int, val accent: Int, val accent2: Int)

    val DEFAULT = Scheme(0xFF000000.toInt(), 0xFF000000.toInt(), ACCENT, ACCENT2)

    /** [px] son píxeles ARGB de la portada reducida (p. ej. 32x32). */
    fun fromPixels(px: IntArray): Scheme {
        val bins = 36
        val w = DoubleArray(bins)
        val r = DoubleArray(bins); val g = DoubleArray(bins); val b = DoubleArray(bins)
        var ar = 0.0; var ag = 0.0; var ab = 0.0; var n = 0
        val hsv = FloatArray(3)
        for (p in px) {
            if ((p ushr 24) < 128) continue
            val pr = (p shr 16) and 0xFF; val pg = (p shr 8) and 0xFF; val pb = p and 0xFF
            ar += pr; ag += pg; ab += pb; n++
            rgbToHsv(pr, pg, pb, hsv)
            val s = hsv[1]; val v = hsv[2]
            if (s < 0.22f || v < 0.18f) continue
            val weight = s * (0.4 + 0.6 * v)
            val i = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
            w[i] += weight; r[i] += pr * weight; g[i] += pg * weight; b[i] += pb * weight
        }
        if (n == 0) return DEFAULT
        // suaviza con los bins vecinos para que tonos parecidos sumen juntos
        var best = -1; var bestW = 0.0
        for (i in 0 until bins) {
            val sw = w[i] + 0.5 * (w[(i + 1) % bins] + w[(i + bins - 1) % bins])
            if (sw > bestW) { bestW = sw; best = i }
        }
        val colorful = best >= 0 && bestW > n * 0.04
        val base = if (colorful) {
            rgb((r[best] / w[best]).toInt(), (g[best] / w[best]).toInt(), (b[best] / w[best]).toInt())
        } else {
            rgb((ar / n).toInt(), (ag / n).toInt(), (ab / n).toInt())
        }
        val hsl = rgbToHsl(base)
        val sat = if (colorful) min(hsl[1], 0.62f) else min(hsl[1], 0.12f)
        val bg = hslToRgb(hsl[0], sat, 0.20f)
        val bg2 = hslToRgb(hsl[0], sat, 0.11f)
        val accent = hslToRgb(hsl[0], if (colorful) max(hsl[1], 0.65f) else 0.08f, 0.68f)
        val accent2 = hslToRgb((hsl[0] + 28f) % 360f, if (colorful) max(hsl[1], 0.6f) else 0.05f, 0.80f)
        return Scheme(bg, bg2, accent, accent2)
    }

    fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    fun rgbToHsv(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf)); val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == rf -> 60f * (((gf - bf) / d) % 6f)
            mx == gf -> 60f * ((bf - rf) / d + 2f)
            else -> 60f * ((rf - gf) / d + 4f)
        }
        out[0] = if (h < 0) h + 360f else h
        out[1] = if (mx == 0f) 0f else d / mx
        out[2] = mx
    }

    fun rgbToHsl(c: Int): FloatArray {
        val rf = ((c shr 16) and 0xFF) / 255f; val gf = ((c shr 8) and 0xFF) / 255f; val bf = (c and 0xFF) / 255f
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf)); val d = mx - mn
        val l = (mx + mn) / 2f
        val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
        var h = when {
            d == 0f -> 0f
            mx == rf -> 60f * (((gf - bf) / d) % 6f)
            mx == gf -> 60f * ((bf - rf) / d + 2f)
            else -> 60f * ((rf - gf) / d + 4f)
        }
        if (h < 0) h += 360f
        return floatArrayOf(h, s, l)
    }

    fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        return rgb(((r + m) * 255).toInt(), ((g + m) * 255).toInt(), ((b + m) * 255).toInt())
    }
}
