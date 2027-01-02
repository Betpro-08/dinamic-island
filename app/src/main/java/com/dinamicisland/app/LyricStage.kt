package com.dinamicisland.app

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Letra animada: la frase entra palabra a palabra sobre un fondo vivo con los colores de la portada.
 * Todo depende del momento de la canción, así que al pausar se queda quieta y al saltar no se descoloca.
 * No tiene reloj propio: la isla llama a [step] en cada fotograma, solo mientras está abierta y suena.
 */
class LyricStage(ctx: Context) : View(ctx) {
    internal val d = ctx.resources.displayMetrics.density
    internal val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    internal val tp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val serif = Typeface.create("serif", Typeface.BOLD)
    private val black = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val narrow = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private var segs: List<Segment> = emptyList()
    private var lines: List<LrcLine>? = null
    /** Reparto de escenas; cambia cada vez que suena una canción. */
    var seed = System.nanoTime()

    internal var pos = 0L
    private var lastAt = 0L
    /** Tiempo del fondo: avanza seguido aunque la posición de la canción se corrija unas décimas. */
    internal var clock = 0f

    internal var deep = 0xFF0B1020.toInt()
    internal var mid = 0xFF20305A.toInt()
    internal var strong = 0xFF3A4FA0.toInt()
    internal var hi = 0xFFB9C6FF.toInt()
    internal var pale = 0xFFE9ECFA.toInt()
    internal var glowA: RadialGradient? = null
    internal var glowB: RadialGradient? = null
    private var baseShader: LinearGradient? = null
    private var skyShader: LinearGradient? = null
    private var inkShader: LinearGradient? = null
    private var art: Bitmap? = null
    private var artShader: BitmapShader? = null
    private var dots: Bitmap? = null
    private val clip = Path()
    internal val path = Path()
    private val m = Matrix()

    // ------------------------------------------------------------ datos

    fun setSong(l: List<LrcLine>?, durMs: Long, newSong: Boolean) {
        if (l === lines && !newSong) return
        if (newSong) seed = System.nanoTime()
        lines = l
        segs = if (l == null) emptyList() else StagePlan.build(l, durMs, seed)
        glowLayouts.clear(); bokehLayouts.clear(); moreLayouts.clear()
        invalidate()
    }

    /** Probador de la app: las frases de [l] siempre con la misma forma. */
    fun setDemo(l: List<LrcLine>, durMs: Long, scene: Scene) {
        lines = l; pos = 0
        segs = StagePlan.build(l, durMs, seed, scene)
        glowLayouts.clear(); bokehLayouts.clear(); moreLayouts.clear()
        invalidate()
    }

    fun setArt(b: Bitmap?) {
        if (b === art) return
        art = b
        artShader = b?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        invalidate()
    }

    fun setColors(c: ArtColors.Scheme) {
        strong = darkFor(vivid(c.accent), 0.16f)
        mid = darkFor(mix(vivid(c.accent2), strong, 0.35f), 0.10f)
        deep = mix(mix(c.bg2, strong, 0.18f), Color.BLACK, 0.35f)
        hi = mix(c.accent, Color.WHITE, 0.55f)
        pale = mix(c.accent, Color.WHITE, 0.88f)
        shaders()
        invalidate()
    }

