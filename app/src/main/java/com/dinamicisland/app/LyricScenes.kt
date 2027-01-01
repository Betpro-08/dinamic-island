package com.dinamicisland.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.dinamicisland.app.LyricStage.Companion.alpha
import com.dinamicisland.app.LyricStage.Companion.back
import com.dinamicisland.app.LyricStage.Companion.ease
import com.dinamicisland.app.LyricStage.Companion.mix
import com.dinamicisland.app.LyricStage.Companion.r
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * Formas de la 2.31. Cada una tiene su fondo y su manera de mover las palabras, y dibuja sobre [LyricStage].
 * Todo sale de la posición de la canción ([LyricStage.pos]) y del reloj del fondo: no guardan estado.
 */

private val mono = Typeface.create("monospace", Typeface.BOLD)
private val script = Typeface.create("cursive", Typeface.BOLD)
private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
private val black = Typeface.create("sans-serif-black", Typeface.NORMAL)
private val narrow = Typeface.create("sans-serif-condensed", Typeface.BOLD)

internal fun LyricStage.moreBackground(c: Canvas, s: Scene) {
    val t = clock
    when (s) {
        Scene.TYPER -> {
            c.drawColor(mix(deep, Color.BLACK, 0.35f))
            blob(c, glowB, W * 0.5f, H * 1.05f, W * 0.7f)
            fill.color = alpha(hi, 0.05f)
            var y = -(t * 6 * d) % (4 * d)
            while (y < H) { c.drawRect(0f, y, W, y + 1.2f * d, fill); y += 4 * d }
        }
        Scene.TUNNEL -> {
            c.drawColor(deep)
            blob(c, glowA, W / 2, H / 2, H * 0.55f)
            for (k in 0 until 10) {
                val z = ((k + t * 0.9f) % 10) / 10f
                val w = W * 0.95f * z.pow(2.2f); val h = H * 1.1f * z.pow(2.2f)
                stroke.strokeWidth = (0.6f + 3.2f * z) * d; stroke.color = alpha(hi, 0.55f * min(1f, z * 2) * (1 - z * 0.6f))
                c.save(); c.rotate(9 * sin(t * 0.35f + z * 2.2f), W / 2, H / 2)
                c.drawRoundRect(W / 2 - w, H / 2 - h, W / 2 + w, H / 2 + h, 30 * d * z, 30 * d * z, stroke); c.restore()
            }
        }
        Scene.RING -> {
            base(c)
            blob(c, glowA, W / 2, H * 0.4f, W * 0.45f)
            stroke.strokeWidth = 1.2f * d
            for (k in 0..2) { stroke.color = alpha(hi, 0.30f - 0.08f * k); val a = W * (0.34f + 0.09f * k); val b = H * (0.10f + 0.045f * k); c.drawOval(W / 2 - a, H * 0.56f - b, W / 2 + a, H * 0.56f + b, stroke) }
            cover(c, W / 2, H * 0.36f, H * 0.25f, t * 24, 0.9f)
        }
        Scene.NEON -> {
            c.drawColor(mix(deep, Color.BLACK, 0.45f))
            stroke.strokeWidth = 1 * d; stroke.color = alpha(hi, 0.07f)
            val bh = 15 * d; val bw = 42 * d; var row = 0
            while (row * bh < H) {
                c.drawLine(0f, row * bh, W, row * bh, stroke)
                var x = if (row % 2 == 0) 0f else bw / 2
                while (x < W) { c.drawLine(x, row * bh, x, (row + 1) * bh, stroke); x += bw }
                row++
            }
            blob(c, glowA, W / 2, H / 2, W * (0.46f + 0.02f * sin(t * 1.3f)))
        }
        Scene.POSTER -> {
            c.drawColor(strong)
            c.save(); c.rotate(-24f, W / 2, H / 2)
            fill.color = alpha(deep, 0.22f)
            val st = 46 * d; var x = -W * 0.4f - st + (t * 9 * d) % st
            while (x < W * 1.4f) { c.drawRect(x, -H, x + st / 2, H * 2, fill); x += st }
            c.restore()
        }
        Scene.FLAPS -> {
            c.drawColor(mix(deep, Color.BLACK, 0.55f))
            // filas apagadas del panel, con la luz recorriéndolas
            val w = W / 15
            for (row in 0..1) for (q in 0 until 15) {
                val y = if (row == 0) H * 0.04f else H * 0.78f
                fill.color = alpha(hi, 0.05f + 0.07f * max(0f, sin(t * 1.1f - q * 0.35f + row * 2)))
                c.drawRoundRect(q * w + 1.5f * d, y, (q + 1) * w - 1.5f * d, y + H * 0.18f, 3 * d, 3 * d, fill)
            }
        }
        Scene.LIQUID -> {
            base(c)
            for (k in 0..1) {
                wave(H * (0.62f + 0.16f * k + 0.03f * sin(t * 0.7f + k)), 7 * d, 52 * d, t * (1.3f - 0.4f * k) + k * 2)
                fill.color = alpha(strong, 0.38f + 0.2f * k); c.drawPath(path, fill)
            }
            for (k in 0 until 9) {
                val y = 1.05f - (r(k, 31) + t * (0.10f + 0.08f * r(k, 32))) % 1.1f
                stroke.strokeWidth = 1.2f * d; stroke.color = alpha(hi, 0.35f * y.coerceIn(0f, 1f))
                c.drawCircle((r(k, 33) + 0.02f * sin(t * 2 + k)) * W, y * H, (2 + 5 * r(k, 34)) * d, stroke)
            }
        }
        Scene.SHARDS -> {
            val nx = 7; val ny = 4
            for (gy in 0 until ny) for (gx in 0 until nx) for (half in 0..1) {
                val id = (gy * nx + gx) * 2 + half
                path.reset()
                vertex(gx + half, gy, nx, ny, true); vertex(gx + 1, gy + half, nx, ny, false); vertex(gx, gy + 1, nx, ny, false); path.close()
                fill.color = mix(deep, strong, 0.15f + 0.6f * (0.5f + 0.5f * sin(t * (0.4f + 0.5f * r(id, 35)) + 6 * r(id, 36))) * r(id, 37))
                c.drawPath(path, fill)
                stroke.strokeWidth = 0.7f * d; stroke.color = alpha(hi, 0.10f); c.drawPath(path, stroke)
            }
        }
        Scene.SPOT -> c.drawColor(mix(deep, Color.BLACK, 0.6f))
        else -> c.drawColor(mix(strong, deep, 0.45f))
    }
}

