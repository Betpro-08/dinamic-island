package com.dinamicisland.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Contenido que avisa a la barra cada vez que se redibuja, para que el cristal vaya al día. */
class GlassSource(ctx: Context) : FrameLayout(ctx) {
    var onChanged: (() -> Unit)? = null
    override fun onDescendantInvalidated(child: View, target: View) { super.onDescendantInvalidated(child, target); onChanged?.invoke() }
}

/**
 * Barra de pestañas flotante de cristal: desenfoca lo que pasa por debajo y, desde Android 13, lo curva
 * en los bordes como una lente. Es el único elemento de cristal de la app, porque es lo único que flota.
 */
@SuppressLint("ViewConstructor")
class GlassBar(ctx: Context, private val pal: Palette, private val source: GlassSource, items: List<Pair<Int, String>>, private val onSelect: (Int) -> Unit) : FrameLayout(ctx) {
    private val row = LinearLayout(ctx)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shape = Path()
    private val node = if (Build.VERSION.SDK_INT >= 31) RenderNode("cristal") else null
    private val margin = ctx.dpi(42)
    private var drawing = false
    private var pos = 0f                 // dónde está la marca (0 = primera pestaña)
    private var anim: android.animation.ValueAnimator? = null
    var accent = pal.accent
        set(v) { field = v; paintItems(); invalidate() }
    var selected = 0
        private set

    init {
        setWillNotDraw(false)
        row.orientation = LinearLayout.HORIZONTAL
        val pad = ctx.dpi(6)
        items.forEachIndexed { i, (icon, label) ->
            val b = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER
                isClickable = true; isFocusable = true
                // sin onda de Android: ocupaba el alto entero de la barra y asomaba como un halo tras la marca
                stateListAnimator = pressAnimator()
                foreground = focusRing()
                contentDescription = label
                setOnClickListener { onSelect(i) }
                addView(ImageView(ctx).apply { setImageResource(icon); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(ctx.dpi(24), ctx.dpi(24)))
                addView(TextView(ctx).apply { text = label; textSize = 12f; typeface = Type.medium(ctx); includeFontPadding = false; gravity = android.view.Gravity.CENTER; setPadding(0, ctx.dpi(4), 0, 0); maxLines = 1 })
            }
            row.addView(b, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, ctx.dpi(64)).apply { setMargins(pad, 0, pad, 0) })
        source.onChanged = { if (!drawing) invalidate() }
        paintItems()
    }