    fun step(posMs: Long) {
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastAt).coerceIn(0, 50)
        lastAt = now
        clock += dt / 1000f
        // las correcciones pequeñas de Spotify se reparten para que nada dé tirones
        val guess = pos + dt
        pos = if (abs(posMs - guess) < 400) guess + (posMs - guess) / 8 else posMs
        invalidate()
    }

    /** Lo que se ve ahora (para las pruebas). */
    fun current(): Segment? = segs.getOrNull(indexAt(pos))

    private fun indexAt(t: Long): Int {
        var lo = 0; var hi = segs.size - 1; var a = -1
        while (lo <= hi) { val k = (lo + hi) ushr 1; if (segs[k].start <= t) { a = k; lo = k + 1 } else hi = k - 1 }
        return max(a, if (segs.isEmpty()) -1 else 0)
    }

    // ------------------------------------------------------------ dibujo

    internal val W get() = width.toFloat()
    internal val H get() = height.toFloat()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w == 0 || h == 0) return
        clip.reset(); clip.addRoundRect(0f, 0f, W, H, 22 * d, 22 * d, Path.Direction.CW)
        glowLayouts.clear(); bokehLayouts.clear(); moreLayouts.clear()
        shaders()
    }

    private fun shaders() {
        if (width == 0 || height == 0) return
        glowA = RadialGradient(0f, 0f, 1f, intArrayOf(alpha(strong, 0.95f), alpha(strong, 0.35f), alpha(strong, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        glowB = RadialGradient(0f, 0f, 1f, intArrayOf(alpha(mix(strong, mid, 0.6f), 0.9f), alpha(mid, 0.3f), alpha(mid, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        baseShader = LinearGradient(0f, 0f, W, H, mix(deep, mid, 0.35f), deep, Shader.TileMode.CLAMP)
        skyShader = LinearGradient(0f, 0f, 0f, H * HORIZON, deep, mix(deep, strong, 0.55f), Shader.TileMode.CLAMP)
        inkShader = LinearGradient(0f, -60f, 0f, 20f, mix(strong, Color.BLACK, 0.72f), mix(strong, Color.BLACK, 0.1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        c.save()
        c.clipPath(clip)
        val i = indexAt(pos)
        val s = segs.getOrNull(i)
        if (s == null) background(c, Scene.VINYL) else {
            val f = ((pos - s.start) / FADE).coerceIn(0f, 1f)
            val old = segs.getOrNull(i - 1)
            if (f < 1f && old != null && old.scene != s.scene) {
                scene(c, old, i - 1)
                c.saveLayerAlpha(0f, 0f, W, H, (ease(f) * 255).toInt())
                scene(c, s, i)
                c.restore()
            } else scene(c, s, i)
        }
        c.restore()
    }

    private fun scene(c: Canvas, s: Segment, i: Int) {
        background(c, s.scene)
        val l = s.line
        if (l == null) { vinyl(c, s); return }
        effect(c, i)
        // la última palabra de la frase anterior se despide si el fondo es el mismo
        val before = segs.getOrNull(i - 1)?.takeIf { it.scene == s.scene }?.line?.words?.last()
        when (s.scene) {
            Scene.GLOW -> glowText(c, l, i)
            Scene.SPLIT -> splitText(c, l, before)
            Scene.DOTS -> dotsText(c, l, before)
            Scene.HORIZON -> horizonText(c, l, before)
            Scene.BOKEH -> bokehText(c, l, i)
            else -> moreText(c, s.scene, l, i, before)
        }
    }

    private fun background(c: Canvas, s: Scene) {
        fill.shader = null
        when (s) {
            Scene.VINYL -> { base(c); blob(c, glowA, W * (0.3f + 0.1f * sin(clock * 0.5f)), H * 0.2f, W * 0.55f); blob(c, glowB, W * 0.85f, H * (0.8f + 0.1f * cos(clock * 0.4f)), W * 0.5f) }
            Scene.GLOW -> {
                c.drawColor(deep)
                blob(c, glowA, W * (0.22f + 0.16f * sin(clock * 0.45f)), H * (0.35f + 0.25f * cos(clock * 0.37f)), W * 0.5f)
                blob(c, glowB, W * (0.75f + 0.14f * cos(clock * 0.41f)), H * (0.65f + 0.25f * sin(clock * 0.52f)), W * 0.55f)
                blob(c, glowA, W * (0.55f + 0.2f * sin(clock * 0.3f + 2)), H * (1.0f + 0.15f * sin(clock * 0.6f)), W * 0.4f)
            }
            Scene.SPLIT -> {
                c.drawColor(deep)
                dotField(c, alpha(hi, 0.22f))
                c.save()
                c.rotate(clock * 14f, W / 2, H / 2)
                fill.color = strong
                c.drawRect(-W, H / 2, W * 2, H / 2 + W * 1.5f, fill)
                c.restore()
            }
            Scene.DOTS -> { c.drawColor(pale); dotField(c, alpha(strong, 0.26f)) }
            Scene.HORIZON -> horizon(c)
            Scene.BOKEH -> {
                base(c)
                for (k in 0 until 16) {
                    val r = (8 + 34 * r(k, 1)) * d
                    val x = (r(k, 2) * W + 14 * d * sin(clock * 0.4f + k))
                    val y = H + r - ((r(k, 3) * (H + 2 * r) + clock * (5 + 9 * r(k, 4)) * d) % (H + 2 * r))
                    fill.color = alpha(if (k % 3 == 0) hi else strong, 0.10f + 0.16f * r(k, 5))
                    c.drawCircle(x, y, r, fill)
                }
            }
            else -> moreBackground(c, s)
        }
    }

    internal fun base(c: Canvas) { fill.color = Color.WHITE; fill.shader = baseShader; c.drawRect(0f, 0f, W, H, fill); fill.shader = null }

    internal fun blob(c: Canvas, g: Shader?, x: Float, y: Float, rad: Float) {
        if (g == null) return
        c.save(); c.translate(x, y); c.scale(rad, rad)
        fill.color = Color.WHITE; fill.shader = g
        c.drawCircle(0f, 0f, 1f, fill)
        fill.shader = null
        c.restore()
    }

    /** Trama de puntos de tamaño variable. Se pinta una vez como máscara y luego solo se desplaza y se tiñe. */
    private fun dotField(c: Canvas, color: Int) {
        val bw = (W * 1.25f).toInt(); val bh = (H * 1.25f).toInt()
        val b = dots?.takeIf { it.width == bw && it.height == bh } ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8).also { b ->
            val cv = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val st = 7 * d
            var row = 0
            var y = 0f
            while (y < bh) {
                var x = if (row % 2 == 0) 0f else st / 2
                while (x < bw) {
                    val v = 0.5f + 0.5f * sin(x / (62 * d) + 1.7f * sin(y / (48 * d))) * cos(y / (40 * d) - x / (110 * d))
                    val rr = st * 0.46f * v * v
                    if (rr > 0.5f) cv.drawCircle(x, y, rr, p)
                    x += st
                }
                y += st * 0.866f; row++
            }
            dots = b
        }
        fill.color = color
        c.drawBitmap(b, -W * 0.125f * (1 + 0.8f * sin(clock * 0.23f)), -H * 0.125f * (1 + 0.8f * cos(clock * 0.31f)), fill)
    }

    private fun horizon(c: Canvas) {
        val y0 = H * HORIZON
        fill.color = Color.WHITE; fill.shader = skyShader
        c.drawRect(0f, 0f, W, y0, fill); fill.shader = null
        for (k in 0 until 34) {
            fill.color = alpha(Color.WHITE, 0.25f + 0.5f * abs(sin(clock * (0.5f + r(k, 6)) + k)))
            c.drawCircle(r(k, 7) * W, r(k, 8) * y0, (0.5f + 0.7f * r(k, 9)) * d, fill)
        }
        // la portada hace de sol
        c.save(); c.clipRect(0f, 0f, W, y0)
        blob(c, glowA, W / 2, y0, H * 0.85f)
        cover(c, W / 2, y0 - H * 0.06f, H * 0.42f, 0f, 0.72f)
        c.restore()
        fill.color = mix(deep, Color.BLACK, 0.35f)
        c.drawRect(0f, y0, W, H, fill)
        stroke.strokeWidth = 1 * d
        stroke.color = alpha(hi, 0.34f)
        for (k in -9..9) c.drawLine(W / 2 + k * W * 0.055f, y0, W / 2 + k * W * 0.30f, H, stroke)
        val go = (clock * 0.55f) % 1f
        for (k in 0 until 8) {
            val z = (k + go) / 8f
            stroke.color = alpha(hi, 0.45f * z + 0.05f)
            val y = y0 + (H - y0) * z * z
            c.drawLine(0f, y, W, y, stroke)
        }
        stroke.color = alpha(hi, 0.8f)
        c.drawLine(0f, y0, W, y0, stroke)
    }

    internal fun cover(c: Canvas, x: Float, y: Float, rad: Float, deg: Float, a: Float) {
        val b = art; val sh = artShader
        if (b == null || sh == null) { fill.color = alpha(strong, a); c.drawCircle(x, y, rad, fill); return }
        val k = 2 * rad / min(b.width, b.height)
        m.setScale(k, k); m.postTranslate(x - b.width * k / 2, y - b.height * k / 2); m.postRotate(deg, x, y)
        sh.setLocalMatrix(m)
        fill.color = alpha(Color.WHITE, a); fill.shader = sh; fill.isFilterBitmap = true
        c.drawCircle(x, y, rad, fill)
        fill.shader = null
    }

    /** Sin letra: el disco gira y el aro enseña cuánto falta para la siguiente frase. */
    private fun vinyl(c: Canvas, s: Segment) {
        val x = W / 2; val y = H / 2; val rad = min(W, H) * 0.31f
        val spin = clock * 40f
        fill.color = 0xFF0A0A0C.toInt(); c.drawCircle(x, y, rad * 1.02f, fill)
        cover(c, x, y, rad, spin, 1f)
        stroke.strokeWidth = 1 * d
        for (k in 1..5) { stroke.color = alpha(Color.BLACK, 0.22f); c.drawCircle(x, y, rad * (0.3f + 0.12f * k), stroke) }
        fill.color = 0xFF0A0A0C.toInt(); c.drawCircle(x, y, rad * 0.10f, fill)
        val ring = rad * 1.22f
        stroke.strokeWidth = 2.5f * d
        stroke.color = alpha(hi, 0.22f); c.drawCircle(x, y, ring, stroke)
        val f = ((pos - s.start).toFloat() / (s.end - s.start)).coerceIn(0f, 1f)
        stroke.color = hi
        c.drawArc(x - ring, y - ring, x + ring, y + ring, -90f, 360 * f, false, stroke)
        val a = (-90 + 360 * f) * PI.toFloat() / 180
        val px = x + ring * cos(a); val py = y + ring * sin(a)
        fill.color = alpha(hi, 0.3f); c.drawCircle(px, py, 7 * d, fill)
        fill.color = Color.WHITE; c.drawCircle(px, py, 3.5f * d, fill)
    }

    // ------------------------------------------------------------ palabras

    internal fun fit(word: String, face: Typeface, maxSize: Float, maxW: Float): Float {
        tp.typeface = face; tp.textSize = 100f; tp.textScaleX = 1f
        return min(maxSize, 100f * maxW / tp.measureText(word).coerceAtLeast(1f))
    }

    internal class Placed(val x: FloatArray, val y: FloatArray, val size: FloatArray)
    private val glowLayouts = HashMap<Int, Placed>()
    private val bokehLayouts = HashMap<Int, Placed>()
    internal val moreLayouts = HashMap<Int, Placed>()

    /** Luces: las palabras se van colocando y la vista las sigue; las anteriores quedan atrás. */
    private fun glowText(c: Canvas, l: StageLine, i: Int) {
        val p = glowLayouts.getOrPut(i) {
            val n = l.words.size
            val x = FloatArray(n); val y = FloatArray(n); val z = FloatArray(n)
            for (k in 0 until n) {
                z[k] = fit(l.words[k], serif, H * (if (l.keys[k]) 0.40f else 0.31f), W * 0.80f)
                if (k == 0) continue
                val a = half(l.words[k - 1], z[k - 1]); val b = half(l.words[k], z[k])
                // dos a la derecha y una hacia abajo
                if (k % 3 == 2) { x[k] = x[k - 1] - a * 0.3f; y[k] = y[k - 1] + max(z[k - 1], z[k]) * 0.95f }
                else { x[k] = x[k - 1] + a + b + 9 * d; y[k] = y[k - 1] + (r(k, i) - 0.5f) * 16 * d }
            }
            Placed(x, y, z)
        }
        val k = l.wordAt(pos)
        val t = ease(((pos - l.starts[k]) / 380f).coerceIn(0f, 1f))
        val from = max(0, k - 1)
        val cx = p.x[from] + (p.x[k] - p.x[from]) * t; val cy = p.y[from] + (p.y[k] - p.y[from]) * t
        val hold = ((pos - l.starts[k]) / 5000f).coerceIn(0f, 1f)
        tp.typeface = serif; tp.textScaleX = 1f; tp.textAlign = Paint.Align.CENTER; tp.shader = null
        c.save()
        c.translate(W / 2, H / 2)
        c.scale(1f + 0.07f * hold, 1f + 0.07f * hold)
        c.rotate(1.6f * sin(clock * 0.5f))
        c.translate(-cx, -cy)
        for (q in max(0, k - 5)..k) {
            tp.textSize = p.size[q]
            val a = if (q == k) t else 0.42f * (1f - (k - q - 1 + t) * 0.16f)
            tp.color = alpha(if (l.keys[q]) keyColor(l) else Color.WHITE, a.coerceIn(0f, 1f))
            c.drawText(l.words[q], p.x[q], p.y[q] + p.size[q] * 0.33f + (if (q == k) (1 - t) * 14 * d else 0f), tp)
        }
        c.restore()
    }

    /** La palabra clave va del color de la portada; el fuego y el sol, en cálido. */
    internal fun keyColor(l: StageLine) = if (l.theme == LyricTheme.FLAG) Color.WHITE else if (l.theme == LyricTheme.FIRE || l.theme == LyricTheme.SUN) 0xFFFFC26B.toInt() else hi

    private fun half(w: String, size: Float): Float { tp.typeface = serif; tp.textScaleX = 1f; tp.textSize = size; return tp.measureText(w) / 2 }

    /** Diagonal: las letras saltan a su sitio y las de la palabra anterior caen. */
    private fun splitText(c: Canvas, l: StageLine, before: String?) {
        val k = l.wordAt(pos); val age = (pos - l.starts[k]).toFloat()
        val old = if (k > 0) l.words[k - 1] else before
        if (old != null && age < 420) letters(c, old, serif, 0.36f) { q, _ ->
            val f = (age / 420f + q * 0.03f).coerceIn(0f, 1f)
            c.translate((r(q, 11) - 0.5f) * 30 * d * f, f * f * H * 0.75f); c.rotate((r(q, 12) - 0.5f) * 90 * f)
            tp.color = alpha(Color.WHITE, (1 - f) * 0.7f)
        }
        letters(c, l.words[k], serif, 0.40f) { q, _ ->
            val f = back(((age - q * 22) / 300f).coerceIn(0f, 1f))
            c.translate(0f, (f - 1) * 26 * d + 3 * d * sin(clock * 1.6f + q)); c.rotate((1 - f) * -14)
            tp.color = alpha(Color.WHITE, ((age - q * 22) / 160f).coerceIn(0f, 1f))
        }
    }

    /** Puntos: letras muy altas que se estiran por separado. */
    private fun dotsText(c: Canvas, l: StageLine, before: String?) {
        val k = l.wordAt(pos); val age = (pos - l.starts[k]).toFloat()
        val old = if (k > 0) l.words[k - 1] else before
        tp.shader = inkShader
        if (old != null && age < 220) letters(c, old.uppercase(), narrow, 0.34f) { _, _ ->
            c.scale(1f, 1.9f * (1 - ease(age / 220f)) + 0.05f); tp.alpha = ((1 - age / 220f) * 150).toInt()
        }
        letters(c, l.words[k].uppercase(), narrow, 0.34f) { q, _ ->
            val f = back(((age - q * 18) / 320f).coerceIn(0f, 1f))
            c.scale(1f, (0.15f + 1.75f * f) * (1f + 0.13f * sin(clock * 1.9f + q * 0.9f)))
            tp.alpha = ((age - q * 18) / 120f * 255).toInt().coerceIn(0, 255)
        }
        tp.shader = null
    }

    /** Dibuja letra a letra, centrado; [each] coloca cada una (el origen es el centro de la letra). */
    internal inline fun letters(c: Canvas, w: String, face: Typeface, h: Float, each: (Int, Float) -> Unit) {
        tp.textSize = fit(w, face, H * h, W * 0.86f)
        tp.textAlign = Paint.Align.CENTER
        val size = tp.textSize
        var x = (W - tp.measureText(w)) / 2
        for (q in w.indices) {
            val g = w.substring(q, q + 1)
            val adv = tp.measureText(g)
            c.save()
            c.translate(x + adv / 2, H / 2)
            each(q, adv)
            if (tp.shader != null) { val s = size / 80f; c.scale(s, s); tp.textSize = 80f; c.drawText(g, 0f, 80 * 0.355f, tp); tp.textSize = size }
            else c.drawText(g, 0f, size * 0.33f, tp)
            c.restore()
            x += adv
        }
    }

    /** Horizonte: palabra en relieve que se mece. */
    private fun horizonText(c: Canvas, l: StageLine, before: String?) {
        val k = l.wordAt(pos); val age = (pos - l.starts[k]).toFloat()
        val old = if (k > 0) l.words[k - 1] else before
        if (old != null && age < 260) relief(c, old, 1f + age / 260f * 0.5f, 1 - age / 260f)
        relief(c, l.words[k], 0.55f + 0.45f * back((age / 320f).coerceIn(0f, 1f)), (age / 150f).coerceIn(0f, 1f))
    }

    private fun relief(c: Canvas, word: String, zoom: Float, a: Float) {
        val w = word.uppercase()
        tp.shader = null; tp.textAlign = Paint.Align.CENTER
        tp.textSize = fit(w, black, H * 0.33f, W * 0.82f)
        val sway = sin(clock * 0.9f)
        c.save()
        c.translate(W / 2, H * 0.52f); c.scale(zoom, zoom); c.skew(0f, 0.05f * sway)
        val y = tp.textSize * 0.35f
        for (q in 7 downTo 1) { tp.color = alpha(mix(strong, Color.BLACK, 0.10f + 0.05f * q), a); c.drawText(w, sway * q * 0.8f * d, y + q * 0.7f * d, tp) }
        tp.color = alpha(Color.WHITE, a); c.drawText(w, 0f, y, tp)
        c.restore()
    }

    /** Burbujas: la frase entera se va formando. También sirve cuando se canta muy deprisa. */
    private fun bokehText(c: Canvas, l: StageLine, i: Int) {
        tp.shader = null; tp.textScaleX = 1f
        val up = l.words.map { it.uppercase() }
        val p = bokehLayouts.getOrPut(i) {
            tp.typeface = black
            val n = up.size
            val x = FloatArray(n); val y = FloatArray(n); val z = FloatArray(n)
            var size = H * 0.25f
            while (true) {
                tp.textSize = size
                val gap = size * 0.24f; val maxW = W * 0.88f
                val rows = ArrayList<MutableList<Int>>(); var rw = 0f; var wide = 0f
                for (k in 0 until n) {
                    val ww = tp.measureText(up[k]); wide = max(wide, ww)
                    if (rows.isEmpty() || rw + gap + ww > maxW) { rows.add(mutableListOf(k)); rw = ww } else { rows.last().add(k); rw += gap + ww }
                }
                if ((rows.size * size * 1.08f <= H * 0.84f && wide <= maxW) || size < 9 * d) {
                    var yy = H / 2 - (rows.size - 1) * size * 1.08f / 2 + size * 0.35f
                    for (row in rows) {
                        var xx = (W - row.sumOf { tp.measureText(up[it]).toDouble() }.toFloat() - gap * (row.size - 1)) / 2
                        for (k in row) { x[k] = xx; y[k] = yy; z[k] = size; xx += tp.measureText(up[k]) + gap }
                        yy += size * 1.08f
                    }
                    break
                }
                size *= 0.94f
            }
            Placed(x, y, z)
        }
        tp.typeface = black; tp.textAlign = Paint.Align.LEFT
        val out = ((pos - l.end + 200) / 200f).coerceIn(0f, 1f)
        for (k in 0..l.wordAt(pos)) {
            val f = ((pos - l.starts[k]) / 300f).coerceIn(0f, 1f)
            tp.textSize = p.size[k]
            tp.color = alpha(if (l.keys[k]) keyColor(l) else Color.WHITE, f * (1 - out))
            c.drawText(up[k], p.x[k], p.y[k] - (1 - back(f)) * 18 * d + 1.2f * d * sin(clock * 1.3f + k), tp)
        }
    }

    // ------------------------------------------------------------ dibujos según de qué habla la frase

    private fun effect(c: Canvas, i: Int) {
        val s = segs[i]; val l = s.line ?: return; val th = l.theme ?: return
        val same = { k: Int -> segs.getOrNull(k)?.line?.theme == th }
        val a = (if (same(i - 1)) 1f else ((pos - l.themeAt) / 450f).coerceIn(0f, 1f)) *
            (if (same(i + 1)) 1f else ((s.end - pos) / 450f).coerceIn(0f, 1f))
        if (a <= 0f) return
        val ink = if (s.scene == Scene.DOTS) strong else hi
        val red = if (s.scene == Scene.DOTS) 0xFFD81F3A.toInt() else 0xFFFF3348.toInt()
        val t = clock
        when (th) {
            LyricTheme.LOVE -> for (k in 0 until 13) {
                val y = 1.1f - (r(k, 21) + t * (0.09f + 0.10f * r(k, 22))) % 1.2f
                unit(c, heart, (r(k, 23) + 0.03f * sin(t * 1.4f + k)) * W, y * H, (7 + 11 * r(k, 24)) * d, 14 * sin(t + k), red, a * (0.65f + 0.35f * r(k, 25)))
            }
            LyricTheme.TEARS -> for (k in 0 until 14) {
                val y = (r(k, 21) + t * (0.16f + 0.16f * r(k, 22))) % 1.2f - 0.1f
                unit(c, drop, r(k, 23) * W, y * H, (5 + 6 * r(k, 24)) * d, 0f, ink, a * (0.45f + 0.4f * r(k, 25)))
            }
            LyricTheme.RAIN -> {
                stroke.strokeWidth = 1.6f * d
                for (k in 0 until 46) {
                    val y = ((r(k, 21) + t * (0.9f + 0.7f * r(k, 22))) % 1.2f - 0.1f) * H
                    val x = r(k, 23) * W * 1.15f - y * 0.12f; val len = (9 + 13 * r(k, 24)) * d
                    stroke.color = alpha(ink, a * (0.25f + 0.45f * r(k, 25)))
                    c.drawLine(x, y, x - len * 0.12f, y + len, stroke)
                }
            }
            LyricTheme.NIGHT -> {
                for (k in 0 until 22) unit(c, star, r(k, 23) * W, r(k, 21) * H, (2.5f + 5 * r(k, 24)) * d, 0f, ink, a * (0.25f + 0.65f * abs(sin(t * (0.7f + r(k, 22)) + k))))
                unit(c, moon, W * 0.13f, H * 0.2f, 15 * d, -18f, ink, a * 0.95f)
            }
            LyricTheme.FIRE -> {
                for (k in 0 until 9) unit(c, flame, (k + 0.5f) / 9 * W, H + 3 * d, (26 + 11 * sin(t * (3.2f + r(k, 22)) + k * 2)) * d, 5 * sin(t * 2.4f + k), if (k % 2 == 0) 0xFFFF6A2B.toInt() else 0xFFFFA23A.toInt(), a * 0.75f)
                for (k in 0 until 20) {
                    val y = 1.05f - (r(k, 21) + t * (0.22f + 0.25f * r(k, 22))) % 1.1f
                    fill.color = alpha(0xFFFFB04A.toInt(), a * y.coerceIn(0f, 1f) * 0.9f)
                    c.drawCircle((r(k, 23) + 0.03f * sin(t * 2 + k)) * W, y * H, (1.2f + 1.8f * r(k, 24)) * d, fill)
                }
            }
            LyricTheme.SUN -> {
                val warm = 0xFFFFB73D.toInt(); val x = W * 0.88f; val y = H * 0.14f
                c.save(); c.translate(x, y); c.rotate(t * 9)
                for (k in 0 until 12) {
                    c.rotate(30f)
                    path.reset(); path.moveTo(-4 * d, 24 * d); path.lineTo(4 * d, 24 * d); path.lineTo(15 * d, H * 1.1f); path.lineTo(-15 * d, H * 1.1f); path.close()
                    fill.color = alpha(warm, a * 0.15f); c.drawPath(path, fill)
                }
                c.restore()
                fill.color = alpha(warm, a * 0.3f); c.drawCircle(x, y, (23 + 2 * sin(t * 2)) * d, fill)
                fill.color = alpha(warm, a); c.drawCircle(x, y, 16 * d, fill)
            }
            LyricTheme.SEA -> for (k in 0 until 3) {
                path.reset(); path.moveTo(0f, H)
                val y0 = H * (0.76f + 0.075f * k) + (1 - a) * H * 0.3f
                var x = 0f
                while (x <= W + 6 * d) { path.lineTo(x, y0 + 5.5f * d * sin(x / (30 * d) + t * (1.5f - 0.35f * k) + k * 2)); x += 6 * d }
                path.lineTo(W, H); path.close()
                fill.color = alpha(mix(strong, hi, 0.25f + 0.2f * k), a * 0.5f); c.drawPath(path, fill)
            }
            LyricTheme.SNOW -> for (k in 0 until 32) {
                val y = (r(k, 21) + t * (0.08f + 0.10f * r(k, 22))) % 1.1f - 0.05f
                fill.color = alpha(if (s.scene == Scene.DOTS) strong else Color.WHITE, a * (0.35f + 0.5f * r(k, 25)))
                c.drawCircle((r(k, 23) + 0.03f * sin(t + k)) * W, y * H, (1.3f + 2.4f * r(k, 24)) * d, fill)
            }
            LyricTheme.MUSIC -> for (k in 0 until 11) {
                val y = 1.1f - (r(k, 21) + t * (0.10f + 0.10f * r(k, 22))) % 1.2f
                unit(c, note, (r(k, 23) + 0.03f * sin(t * 2 + k)) * W, y * H, (7 + 7 * r(k, 24)) * d, 16 * sin(t * 1.8f + k), ink, a * (0.45f + 0.45f * r(k, 25)))
            }
            LyricTheme.BROKEN -> for (k in 0 until 8) {
                val u = (r(k, 21) + t * (0.10f + 0.06f * r(k, 22))) % 1f
                val split = ease(((u - 0.35f) / 0.4f).coerceIn(0f, 1f))        // entero, se parte y cae
                val x = ((k + 0.2f + 0.6f * r(k, 23)) / 8) * W; val y = (0.08f + 0.62f * r(k, 24)) * H + split * split * 26 * d
                val z = (9 + 9 * r(k, 25)) * d; val al = a * (u / 0.12f).coerceIn(0f, 1f) * ((1 - u) / 0.22f).coerceIn(0f, 1f) * 0.85f
                unit(c, heartL, x - split * z * 0.55f, y, z, -20 * split, red, al)
                unit(c, heartR, x + split * z * 0.55f, y, z, 20 * split, red, al)
            }
            LyricTheme.FLOWERS -> {
                val pink = if (s.scene == Scene.DOTS) 0xFFD6457A.toInt() else 0xFFFF9DBF.toInt()
                for (k in 0 until 20) {
                    val y = (r(k, 21) + t * (0.09f + 0.09f * r(k, 22))) % 1.2f - 0.1f
                    c.save(); c.translate((r(k, 23) + 0.05f * sin(t * 1.1f + k)) * W, y * H); c.rotate(40 * sin(t * 1.3f + k) + 360 * r(k, 26))
                    c.scale(0.45f + 0.55f * abs(cos(t * 1.7f + k)), 1f)                // da la vuelta al caer
                    unit(c, petal, 0f, 0f, (5 + 5 * r(k, 24)) * d, 0f, pink, a * (0.5f + 0.45f * r(k, 25)))
                    c.restore()
                }
                for (k in 0 until 3) {
                    val z = (15 + 5 * k) * d * back(a); val x = W * floatArrayOf(0.09f, 0.21f, 0.74f)[k]; val y = H * floatArrayOf(0.84f, 0.95f, 0.93f)[k]
                    for (q in 0 until 5) { c.save(); c.translate(x, y); c.rotate(q * 72f + 7 * sin(t + k)); unit(c, petal, 0f, -z * 0.55f, z * 0.6f, 0f, pink, a * 0.95f); c.restore() }
                    fill.color = alpha(0xFFFFD36B.toInt(), a); c.drawCircle(x, y, z * 0.3f, fill)
                }
            }
            LyricTheme.WIND -> {
                stroke.strokeWidth = 1.8f * d
                for (k in 0 until 6) {
                    val u = (r(k, 21) + t * (0.22f + 0.16f * r(k, 22))) % 1f; val y = (k + 0.5f) / 6 * H
                    val x = (u * 1.6f - 0.5f) * W
                    path.reset(); path.moveTo(x, y); path.cubicTo(x + W * 0.14f, y - 9 * d, x + W * 0.22f, y + 9 * d, x + W * 0.38f, y - 3 * d)
                    stroke.color = alpha(ink, a * 0.42f * sin(PI.toFloat() * u)); c.drawPath(path, stroke)
                }
                for (k in 0 until 15) {
                    val u = (r(k, 26) + t * (0.20f + 0.20f * r(k, 27))) % 1.2f - 0.1f
                    unit(c, leaf, u * W, (r(k, 23) + 0.07f * sin(t * 1.8f + k) + 0.10f * u) * H, (6 + 6 * r(k, 24)) * d, t * (70 + 90 * r(k, 25)) + 360 * r(k, 28), if (k % 3 == 0) 0xFFE8963C.toInt() else ink, a * 0.85f)
                }
            }
            LyricTheme.CITY -> {
                val wall = if (s.scene == Scene.DOTS) strong else mix(deep, Color.BLACK, 0.3f)
                val n = 11; val bw = W / n
                for (k in 0 until n) {
                    val h = H * (0.20f + 0.26f * r(k, 21)) * (if (k in 3..7) 0.62f else 1f)          // más bajos detrás del texto
                    val rise = ease((a * 1.6f - 0.06f * k).coerceIn(0f, 1f)); val y = H - h * rise
                    fill.color = alpha(wall, a); c.drawRect(k * bw + 1 * d, y, (k + 1) * bw - 1 * d, H, fill)
                    fill.color = alpha(ink, a * 0.5f); c.drawRect(k * bw + 1 * d, y, (k + 1) * bw - 1 * d, y + 1 * d, fill)
                    val cell = 8 * d; val m0 = (bw - 3 * cell) / 2
                    var row = 0
                    while (row * cell < h - 9 * d) {
                        for (q in 0 until 3) {
                            val id = k * 97 + row * 7 + q
                            // cada ventana se enciende y se apaga a su ritmo
                            val on = ((sin(t * (0.25f + 0.5f * r(id, 22)) + 6 * r(id, 23)) + 0.35f) * 4).coerceIn(0.10f, 1f)
                            fill.color = alpha(0xFFFFD27A.toInt(), a * on * 0.95f)
                            val x0 = k * bw + m0 + q * cell + 2 * d; val y0 = y + 6 * d + row * cell
                            c.drawRect(x0, y0, x0 + 4 * d, y0 + 4.5f * d, fill)
                        }
                        row++
                    }
                }
            }
            LyricTheme.CLOCK -> {
                val x = W / 2; val y = H / 2; val rad = H * 0.44f * (0.85f + 0.15f * ease(a))
                stroke.strokeWidth = 2.5f * d; stroke.color = alpha(ink, a * 0.5f); c.drawCircle(x, y, rad, stroke)
                for (k in 0 until 12) {
                    c.save(); c.rotate(k * 30f, x, y)
                    stroke.strokeWidth = (if (k % 3 == 0) 3f else 1.6f) * d
                    c.drawLine(x, y - rad * 0.90f, x, y - rad * (if (k % 3 == 0) 0.76f else 0.83f), stroke); c.restore()
                }
                for (k in 0 until 2) {
                    c.save(); c.rotate(if (k == 0) t * 90f else t * 7.5f + 300f, x, y)
                    stroke.strokeWidth = (if (k == 0) 2.6f else 4f) * d; stroke.color = alpha(ink, a * 0.6f)
                    c.drawLine(x, y + rad * 0.1f, x, y - rad * (if (k == 0) 0.72f else 0.48f), stroke); c.restore()
                }
                fill.color = alpha(ink, a * 0.8f); c.drawCircle(x, y, 4 * d, fill)
            }
            LyricTheme.GUN, LyricTheme.CAR, LyricTheme.HORSE, LyricTheme.WATCH, LyricTheme.SMOKE, LyricTheme.FLAG,
            LyricTheme.MONEY, LyricTheme.DISCO, LyricTheme.DRINK, LyricTheme.CHAMPAGNE, LyricTheme.HEAVEN, LyricTheme.PHOTO, LyricTheme.DEVIL, LyricTheme.DIAMOND -> props(c, th, s, a, ink)
            LyricTheme.PARTY -> {
                for (k in 0 until 3) {
                    c.save(); c.translate(W * (0.15f + 0.35f * k), -4 * d); c.rotate(26 * sin(t * (0.9f + 0.2f * k) + k * 2))
                    path.reset(); path.moveTo(-2 * d, 0f); path.lineTo(2 * d, 0f); path.lineTo(H * 0.30f, H * 1.4f); path.lineTo(-H * 0.30f, H * 1.4f); path.close()
                    fill.color = alpha(party[k], a * 0.20f); c.drawPath(path, fill); c.restore()
                }
                for (k in 0 until 42) {
                    val y = (r(k, 21) + t * (0.16f + 0.18f * r(k, 22))) % 1.15f - 0.08f
                    c.save(); c.translate((r(k, 23) + 0.03f * sin(t * 1.6f + k)) * W, y * H); c.rotate(t * (60 + 120 * r(k, 24)) + 360 * r(k, 25)); c.scale(1f, cos(t * (2 + 2 * r(k, 26)) + k))
                    fill.color = alpha(party[k % party.size], a * 0.9f)
                    if (k % 4 == 0) c.drawCircle(0f, 0f, 2.6f * d, fill) else c.drawRect(-3.2f * d, -2 * d, 3.2f * d, 2 * d, fill)
                    c.restore()
                }
            }
        }
    }

    internal fun unit(c: Canvas, p: Path, x: Float, y: Float, size: Float, deg: Float, color: Int, a: Float) {
        c.save(); c.translate(x, y); c.rotate(deg); c.scale(size, size)
        fill.color = alpha(color, a.coerceIn(0f, 1f)); c.drawPath(p, fill)
        c.restore()
    }

    internal companion object {
        const val HORIZON = 0.62f
        const val FADE = 450f

        // dibujos de tamaño 1, centrados en el origen (la llama, apoyada en él)
        val heart = Path().apply { moveTo(0f, 0.9f); cubicTo(-1.5f, -0.1f, -0.9f, -1f, 0f, -0.35f); cubicTo(0.9f, -1f, 1.5f, -0.1f, 0f, 0.9f); close() }
        private fun half(right: Boolean) = Path(heart).apply {
            val s = if (right) 2f else -2f
            op(Path().apply { moveTo(s, -2f); lineTo(0.05f, -2f); lineTo(0.05f, -0.5f); lineTo(-0.22f, -0.12f); lineTo(0.2f, 0.18f); lineTo(-0.08f, 0.5f); lineTo(0f, 2f); lineTo(s, 2f); close() }, Path.Op.INTERSECT)
        }
        val heartL = half(false); val heartR = half(true)
        val petal = Path().apply { moveTo(0f, 1f); cubicTo(-0.95f, 0.35f, -0.75f, -0.9f, -0.12f, -0.95f); quadTo(0f, -0.75f, 0.12f, -0.95f); cubicTo(0.75f, -0.9f, 0.95f, 0.35f, 0f, 1f); close() }
        val leaf = Path().apply { moveTo(0f, -1f); cubicTo(0.75f, -0.5f, 0.65f, 0.4f, 0.05f, 0.75f); lineTo(0.05f, 1.15f); lineTo(-0.05f, 1.15f); lineTo(-0.05f, 0.75f); cubicTo(-0.65f, 0.4f, -0.75f, -0.5f, 0f, -1f); close() }
        val party = intArrayOf(0xFFFF5C8A.toInt(), 0xFFFFC93C.toInt(), 0xFF4FD8C4.toInt(), 0xFF7AA7FF.toInt(), 0xFFB57BFF.toInt())
        val drop = Path().apply { moveTo(0f, -1f); cubicTo(0.35f, -0.3f, 0.7f, 0f, 0.7f, 0.4f); cubicTo(0.7f, 1.2f, -0.7f, 1.2f, -0.7f, 0.4f); cubicTo(-0.7f, 0f, -0.35f, -0.3f, 0f, -1f); close() }
        val star = Path().apply { moveTo(0f, -1f); quadTo(0.12f, -0.12f, 1f, 0f); quadTo(0.12f, 0.12f, 0f, 1f); quadTo(-0.12f, 0.12f, -1f, 0f); quadTo(-0.12f, -0.12f, 0f, -1f); close() }
        val moon = Path().apply { addCircle(0f, 0f, 1f, Path.Direction.CW); op(Path().apply { addCircle(0.5f, -0.25f, 0.85f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }
        val flame = Path().apply { moveTo(0f, -1f); cubicTo(0.25f, -0.6f, 0.55f, -0.45f, 0.5f, 0f); lineTo(-0.5f, 0f); cubicTo(-0.55f, -0.35f, -0.15f, -0.5f, 0f, -1f); close() }
        val note = Path().apply {
            addOval(-0.85f, 0.4f, -0.05f, 1f, Path.Direction.CW); addRect(-0.2f, -1f, -0.05f, 0.7f, Path.Direction.CW)
            moveTo(-0.2f, -1f); cubicTo(0.1f, -0.6f, 0.8f, -0.6f, 0.55f, 0.15f); cubicTo(0.5f, -0.25f, 0.1f, -0.35f, -0.05f, -0.4f); close()
        }

        /** Número fijo entre 0 y 1 para cada partícula: no hace falta guardar nada. */
        fun r(k: Int, salt: Int): Float { val v = sin(k * 12.9898f + salt * 78.233f) * 43758.547f; return v - kotlin.math.floor(v) }
        fun ease(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
        fun back(t: Float): Float { val u = t - 1f; return 1f + 2.4f * u * u * u + 1.4f * u * u }
        fun alpha(c: Int, a: Float) = (c and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
        fun mix(a: Int, b: Int, t: Float) = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
        /** Los acentos de portadas apagadas se avivan un poco; un gris se queda gris. */
        fun vivid(c: Int): Int { val h = FloatArray(3); Color.colorToHSV(c, h); if (h[1] > 0.12f) h[1] = max(h[1], 0.62f); return Color.HSVToColor(h) }
        /** Oscurece hasta que el texto blanco se lea bien encima. */
        fun darkFor(c: Int, lum: Float): Int { var x = c or 0xFF000000.toInt(); while (Color.luminance(x) > lum) x = mix(x, Color.BLACK, 0.08f); return x }
    }
}