private fun LyricStage.vertex(gx: Int, gy: Int, nx: Int, ny: Int, first: Boolean) {
    val id = gy * 31 + gx
    val x = (gx.toFloat() / nx * 1.2f - 0.1f) * W + (r(id, 38) - 0.5f) * 34 * d + 7 * d * sin(clock * 0.6f + id)
    val y = (gy.toFloat() / ny * 1.3f - 0.15f) * H + (r(id, 39) - 0.5f) * 30 * d + 7 * d * cos(clock * 0.5f + id)
    if (first) path.moveTo(x, y) else path.lineTo(x, y)
}

/** Superficie de agua a la altura [y], cerrada por abajo, en [LyricStage.path]. */
private fun LyricStage.wave(y: Float, amp: Float, len: Float, phase: Float) {
    path.reset(); path.moveTo(0f, H * 2)
    var x = 0f
    while (x <= W + 6 * d) { path.lineTo(x, y + amp * sin(x / len * 2 + phase)); x += 6 * d }
    path.lineTo(W + 6 * d, H * 2); path.close()
}

internal fun LyricStage.moreText(c: Canvas, s: Scene, l: StageLine, i: Int, before: String?) {
    tp.shader = null; tp.textScaleX = 1f; tp.textAlign = Paint.Align.CENTER
    when (s) {
        Scene.TYPER -> typer(c, l, i)
        Scene.TUNNEL -> tunnel(c, l, before)
        Scene.RING -> ring(c, l)
        Scene.NEON -> neon(c, l, before)
        Scene.POSTER -> poster(c, l, i)
        Scene.FLAPS -> flaps(c, l)
        Scene.LIQUID -> liquid(c, l, before)
        Scene.SHARDS -> shards(c, l, before)
        Scene.SPOT -> spot(c, l, i)
        else -> tapes(c, l, before)
    }
}

