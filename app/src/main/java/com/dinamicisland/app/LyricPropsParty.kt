package com.dinamicisland.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.dinamicisland.app.LyricStage.Companion.alpha
import com.dinamicisland.app.LyricStage.Companion.ease
import com.dinamicisland.app.LyricStage.Companion.mix
import com.dinamicisland.app.LyricStage.Companion.r
import com.dinamicisland.app.LyricStage.Companion.star
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

private const val RAD = PI.toFloat() / 180
private val soft = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFFFFF.toInt(), 0x66FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = soft }
private val tints = HashMap<Int, android.graphics.ColorFilter>()

/** Mancha de luz difuminada del color que se pida. */
private fun glow(c: Canvas, x: Float, y: Float, rx: Float, ry: Float, color: Int, a: Float) {
    if (a <= 0.01f) return
    glowPaint.colorFilter = tints.getOrPut(color) { android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN) }
    glowPaint.alpha = (a * 255).toInt().coerceIn(0, 255)
    c.save(); c.translate(x, y); c.scale(rx, ry); c.drawCircle(0f, 0f, 1f, glowPaint); c.restore()
}
private fun LyricStage.shaded(c: Canvas, p: Path, s: Shader, a: Float) {
    fill.color = Color.WHITE; fill.shader = s; fill.alpha = (a * 255).toInt().coerceIn(0, 255); c.drawPath(p, fill); fill.shader = null; fill.alpha = 255
}

// ---------------------------------------------------------------- billetes

private val coin = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }

internal fun LyricStage.money(c: Canvas, a: Float) {
    val t = clock
    for (k in 0 until 17) {
        val near = 0.55f + 0.75f * k / 16f
        val v = (r(k, 81) + t * (0.10f + 0.09f * near)) % 1.25f - 0.12f
        val x = (r(k * 5, 82) * 1.06f - 0.03f) * W + 16 * d * sin(t * 1.1f + k * 2); val y = v * H
        val turn = cos(t * (1.5f + r(k, 83)) + k * 1.7f)            // da vueltas al caer: se ve más o menos de canto
        val w = 29 * d * near; val h = 13.5f * d * near
        c.save(); c.translate(x, y); c.rotate(28 * sin(t * 0.8f + k * 1.3f)); c.scale(1f, if (abs(turn) < 0.10f) 0.10f else abs(turn))
        val lit = 0.5f + 0.5f * turn
        val paper = mix(0xFF4E9A63.toInt(), 0xFFA9DDAE.toInt(), lit); val line = 0xFF1F5B35.toInt()
        fill.color = alpha(paper, a); c.drawRoundRect(-w, -h, w, h, 2 * d, 2 * d, fill)
        stroke.strokeWidth = 1.1f * d * near; stroke.color = alpha(line, a * 0.85f); c.drawRoundRect(-w * 0.91f, -h * 0.80f, w * 0.91f, h * 0.80f, 1.5f * d, 1.5f * d, stroke)
        fill.color = alpha(mix(paper, Color.WHITE, 0.35f), a); c.drawOval(-h * 0.68f, -h * 0.68f, h * 0.68f, h * 0.68f, fill); c.drawOval(-h * 0.68f, -h * 0.68f, h * 0.68f, h * 0.68f, stroke)
        coin.textSize = h * 1.12f; coin.color = alpha(line, a); c.drawText("$", 0f, h * 0.40f, coin)
        for (sx in -1..1 step 2) { c.drawLine(sx * w * 0.52f, -h * 0.34f, sx * w * 0.74f, -h * 0.34f, stroke); c.drawLine(sx * w * 0.52f, h * 0.34f, sx * w * 0.74f, h * 0.34f, stroke) }
        c.restore()
    }
}

// ---------------------------------------------------------------- bola de discoteca

private val party = intArrayOf(0xFFFF3D9A.toInt(), 0xFF35D0FF.toInt(), 0xFFFFC23D.toInt(), 0xFF8C5BFF.toInt(), 0xFF3DF0A0.toInt())