    /** Al pulsar, el icono y su nombre se encogen un poco y vuelven. */
    private fun pressAnimator() = android.animation.StateListAnimator().apply {
        fun scale(to: Float, ms: Long) = android.animation.ObjectAnimator.ofPropertyValuesHolder(null as Any?,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, to), android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, to),
        ).apply { duration = ms; interpolator = android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f) }
        addState(intArrayOf(android.R.attr.state_pressed), scale(0.9f, 110))
        addState(intArrayOf(), scale(1f, 240))
    }

    /** Con teclado, un borde del tamaño exacto de la marca. Con el dedo no aparece. */
    private fun focusRing() = android.graphics.drawable.StateListDrawable().apply {
        val ring = android.graphics.drawable.GradientDrawable().apply { cornerRadius = context.dp(26f); setStroke(context.dpi(2), pal.ink) }
        addState(intArrayOf(android.R.attr.state_focused), android.graphics.drawable.InsetDrawable(ring, 0, context.dpi(6), 0, context.dpi(6)))
    }

    fun select(i: Int, animate: Boolean) {
        if (i == selected && anim?.isRunning != true) { pos = i.toFloat(); paintItems(); invalidate(); return }
        selected = i
        paintItems()
        anim?.cancel()
        if (!animate || !android.animation.ValueAnimator.areAnimatorsEnabled()) { pos = i.toFloat(); invalidate(); return }
        anim = android.animation.ValueAnimator.ofFloat(pos, i.toFloat()).apply {
            duration = 340; interpolator = android.view.animation.PathInterpolator(0.2f, 0.9f, 0.2f, 1f)
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun paintItems() {
        for (i in 0 until row.childCount) {
            val b = row.getChildAt(i) as ViewGroup
            // la etiqueta se queda blanca: con un botón de color debajo, el color solo no se leería
            (b.getChildAt(0) as ImageView).setColorFilter(if (i == selected) accent else pal.ink)
            (b.getChildAt(1) as TextView).setTextColor(pal.ink)
            b.isSelected = i == selected
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        shape.reset(); shape.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), h / 2f, h / 2f, Path.Direction.CW)
        if (Build.VERSION.SDK_INT >= 31 && w > 0) {
            val r = context.dp(14f)
            val blur = RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
            // si el móvil no admite la lente, queda el desenfoque solo
            val s = if (Build.VERSION.SDK_INT >= 33) try { RuntimeShader(LENS) } catch (_: IllegalArgumentException) { null } else null
            node!!.setRenderEffect(if (s != null) {
                s.setFloatUniform("size", w.toFloat(), h.toFloat())
                s.setFloatUniform("edge", context.dp(18f))
                s.setFloatUniform("pad", margin.toFloat())
                RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "src"), blur)
            } else blur)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f) return
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawColor(pal.bg)
        drawing = true
        if (canvas.isHardwareAccelerated && Build.VERSION.SDK_INT >= 31) {
            // el desenfoque se aclara en sus bordes: se hace con un margen que luego queda fuera de la barra
            node!!.setPosition(-margin, -margin, width + margin, height + margin)
            val c = node.beginRecording()
            c.drawColor(pal.bg)
            c.translate(margin.toFloat(), margin.toFloat())
            drawSource(c)
            node.endRecording()
            canvas.drawRenderNode(node)
        } else if (!canvas.isHardwareAccelerated) softBlur(canvas)
        drawing = false
        paint.style = Paint.Style.FILL
        // en Android 11 no hay desenfoque: el cristal es más opaco para que se lea
        canvas.drawColor(if (canvas.isHardwareAccelerated && Build.VERSION.SDK_INT < 31) Palette.alpha(pal.surface, 0xF0) else Palette.alpha(pal.surface, 0xB8))
        // marca de la pestaña elegida
        val m = context.dp(6f); val cw = (w - 2 * m) / row.childCount
        paint.color = Palette.alpha(pal.ink, pal.mark)
        canvas.drawRoundRect(m + cw * pos, m, m + cw * (pos + 1), h - m, h / 2, h / 2, paint)
        canvas.restore()
        // filo de luz: más claro arriba, como el canto de un cristal
        paint.color = Color.WHITE; paint.style = Paint.Style.STROKE; paint.strokeWidth = context.dp(1f)
        paint.shader = LinearGradient(0f, 0f, 0f, h, if (pal.light) intArrayOf(0x2E000000, 0x1F000000, 0x40000000) else intArrayOf(0x80FFFFFF.toInt(), 0x1FFFFFFF, 0x40FFFFFF), null, Shader.TileMode.CLAMP)
        val i = paint.strokeWidth / 2
        canvas.drawRoundRect(i, i, w - i, h - i, h / 2, h / 2, paint)
        paint.shader = null
    }

    private fun drawSource(c: Canvas) {
        c.save()
        c.translate((source.left - left).toFloat(), (source.top - top).toFloat())
        source.draw(c)
        c.restore()
    }

    /** Lienzo sin aceleración (capturas): desenfoque a mano reduciendo la imagen. */
    private fun softBlur(canvas: Canvas) {
        val k = 6
        val b = Bitmap.createBitmap(width / k + 1, height / k + 1, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(pal.bg); scale(1f / k, 1f / k); drawSource(this) }
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        repeat(2) { boxBlur(px, b.width, b.height, 3, true); boxBlur(px, b.width, b.height, 3, false) }
        b.setPixels(px, 0, b.width, 0, 0, b.width, b.height)
        canvas.drawBitmap(b, null, RectF(0f, 0f, b.width * k.toFloat(), b.height * k.toFloat()), paint)
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val src = px.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            var a = 0; var g = 0; var b = 0
            for (d in -r..r) {
                val c = if (horizontal) src[y * w + (x + d).coerceIn(0, w - 1)] else src[(y + d).coerceIn(0, h - 1) * w + x]
                a += c shr 16 and 255; g += c shr 8 and 255; b += c and 255
            }
            val n = 2 * r + 1
            px[y * w + x] = Color.rgb(a / n, g / n, b / n)
        }
    }

    private companion object {
        /** Cerca del borde se muestrea hacia dentro: la imagen se curva como en el canto de una lente. */
        const val LENS = """
            uniform shader src;
            uniform float2 size;
            uniform float edge;
            uniform float pad;
            half4 main(float2 q) {
                float2 p = q - pad;
                float r = size.y * 0.5;
                float2 c = float2(clamp(p.x, r, size.x - r), r);
                float2 v = p - c;
                float d = length(v);
                float t = clamp((d - (r - edge)) / edge, 0.0, 1.0);
                float2 n = d > 0.001 ? v / d : float2(0.0);
                return src.eval(q - n * t * t * edge * 1.4);
            }
        """
    }
}

/** Bola del interruptor. Dibujo propio: con un margen normal, Switch encoge la pista y la bola se sale. */
class KnobDrawable(private val size: Int, private val r: Float, private val on: Int, private val off: Int) : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = off }
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        p.color = if (android.R.attr.state_checked in state) on else off
        invalidateSelf(); return true
    }
    override fun draw(c: Canvas) { c.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), r, p) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Rubik: esquinas redondeadas, como la isla. Se usa en toda la app. */
object Type {
    private val cache = HashMap<Int, Typeface>()
    private fun get(c: Context, w: Int) = cache.getOrPut(w) {
        runCatching {
            val f = android.graphics.fonts.Font.Builder(c.resources, R.font.rubik_vf).setFontVariationSettings("'wght' $w").setWeight(w).build()
            Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(f).build())
                .setStyle(android.graphics.fonts.FontStyle(w, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT)).setSystemFallback("sans-serif").build()
        }.getOrNull()
            ?: Typeface.create(Typeface.DEFAULT, w, false)
    }
    fun regular(c: Context) = get(c, 400)
    fun medium(c: Context) = get(c, 500)
    fun bold(c: Context) = get(c, 600)
}