private fun LyricStage.age(l: StageLine, k: Int) = (pos - l.starts[k]).toFloat()
private fun wordDur(l: StageLine, k: Int) = ((if (k + 1 < l.starts.size) l.starts[k + 1] else l.end) - l.starts[k]).toFloat().coerceAtLeast(1f)
/** Los últimos 200 ms de la frase, de 1 a 0. */
private fun LyricStage.leave(l: StageLine) = ((l.end - pos) / 200f).coerceIn(0f, 1f)

/** Reparte la frase en renglones con la letra más grande que quepa. x es el borde izquierdo de cada palabra. */
private fun LyricStage.wrapped(i: Int, words: List<String>, face: Typeface, from: Float, maxW: Float, maxH: Float, left: Boolean): LyricStage.Placed = moreLayouts.getOrPut(i) {
    val n = words.size
    val x = FloatArray(n); val y = FloatArray(n); val z = FloatArray(n); val rowOf = IntArray(n)
    tp.typeface = face
    var size = from
    while (true) {
        tp.textSize = size
        val gap = tp.measureText(" "); var row = 0; var cx = 0f; var wide = 0f
        for (k in 0 until n) {
            val w = tp.measureText(words[k])
            if (cx > 0 && cx + gap + w > maxW) { row++; cx = 0f }
            x[k] = if (cx > 0) cx + gap else 0f
            cx = x[k] + w; rowOf[k] = row; wide = max(wide, w)
        }
        if (((row + 1) * size * 1.22f <= maxH && wide <= maxW) || size < 9 * d) {
            for (k in n - 1 downTo 0) {
                // ancho del renglón: se mide desde su última palabra, que aún no se ha movido
                if (k == n - 1 || rowOf[k] != rowOf[k + 1]) cx = x[k] + tp.measureText(words[k])
                x[k] += (W - if (left) maxW else cx) / 2
                y[k] = H / 2 + (rowOf[k] - row / 2f) * size * 1.22f + size * 0.35f; z[k] = size
            }
            break
        }
        size *= 0.94f
    }
    LyricStage.Placed(x, y, z)
}

/** Máquina: la frase se escribe letra a letra con su cursor. */
private fun LyricStage.typer(c: Canvas, l: StageLine, i: Int) {
    val p = wrapped(i, l.words, mono, H * 0.20f, W * 0.84f, H * 0.80f, left = true)
    tp.typeface = mono; tp.textAlign = Paint.Align.LEFT
    val k = l.wordAt(pos); val out = leave(l)
    var cx = p.x[0]; var cy = p.y[0]
    for (q in 0..k) {
        val w = l.words[q]
        val f = if (q < k) 1f else (age(l, k) / min(wordDur(l, k) * 0.8f, 55f * w.length)).coerceIn(0f, 1f)
        val n = (w.length * f).toInt().coerceIn(0, w.length)
        tp.textSize = p.size[q]
        tp.color = alpha(if (l.keys[q]) keyColor(l) else pale, out)
        c.drawText(w, 0, n, p.x[q], p.y[q], tp)
        cx = p.x[q] + tp.measureText(w, 0, n); cy = p.y[q]
    }
    val z = p.size[k]
    val blink = if (age(l, k) < 600) 1f else (0.5f + 0.9f * sin(clock * 7)).coerceIn(0f, 1f)
    fill.color = alpha(hi, blink * out)
    c.drawRect(cx + 3 * d, cy - z * 0.74f, cx + 3 * d + z * 0.48f, cy + z * 0.14f, fill)
}