internal fun LyricStage.discoBall(c: Canvas, a: Float) {
    val t = clock; val rad = H * 0.25f; val x = W * 0.82f; val y = H * 0.33f - (1 - ease(a)) * H * 0.7f
    // haces de color que barren la sala
    for (k in 0 until 7) {
        val an = (100 + 62 * sin(t * 0.45f + k * 0.9f) + k * 9) * RAD; val len = W * 1.1f; val sp = 0.055f
        path.reset(); path.moveTo(x, y); path.lineTo(x + len * cos(an - sp), y + len * sin(an - sp)); path.lineTo(x + len * cos(an + sp), y + len * sin(an + sp)); path.close()
        fill.color = alpha(party[k % 5], a * 0.17f); c.drawPath(path, fill)
    }
    // reflejos que corren por las paredes
    for (k in 0 until 30) {
        val px = ((r(k, 84) - t * 0.05f * (0.7f + 0.6f * r(k, 85))) % 1f + 1f) % 1f; val py = r(k * 3, 86)
        c.save(); c.translate(px * W, py * H); c.rotate(-18f); fill.color = alpha(mix(party[k % 5], Color.WHITE, 0.45f), a * (0.20f + 0.35f * abs(sin(t * 1.6f + k)))); val q = (3 + 4 * r(k, 87)) * d
        c.drawRoundRect(-q, -q * 0.6f, q, q * 0.6f, 1.5f * d, 1.5f * d, fill); c.restore()
    }
    stroke.strokeWidth = 1.6f * d; stroke.color = alpha(0xFFB9C0CC.toInt(), a); c.drawLine(x, -2 * d, x, y - rad, stroke)
    fill.color = alpha(0xFF8A93A3.toInt(), a); c.drawRoundRect(x - 5 * d, y - rad - 5 * d, x + 5 * d, y - rad + 3 * d, 2 * d, 2 * d, fill)
    fill.color = alpha(0xFF1B2030.toInt(), a); c.drawCircle(x, y, rad, fill)
    val spin = t * 26
    for (i in 0 until 10) {
        val la0 = (-90 + i * 18 + 0.9f) * RAD; val la1 = (-90 + (i + 1) * 18 - 0.9f) * RAD
        for (k in 0 until 24) {
            val lo = ((k * 15 + spin) % 360) - 180; if (lo < -90 || lo > 75) continue
            val l0 = (lo + 0.8f) * RAD; val l1 = (lo + 14.2f) * RAD
            path.reset()
            path.moveTo(x + rad * cos(la0) * sin(l0), y + rad * sin(la0)); path.lineTo(x + rad * cos(la0) * sin(l1), y + rad * sin(la0))
            path.lineTo(x + rad * cos(la1) * sin(l1), y + rad * sin(la1)); path.lineTo(x + rad * cos(la1) * sin(l0), y + rad * sin(la1)); path.close()
            val mid = (l0 + l1) / 2; val lat = (la0 + la1) / 2
            val light = (0.55f * cos(mid + 0.5f) * cos(lat + 0.5f) + 0.30f * r(i * 31 + k, 88) + 0.12f).coerceIn(0f, 1f)
            val spark = max(0f, sin(t * 2.2f + r(i * 31 + k, 89) * 40)).let { it * it * it * it * it * it }
            val base = mix(0xFF2B3244.toInt(), 0xFFDCE5F2.toInt(), light)
            fill.color = alpha(mix(mix(base, party[(i * 2 + k) % 5], 0.30f), Color.WHITE, spark), a); c.drawPath(path, fill)
        }
    }
    for (k in 0 until 4) { val f = max(0f, sin(t * 1.7f + k * 1.6f)); unit(c, star, x + rad * (0.75f * r(k, 90) * 2 - 0.75f), y + rad * (1.3f * r(k, 91) - 0.75f), 13 * d * f, 0f, Color.WHITE, a * f) }
}

// ---------------------------------------------------------------- vaso de whisky

// En unidades: el vaso va de -0.64 a 0.64 de ancho y de -0.85 a 0.85 de alto
private const val GW = 0.64f
private val tumbler = Path().apply { moveTo(-GW, -0.80f); lineTo(-GW * 0.965f, 0.72f); quadTo(-GW * 0.95f, 0.83f, -GW * 0.80f, 0.845f); quadTo(0f, 0.89f, GW * 0.80f, 0.845f); quadTo(GW * 0.95f, 0.83f, GW * 0.965f, 0.72f); lineTo(GW, -0.80f); quadTo(0f, -0.86f, -GW, -0.80f); close() }
private val inside = Path().apply { moveTo(-GW * 0.95f, -0.9f); lineTo(-GW * 0.925f, 0.44f); quadTo(-GW * 0.90f, 0.52f, -GW * 0.74f, 0.535f); quadTo(0f, 0.575f, GW * 0.74f, 0.535f); quadTo(GW * 0.90f, 0.52f, GW * 0.925f, 0.44f); lineTo(GW * 0.95f, -0.9f); close() }
private val whisky = LinearGradient(-GW, 0f, GW, 0f, intArrayOf(0xFF6E2604.toInt(), 0xFFC4600F.toInt(), 0xFFF2A11F.toInt(), 0xFFFFC23A.toInt(), 0xFFE98A17.toInt(), 0xFFB5500B.toInt(), 0xFF662203.toInt()), floatArrayOf(0f, 0.13f, 0.34f, 0.52f, 0.70f, 0.88f, 1f), Shader.TileMode.CLAMP)
private val depth = LinearGradient(0f, -0.25f, 0f, 0.56f, intArrayOf(0x66501A02, 0x00501A02, 0x00501A02, 0x8C4A1602.toInt()), floatArrayOf(0f, 0.22f, 0.65f, 1f), Shader.TileMode.CLAMP)
private val base = LinearGradient(-GW, 0f, GW, 0f, intArrayOf(0xFF555C66.toInt(), 0xFFF2F5F8.toInt(), 0xFF7E8792.toInt(), 0xFFD9DFE6.toInt(), 0xFF9AA3AE.toInt(), 0xFFFFFFFF.toInt(), 0xFF6C7580.toInt(), 0xFFE6EAEF.toInt(), 0xFF4A515B.toInt()), floatArrayOf(0f, 0.08f, 0.20f, 0.36f, 0.52f, 0.68f, 0.80f, 0.92f, 1f), Shader.TileMode.CLAMP)
private val wall = LinearGradient(-GW, 0f, GW, 0f, intArrayOf(0xB0FFFFFF.toInt(), 0x30FFFFFF, 0x12FFFFFF, 0x0AFFFFFF, 0x12FFFFFF, 0x38FFFFFF, 0xB0FFFFFF.toInt()), floatArrayOf(0f, 0.07f, 0.16f, 0.5f, 0.84f, 0.93f, 1f), Shader.TileMode.CLAMP)
private val melted = Paint(Paint.ANTI_ALIAS_FLAG).apply { pathEffect = android.graphics.CornerPathEffect(0.075f) }

