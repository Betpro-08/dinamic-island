package com.dinamicisland.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.text.TextUtils
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

const val ACCENT = 0xFF7C5CFF.toInt()
const val ACCENT2 = 0xFF00D4FF.toInt()

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
fun Context.dpi(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.sp(v: Float): Float = v * resources.displayMetrics.scaledDensity

/**
 * Una línea de texto con efecto karaoke: lo ya cantado en blanco y el resto atenuado, con un borde
 * difuminado que avanza de forma continua. Al cambiar de línea, la anterior sube y se desvanece
 * mientras la nueva entra desde abajo. Si la línea no cabe, se desplaza siguiendo la letra.
 */
class KaraokeView(ctx: Context, textSp: Float, bold: Boolean) : View(ctx) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = ctx.sp(textSp)
        color = Color.WHITE
        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    var center = false
    var baseColor = Color.WHITE
    var dimColor = 0x66FFFFFF
    private var fm = paint.fontMetrics
    private val feather = ctx.dp(18f)

    private var cur = ""
    private var curK = false
    private var progress = 1f
    private var old = ""
    private var oldK = false
    private var oldP = 1f
    private var trans = 1f
    private val transAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 460
        interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
        addUpdateListener { trans = it.animatedValue as Float; invalidate() }
    }

    val text: String get() = cur

    fun textWidth(t: String): Float = paint.measureText(t)

    fun setTextSizePx(px: Float) {
        if (paint.textSize == px) return
        paint.textSize = px; fm = paint.fontMetrics; requestLayout()
    }

    /** Cambia la línea (con transición) y/o el avance dentro de ella. */
    fun set(t: String, p: Float, isKaraoke: Boolean) {
        if (t != cur) {
            old = cur; oldK = curK; oldP = progress
            cur = t; curK = isKaraoke; progress = p
            if (old.isEmpty() || !isAttachedToWindow) { trans = 1f } else { trans = 0f; transAnim.cancel(); transAnim.start() }
        } else {
            curK = isKaraoke
            // evita pequeños saltos hacia atrás por la estimación de posición
            if (p >= progress || p < progress - 0.08f) progress = p
        }
        invalidate()
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); transAnim.cancel(); trans = 1f }

    override fun onMeasure(w: Int, h: Int) {
        val height = (fm.descent - fm.ascent + paddingTop + paddingBottom).toInt() + 2
        setMeasuredDimension(MeasureSpec.getSize(w), height)
    }

    override fun onDraw(c: Canvas) {
        c.save()
        c.clipRect(paddingLeft.toFloat(), 0f, width - paddingRight.toFloat(), height.toFloat())
        val lineH = fm.descent - fm.ascent
        if (trans < 1f) {
            drawLine(c, old, oldK, oldP, -trans * lineH * 0.75f, 1f - trans)
            drawLine(c, cur, curK, progress, (1f - trans) * lineH * 0.75f, trans)
        } else {
            drawLine(c, cur, curK, progress, 0f, 1f)
        }
        c.restore()
    }

    private fun drawLine(c: Canvas, t: String, k: Boolean, p: Float, dy: Float, alpha: Float) {
        if (t.isEmpty() || alpha <= 0.01f) return
        val avail = (width - paddingLeft - paddingRight).toFloat()
        val baseline = paddingTop - fm.ascent + dy
        val a = (alpha * 255).toInt().coerceIn(0, 255)
        if (!k) {
            paint.shader = null
            paint.color = baseColor
            paint.alpha = (Color.alpha(baseColor) * alpha).toInt()
            val s = TextUtils.ellipsize(t, paint, avail, TextUtils.TruncateAt.END).toString()
            val x = if (center) paddingLeft + (avail - paint.measureText(s)) / 2 else paddingLeft.toFloat()
            c.drawText(s, x, baseline, paint)
            return
        }
        val tw = paint.measureText(t).coerceAtLeast(1f)
        val f = (feather / tw).coerceAtMost(0.5f)
        val edge = -f / 2 + p * (1 + f)          // centro del borde difuminado (0..1 del texto)
        var x0 = paddingLeft.toFloat()
        if (tw > avail) x0 -= (tw * edge - avail * 0.6f).coerceIn(0f, tw - avail)
        else if (center) x0 += (avail - tw) / 2
        val s0 = (edge - f / 2).coerceIn(0f, 1f)
        val s1 = (edge + f / 2).coerceIn(s0, 1f)
        paint.color = Color.WHITE
        paint.shader = LinearGradient(
            x0, 0f, x0 + tw, 0f,
            intArrayOf(Color.WHITE, Color.WHITE, dimColor, dimColor),
            floatArrayOf(0f, s0, s1, 1f), Shader.TileMode.CLAMP,
        )
        paint.alpha = a
        c.drawText(t, x0, baseline, paint)
        paint.shader = null
    }
}