/** Túnel: cada palabra viene del fondo y pasa de largo cuando llega la siguiente. */
private fun LyricStage.tunnel(c: Canvas, l: StageLine, before: String?) {
    val k = l.wordAt(pos); val a = age(l, k)
    val old = if (k > 0) l.words[k - 1] else before
    fun word(w: String, zoom: Float, al: Float, key: Boolean) {
        tp.textSize = fit(w, black, H * 0.36f, W * 0.78f)
        tp.color = alpha(if (key) keyColor(l) else Color.WHITE, al)
        c.save(); c.translate(W / 2, H / 2); c.scale(zoom, zoom); c.drawText(w, 0f, tp.textSize * 0.35f, tp); c.restore()
    }
    val f = (a / 380f).coerceIn(0f, 1f)
    word(l.words[k], 0.08f + 0.92f * ease(f) + 0.10f * (a / 3000f).coerceIn(0f, 1f), (a / 200f).coerceIn(0f, 1f), l.keys[k])
    if (old != null && a < 340) { val g = a / 340f; word(old, 1f + 3.2f * g * g, 1 - ease(g), false) }
}

/** Carrusel: la frase gira alrededor de la portada y la palabra que suena queda delante. */
private fun LyricStage.ring(c: Canvas, l: StageLine) {
    val k = l.wordAt(pos)
    val at = if (k == 0) 0f else k - 1 + ease((age(l, k) / 420f).coerceIn(0f, 1f))
    val out = leave(l); val n = l.words.size
    // primero las de atrás
    for (pass in 0..1) for (q in 0 until n) {
        val off = q - at
        if (abs(off) > 2.9f) continue
        val an = off * 1.08f; val z = cos(an)
        if ((z > 0.75f) != (pass == 1)) continue
        val w = l.words[q]
        val k2 = 0.40f + 0.60f * (z + 1) / 2
        tp.textSize = fit(w, medium, H * 0.34f, W * 0.72f) * k2 * k2
        val near = (1 - abs(off)).coerceIn(0f, 1f)
        tp.color = alpha(if (l.keys[q] && near > 0) mix(Color.WHITE, keyColor(l), near) else Color.WHITE, (0.16f + 0.84f * near * near + 0.18f * max(0f, z)) * out)
        c.drawText(w, W / 2 + sin(an) * W * 0.42f, H * (0.55f + 0.22f * z) + tp.textSize * 0.3f, tp)
    }
}

/** Neón: la palabra se enciende con un parpadeo suave sobre una pared. */
private fun LyricStage.neon(c: Canvas, l: StageLine, before: String?) {
    val k = l.wordAt(pos); val a = age(l, k)
    fun sign(w: String, al: Float, color: Int) {
        if (al <= 0f) return
        tp.textSize = fit(w, script, H * 0.50f, W * 0.80f)
        val y = H / 2 + tp.textSize * 0.28f
        tp.style = Paint.Style.STROKE; tp.strokeJoin = Paint.Join.ROUND
        for (q in 0..3) { tp.strokeWidth = (17 - q * 4.6f) * d; tp.color = alpha(color, al * (0.07f + 0.05f * q)); c.drawText(w, W / 2, y, tp) }
        tp.style = Paint.Style.FILL_AND_STROKE; tp.strokeWidth = 1.6f * d; tp.color = alpha(color, al); c.drawText(w, W / 2, y, tp)
        tp.style = Paint.Style.FILL; tp.color = alpha(mix(color, Color.WHITE, 0.82f), al); c.drawText(w, W / 2, y, tp)
    }
    val old = if (k > 0) l.words[k - 1] else before
    if (old != null) sign(old, 0.6f * (1 - a / 110f), hi)
    val on = ((a - 60) / 240f).coerceIn(0f, 1f)
    sign(l.words[k], on * (1 - 0.45f * (1 - on) * abs(sin(a * 0.035f))) * (0.95f + 0.05f * sin(clock * 9)), if (l.keys[k]) keyColor(l) else mix(strong, hi, 0.75f))
}