// caras de un cubito visto en esquina: arriba, izquierda y derecha
private fun side(vararg p: Float) = Path().apply { moveTo(p[0], p[1]); for (k in 2 until p.size step 2) lineTo(p[k], p[k + 1]); close() }
private val iceAll = side(-0.05f, -0.29f, 0.28f, -0.15f, 0.25f, 0.16f, -0.02f, 0.30f, -0.28f, 0.14f, -0.27f, -0.15f)
private val iceTop = side(-0.05f, -0.26f, 0.25f, -0.14f, 0.00f, 0.00f, -0.24f, -0.14f)
private val iceLeft = side(-0.25f, -0.10f, -0.02f, 0.04f, -0.03f, 0.26f, -0.25f, 0.12f)
private val iceRight = side(0.04f, 0.04f, 0.25f, -0.09f, 0.22f, 0.14f, 0.01f, 0.26f)

private fun LyricStage.ice(c: Canvas, k: Int, warm: Boolean, a: Float) {
    val t = clock
    val x = floatArrayOf(-0.27f, 0.24f, -0.22f, 0.27f)[k] + 0.012f * sin(t * 1.3f + k * 2); val y = floatArrayOf(0.30f, 0.32f, -0.20f, -0.26f)[k] + 0.018f * sin(t * 1.6f + k * 1.7f)
    c.save(); c.translate(x, y); c.rotate(floatArrayOf(8f, -14f, -20f, 26f)[k] + 3 * sin(t * 1.1f + k)); val z = floatArrayOf(1.02f, 0.94f, 0.92f, 1.06f)[k]; c.scale(z, z)
    fun f(p: Path, color: Int, al: Float) { melted.color = alpha(color, a * al); c.drawPath(p, melted) }
    if (warm) { f(iceAll, 0xFFFFCF6B.toInt(), 0.50f); f(iceTop, 0xFFFFF1C4.toInt(), 0.62f); f(iceLeft, 0xFFB9560C.toInt(), 0.38f); f(iceRight, 0xFFFFDF85.toInt(), 0.45f) }
    else { f(iceAll, 0xFFCBD3DC.toInt(), 0.55f); f(iceTop, Color.WHITE, 0.72f); f(iceLeft, 0xFF7C8794.toInt(), 0.50f); f(iceRight, 0xFFF3E3CF.toInt(), 0.60f) }
    // vetas y brillo por dentro
    val pulse = 0.75f + 0.25f * sin(t * 1.4f + k * 2)
    glow(c, 0.08f, 0.10f, 0.15f, 0.10f, if (warm) 0xFFFFE58F.toInt() else Color.WHITE, a * 0.75f * pulse); glow(c, -0.12f, 0.04f, 0.05f, 0.13f, if (warm) 0xFFFFF3CF.toInt() else Color.WHITE, a * 0.6f)
    stroke.strokeWidth = 0.012f; stroke.color = alpha(Color.WHITE, a * (if (warm) 0.55f else 0.85f))
    c.drawLine(-0.21f, -0.12f, -0.01f, 0.01f, stroke); c.drawLine(0.01f, 0.01f, 0.21f, -0.11f, stroke); c.drawLine(0f, 0.03f, -0.005f, 0.20f, stroke)
    stroke.strokeWidth = 0.020f; c.drawLine(-0.17f, -0.17f, -0.07f, -0.215f, stroke)
    c.restore()
}