/** Portada circular fija. Al cambiar de canción, la nueva portada aparece fundiéndose con la anterior. */
class RoundArtView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oldPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var bmp: Bitmap? = null
    private var fade = 1f
    private val fadeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 650
        interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
        addUpdateListener { fade = it.animatedValue as Float; invalidate() }
    }

    fun setBitmap(b: Bitmap?) {
        if (b === bmp) return
        val hadOld = width > 0 && isAttachedToWindow
        oldPaint.shader = if (hadOld) paint.shader ?: shaderFor(bmp) else null
        bmp = b
        paint.shader = shaderFor(b)
        if (hadOld && oldPaint.shader != null) { fade = 0f; fadeAnim.cancel(); fadeAnim.start() } else fade = 1f
        invalidate()
    }

    private fun shaderFor(b: Bitmap?): Shader? {
        if (width == 0 || height == 0) return null
        if (b == null) {
            return SweepGradient(width / 2f, height / 2f, intArrayOf(ACCENT, ACCENT2, 0xFFFF3D7F.toInt(), ACCENT), null)
        }
        val sh = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = maxOf(width.toFloat() / b.width, height.toFloat() / b.height)
        val m = Matrix()
        m.setScale(scale, scale)
        m.postTranslate((width - b.width * scale) / 2, (height - b.height * scale) / 2)
        sh.setLocalMatrix(m)
        return sh
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); fadeAnim.cancel(); fade = 1f }

    override fun onDraw(c: Canvas) {
        if (paint.shader == null) paint.shader = shaderFor(bmp)
        val r = minOf(width, height) / 2f
        val cx = width / 2f; val cy = height / 2f
        if (fade < 1f && oldPaint.shader != null) {
            oldPaint.alpha = 255
            c.drawCircle(cx, cy, r, oldPaint)
            paint.alpha = (fade * 255).toInt()
        } else paint.alpha = 255
        c.drawCircle(cx, cy, r, paint)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { paint.shader = null; oldPaint.shader = null }
}

/** Pequeña onda de sonido animada. */
class WaveView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var c1 = ACCENT2
    private var c2 = ACCENT
    fun setColors(a: Int, b: Int) { c1 = a; c2 = b; invalidate() }
    private var t = 0f
    private var playing = false
    private val anim = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 1200; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }

    fun setPlaying(p: Boolean) {
        playing = p
        if (p) { if (!anim.isStarted) anim.start() else anim.resume() } else { anim.pause(); invalidate() }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); anim.cancel() }

    override fun onDraw(c: Canvas) {
        val n = 4
        val bw = width / (n * 2f - 1)
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val amp = if (playing) 0.35f + 0.65f * ((sin(t * (1 + i * 0.37f) + i * 1.3f) + 1) / 2) else 0.25f
            val h = height * amp
            val x = i * bw * 2
            c.drawRoundRect(x, (height - h) / 2, x + bw, (height + h) / 2, bw / 2, bw / 2, paint)
        }
    }
}