/** Cartel: cada palabra ocupa todo el ancho y empuja hacia arriba a las anteriores. */
private fun LyricStage.poster(c: Canvas, l: StageLine, i: Int) {
    val p = moreLayouts.getOrPut(i) {
        val n = l.words.size
        val y = FloatArray(n); val z = FloatArray(n)
        for (k in 0 until n) {
            z[k] = fit(l.words[k].uppercase(), narrow, H * 0.62f, W * 0.88f)
            y[k] = if (k == 0) 0f else y[k - 1] + (z[k - 1] + z[k]) * 0.41f
        }
        LyricStage.Placed(FloatArray(n), y, z)
    }
    val k = l.wordAt(pos); val a = age(l, k)
    val f = ease((a / 340f).coerceIn(0f, 1f))
    val cam = if (k == 0) p.y[0] else p.y[k - 1] + (p.y[k] - p.y[k - 1]) * f
    tp.typeface = narrow
    c.save(); c.translate(W / 2, H * 0.56f - cam)
    for (q in max(0, k - 4)..k) {
        tp.textSize = p.size[q]
        val w = l.words[q].uppercase()
        tp.color = if (q == k) (if (l.keys[q]) keyColor(l) else Color.WHITE) else alpha(hi, 0.42f)
        c.save()
        if (q == k) { val half = W * 0.47f; c.clipRect(-half, p.y[q] - p.size[q], -half + 2 * half * f, p.y[q] + p.size[q]) }
        c.drawText(w, 0f, p.y[q] + p.size[q] * 0.355f, tp)
        c.restore()
    }
    c.restore()
}

/** Panel de aeropuerto: las fichas giran hasta dar con su letra. */
private fun LyricStage.flaps(c: Canvas, l: StageLine) {
    val k = l.wordAt(pos); val a = age(l, k)
    val w = l.words[k].uppercase(); val n = w.length
    val tw = min(W * 0.92f / n, H * 0.34f); val th = min(tw * 1.55f, H * 0.44f)
    tp.typeface = mono; tp.textSize = min(tw * 1.25f, th * 0.78f)
    val step = min(34f, wordDur(l, k) * 0.45f / n)
    val x0 = (W - tw * n) / 2; val y0 = H / 2
    for (q in 0 until n) {
        if (w[q] == ' ') continue
        val x = x0 + tw * (q + 0.5f); val stop = 130f + q * step
        fill.color = mix(mid, Color.BLACK, 0.35f)
        c.drawRoundRect(x - tw / 2 + 1.3f * d, y0 - th / 2, x + tw / 2 - 1.3f * d, y0 + th / 2, 4 * d, 4 * d, fill)
        fill.color = alpha(hi, 0.10f)
        c.drawRoundRect(x - tw / 2 + 1.3f * d, y0 - th / 2, x + tw / 2 - 1.3f * d, y0, 4 * d, 4 * d, fill)
        val spinning = a < stop
        val g = if (spinning) ABC[((a / 50f).toInt() * 7 + q * 11).mod(26)] else w[q]
        val squash = if (spinning) 0.25f + 0.75f * abs(cos(a / 50f * PI.toFloat())) else back(((a - stop) / 170f).coerceIn(0f, 1f)).let { 0.6f + 0.4f * it }
        tp.color = alpha(if (!spinning && l.keys[k]) keyColor(l) else Color.WHITE, if (spinning) 0.55f else 1f)
        one[0] = g
        c.save(); c.translate(x, y0); c.scale(1f, squash); c.drawText(one, 0, 1, 0f, tp.textSize * 0.35f, tp); c.restore()
        fill.color = alpha(Color.BLACK, 0.55f); c.drawRect(x - tw / 2, y0 - 0.7f * d, x + tw / 2, y0 + 0.7f * d, fill)
    }
}
private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
private val one = CharArray(1)

