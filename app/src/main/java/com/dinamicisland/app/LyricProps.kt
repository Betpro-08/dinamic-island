package com.dinamicisland.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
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

/** Efectos con dibujo propio: pistola, coche, caballo, reloj de oro, cigarro y banderas. */
internal fun LyricStage.props(c: Canvas, th: LyricTheme, s: Segment, a: Float, ink: Int) {
    when (th) {
        LyricTheme.GUN -> { gun(c, W * 0.14f, H * 0.80f, 1f, 0f, a, ink); gun(c, W * 0.86f, H * 0.17f, -1f, 0.5f, a, ink) }
        LyricTheme.CAR -> car(c, (pos - (s.line?.themeAt ?: pos)).toFloat(), a, ink)
        LyricTheme.HORSE -> horses(c, a, ink)
        LyricTheme.WATCH -> watch(c, a)
        LyricTheme.SMOKE -> smoke(c, a, ink)
        else -> flag(c, s, a)
    }
}

// ---------------------------------------------------------------- pistola

private val gunFrame = Path().apply {
    moveTo(-0.95f, -0.14f); lineTo(0.80f, -0.14f); lineTo(0.80f, 0.06f); lineTo(0.22f, 0.10f); lineTo(-0.28f, 0.12f)
    lineTo(-0.48f, 0.88f); quadTo(-0.50f, 0.98f, -0.62f, 0.98f); lineTo(-1.02f, 0.96f); quadTo(-1.12f, 0.94f, -1.08f, 0.84f); lineTo(-0.84f, 0.10f); quadTo(-0.86f, -0.02f, -1.06f, -0.06f); close()
}
private val gunSlide = Path().apply {
    addRoundRect(-1f, -0.52f, 0.95f, -0.16f, 0.06f, 0.06f, Path.Direction.CW); addRect(0.78f, -0.60f, 0.86f, -0.50f, Path.Direction.CW); addRect(-0.94f, -0.61f, -0.80f, -0.50f, Path.Direction.CW)
}

private fun LyricStage.gun(c: Canvas, x: Float, y: Float, dir: Float, shift: Float, a: Float, ink: Int) {
    val u = (clock / 1.1f + shift) % 1f
    val z = 33 * d; val kick = exp(-u * 9) * (u / 0.02f).coerceIn(0f, 1f)
    val body = mix(ink, Color.BLACK, 0.18f)
    c.save(); c.translate(x - dir * (1 - ease(a)) * W * 0.3f, y); c.scale(dir, 1f)
    // la bala y su estela
    if (u < 0.42f) {
        val bx = z * 1.1f + u / 0.42f * W * 1.05f; val by = -z * 0.34f
        stroke.strokeWidth = 2.2f * d
        for (k in 0..5) { stroke.color = alpha(0xFFFFC76A.toInt(), a * 0.5f * (1 - k / 6f)); val x0 = bx - k * 11 * d; if (x0 > z * 1.1f) c.drawLine(max(z * 1.1f, x0 - 11 * d), by, x0, by, stroke) }
        fill.color = alpha(0xFFFFD98A.toInt(), a); c.drawRoundRect(bx, by - 2.6f * d, bx + 10 * d, by + 2.6f * d, 2.6f * d, 2.6f * d, fill)
    }
    // humo del cañón
    for (k in 0 until 4) { fill.color = alpha(Color.WHITE, a * 0.16f * (1 - u)); c.drawCircle(z * (1.1f + 0.25f * k + u * 0.5f), -z * (0.36f + u * (0.7f + 0.2f * k)), z * (0.10f + 0.28f * u), fill) }
    c.translate(-kick * 5 * d, 0f); c.rotate(-17 * kick, -z * 0.7f, z * 0.5f)
    if (u < 0.10f) {
        val f = 1 - u / 0.10f
        unit(c, star, z * 1.35f, -z * 0.34f, z * (0.45f + 0.35f * f), 12f, 0xFFFFA23A.toInt(), a * f); unit(c, star, z * 1.30f, -z * 0.34f, z * 0.38f, 45f, 0xFFFFF0C2.toInt(), a * f)
    }
    stroke.strokeWidth = z * 0.07f; stroke.color = alpha(body, a); c.drawArc(-z * 0.34f, -z * 0.12f, z * 0.20f, z * 0.38f, 0f, 180f, false, stroke)
    c.drawLine(-z * 0.08f, z * 0.08f, -z * 0.12f, z * 0.24f, stroke)
    unit(c, gunFrame, 0f, 0f, z, 0f, body, a)
    val back = (1 - u / 0.14f).coerceIn(0f, 1f) * 0.24f
    fill.color = alpha(mix(body, Color.BLACK, 0.5f), a); c.drawRect(-z * 0.9f, -z * 0.44f, z * 0.90f, -z * 0.16f, fill)
    unit(c, gunSlide, -back * z, 0f, z, 0f, mix(ink, Color.WHITE, 0.25f), a)
    stroke.strokeWidth = 1 * d; stroke.color = alpha(Color.BLACK, a * 0.35f)
    for (k in 0..4) c.drawLine((-0.90f + 0.07f * k - back) * z, -0.46f * z, (-0.90f + 0.07f * k - back) * z, -0.22f * z, stroke)
    for (k in 0..3) c.drawLine((-0.80f - 0.05f * k) * z, (0.30f + 0.15f * k) * z, (-0.44f - 0.04f * k) * z, (0.30f + 0.15f * k) * z, stroke)
    c.restore()
    // el casquillo salta
    if (u < 0.6f) {
        val q = u / 0.6f
        c.save(); c.translate(x + dir * z * (-0.2f - 1.0f * q), y + z * (-0.6f - 2.6f * q + 4.2f * q * q)); c.rotate(q * 720)
        fill.color = alpha(0xFFE8B84A.toInt(), a * (1 - q)); c.drawRoundRect(-3.5f * d, -1.6f * d, 3.5f * d, 1.6f * d, 1 * d, 1 * d, fill); c.restore()
    }
}