internal fun LyricStage.drink(c: Canvas, a: Float, rim: Int) {
    val t = clock; val z = H * 0.475f; val x = W * 0.835f; val y = H * 0.51f + (1 - ease(a)) * H * 1.1f
    glow(c, x, y + z * 0.1f, z * 1.5f, z * 1.4f, 0xFFFFA030.toInt(), a * 0.38f)
    for (k in 0 until 15) {             // luces de bar desenfocadas
        val v = (r(k, 92) + t * (0.05f + 0.05f * r(k, 93))) % 1.2f; val q = (5 + 12 * r(k, 95)) * d
        glow(c, (r(k * 3, 94) * 0.95f + 0.02f * sin(t + k)) * W, (1.1f - v) * H, q, q, 0xFFFFC879.toInt(), a * 0.42f)
    }
    val tilt = 2.6f * sin(t * 1.5f)
    c.save(); c.translate(x, y); c.scale(z, z); c.rotate(tilt, 0f, 0.85f)
    fill.color = alpha(mix(rim, Color.BLACK, 0.2f), a * 0.10f); c.drawPath(tumbler, fill)
    // base maciza, con los reflejos del cristal
    c.save(); c.clipPath(tumbler); path.reset(); path.addRect(-0.7f, 0.42f, 0.7f, 0.95f, Path.Direction.CW); shaded(c, path, base, a * 0.88f)
    fill.color = alpha(0xFF2A2F37.toInt(), a * 0.35f); c.drawOval(-0.52f, 0.72f, 0.52f, 0.92f, fill)
    glow(c, 0f, 0.66f, 0.30f, 0.07f, 0xFFFFD08A.toInt(), a * 0.75f); glow(c, -0.34f, 0.72f, 0.05f, 0.10f, Color.WHITE, a * 0.9f); glow(c, 0.40f, 0.70f, 0.06f, 0.11f, Color.WHITE, a * 0.9f); c.restore()
    c.save(); c.clipPath(inside)
    // el líquido se queda horizontal aunque el vaso se mueva
    fun level(px: Float) = -0.19f - px * 0.085f * sin(t * 1.5f - 0.35f) + 0.006f * sin(px * 11 + t * 4)
    fun surface(up: Boolean) { path.reset(); path.moveTo(-0.7f, if (up) -1f else 0.7f); for (q in 0..14) { val px = -0.7f + 0.1f * q; path.lineTo(px, level(px)) }; path.lineTo(0.7f, if (up) -1f else 0.7f); path.close() }
    c.save(); surface(true); c.clipPath(path); ice(c, 2, false, a); ice(c, 3, false, a); c.restore()
    surface(false); shaded(c, path, whisky, a * 0.96f); surface(false); shaded(c, path, depth, a)
    c.save(); surface(false); c.clipPath(path)
    for (k in 0 until 5) glow(c, -0.42f + 0.21f * k + 0.03f * sin(t * 0.9f + k), 0.16f + 0.16f * sin(t * 0.7f + k * 2.3f), 0.07f + 0.05f * r(k, 96), 0.22f, 0xFFFFE071.toInt(), a * 0.42f)
    for (k in 0 until 4) ice(c, k, true, a)
    c.restore()
    // borde del líquido contra el cristal
    path.reset(); for (q in 0..14) { val px = -0.7f + 0.1f * q; if (q == 0) path.moveTo(px, level(px)) else path.lineTo(px, level(px)) }
    stroke.strokeWidth = 0.034f; stroke.color = alpha(0xFF7A2E06.toInt(), a * 0.75f); c.drawPath(path, stroke); c.translate(0f, 0.022f); stroke.strokeWidth = 0.010f; stroke.color = alpha(0xFFFFD987.toInt(), a * 0.9f); c.drawPath(path, stroke)
    c.restore()
    // paredes de cristal, boca y reflejos
    shaded(c, tumbler, wall, a)
    stroke.strokeWidth = 0.016f; stroke.color = alpha(rim, a * 0.70f); c.drawPath(tumbler, stroke)
    fill.color = alpha(rim, a * 0.10f); c.drawOval(-GW, -0.865f, GW, -0.745f, fill); stroke.strokeWidth = 0.022f; stroke.color = alpha(rim, a * 0.85f); c.drawOval(-GW, -0.865f, GW, -0.745f, stroke)
    stroke.strokeWidth = 0.030f; stroke.color = alpha(Color.WHITE, a * 0.50f); c.drawLine(-0.54f, -0.64f, -0.525f, 0.30f, stroke); stroke.strokeWidth = 0.014f; c.drawLine(0.545f, -0.66f, 0.53f, 0.10f, stroke)
    c.restore()
}

// ---------------------------------------------------------------- champán