/** Líquido: la palabra es un molde que se llena mientras se canta. */
private fun LyricStage.liquid(c: Canvas, l: StageLine, before: String?) {
    val k = l.wordAt(pos); val a = age(l, k)
    val old = if (k > 0) l.words[k - 1] else before
    if (old != null && a < 180) {
        tp.textSize = fit(old, black, H * 0.42f, W * 0.84f); tp.color = alpha(hi, (1 - a / 180f) * 0.6f)
        c.drawText(old, W / 2, H * 0.48f + tp.textSize * 0.35f + H * 0.35f * (a / 180f).pow(2), tp)
    }
    val w = l.words[k]; tp.textSize = fit(w, black, H * 0.42f, W * 0.84f)
    val inn = (a / 180f).coerceIn(0f, 1f); val y = H * 0.48f + tp.textSize * 0.35f - (1 - ease(inn)) * 14 * d
    tp.style = Paint.Style.STROKE; tp.strokeWidth = 1.8f * d; tp.color = alpha(Color.WHITE, inn * 0.9f); c.drawText(w, W / 2, y, tp)
    tp.style = Paint.Style.FILL
    val f = (a / wordDur(l, k).coerceIn(260f, 1100f)).coerceIn(0f, 1f)
    wave(y + tp.textSize * 0.22f - tp.textSize * 1.12f * f, 4 * d * (1 - f * 0.6f), 26 * d, clock * 5)
    c.save(); c.clipPath(path); tp.color = alpha(if (l.keys[k]) keyColor(l) else Color.WHITE, inn); c.drawText(w, W / 2, y, tp); c.restore()
}

/** Piezas: las letras llegan volando, se montan y salen despedidas. */
private fun LyricStage.shards(c: Canvas, l: StageLine, before: String?) {
    val k = l.wordAt(pos); val a = age(l, k)
    val old = if (k > 0) l.words[k - 1] else before
    if (old != null && a < 380) letters(c, old, black, 0.38f) { q, _ ->
        val f = (a / 380f).coerceIn(0f, 1f); val g = f * f; val an = r(q, 41) * 6.28f
        c.translate(cos(an) * W * 0.4f * g, sin(an) * H * 0.6f * g); c.rotate((r(q, 42) - 0.5f) * 240 * g); c.scale(1 - 0.5f * g, 1 - 0.5f * g)
        tp.color = alpha(Color.WHITE, 0.8f * (1 - f))
    }
    letters(c, l.words[k], black, 0.38f) { q, _ ->
        val f = ((a - q * 14) / 340f).coerceIn(0f, 1f); val g = 1 - back(f); val an = r(q + k * 7, 43) * 6.28f
        c.translate(cos(an) * W * 0.35f * g, sin(an) * H * 0.55f * g); c.rotate((r(q + k * 7, 44) - 0.5f) * 200 * g)
        tp.color = alpha(if (l.keys[k]) keyColor(l) else Color.WHITE, (f * 2).coerceIn(0f, 1f))
    }
}