/** Barra de reproducción deslizable. */
class ProgressView(ctx: Context) : View(ctx) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    var fraction = 0f
        set(v) { if (!dragging) { field = v.coerceIn(0f, 1f); invalidate() } }
    private var dragging = false
    private var c1 = ACCENT
    private var c2 = ACCENT2
    fun setColors(a: Int, b: Int) { c1 = a; c2 = b; invalidate() }
    var onSeek: ((Float) -> Unit)? = null
    var onDrag: ((Float) -> Unit)? = null

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), context.dpi(22))

    override fun onDraw(c: Canvas) {
        val th = context.dp(4f)
        val r = context.dp(6f)
        val cy = height / 2f
        val l = r; val rr = width - r
        val x = l + (rr - l) * fraction
        c.drawRoundRect(l, cy - th / 2, rr, cy + th / 2, th, th, track)
        fill.shader = LinearGradient(l, 0f, rr, 0f, c1, c2, Shader.TileMode.CLAMP)
        c.drawRoundRect(l, cy - th / 2, x, cy + th / 2, th, th, fill)
        c.drawCircle(x, cy, if (dragging) r * 1.3f else r, thumb)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val r = context.dp(6f)
        val f = ((e.x - r) / (width - 2 * r)).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); dragging = true; setF(f) }
            MotionEvent.ACTION_MOVE -> setF(f)
            MotionEvent.ACTION_UP -> { setF(f); dragging = false; onSeek?.invoke(f); invalidate() }
            MotionEvent.ACTION_CANCEL -> { dragging = false; invalidate() }
        }
        return true
    }

    private fun setF(f: Float) {
        @Suppress("SetterBackingFieldAssignment")
        val d = dragging
        dragging = false; fraction = f; dragging = d
        onDrag?.invoke(f)
    }
}

/** Escudo de un equipo: entero (sin recortar), sobre un círculo suave, con fundido al cambiar. */
class CrestView(ctx: Context) : View(ctx) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1FFFFFFF }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var bmp: Bitmap? = null
    private val dst = android.graphics.RectF()

    fun setBitmap(b: Bitmap?) { if (b !== bmp) { bmp = b; invalidate() } }

    override fun onDraw(c: Canvas) {
        val r = minOf(width, height) / 2f
        val cx = width / 2f; val cy = height / 2f
        c.drawCircle(cx, cy, r, ring)
        val b = bmp ?: return
        val inner = r * 1.36f            // el escudo ocupa ~68 % del círculo
        val sc = minOf(inner / b.width, inner / b.height)
        val w = b.width * sc; val h = b.height * sc
        dst.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        c.drawBitmap(b, null, dst, bmpPaint)
    }
}

/** Icono del tiempo dibujado y animado: el sol gira, la lluvia cae, la nieve flota, el rayo parpadea. */
class WeatherIconView(ctx: Context) : View(ctx) {
    var kind = WxKind.CLEAR
        set(v) { field = v; invalidate() }
    var day = true
        set(v) { field = v; invalidate() }
    /** false en las miniaturas: se dibujan quietas. */
    var animated = true

    /** Sobre fondo claro, las nubes blancas no se verían: todo se dibuja más oscuro. */
    var onLight = false
    private fun tone(c: Int) = if (onLight) Color.rgb((Color.red(c) * 0.56f).toInt(), (Color.green(c) * 0.6f).toInt(), (Color.blue(c) * 0.68f).toInt()) else c

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val start = android.os.SystemClock.uptimeMillis()