// ---------------------------------------------------------------- coche

private val carPaint = LinearGradient(0f, -1.75f, 0f, -0.2f, intArrayOf(0xFFAEB9CB.toInt(), 0xFF66728A.toInt(), 0xFF2A303C.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
private val lamp = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFFFFF.toInt(), 0x99FFF0C8.toInt(), 0x2EFFE2A0, 0x00FFE2A0), floatArrayOf(0f, 0.16f, 0.45f, 1f), Shader.TileMode.CLAMP)
private val carCabin = Path().apply { moveTo(-0.86f, -1.02f); lineTo(-0.76f, -1.64f); quadTo(-0.74f, -1.74f, -0.64f, -1.74f); lineTo(0.64f, -1.74f); quadTo(0.74f, -1.74f, 0.76f, -1.64f); lineTo(0.86f, -1.02f); close() }
private val carWindow = Path().apply { moveTo(-0.73f, -1.10f); lineTo(-0.65f, -1.60f); lineTo(0.65f, -1.60f); lineTo(0.73f, -1.10f); close() }

/** Qué coche sale: el deportivo o el 4x4. */
internal var sportsCar = true

private val sportPaint = LinearGradient(0f, -1.05f, 0f, -0.1f, intArrayOf(0xFFFFE070.toInt(), 0xFFFFB60A.toInt(), 0xFFC76E00.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
private val sportCabin = Path().apply { moveTo(-0.70f, -0.66f); cubicTo(-0.58f, -0.86f, -0.48f, -1.00f, -0.36f, -1.03f); quadTo(0f, -1.08f, 0.36f, -1.03f); cubicTo(0.48f, -1.00f, 0.58f, -0.86f, 0.70f, -0.66f); close() }
private val sportGlass = Path().apply { moveTo(-0.58f, -0.67f); cubicTo(-0.50f, -0.82f, -0.42f, -0.93f, -0.33f, -0.97f); quadTo(0f, -1.01f, 0.33f, -0.97f); cubicTo(0.42f, -0.93f, 0.50f, -0.82f, 0.58f, -0.67f); quadTo(0f, -0.75f, -0.58f, -0.67f); close() }
private val sportBody = Path().apply {
    moveTo(-0.97f, -0.10f); lineTo(-1.01f, -0.40f); cubicTo(-1.01f, -0.62f, -0.92f, -0.76f, -0.76f, -0.75f); cubicTo(-0.60f, -0.73f, -0.40f, -0.70f, 0f, -0.72f)
    cubicTo(0.40f, -0.70f, 0.60f, -0.73f, 0.76f, -0.75f); cubicTo(0.92f, -0.76f, 1.01f, -0.62f, 1.01f, -0.40f); lineTo(0.97f, -0.10f); close()
}
// media cara: se dibuja dos veces, la segunda en espejo
private val sportLamp = Path().apply { moveTo(-0.95f, -0.58f); lineTo(-0.50f, -0.42f); lineTo(-0.58f, -0.35f); lineTo(-0.88f, -0.42f); close() }
private val sportIntake = Path().apply { moveTo(-0.95f, -0.32f); lineTo(-0.50f, -0.27f); lineTo(-0.36f, -0.12f); lineTo(-0.90f, -0.12f); close() }
private val sportVent = Path().apply { moveTo(-0.40f, -0.62f); lineTo(-0.16f, -0.60f); lineTo(-0.20f, -0.50f); lineTo(-0.34f, -0.53f); close() }

/** Deportivo bajo y ancho. En unidades: el suelo está en 0 y el ancho va de -1 a 1. */
private fun LyricStage.sport(c: Canvas, a: Float, come: Float, bump: Float) {
    val t = clock; val dark = 0xFF0B0D12.toInt(); val carbon = 0xFF1B1F27.toInt()
    fun box(l: Float, tp: Float, r: Float, b: Float, q: Float, color: Int) { fill.color = alpha(color, a); c.drawRoundRect(l, tp, r, b, q, q, fill) }
    fun shape(p: Path, color: Int) { fill.color = alpha(color, a); c.drawPath(p, fill) }
    fun painted(p: Path) { fill.color = Color.WHITE; fill.shader = sportPaint; fill.alpha = (a * 255).toInt().coerceIn(0, 255); c.drawPath(p, fill); fill.shader = null; fill.alpha = 255 }
    fun both(draw: () -> Unit) { draw(); c.save(); c.scale(-1f, 1f); draw(); c.restore() }
    fill.color = alpha(Color.BLACK, a * 0.55f); c.drawOval(-1.18f, -0.07f, 1.18f, 0.06f, fill)
    both { box(-1.0f, -0.42f, -0.68f, 0f, 0.05f, 0xFF08090C.toInt()); for (k in 0..2) { fill.color = alpha(0xFF2C313A.toInt(), a); val yy = -0.11f + (k * 0.035f + t * 0.5f) % 0.10f; c.drawRect(-0.97f, yy, -0.71f, yy + 0.012f, fill) } }
    c.translate(0f, bump * 0.6f)
    both { box(-0.72f, -1.02f, -0.67f, -0.70f, 0.01f, carbon); box(-1.0f, -1.14f, -0.94f, -0.94f, 0.02f, carbon) }       // alerón
    box(-0.98f, -1.08f, 0.98f, -1.02f, 0.025f, carbon)
    painted(sportCabin); shape(sportGlass, 0xFF0A0F18.toInt())
    c.save(); c.clipPath(sportGlass); fill.color = alpha(Color.WHITE, a * 0.16f)
    val g = -1f + (t * 0.5f) % 2f; path.reset(); path.moveTo(g, -0.64f); path.lineTo(g + 0.28f, -1.04f); path.lineTo(g + 0.46f, -1.04f); path.lineTo(g + 0.18f, -0.64f); path.close(); c.drawPath(path, fill); c.restore()
    both { stroke.strokeWidth = 0.05f; stroke.color = alpha(0xFFC97F00.toInt(), a); c.drawLine(-0.74f, -0.70f, -0.88f, -0.82f, stroke); box(-1.05f, -0.88f, -0.83f, -0.775f, 0.04f, 0xFFE69A00.toInt()) }
    painted(sportBody)
    both {
        stroke.strokeWidth = 0.013f; stroke.color = alpha(0xFF8F4E00.toInt(), a * 0.75f); c.drawLine(-0.50f, -0.70f, -0.20f, -0.34f, stroke)
        stroke.color = alpha(Color.WHITE, a * 0.55f); c.drawLine(-0.90f, -0.685f, -0.70f, -0.73f, stroke)
        shape(sportVent, carbon); shape(sportIntake, dark)
        stroke.strokeWidth = 0.016f; stroke.color = alpha(0xFF4A515E.toInt(), a); c.drawLine(-0.84f, -0.25f, -0.50f, -0.215f, stroke); c.drawLine(-0.84f, -0.185f, -0.44f, -0.165f, stroke)
        shape(sportLamp, dark)
        stroke.strokeWidth = 0.030f; stroke.color = alpha(Color.WHITE, a); c.drawLine(-0.89f, -0.525f, -0.56f, -0.405f, stroke); c.drawLine(-0.80f, -0.49f, -0.79f, -0.425f, stroke)
        fill.color = alpha(0xFFFFF6DC.toInt(), a); c.drawCircle(-0.69f, -0.415f, 0.030f, fill)
    }
    path.reset(); path.moveTo(-0.34f, -0.26f); path.lineTo(0.34f, -0.26f); path.lineTo(0.24f, -0.12f); path.lineTo(-0.24f, -0.12f); path.close(); shape(path, dark)
    box(-1.03f, -0.115f, 1.03f, -0.065f, 0.02f, carbon)
    both {
        c.save(); c.translate(-0.73f, -0.46f); val gl = (0.55f + 0.04f * sin(t * 7)) * (1 + 1.8f * (1 - come)); c.scale(gl, gl * 0.8f)
        fill.color = Color.WHITE; fill.shader = lamp; fill.alpha = (a * (150 + 70 * (1 - come))).toInt().coerceIn(0, 255); c.drawCircle(0f, 0f, 1f, fill); fill.shader = null; fill.alpha = 255; c.restore()
    }
}

/** El coche llega de frente por la carretera, desde el horizonte. */
private fun LyricStage.car(c: Canvas, since: Float, a: Float, ink: Int) {
    val t = clock; val top = H * 0.50f; val cx = W / 2
    path.reset(); path.moveTo(cx - W * 0.02f, top); path.lineTo(cx + W * 0.02f, top); path.lineTo(cx + W * 0.62f, H); path.lineTo(cx - W * 0.62f, H); path.close()
    fill.color = alpha(0xFF0C0E13.toInt(), a * 0.62f); c.drawPath(path, fill)
    stroke.strokeWidth = 1.6f * d; stroke.color = alpha(ink, a * 0.55f)
    for (side in -1..1 step 2) c.drawLine(cx + side * W * 0.02f, top, cx + side * W * 0.62f, H, stroke)
    for (k in 0 until 7) {          // las rayas se acercan en perspectiva
        val z0 = ((k + t * 2.6f) % 7) / 7f; val u0 = z0 * z0 * z0; val z1 = z0 + 0.07f; val u1 = z1 * z1 * z1
        for (side in -1..1 step 2) {
            val lane = side * W * 0.30f; val w0 = 5 * d * u0; val w1 = 5 * d * u1; val x0 = cx + lane * u0; val x1 = cx + lane * u1; val y0 = top + (H - top) * u0; val y1 = top + (H - top) * u1
            path.reset(); path.moveTo(x0 - w0, y0); path.lineTo(x0 + w0, y0); path.lineTo(x1 + w1, y1); path.lineTo(x1 - w1, y1); path.close()
            fill.color = alpha(ink, a * 0.7f); c.drawPath(path, fill)
        }
    }
    val come = ease((since / 1500f).coerceIn(0f, 1f)); val near = 0.06f + 0.94f * come
    val z = H * (if (sportsCar) 0.35f else 0.245f) * near * (1 + 0.035f * sin(t * 1.3f))
    val x = cx + W * 0.05f * sin(t * 0.9f) * near; val y = top + (H * 0.985f - top) * near
    val bump = 0.010f * sin(t * 15) + 0.008f * sin(t * 23)
    c.save(); c.translate(x, y); c.scale(z, z); c.rotate((if (sportsCar) 0.45f else 0.9f) * sin(t * 1.8f))
    if (sportsCar) { sport(c, a, come, bump); c.restore(); return }
    fun box(l: Float, tp: Float, r: Float, b: Float, q: Float, color: Int) { fill.color = alpha(color, a); c.drawRoundRect(l, tp, r, b, q, q, fill) }
    val dark = 0xFF0D0F14.toInt(); val chrome = 0xFFD5DCE6.toInt()
    fill.color = alpha(Color.BLACK, a * 0.5f); c.drawOval(-1.15f, -0.09f, 1.15f, 0.07f, fill)
    for (side in -1..1 step 2) { box(side * 0.79f - 0.18f, -0.46f, side * 0.79f + 0.18f, 0f, 0.07f, 0xFF08090C.toInt()); for (k in 0..3) { fill.color = alpha(0xFF2A2F38.toInt(), a); val yy = -0.32f + ((k * 0.09f + t * 1.9f) % 0.34f); c.drawRect(side * 0.79f - 0.15f, yy, side * 0.79f + 0.15f, yy + 0.025f, fill) } }
    c.translate(0f, bump)           // la carrocería bota sobre las ruedas
    fun painted(draw: () -> Unit) { fill.color = Color.WHITE; fill.shader = carPaint; fill.alpha = (a * 255).toInt().coerceIn(0, 255); draw(); fill.shader = null; fill.alpha = 255 }
    for (side in -1..1 step 2) { box(side * 1.04f - 0.10f, -1.24f, side * 1.04f + 0.10f, -1.04f, 0.05f, 0xFF2C323D.toInt()); box(side * 0.94f - 0.06f, -1.12f, side * 0.94f + 0.06f, -1.07f, 0.01f, dark) }
    painted { c.drawPath(carCabin, fill) }
    fill.color = alpha(0xFF0B1018.toInt(), a); c.drawPath(carWindow, fill)
    c.save(); c.clipPath(carWindow); fill.color = alpha(Color.WHITE, a * 0.13f)
    val g = -1.3f + (t * 0.5f) % 2.6f       // reflejo que cruza el cristal
    path.reset(); path.moveTo(g, -1.05f); path.lineTo(g + 0.30f, -1.65f); path.lineTo(g + 0.55f, -1.65f); path.lineTo(g + 0.25f, -1.05f); path.close(); c.drawPath(path, fill); c.restore()
    box(-0.58f, -1.84f, 0.58f, -1.75f, 0.03f, dark)
    for (k in 0..3) box(-0.50f + k * 0.27f, -1.82f, -0.31f + k * 0.27f, -1.77f, 0.02f, 0xFFFFE9B0.toInt())
    painted { c.drawRoundRect(-0.90f, -1.10f, 0.90f, -0.90f, 0.07f, 0.07f, fill); c.drawRoundRect(-1f, -0.98f, 1f, -0.26f, 0.07f, 0.07f, fill) }
    stroke.strokeWidth = 0.014f; stroke.color = alpha(Color.WHITE, a * 0.45f); c.drawLine(-0.86f, -1.085f, 0.86f, -1.085f, stroke); c.drawLine(-0.42f, -1.07f, -0.38f, -0.93f, stroke); c.drawLine(0.42f, -1.07f, 0.38f, -0.93f, stroke)
    for (side in -1..1 step 2) { box(side * 0.96f - 0.12f, -0.80f, side * 0.96f + 0.12f, -0.24f, 0.05f, dark); box(side * 0.80f - 0.09f, -1.14f, side * 0.80f + 0.09f, -1.07f, 0.03f, 0xFFFFA63A.toInt()) }
    // parrilla cromada, sin el emblema de ninguna marca
    box(-0.43f, -0.90f, 0.43f, -0.48f, 0.05f, chrome); box(-0.40f, -0.87f, 0.40f, -0.51f, 0.04f, dark)
    for (k in 0..2) box(-0.40f, -0.81f + k * 0.10f, 0.40f, -0.775f + k * 0.10f, 0.01f, chrome)
    for (k in -3..3) box(k * 0.11f - 0.006f, -0.87f, k * 0.11f + 0.006f, -0.51f, 0f, 0xFF59616E.toInt())
    box(-1.04f, -0.44f, 1.04f, -0.19f, 0.06f, 0xFF171A21.toInt()); box(-0.46f, -0.24f, 0.46f, -0.15f, 0.03f, 0xFFA9B2BF.toInt())
    box(-0.24f, -0.41f, 0.24f, -0.29f, 0.02f, 0xFFF1F3F6.toInt()); for (side in -1..1 step 2) box(side * 0.64f - 0.15f, -0.34f, side * 0.64f + 0.15f, -0.30f, 0.02f, 0xFFFFF3D0.toInt())
    for (side in -1..1 step 2) {
        val lx = side * 0.65f; val ly = -0.69f
        fill.color = alpha(chrome, a); c.drawCircle(lx, ly, 0.185f, fill); fill.color = alpha(dark, a); c.drawCircle(lx, ly, 0.160f, fill)
        stroke.strokeWidth = 0.035f; stroke.color = alpha(Color.WHITE, a); c.drawCircle(lx, ly, 0.125f, stroke); fill.color = alpha(0xFFFFF6DC.toInt(), a); c.drawCircle(lx, ly, 0.075f, fill)
    }
    for (side in -1..1 step 2) {    // destello; de lejos, los faros son casi lo único que se ve
        c.save(); c.translate(side * 0.65f, -0.69f); val gl = (0.72f + 0.05f * sin(t * 7)) * (1 + 1.6f * (1 - come)); c.scale(gl, gl)
        fill.color = Color.WHITE; fill.shader = lamp; fill.alpha = (a * (150 + 70 * (1 - come))).toInt().coerceIn(0, 255); c.drawCircle(0f, 0f, 1f, fill); fill.shader = null; fill.alpha = 255; c.restore()
    }
    c.restore()
}

// ---------------------------------------------------------------- caballo

private val horseBody = Path().apply {
    moveTo(-0.60f, -0.10f); cubicTo(-0.60f, -0.28f, -0.36f, -0.33f, -0.16f, -0.24f); cubicTo(0.0f, -0.18f, 0.14f, -0.22f, 0.24f, -0.29f)
    cubicTo(0.36f, -0.40f, 0.46f, -0.60f, 0.62f, -0.70f); lineTo(0.65f, -0.82f); lineTo(0.71f, -0.70f)
    cubicTo(0.80f, -0.63f, 0.90f, -0.50f, 0.98f, -0.40f); cubicTo(1.01f, -0.33f, 0.95f, -0.28f, 0.89f, -0.31f)
    cubicTo(0.80f, -0.37f, 0.74f, -0.40f, 0.68f, -0.42f); cubicTo(0.60f, -0.34f, 0.58f, -0.18f, 0.52f, -0.03f)
    cubicTo(0.48f, 0.10f, 0.36f, 0.14f, 0.22f, 0.13f); cubicTo(0.06f, 0.13f, -0.10f, 0.07f, -0.24f, 0.06f); cubicTo(-0.40f, 0.14f, -0.62f, 0.10f, -0.60f, -0.10f); close()
}

/** Una pata con rodilla. Los ángulos se miden desde abajo, en positivo hacia delante. */
private fun LyricStage.leg(c: Canvas, x: Float, y: Float, hip: Float, knee: Float, wide: Float) {
    val l1 = 0.30f; val l2 = 0.34f
    val kx = x + l1 * sin(hip); val ky = y + l1 * cos(hip); val fx = kx + l2 * sin(knee); val fy = ky + l2 * cos(knee)
    fun limb(x0: Float, y0: Float, x1: Float, y1: Float, w0: Float, w1: Float, an: Float) {
        val nx = cos(an); val ny = -sin(an)
        path.reset(); path.moveTo(x0 - nx * w0, y0 - ny * w0); path.lineTo(x1 - nx * w1, y1 - ny * w1); path.lineTo(x1 + nx * w1, y1 + ny * w1); path.lineTo(x0 + nx * w0, y0 + ny * w0); path.close(); c.drawPath(path, fill)
        c.drawCircle(x1, y1, w1, fill)
    }
    limb(x, y, kx, ky, wide, 0.045f, hip); limb(kx, ky, fx, fy, 0.040f, 0.026f, knee)
    val hx = fx + 0.07f * sin(knee + 0.7f); val hy = fy + 0.07f * cos(knee + 0.7f)
    limb(fx, fy, hx, hy, 0.030f, 0.042f, knee + 0.7f)
}

private val coats = intArrayOf(0xFF7D8290.toInt(), 0xFF5A3422.toInt(), 0xFF94572F.toInt())

private fun LyricStage.horses(c: Canvas, a: Float, ink: Int) {
    val t = clock; val ground = H * 0.95f
    stroke.strokeWidth = 1.5f * d; stroke.color = alpha(ink, a * 0.35f); c.drawLine(0f, ground, W, ground, stroke)
    for (k in 0 until 3) {
        val z = (48 + 8 * k) * d                       // los de delante, más grandes
        val u = (t * (0.20f + 0.012f * k) + 0.02f + k * 0.34f) % 1f
        val p = t * 13.5f + k * 2.1f
        val x = (u * 1.5f - 0.25f) * W; val y = ground - z * (0.66f + 0.06f * sin(p))
        val tone = coats[k]                             // colores de caballo: que no se confundan con la letra
        for (q in 0 until 7) {                          // polvo
            val v = (t * 1.7f + q / 7f + k * 0.3f) % 1f
            fill.color = alpha(ink, a * 0.22f * (1 - v)); c.drawCircle(x - z * (0.5f + 1.1f * v + 0.1f * q), ground - z * 0.16f * v - 1 * d, z * (0.03f + 0.10f * v), fill)
        }
        c.save(); c.translate(x, y); c.scale(z, z); c.rotate(5 * sin(p + 0.6f))
        fun gallop(x0: Float, y0: Float, ph: Float, wide: Float, far: Boolean) {
            val hip = 0.10f + 0.80f * sin(ph); val fold = 1.35f * max(0f, cos(ph - 0.25f))
            fill.color = alpha(if (far) mix(tone, Color.BLACK, 0.35f) else tone, a); leg(c, x0, y0, hip, hip - 0.12f - fold, wide)
        }
        gallop(-0.42f, 0.0f, p + 0.55f, 0.11f, true); gallop(0.36f, 0.02f, p + 3.5f, 0.09f, true)
        // cola y crin al viento
        fill.color = alpha(mix(tone, Color.BLACK, 0.45f), a)
        val s1 = 0.09f * sin(p * 0.9f); val s2 = 0.12f * sin(p * 0.9f - 1f)
        path.reset(); path.moveTo(-0.54f, -0.24f); path.cubicTo(-0.78f, -0.36f + s1, -0.92f, -0.22f + s1, -1.18f, -0.16f + s2); path.cubicTo(-0.96f, -0.10f + s1, -0.78f, -0.10f + s1, -0.58f, -0.08f); path.close(); c.drawPath(path, fill)
        fill.color = alpha(tone, a); c.drawPath(horseBody, fill)
        fill.color = alpha(mix(tone, Color.BLACK, 0.45f), a)
        for (q in 0 until 5) {
            val mx = 0.63f - 0.085f * q; val my = -0.73f + 0.10f * q; val w = 0.05f * sin(p * 0.9f + q)
            path.reset(); path.moveTo(mx + 0.03f, my - 0.02f); path.quadTo(mx - 0.12f, my - 0.10f + w, mx - 0.25f, my - 0.01f + w); path.quadTo(mx - 0.10f, my + 0.05f, mx - 0.05f, my + 0.13f); path.close(); c.drawPath(path, fill)
        }
        c.drawCircle(0.76f, -0.58f, 0.018f, fill)
        gallop(-0.45f, 0.0f, p, 0.13f, false); gallop(0.34f, 0.02f, p + 2.95f, 0.10f, false)
        c.restore()
    }
}

// ---------------------------------------------------------------- reloj de oro

private fun LyricStage.watch(c: Canvas, a: Float) {
    val t = clock; val x = W * 0.80f; val y = H * 0.84f + (1 - ease(a)) * H * 0.6f; val rad = H * 0.24f
    val gold = 0xFFE9C25B.toInt(); val dark = 0xFF8E6820.toInt(); val pale = 0xFFFFF0BC.toInt()
    // tumbado por debajo de la letra, para no taparla
    c.save(); c.rotate(80f, x, y)
    // pulsera: tres columnas de eslabones, con un brillo que la recorre
    val lh = 11 * d; var q = 0
    while (q * lh < W * 0.95f) {
        val up = y - rad * 0.9f - (q + 1) * lh; val down = y + rad * 0.9f + q * lh
        val taper = 1 - 0.16f * (q * lh / W)
        for (yy in floatArrayOf(up, down)) for (col in -1..1) {
            val w = rad * (if (col == 0) 0.52f else 0.40f) * taper; val cx = x + col * rad * 0.47f * taper
            val shine = max(0f, sin(t * 1.5f - yy / (45 * d) + col * 0.5f)).let { it * it * it }
            fill.color = alpha(mix(mix(dark, gold, if (col == 0) 1f else 0.72f), pale, shine * 0.8f), a)
            c.drawRoundRect(cx - w / 2, yy + 0.8f * d, cx + w / 2, yy + lh - 0.8f * d, 3 * d, 3 * d, fill)
        }
        q++
    }
    fill.color = alpha(dark, a); c.drawRoundRect(x + rad * 0.95f, y - rad * 0.11f, x + rad * 1.14f, y + rad * 0.11f, 2 * d, 2 * d, fill)
    c.drawCircle(x, y, rad * 1.03f, fill); fill.color = alpha(gold, a); c.drawCircle(x, y, rad, fill)
    stroke.strokeWidth = rad * 0.055f
    for (k in 0 until 60) {             // bisel estriado: cada estría brilla según le da la luz
        val an = k * 6f; val g = 0.5f + 0.5f * sin((an * 2 + t * 70) * PI.toFloat() / 180)
        stroke.color = alpha(mix(dark, pale, g), a); c.save(); c.rotate(an, x, y); c.drawLine(x, y - rad * 0.96f, x, y - rad * 0.82f, stroke); c.restore()
    }
    fill.color = alpha(0xFF0D4B36.toInt(), a); c.drawCircle(x, y, rad * 0.79f, fill)
    c.save(); c.rotate(t * 20, x, y); fill.color = alpha(Color.WHITE, a * 0.07f); c.drawArc(x - rad * 0.79f, y - rad * 0.79f, x + rad * 0.79f, y + rad * 0.79f, 0f, 50f, true, fill); c.drawArc(x - rad * 0.79f, y - rad * 0.79f, x + rad * 0.79f, y + rad * 0.79f, 180f, 50f, true, fill); c.restore()
    for (k in 0 until 12) {
        if (k == 3) continue
        c.save(); c.rotate(k * 30f, x, y); stroke.strokeWidth = (if (k % 3 == 0) 3.2f else 2f) * d; stroke.color = alpha(gold, a); c.drawLine(x, y - rad * 0.68f, x, y - rad * 0.56f, stroke); c.restore()
    }
    fill.color = alpha(Color.WHITE, a); c.drawRoundRect(x + rad * 0.44f, y - rad * 0.10f, x + rad * 0.68f, y + rad * 0.10f, 1.5f * d, 1.5f * d, fill)
    fun hand(deg: Float, len: Float, w: Float, color: Int) { c.save(); c.rotate(deg, x, y); stroke.strokeWidth = w * d; stroke.color = alpha(color, a); c.drawLine(x, y + rad * 0.10f, x, y - rad * len, stroke); c.restore() }
    hand(304f + t * 0.5f, 0.36f, 3.6f, pale); hand(54f + t * 6, 0.56f, 2.8f, pale); hand(t * 48, 0.66f, 1.2f, gold)
    fill.color = alpha(gold, a); c.drawCircle(x, y, 2.6f * d, fill)
    c.restore()
    for (k in 0 until 14) {
        val f = max(0f, sin(t * (1.3f + r(k, 61)) + 6 * r(k, 62)))
        val near = k < 5
        val px = if (near) x + rad * 1.05f * cos(k * 1.3f) else r(k, 63) * W; val py = if (near) y + rad * 1.05f * sin(k * 1.3f) else r(k, 64) * H
        unit(c, star, px, py, (if (near) 9 else 6) * d * f, t * 20, pale, a * f)
    }
}

// ---------------------------------------------------------------- cigarro

private val puff = RadialGradient(0f, 0f, 1f, intArrayOf(0x66FFFFFF, 0x2EFFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)

private fun LyricStage.smoke(c: Canvas, a: Float, ink: Int) {
    val t = clock; val len = 104 * d; val th = 11 * d; val deg = -20f
    val x = W * 0.05f - (1 - ease(a)) * len * 1.4f; val y = H * 0.93f
    val rad = deg * PI.toFloat() / 180; val tx = x + len * cos(rad); val ty = y + len * sin(rad)
    // humo suelto que llena el fondo
    for (k in 0 until 13) {
        val v = (r(k, 71) + t * (0.10f + 0.05f * r(k, 72))) % 1f
        val px = tx + (W * 0.62f * v) * (0.35f + 0.65f * r(k, 73)) + 16 * d * sin(t * 0.7f + k * 2) * v; val py = ty - v * H * 0.95f
        c.save(); c.translate(px, py); val z = (10 + 60 * v) * d; c.scale(z, z)
        fill.color = Color.WHITE; fill.shader = puff; fill.alpha = (255 * a * (v / 0.12f).coerceIn(0f, 1f) * (1 - v)).toInt().coerceIn(0, 255); c.drawCircle(0f, 0f, 1f, fill); c.restore()
    }
    fill.shader = null; fill.alpha = 255
    // hilos que se rizan al subir
    for (k in 0 until 3) {
        fun at(v: Float) = tx + W * (0.05f + 0.05f * k) * v + (4 + 26 * v) * d * sin(v * (6.5f + k) - t * (1.5f + 0.2f * k) + k * 2.1f) * v
        // una cinta cerrada, fina en las puntas: ida por un borde y vuelta por el otro
        path.reset(); path.moveTo(tx, ty)
        for (q in 1..28) { val v = q / 28f; path.lineTo(at(v) + 5 * d * sin(PI.toFloat() * v), ty - v * H * 0.85f) }
        for (q in 27 downTo 0) { val v = q / 28f; path.lineTo(at(v) - 5 * d * sin(PI.toFloat() * v), ty - v * H * 0.85f) }
        path.close(); fill.color = alpha(Color.WHITE, a * 0.17f); c.drawPath(path, fill)
    }
    val draw = 0.5f + 0.5f * sin(t * 1.9f)              // la brasa se aviva al dar una calada
    c.save(); c.translate(x, y); c.rotate(deg)
    fill.color = alpha(0xFFD98A3D.toInt(), a); c.drawRoundRect(0f, -th / 2, len * 0.30f, th / 2, 2 * d, 2 * d, fill)
    fill.color = alpha(0xFFB56A25.toInt(), a * 0.7f); for (k in 0 until 9) c.drawCircle(len * (0.03f + 0.25f * r(k, 74)), th * (r(k, 75) - 0.5f) * 0.7f, 0.9f * d, fill)
    fill.color = alpha(0xFFE9C25B.toInt(), a); c.drawRect(len * 0.29f, -th / 2, len * 0.31f, th / 2, fill)
    fill.color = alpha(0xFFF6F3EC.toInt(), a); c.drawRect(len * 0.31f, -th / 2, len * 0.90f, th / 2, fill)
    fill.color = alpha(Color.BLACK, a * 0.10f); c.drawRect(len * 0.31f, th * 0.18f, len * 0.90f, th / 2, fill)
    fill.color = alpha(0xFF8C8A88.toInt(), a); c.drawRoundRect(len * 0.90f, -th * 0.47f, len * 1.01f, th * 0.47f, 3 * d, 3 * d, fill)
    fill.color = alpha(mix(0xFFC8371B.toInt(), 0xFFFFB04A.toInt(), draw), a); c.drawRect(len * 0.885f, -th / 2, len * 0.925f, th / 2, fill)
    for (k in 1..3) { fill.color = alpha(0xFFFF7A2E.toInt(), a * (0.05f + 0.09f * draw)); c.drawCircle(len * 0.93f, 0f, th * (0.5f + 0.45f * k), fill) }
    c.restore()
    for (k in 0 until 6) {              // ceniza
        val v = (r(k, 76) + t * 0.35f) % 1f
        fill.color = alpha(if (v < 0.35f) 0xFFFFA23A.toInt() else ink, a * (1 - v) * 0.8f); c.drawCircle(tx + (8 * sin(k * 2f + t) + 22 * v) * d, ty + v * v * H * 0.24f, 1.4f * d, fill)
    }
}

// ---------------------------------------------------------------- banderas

private const val FX = 22
private const val FY = 6
private val flagAt = FloatArray((FX + 1) * (FY + 1) * 2)
private val flagLight = IntArray((FX + 1) * (FY + 1))
private val flagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
private fun veil(edge: Int, mid: Int) = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(edge, mid, mid, edge), floatArrayOf(0f, 0.30f, 0.70f, 1f), Shader.TileMode.CLAMP)
private val veilDark = veil(0x40000000, 0x9E000000.toInt())
private val veilLight = veil(0x60FFFFFF, 0xBFFFFFFF.toInt())
private val flagArt = HashMap<String, Bitmap>()

/** La bandera ondea ocupando todo el fondo. Si la frase nombra varios países, cambia con cada uno. */
private fun LyricStage.flag(c: Canvas, s: Segment, a: Float) {
    val l = s.line ?: return
    var now = -1; var old = -1
    for (k in l.flags.indices) if (l.flags[k] != null && (now < 0 || (l.starts[k] <= pos && l.flags[k] != l.flags[now]))) { old = now; now = k }
    if (now < 0) return
    val f = if (old < 0) 1f else ease(((pos - l.starts[now]) / 350f).coerceIn(0f, 1f))
    if (f < 1f) cloth(c, l.flags[old]!!, a)
    cloth(c, l.flags[now]!!, a * f)
    // sombra para que la letra se lea encima de cualquier color
    c.save(); c.scale(1f, H)
    fill.color = Color.WHITE; fill.shader = if (s.scene == Scene.DOTS) veilLight else veilDark; fill.alpha = (a * 255).toInt(); c.drawRect(0f, 0f, W, 1f, fill)
    fill.shader = null; fill.alpha = 255; c.restore()
}

private fun LyricStage.cloth(c: Canvas, code: String, a: Float) {
    val b = flagArt.getOrPut(code) { BitmapFactory.decodeResource(resources, LyricFlags.art(code), BitmapFactory.Options().apply { inScaled = false }) ?: return }
    var k = 0
    for (j in 0..FY) for (i in 0..FX) {
        val u = i / FX.toFloat(); val v = j / FY.toFloat(); val ph = u * 9.5f - clock * 3.1f + v * 0.9f
        val grip = 0.35f + 0.65f * u                    // junto al mástil se mueve menos
        flagAt[k * 2] = (u * 1.06f - 0.03f) * W + 4 * d * cos(ph) * grip; flagAt[k * 2 + 1] = (v * 1.20f - 0.10f) * H + 8 * d * sin(ph) * grip
        val g = (255 * (0.80f + 0.20f * cos(ph + 0.5f) * grip)).toInt().coerceIn(0, 255); flagLight[k] = Color.rgb(g, g, g); k++
    }
    flagPaint.alpha = (a.coerceIn(0f, 1f) * 255).toInt()
    c.drawBitmapMesh(b, FX, FY, flagAt, 0, flagLight, 0, flagPaint)
}