/** Foco: la frase está a oscuras y la luz va de palabra en palabra. */
private fun LyricStage.spot(c: Canvas, l: StageLine, i: Int) {
    val p = wrapped(i, l.words, medium, H * 0.25f, W * 0.84f, H * 0.78f, left = false)
    tp.typeface = medium; tp.textAlign = Paint.Align.LEFT
    val k = l.wordAt(pos); val f = ease((age(l, k) / 320f).coerceIn(0f, 1f)); val out = leave(l)
    tp.textSize = p.size[0]
    fun cx(q: Int) = p.x[q] + tp.measureText(l.words[q]) / 2
    val from = max(0, k - 1)
    val x = cx(from) + (cx(k) - cx(from)) * f; val y = p.y[from] + (p.y[k] - p.y[from]) * f - p.size[0] * 0.33f
    val ww = tp.measureText(l.words[from]) * (1 - f) + tp.measureText(l.words[k]) * f
    val sway = W * 0.06f * sin(clock * 0.5f); val rx = ww * 0.62f + 16 * d
    path.reset(); path.moveTo(W / 2 + sway - 5 * d, -4 * d); path.lineTo(W / 2 + sway + 5 * d, -4 * d); path.lineTo(x + rx, y); path.lineTo(x - rx, y); path.close()
    path.addOval(x - rx, y - rx * 0.52f, x + rx, y + rx * 0.52f, android.graphics.Path.Direction.CW)      // un solo trazo: sin costura
    c.save(); c.translate(x, y); c.scale(1f, 0.52f)
    blob(c, glowA, 0f, 0f, rx * 1.5f); c.restore()
    fill.color = alpha(hi, 0.16f * out); c.drawPath(path, fill)
    for (q in l.words.indices) {
        tp.textSize = p.size[q]
        val lit = when { q == k -> f; q == k - 1 -> 1 - f; else -> 0f }
        tp.color = alpha(if (l.keys[q]) keyColor(l) else Color.WHITE, ((if (q < k) 0.48f else 0.20f) + (1 - (if (q < k) 0.48f else 0.20f)) * lit) * out)
        c.drawText(l.words[q], p.x[q], p.y[q], tp)
    }
}

/** Cintas: bandas cruzadas que corren con la palabra repetida, y la del centro en grande. */
private fun LyricStage.tapes(c: Canvas, l: StageLine, before: String?) {
    val k = l.wordAt(pos); val a = age(l, k); val f = ease((a / 380f).coerceIn(0f, 1f))
    val w = l.words[k].uppercase(); val ink = mix(strong, Color.BLACK, 0.6f)
    tp.typeface = narrow
    fun tape(y: Float, h: Float, deg: Float, paper: Int, text: Int, speed: Float) {
        c.save(); c.rotate(deg, W / 2, y)
        fill.color = paper; c.drawRect(-W * 0.2f, y - h / 2, W * 1.2f, y + h / 2, fill)
        tp.textAlign = Paint.Align.LEFT; tp.textSize = h * 0.62f; tp.color = text
        val adv = tp.measureText(w) + h * 1.1f
        var x = -W * 0.2f - adv + (clock * speed * d).mod(adv)
        while (x < W * 1.2f) { c.drawText(w, x, y + h * 0.22f, tp); c.drawCircle(x + adv - h * 0.55f, y, h * 0.09f, tp); x += adv }
        c.restore()
    }
    tape(H * 0.16f, H * 0.16f, 7f, alpha(hi, 0.9f), ink, 26f)
    tape(H * 0.86f, H * 0.16f, 5f, strong, Color.WHITE, -32f)
    tape(H * 0.28f, H * 0.11f, -9f, alpha(deep, 0.9f), alpha(hi, 0.8f), -18f)
    c.save(); c.rotate(-4f + 0.8f * sin(clock * 0.7f), W / 2, H / 2)
    fill.color = alpha(Color.BLACK, 0.22f); c.drawRect(-W * 0.2f, H * 0.30f, W * 1.2f, H * 0.74f, fill)
    fill.color = pale; c.drawRect(-W * 0.2f, H * 0.28f, W * 1.2f, H * 0.72f, fill)
    tp.textAlign = Paint.Align.CENTER
    val old = (if (k > 0) l.words[k - 1] else before)?.uppercase()
    if (old != null && f < 1f) { tp.textSize = fit(old, narrow, H * 0.42f, W * 0.84f); tp.color = ink; c.drawText(old, W / 2 - W * 1.05f * f, H / 2 + tp.textSize * 0.355f, tp) }
    tp.textSize = fit(w, narrow, H * 0.42f, W * 0.84f); tp.color = if (l.keys[k]) strong else ink
    c.drawText(w, W / 2 + W * 1.05f * (1 - f), H / 2 + tp.textSize * 0.355f, tp)
    c.restore()
}