    fun set(code: Int, isDay: Boolean) { kind = Weather.kind(code); day = isDay }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val t = if (animated) (android.os.SystemClock.uptimeMillis() - start) / 1000f else 0f
        c.save()
        c.translate((width - s) / 2f, (height - s) / 2f)
        when (kind) {
            WxKind.CLEAR -> if (day) sun(c, s * 0.5f, s * 0.5f, s * 0.24f, t) else moon(c, s * 0.5f, s * 0.5f, s * 0.3f)
            WxKind.PARTLY -> {
                if (day) sun(c, s * 0.36f, s * 0.36f, s * 0.17f, t) else moon(c, s * 0.38f, s * 0.36f, s * 0.2f)
                cloud(c, s, s * 0.58f, 0xFFF4F7FB.toInt(), t)
            }
            WxKind.CLOUDY -> { cloud(c, s * 0.8f, s * 0.42f, 0xFFAEB8C6.toInt(), t * 0.7f, dx = s * 0.12f); cloud(c, s, s * 0.6f, 0xFFE7ECF2.toInt(), t) }
            WxKind.FOG -> fog(c, s, t)
            WxKind.DRIZZLE -> { drops(c, s, t, 2, 0.6f); cloud(c, s, s * 0.48f, 0xFFD5DCE6.toInt(), t) }
            WxKind.RAIN -> { drops(c, s, t, 3, 1f); cloud(c, s, s * 0.48f, 0xFFC4CDD9.toInt(), t) }
            WxKind.SNOW -> { flakes(c, s, t); cloud(c, s, s * 0.48f, 0xFFF4F7FB.toInt(), t) }
            WxKind.STORM -> { bolt(c, s, t); drops(c, s, t, 2, 1f); cloud(c, s, s * 0.46f, 0xFF8E97A8.toInt(), t) }
        }
        c.restore()
        if (animated && isShown) postInvalidateOnAnimation()
    }

    private fun sun(c: Canvas, cx: Float, cy: Float, r: Float, t: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = r * 0.22f; p.color = 0xFFFFC93C.toInt()
        c.save(); c.rotate(t * 18f, cx, cy)
        val pulse = 1f + 0.06f * sin(t * 2.4f)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val r1 = r * 1.35f * pulse; val r2 = r * 1.75f * pulse
            c.drawLine(cx + (r1 * Math.cos(a)).toFloat(), cy + (r1 * Math.sin(a)).toFloat(), cx + (r2 * Math.cos(a)).toFloat(), cy + (r2 * Math.sin(a)).toFloat(), p)
        }
        c.restore()
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.4f, 0xFFFFE27A.toInt(), 0xFFFFB020.toInt(), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
        p.shader = null
    }

    private val moonPath = Path()

    private fun moon(c: Canvas, cx: Float, cy: Float, r: Float) {
        // trazo propio: el resultado de op() cambia el modo de relleno y estropeaba la nube de después
        moonPath.reset(); moonPath.fillType = Path.FillType.WINDING
        moonPath.addCircle(cx, cy, r, Path.Direction.CW)
        val cut = Path().apply { addCircle(cx + r * 0.55f, cy - r * 0.35f, r * 0.85f, Path.Direction.CW) }
        moonPath.op(cut, Path.Op.DIFFERENCE)
        p.style = Paint.Style.FILL; p.color = tone(0xFFF3E9C6.toInt())
        c.drawPath(moonPath, p)
    }

    /** Nube centrada en [cy] de ancho [w], que se mece un poco. */
    private fun cloud(c: Canvas, w: Float, cy: Float, col: Int, t: Float, dx: Float = 0f) {
        val s = w
        val x0 = (width.coerceAtMost(height) - s) / 2f + dx + s * 0.02f * sin(t * 0.9f)
        path.reset(); path.fillType = Path.FillType.WINDING
        path.addCircle(x0 + s * 0.34f, cy, s * 0.17f, Path.Direction.CW)
        path.addCircle(x0 + s * 0.52f, cy - s * 0.08f, s * 0.21f, Path.Direction.CW)
        path.addCircle(x0 + s * 0.70f, cy + s * 0.01f, s * 0.15f, Path.Direction.CW)
        path.addRoundRect(x0 + s * 0.2f, cy, x0 + s * 0.84f, cy + s * 0.16f, s * 0.08f, s * 0.08f, Path.Direction.CW)
        p.style = Paint.Style.FILL; p.color = tone(col)
        c.drawPath(path, p)
    }

    private fun drops(c: Canvas, s: Float, t: Float, n: Int, strength: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * 0.045f; p.color = if (onLight) 0xFF2B7FD0.toInt() else 0xFF7CC4FF.toInt()
        val xs = if (n == 2) listOf(0.42f, 0.62f) else listOf(0.34f, 0.52f, 0.70f)
        xs.forEachIndexed { i, fx ->
            val ph = ((t * 1.4f + i * 0.37f) % 1f)
            val y = s * (0.62f + ph * 0.3f)
            p.alpha = (255 * (1f - ph) * strength).toInt().coerceIn(40, 255)
            c.drawLine(s * fx - s * 0.03f * ph, y, s * fx - s * 0.03f * ph - s * 0.03f, y + s * 0.09f, p)
        }
        p.alpha = 255
    }

    private fun flakes(c: Canvas, s: Float, t: Float) {
        p.style = Paint.Style.FILL; p.color = tone(Color.WHITE)
        listOf(0.36f, 0.54f, 0.70f).forEachIndexed { i, fx ->
            val ph = ((t * 0.6f + i * 0.33f) % 1f)
            p.alpha = (255 * (1f - ph)).toInt().coerceIn(60, 255)
            c.drawCircle(s * fx + s * 0.03f * sin(t * 2f + i), s * (0.64f + ph * 0.28f), s * 0.035f, p)
        }
        p.alpha = 255
    }

    private fun bolt(c: Canvas, s: Float, t: Float) {
        val flash = ((t * 0.8f) % 1f).let { if (it < 0.08f || it in 0.14f..0.2f) 1f else 0.55f }
        path.reset(); path.fillType = Path.FillType.WINDING
        path.moveTo(s * 0.54f, s * 0.52f); path.lineTo(s * 0.42f, s * 0.74f); path.lineTo(s * 0.52f, s * 0.74f)
        path.lineTo(s * 0.46f, s * 0.94f); path.lineTo(s * 0.64f, s * 0.66f); path.lineTo(s * 0.54f, s * 0.66f); path.close()
        p.style = Paint.Style.FILL; p.color = 0xFFFFD24A.toInt(); p.alpha = (255 * flash).toInt()
        c.drawPath(path, p)
        p.alpha = 255
    }

    private fun fog(c: Canvas, s: Float, t: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * 0.07f
        for (i in 0 until 4) {
            val dx = s * 0.06f * sin(t * 0.8f + i * 1.3f)
            p.color = tone(if (i % 2 == 0) 0xFFE2E7EE.toInt() else 0xFFB7C0CC.toInt())
            val y = s * (0.3f + i * 0.14f)
            c.drawLine(s * 0.18f + dx + (i % 2) * s * 0.08f, y, s * 0.82f + dx - ((i + 1) % 2) * s * 0.06f, y, p)
        }
    }
}

/** Muestra de un tema: su fondo con su color dentro. [now] es el tema puesto, para que el borde se vea sobre él. */
class ThemeDot(ctx: Context, private val theme: Palette, private val now: Palette, private val on: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val r = minOf(width, height) / 2f
        val body = r - context.dp(5f)
        p.style = Paint.Style.FILL; p.color = theme.bg; c.drawCircle(x, r, body, p)
        p.color = theme.accent; c.drawCircle(x, r, body * 0.46f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = context.dp(1f); p.color = now.line; c.drawCircle(x, r, body, p)
        if (on) { p.strokeWidth = context.dp(2.5f); p.color = now.ink; c.drawCircle(x, r, r - context.dp(1.5f), p) }
    }
}

/** Al pulsar, la vista se encoge un poco y vuelve. */
fun pressAnimator() = android.animation.StateListAnimator().apply {
    fun scale(to: Float, ms: Long) = android.animation.ObjectAnimator.ofPropertyValuesHolder(null as Any?,
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, to), android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, to),
    ).apply { duration = ms; interpolator = android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f) }
    addState(intArrayOf(android.R.attr.state_pressed), scale(0.9f, 110))
    addState(intArrayOf(), scale(1f, 240))
}