private val bottle = Path().apply {
    moveTo(-0.30f, 1f); lineTo(-0.30f, 0.06f); cubicTo(-0.30f, -0.24f, -0.115f, -0.30f, -0.105f, -0.62f); lineTo(-0.10f, -0.98f); lineTo(0.10f, -0.98f); lineTo(0.105f, -0.62f)
    cubicTo(0.115f, -0.30f, 0.30f, -0.24f, 0.30f, 0.06f); lineTo(0.30f, 1f); quadTo(0f, 1.06f, -0.30f, 1f); close()
}
private val foil = Path().apply { moveTo(-0.118f, -0.50f); lineTo(-0.108f, -0.96f); lineTo(0.108f, -0.96f); lineTo(0.118f, -0.50f); quadTo(0.05f, -0.42f, 0f, -0.48f); quadTo(-0.05f, -0.42f, -0.118f, -0.50f); close() }
private val stem = Path().apply { moveTo(-0.055f, 0.20f); cubicTo(-0.025f, 0.36f, -0.022f, 0.70f, -0.04f, 0.84f); quadTo(-0.14f, 0.91f, -0.44f, 0.94f); lineTo(-0.44f, 0.98f); lineTo(0.44f, 0.98f); lineTo(0.44f, 0.94f); quadTo(0.14f, 0.91f, 0.04f, 0.84f); cubicTo(0.022f, 0.70f, 0.025f, 0.36f, 0.055f, 0.20f); close() }
private val flute = Path().apply { moveTo(-0.235f, -1f); cubicTo(-0.30f, -0.55f, -0.24f, 0.10f, 0f, 0.22f); cubicTo(0.24f, 0.10f, 0.30f, -0.55f, 0.235f, -1f); close() }
private val green = LinearGradient(-0.3f, 0f, 0.3f, 0f, intArrayOf(0xFF07301F.toInt(), 0xFF1F7A4E.toInt(), 0xFF0D4630.toInt(), 0xFF052217.toInt()), floatArrayOf(0f, 0.28f, 0.6f, 1f), Shader.TileMode.CLAMP)
private val goldLeaf = LinearGradient(-0.3f, 0f, 0.3f, 0f, intArrayOf(0xFF9A6C17.toInt(), 0xFFFFE9A3.toInt(), 0xFFE0B040.toInt(), 0xFF8A5E12.toInt()), floatArrayOf(0f, 0.3f, 0.6f, 1f), Shader.TileMode.CLAMP)
private val bubbly = LinearGradient(0f, -0.8f, 0f, 0.22f, intArrayOf(0xFFFFEFB0.toInt(), 0xFFF6CF62.toInt(), 0xFFDCA032.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)

internal fun LyricStage.champagne(c: Canvas, a: Float, rim: Int) {
    val t = clock; val cyc = 3.4f; val u = (t / cyc) % 1f; val rise = (1 - ease(a)) * H * 1.2f
    glow(c, W * 0.15f, H * 0.4f, H * 0.6f, H * 0.6f, 0xFFFFD36B.toInt(), a * 0.25f); glow(c, W * 0.87f, H * 0.4f, H * 0.5f, H * 0.5f, 0xFFFFD36B.toInt(), a * 0.25f)
    // botella
    val z = H * 0.50f; val bx = W * 0.12f; val by = H * 0.66f + rise; val deg = 17f + 1.2f * sin(t * 1.4f) - 6 * exp(-u * 16)
    val mx = bx + z * sin(deg * RAD); val my = by - z * cos(deg * RAD)
    // chorro de espuma: cada gota sigue su parábola
    for (k in 0 until 46) {
        val born = r(k, 101) * 0.42f; val life = (u - born) / 0.42f; if (life <= 0f || life >= 1f) continue
        val an = (deg - 90 + (r(k, 102) - 0.5f) * 34) * RAD; val sp = H * (0.85f + 0.75f * r(k, 103)) * (1 - born)
        val s = life * 1.25f; val px = mx + sp * cos(an) * s; val py = my + sp * sin(an) * s + H * 0.95f * s * s
        fill.color = alpha(mix(0xFFFFE9A8.toInt(), Color.WHITE, r(k, 104)), a * (1 - life) * 0.95f); c.drawCircle(px, py, (1.4f + 3.4f * r(k, 105)) * d * (1 - 0.4f * life), fill)
    }
    c.save(); c.translate(bx, by); c.scale(z, z); c.rotate(deg)
    shaded(c, bottle, green, a); shaded(c, foil, goldLeaf, a)
    path.reset(); path.addRoundRect(-0.30f, 0.20f, 0.30f, 0.72f, 0.02f, 0.02f, Path.Direction.CW); fill.color = alpha(0xFFF4E9CC.toInt(), a); c.drawPath(path, fill)
    stroke.strokeWidth = 0.018f; stroke.color = alpha(0xFFB98A2B.toInt(), a); c.drawLine(-0.30f, 0.25f, 0.30f, 0.25f, stroke); c.drawLine(-0.30f, 0.67f, 0.30f, 0.67f, stroke)
    fill.color = alpha(0xFFC9992F.toInt(), a); c.save(); c.translate(0f, 0.46f); c.scale(0.12f, 0.12f); c.drawPath(star, fill); c.restore()
    fill.color = alpha(Color.WHITE, a * 0.30f); c.drawRoundRect(-0.23f, -0.02f, -0.18f, 0.92f, 0.03f, 0.03f, fill)
    val foam = exp(-u * 3.2f); for (k in 0 until 7) { fill.color = alpha(Color.WHITE, a * (0.35f + 0.6f * foam)); c.drawCircle((r(k, 106) - 0.5f) * 0.20f, -0.99f - 0.05f * r(k, 107) * foam, 0.05f + 0.04f * foam * r(k, 108), fill) }
    c.restore()
    if (u < 0.34f) {                    // el corcho sale disparado
        val s = u * cyc; val an = (deg - 90) * RAD; val px = mx + W * 0.34f * s * 1.1f * max(0.35f, cos(an)); val py = my - H * 0.75f * s + H * 0.85f * s * s
        c.save(); c.translate(px, py); c.rotate(s * 620); fill.color = alpha(0xFFC99A62.toInt(), a * (1 - u / 0.34f).coerceAtMost(0.3f) / 0.3f)
        c.drawRoundRect(-4 * d, -5 * d, 4 * d, 5 * d, 2 * d, 2 * d, fill); c.drawRoundRect(-5.5f * d, -7 * d, 5.5f * d, -2 * d, 2.5f * d, 2.5f * d, fill); c.restore()
    }
    // copa de flauta
    val g = H * 0.46f
    c.save(); c.translate(W * 0.885f, H * 0.52f + rise); c.scale(g, g); c.rotate(3 * sin(t * 1.3f) + 1, 0f, 0.98f)
    fill.color = alpha(Color.WHITE, a * 0.10f); c.drawPath(flute, fill)
    c.save(); c.clipPath(flute)
    path.reset(); path.moveTo(-0.4f, 0.3f); for (q in 0..10) { val px = -0.4f + 0.08f * q; path.lineTo(px, -0.72f - px * 0.10f * sin(t * 1.3f) + 0.008f * sin(px * 20 + t * 5)) }; path.lineTo(0.4f, 0.3f); path.close(); shaded(c, path, bubbly, a * 0.95f)
    for (k in 0 until 30) {
        val v = (r(k, 109) + t * (0.28f + 0.25f * r(k, 110))) % 1f; val col = (k % 5 - 2) * 0.075f
        fill.color = alpha(Color.WHITE, a * 0.9f); c.drawCircle(col * (0.35f + 0.8f * v) + 0.008f * sin(v * 22 + k), 0.16f - v * 0.88f, 0.008f + 0.010f * v, fill)
    }
    fill.color = alpha(Color.WHITE, a * 0.85f); for (k in 0 until 12) c.drawCircle(-0.25f + 0.045f * k, -0.725f + 0.01f * sin(t * 3 + k * 2), 0.030f, fill)
    c.restore()
    fill.color = alpha(rim, a * 0.28f); c.drawPath(stem, fill)
    stroke.strokeWidth = 0.020f; stroke.color = alpha(rim, a * 0.80f); c.drawPath(flute, stroke); stroke.strokeWidth = 0.012f; c.drawPath(stem, stroke)
    stroke.strokeWidth = 0.035f; stroke.color = alpha(Color.WHITE, a * 0.55f); c.drawLine(-0.19f, -0.82f, -0.20f, -0.35f, stroke)
    c.restore()
}

// ---------------------------------------------------------------- luz del cielo

private val rayLight = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(0xCCFFF3C4.toInt(), 0x55FFE7A0, 0x00FFE7A0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)

internal fun LyricStage.heaven(c: Canvas, a: Float) {
    val t = clock; val cx = W * 0.5f
    for (k in 0 until 9) {
        val deg = (k - 4) * 17f + 4 * sin(t * 0.35f + k); val half = 0.045f + 0.030f * r(k, 111)
        c.save(); c.translate(cx, -H * 0.16f); c.rotate(deg); c.scale(W * 0.72f, H * 1.45f)
        path.reset(); path.moveTo(-half * 0.15f, 0f); path.lineTo(half * 0.15f, 0f); path.lineTo(half, 1f); path.lineTo(-half, 1f); path.close()
        shaded(c, path, rayLight, a * (0.50f + 0.28f * sin(t * 0.9f + k * 1.9f))); c.restore()
    }
    glow(c, cx, -H * 0.05f, W * 0.42f, H * 0.50f, 0xFFFFF1BE.toInt(), a * 0.75f)
    for (side in -1..1 step 2) for (k in 0 until 9) {      // nubes a los lados, arriba y abajo
        val low = k < 5; val px = cx + side * W * (if (low) 0.20f + 0.085f * k else 0.30f + 0.07f * (k - 5)) + 7 * d * sin(t * 0.4f + k) * side + side * (1 - ease(a)) * W * 0.2f
        val py = if (low) H * (1.04f - 0.030f * k - 0.03f * r(k, 112)) else H * (0.00f + 0.02f * r(k, 113))
        val q = H * (0.15f + 0.07f * r(k + side, 114)); glow(c, px, py, q * 1.7f, q, 0xFFFFF8E8.toInt(), a * 0.80f)
    }
    for (k in 0 until 24) {
        val v = (r(k, 115) + t * (0.03f + 0.04f * r(k, 116))) % 1f; val f = 0.3f + 0.7f * abs(sin(t * 1.3f + k))
        glow(c, (r(k * 3, 117) + 0.02f * sin(t * 0.6f + k)) * W, v * H, (2 + 2.5f * r(k, 118)) * d, (2 + 2.5f * r(k, 118)) * d, 0xFFFFEFB5.toInt(), a * f * sin(PI.toFloat() * v))
    }
}

// ---------------------------------------------------------------- cámara

internal fun LyricStage.photo(c: Canvas, a: Float, ink: Int) {
    val t = clock; val u = (t / 2.2f) % 1f; val pop = exp(-u * 8) * (u / 0.02f).coerceIn(0f, 1f)
    for (k in 0 until 12) {             // flashes del público
        val s = (t / (2.0f + r(k, 121)) + r(k, 122)); val n = s.toInt(); val v = s - n; val f = if (v < 0.22f) sin(PI.toFloat() * v / 0.22f) else 0f
        if (f <= 0f) continue
        val px = r(k + n * 13, 123) * W; val py = r(k + n * 7, 124) * H
        glow(c, px, py, 26 * d * f, 26 * d * f, 0xFFDDEBFF.toInt(), a * 0.75f * f); unit(c, star, px, py, 12 * d * f, 0f, Color.WHITE, a * f)
    }
    // visor: esquinas que enfocan
    val m = (11 + 4 * (1 - ease((u * 4).coerceIn(0f, 1f)))) * d; val q = 20 * d
    stroke.strokeWidth = 2.4f * d; stroke.color = alpha(ink, a * 0.85f)
    for (sx in 0..1) for (sy in 0..1) { val px = if (sx == 0) m + 4 * d else W - m - 4 * d; val py = if (sy == 0) m else H - m; c.drawLine(px, py, px + (if (sx == 0) q else -q), py, stroke); c.drawLine(px, py, px, py + (if (sy == 0) q else -q), stroke) }
    // cámara
    val z = H * 0.235f; val x = W * 0.83f; val y = H * 0.75f + (1 - ease(a)) * H * 0.7f
    c.save(); c.translate(x, y); c.rotate(-8 + 1.5f * sin(t) - 4 * pop); c.scale(z * (1 - 0.04f * pop), z * (1 - 0.04f * pop))
    fun box(l: Float, tp: Float, rr: Float, b: Float, k: Float, color: Int) { fill.color = alpha(color, a); c.drawRoundRect(l, tp, rr, b, k, k, fill) }
    box(-0.50f, -0.98f, 0.24f, -0.50f, 0.12f, 0xFF2A303C.toInt()); box(-0.95f, -0.80f, -0.66f, -0.60f, 0.05f, 0xFFD9463E.toInt())
    box(-1.20f, -0.70f, 1.20f, 0.80f, 0.20f, 0xFF2A303C.toInt()); box(-1.20f, -0.34f, 1.20f, 0.48f, 0f, 0xFF12151C.toInt()); box(-1.20f, -0.70f, 1.20f, -0.52f, 0.10f, 0xFF465061.toInt())
    box(0.56f, -0.62f, 1.06f, -0.36f, 0.07f, 0xFFE9F1FF.toInt())
    for (k in 0..3) { fill.color = alpha(intArrayOf(0xFFC9D0DC.toInt(), 0xFF0C0F15.toInt(), 0xFF25408A.toInt(), 0xFF0A1230.toInt())[k], a); c.drawCircle(-0.06f, 0.08f, floatArrayOf(0.66f, 0.58f, 0.42f, 0.24f)[k], fill) }
    stroke.strokeWidth = 0.03f; stroke.color = alpha(0xFF8FB4FF.toInt(), a * 0.7f); c.drawCircle(-0.06f, 0.08f, 0.42f, stroke)
    fill.color = alpha(Color.WHITE, a * 0.75f); c.drawOval(-0.32f, -0.20f, -0.10f, -0.02f, fill); fill.color = alpha(Color.WHITE, a * 0.35f); c.drawCircle(0.12f, 0.26f, 0.06f, fill)
    c.restore()
    val fx = x + z * 0.72f; val fy = y - z * 0.60f
    glow(c, fx, fy, H * 1.1f * pop + 1, H * 1.1f * pop + 1, Color.WHITE, a * pop); unit(c, star, fx, fy, H * 0.55f * pop, 0f, Color.WHITE, a * pop)
    fill.color = alpha(Color.WHITE, a * 0.16f * pop); c.drawRect(0f, 0f, W, H, fill)
}

// ---------------------------------------------------------------- diablo

private val face = Path().apply {
    moveTo(0f, 0.98f); cubicTo(-0.34f, 0.84f, -0.74f, 0.50f, -0.80f, -0.02f); cubicTo(-0.86f, -0.52f, -0.44f, -0.72f, 0f, -0.66f); cubicTo(0.44f, -0.72f, 0.86f, -0.52f, 0.80f, -0.02f); cubicTo(0.74f, 0.50f, 0.34f, 0.84f, 0f, 0.98f); close()
}
private val horn = Path().apply { moveTo(-0.24f, -0.60f); cubicTo(-0.40f, -0.86f, -0.52f, -1.06f, -0.50f, -1.46f); cubicTo(-0.92f, -1.22f, -1.02f, -0.72f, -0.72f, -0.34f); close() }
private val evil = Path().apply { moveTo(-0.62f, -0.22f); lineTo(-0.14f, 0.06f); cubicTo(-0.24f, 0.24f, -0.54f, 0.20f, -0.62f, -0.22f); close() }
private val skin = RadialGradient(0f, -0.1f, 1.25f, intArrayOf(0xFFF0402F.toInt(), 0xFFB3161C.toInt(), 0xFF4E060D.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
private val bone = LinearGradient(0f, -1.46f, 0f, -0.4f, 0xFFF3D9A6.toInt(), 0xFF5A1712.toInt(), Shader.TileMode.CLAMP)
private val flames = intArrayOf(0xFF8E1410.toInt(), 0xFFE2401A.toInt(), 0xFFFF9A2B.toInt())

internal fun LyricStage.devil(c: Canvas, a: Float) {
    val t = clock
    glow(c, W / 2, H * 1.05f, W * 0.75f, H * 0.75f, 0xFFFF3A14.toInt(), a * 0.50f)
    fun fire(k: Int) {
        // lenguas sueltas que se retuercen, cada una con su ritmo
        val n = 11 + 4 * k; val base = H * floatArrayOf(0.42f, 0.30f, 0.19f)[k] * ease(a); val w = W / n * 1.25f
        path.reset()
        for (q in 0..n) {
            val x0 = W * q / n + (r(q, 135 + k) - 0.5f) * w * 0.5f; val beat = t * (2.6f + 1.4f * r(q, 138 + k)) + q * 2.1f
            val top = H - base * (0.55f + 0.30f * r(q, 141 + k) + 0.22f * sin(beat)); val lean = w * 0.38f * sin(beat * 0.7f + 1f)
            path.moveTo(x0 - w, H + 2 * d); path.cubicTo(x0 - w * 0.75f, H - base * 0.30f, x0 - w * 0.15f + lean * 0.4f, H - base * 0.34f, x0 + lean, top)
            path.cubicTo(x0 + w * 0.10f + lean * 0.5f, H - base * 0.42f, x0 + w * 0.85f, H - base * 0.34f, x0 + w, H + 2 * d); path.close()
        }
        fill.color = alpha(flames[k], a * 0.88f); c.drawPath(path, fill)
    }
    fire(0)
    val z = H * 0.29f; val x = W * 0.84f; val y = H * 0.60f + (1 - ease(a)) * H + 2.5f * d * sin(t * 1.7f)
    glow(c, x, y, z * 2f, z * 2f, 0xFFFF2A12.toInt(), a * 0.45f)
    c.save(); c.translate(x, y); c.scale(z, z); c.rotate(3.5f * sin(t * 1.3f))
    fun both(draw: () -> Unit) { draw(); c.save(); c.scale(-1f, 1f); draw(); c.restore() }
    both { shaded(c, horn, bone, a); stroke.strokeWidth = 0.022f; stroke.color = alpha(0xFF4A110D.toInt(), a * 0.55f); for (k in 0..3) c.drawLine(-0.84f + 0.045f * k, -0.62f - 0.17f * k, -0.52f + 0.02f * k, -0.74f - 0.15f * k, stroke) }
    shaded(c, face, skin, a)
    val lit = 0.75f + 0.25f * sin(t * 4)
    both {
        fill.color = alpha(0xFF2A0306.toInt(), a); c.save(); c.translate(-0.02f, -0.05f); c.drawPath(evil, fill); c.restore()
        fill.color = alpha(mix(0xFFFF9A1F.toInt(), 0xFFFFF2A0.toInt(), lit), a); c.save(); c.translate(-0.37f, 0.02f); c.scale(0.80f, 0.72f); c.translate(0.37f, 0.02f); c.drawPath(evil, fill); c.restore()
        fill.color = alpha(0xFF2A0306.toInt(), a); c.drawOval(-0.39f, -0.06f, -0.33f, 0.14f, fill)
    }
    path.reset(); path.moveTo(-0.48f, 0.36f); path.quadTo(0f, 0.58f, 0.48f, 0.36f); path.quadTo(0.30f, 0.76f, 0f, 0.77f); path.quadTo(-0.30f, 0.76f, -0.48f, 0.36f); path.close(); fill.color = alpha(0xFF25030A.toInt(), a); c.drawPath(path, fill)
    both { path.reset(); path.moveTo(-0.34f, 0.43f); path.lineTo(-0.20f, 0.465f); path.lineTo(-0.26f, 0.62f); path.close(); fill.color = alpha(0xFFFFF4E0.toInt(), a); c.drawPath(path, fill) }
    path.reset(); path.moveTo(-0.11f, 0.90f); path.lineTo(0.11f, 0.90f); path.lineTo(0f, 1.24f); path.close(); fill.color = alpha(0xFF2A0306.toInt(), a); c.drawPath(path, fill)
    c.restore()
    fire(1); fire(2)
    for (k in 0 until 20) { val v = (r(k, 131) + t * (0.20f + 0.2f * r(k, 132))) % 1f; fill.color = alpha(mix(0xFFFFD27A.toInt(), 0xFFFF4A1C.toInt(), v), a * (1 - v)); c.drawCircle((r(k * 3, 133) + 0.03f * sin(t * 2 + k)) * W, H * (1 - 0.95f * v), (1.1f + 1.3f * r(k, 134)) * d, fill) }
}

// ---------------------------------------------------------------- diamantes

private val gx = floatArrayOf(-0.52f, -0.18f, 0.18f, 0.52f, -0.95f, -0.50f, 0f, 0.50f, 0.95f, 0f)
private val gy = floatArrayOf(-0.62f, -0.62f, -0.62f, -0.62f, -0.24f, -0.24f, -0.24f, -0.24f, -0.24f, 0.88f)
private val cuts = intArrayOf(0, 4, 5, 0, 1, 5, 1, 5, 6, 1, 2, 6, 2, 6, 7, 2, 3, 7, 3, 7, 8, 4, 5, 9, 5, 6, 9, 6, 7, 9, 7, 8, 9)

private fun LyricStage.gem(c: Canvas, x: Float, y: Float, z: Float, deg: Float, seed: Int, a: Float) {
    c.save(); c.translate(x, y); c.rotate(deg); c.scale(z, z)
    for (k in 0 until cuts.size / 3) {
        path.reset(); path.moveTo(gx[cuts[k * 3]], gy[cuts[k * 3]]); path.lineTo(gx[cuts[k * 3 + 1]], gy[cuts[k * 3 + 1]]); path.lineTo(gx[cuts[k * 3 + 2]], gy[cuts[k * 3 + 2]]); path.close()
        val s = 0.5f + 0.5f * sin(clock * (1.5f + 0.5f * r(k, 141)) + k * 2.3f + seed)
        val cool = if (k % 4 == 1) 0xFFB9A8FF.toInt() else 0xFF49B8F2.toInt()
        fill.color = alpha(if (s < 0.5f) mix(0xFF1C5FA8.toInt(), cool, s * 2) else mix(cool, Color.WHITE, (s - 0.5f) * 2), a); c.drawPath(path, fill)
    }
    stroke.strokeWidth = 0.02f; stroke.color = alpha(Color.WHITE, a * 0.65f)
    for (k in 0 until cuts.size / 3) for (q in 0..2) { val i = cuts[k * 3 + q]; val j = cuts[k * 3 + (q + 1) % 3]; c.drawLine(gx[i], gy[i], gx[j], gy[j], stroke) }
    c.restore()
}

internal fun LyricStage.diamonds(c: Canvas, a: Float) {
    val t = clock
    for (k in 0 until 9) {
        val v = (r(k, 142) + t * (0.10f + 0.08f * r(k, 143))) % 1.3f - 0.15f
        gem(c, (0.04f + 0.80f * ((k * 0.37f + r(k, 144) * 0.2f) % 1f)) * W, v * H, (9 + 8 * r(k, 145)) * d, 30 * sin(t * 0.9f + k * 2), k, a * 0.92f)
    }
    val z = H * 0.245f; val x = W * 0.865f; val y = H * 0.76f + (1 - ease(a)) * H * 0.8f + 3 * d * sin(t * 1.2f)
    glow(c, x, y, z * 2f, z * 2f, 0xFF7FD4FF.toInt(), a * 0.50f); gem(c, x, y, z, 5 * sin(t * 0.8f), 3, a)
    for (k in 0 until 10) { val f = max(0f, sin(t * (1.4f + r(k, 146)) + 6 * r(k, 147))); val near = k < 5; unit(c, star, if (near) x + z * (1.6f * r(k, 148) - 0.8f) else r(k, 149) * W, if (near) y + z * (1.2f * r(k, 150) - 0.7f) else r(k, 151) * H, (if (near) 15 else 8) * d * f, t * 14, Color.WHITE, a * f) }
}
