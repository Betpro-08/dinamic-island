package com.dinamicisland.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Una sub-isla: píldora que aparece igual que la isla (bolita que salta y se abre)
 * y se recoge al revés. El fondo se dibuja recortado, sin cambiar el tamaño de la vista.
 */
@SuppressLint("ViewConstructor")
class SubPill(ctx: Context, color: Int, private val radius: Float = -1f) : FrameLayout(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val path = Path()
    private val rect = RectF()
    /** 0 = bolita, 1 = abierta del todo (puede pasarse un poco por el rebote). */
    var ex = 1f; private set
    /** Tamaño de la bolita (0..1). */
    var pop = 1f; private set
    private var anim: ValueAnimator? = null
    var color: Int
        get() = paint.color
        set(v) { paint.color = v; invalidate() }
    val open get() = visibility == VISIBLE && pop > 0f

    init { setWillNotDraw(false); clipChildren = false }

    private fun content(a: Float) { for (i in 0 until childCount) getChildAt(i).alpha = a }

    private fun set(e: Float, p: Float) { ex = e; pop = p; invalidate() }

    override fun dispatchDraw(c: Canvas) {
        if (pop <= 0f || width == 0) return
        val w = width.toFloat(); val h = height.toFloat()
        val ball = minOf(w, h)
        val cw = ball + (w - ball) * ex
        val ch = ball + (h - ball) * ex
        rect.set(w / 2 - cw * pop / 2, h / 2 - ch * pop / 2, w / 2 + cw * pop / 2, h / 2 + ch * pop / 2)
        val r = if (radius < 0) rect.height() / 2 else minOf(radius + (ball / 2 - radius) * (1 - ex).coerceIn(0f, 1f), rect.height() / 2, rect.width() / 2)
        path.reset(); path.addRoundRect(rect, r, r, Path.Direction.CW)
        c.drawPath(path, paint)
        c.save(); c.clipPath(path); super.dispatchDraw(c); c.restore()
    }

    fun showNow() { anim?.cancel(); visibility = VISIBLE; set(1f, 1f); content(1f) }
    fun hideNow() { anim?.cancel(); visibility = GONE; set(0f, 0f) }

    /** Aparece como las islas: bolita que salta (300 ms) y se abre con rebote (480 ms). */
    fun appear(delay: Long = 0, done: (() -> Unit)? = null) {
        anim?.cancel()
        visibility = VISIBLE
        set(0f, 0f); content(0f)
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delay
            duration = 300
            interpolator = OvershootInterpolator(2.2f)
            addUpdateListener { set(0f, it.animatedValue as Float) }
            addListener(end {
                anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 480
                    interpolator = OvershootInterpolator(0.75f)
                    addUpdateListener { set(it.animatedValue as Float, 1f); content(((it.animatedFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)) }
                    addListener(end { content(1f); done?.invoke() })
                    start()
                }
            })
            start()
        }
    }

    /** Como [appear], pero si se estaba cerrando sigue desde donde está, sin saltos. */
    fun reopen(done: (() -> Unit)? = null) {
        if (!open) { appear(done = done); return }
        anim?.cancel()
        val e0 = ex; val p0 = pop; val a0 = contentAlpha()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = PathInterpolator(0.2f, 0.9f, 0.2f, 1f)
            addUpdateListener { val f = it.animatedValue as Float; set(e0 + (1 - e0) * f, p0 + (1 - p0) * f); content(maxOf(a0, ((f - 0.35f) / 0.65f).coerceIn(0f, 1f))) }
            addListener(end { content(1f); done?.invoke() })
            start()
        }
    }

    private fun contentAlpha() = if (childCount > 0) getChildAt(0).alpha else 1f

    /** Se cierra a la bolita y la bolita se encoge. */
    fun disappear(delay: Long = 0, done: (() -> Unit)? = null) {
        anim?.cancel()
        if (visibility != VISIBLE) { done?.invoke(); return }
        val e0 = ex; val p0 = pop; val a0 = contentAlpha()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delay
            duration = 260
            interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { set(e0 * (1 - it.animatedValue as Float), p0); content(a0 * (1 - it.animatedFraction / 0.55f).coerceIn(0f, 1f)) }
            addListener(end {
                anim = ValueAnimator.ofFloat(p0, 0f).apply {
                    duration = 200
                    interpolator = AccelerateInterpolator(1.4f)
                    addUpdateListener { set(0f, it.animatedValue as Float) }
                    addListener(end { visibility = GONE; done?.invoke() })
                    start()
                }
            })
            start()
        }
    }

    /** Cierre especial: se hace bolita y vuela hasta la isla, que se la «traga». */
    fun flyInto(dy: Float, delay: Long, arrived: () -> Unit) {
        anim?.cancel()
        if (visibility != VISIBLE) { arrived(); return }
        val e0 = ex
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delay
            duration = 240
            interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener { set(e0 * (1 - it.animatedValue as Float), 1f); content((1 - it.animatedFraction / 0.5f).coerceIn(0f, 1f)) }
            addListener(end {
                anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 300
                    interpolator = AccelerateInterpolator(1.6f)
                    addUpdateListener {
                        val f = it.animatedValue as Float
                        translationY = -dy * f
                        set(0f, 1f - 0.65f * f)
                        alpha = 1f - f * f
                    }
                    addListener(end { visibility = GONE; translationY = 0f; alpha = 1f; set(0f, 0f); arrived() })
                    start()
                }
            })
            start()
        }
    }

    /** Sacudida de «no se puede». */
    fun shake() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            addUpdateListener { val f = it.animatedValue as Float; translationX = context.dp(9f) * sin(f * Math.PI * 5).toFloat() * (1 - f) }
            start()
        }
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); anim?.cancel() }
}

private fun end(f: () -> Unit) = object : AnimatorListenerAdapter() {
    private var cancelled = false
    override fun onAnimationCancel(a: Animator) { cancelled = true }
    override fun onAnimationEnd(a: Animator) { if (!cancelled) f() }
}

/**
 * Reloj para elegir la hora, como el de Android: primero las horas (fuera 0–11, dentro 12–23)
 * y luego los minutos. Se elige al soltar o al parar el dedo un momento.
 */
class ClockDialView(ctx: Context) : View(ctx) {
    var minutesMode = false; private set
    var hour = 20; private set
    var minute = 0; private set
    /** Valor elegido (hora o minuto, según el modo). */
    var onPick: ((Int) -> Unit)? = null
    var onChange: (() -> Unit)? = null

    private val face = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF34333C.toInt() }
    private val sel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC5C2FF.toInt() }
    private val hand = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC5C2FF.toInt(); strokeCap = Paint.Cap.ROUND }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE6E1E9.toInt(); textAlign = Paint.Align.CENTER }
    private val numSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E1A4D.toInt(); textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E1A4D.toInt() }

    /** Ángulo (grados, desde arriba en el sentido del reloj) y radio relativo del selector, animados. */
    private var angle = 0f
    private var ring = 0.8f
    private var mode = 1f            // fundido al cambiar de horas a minutos
    private var handAnim: ValueAnimator? = null
    private var modeAnim: ValueAnimator? = null
    private var ignoreUntilUp = false
    private var moved = false
    private val holdPick = Runnable { if (!ignoreUntilUp && moved) commit(); }

    fun set(minutes: Boolean, h: Int, m: Int, animate: Boolean) {
        hour = h; minute = m
        setMode(minutes, animate)
        onChange?.invoke()
    }

    fun setMode(minutes: Boolean, animate: Boolean) {
        val changed = minutes != minutesMode
        minutesMode = minutes
        moveHand(animate && isAttachedToWindow)
        if (changed && animate && isAttachedToWindow) {
            modeAnim?.cancel()
            modeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 320
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener { mode = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { mode = 1f; invalidate() }
    }

    private fun targetAngle() = if (minutesMode) minute * 6f else (hour % 12) * 30f
    private fun targetRing() = if (!minutesMode && hour >= 12) 0.52f else 0.8f

    private fun moveHand(animate: Boolean) {
        val ta = targetAngle(); val tr = targetRing()
        handAnim?.cancel()
        if (!animate) { angle = ta; ring = tr; invalidate(); return }
        var a0 = angle
        // por el camino corto
        while (ta - a0 > 180) a0 += 360
        while (a0 - ta > 180) a0 -= 360
        val r0 = ring
        handAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { val f = it.animatedValue as Float; angle = a0 + (ta - a0) * f; ring = r0 + (tr - r0) * f; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = MeasureSpec.getSize(w)
        setMeasuredDimension(s, s)
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(cx, cy)
        c.drawCircle(cx, cy, r, face)
        val selR = r * 0.17f
        num.textSize = r * 0.13f; numSel.textSize = num.textSize
        val rad = Math.toRadians(angle.toDouble())
        val sx = cx + (r * ring) * sin(rad).toFloat()
        val sy = cy - (r * ring) * cos(rad).toFloat()
        hand.strokeWidth = r * 0.016f
        c.drawLine(cx, cy, sx, sy, hand)
        c.drawCircle(cx, cy, r * 0.03f, sel)
        c.drawCircle(sx, sy, selR, sel)
        if (minutesMode && minute % 5 != 0) c.drawCircle(sx, sy, r * 0.022f, dot)

        val k = 0.88f + 0.12f * mode
        val a = (mode * 255).toInt()
        fun label(t: String, deg: Float, rr: Float, small: Boolean) {
            val ar = Math.toRadians(deg.toDouble())
            val x = cx + r * rr * k * sin(ar).toFloat()
            val y = cy - r * rr * k * cos(ar).toFloat()
            val p = num
            p.textSize = r * (if (small) 0.115f else 0.13f)
            val inside = hypot(x - sx, y - sy) < selR * 0.75f
            val pp = if (inside) numSel.also { it.textSize = p.textSize } else p
            pp.alpha = a
            c.drawText(t, x, y - (pp.descent() + pp.ascent()) / 2, pp)
        }
        if (minutesMode) {
            for (i in 0 until 12) label("%02d".format(i * 5), i * 30f, 0.8f, false)
        } else {
            for (i in 0 until 12) label("$i", i * 30f, 0.8f, false)
            for (i in 0 until 12) label("${i + 12}", i * 30f, 0.52f, true)
        }
        num.alpha = 255; numSel.alpha = 255
    }

    private fun pickAt(x: Float, y: Float) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(cx, cy)
        var deg = Math.toDegrees(atan2((x - cx).toDouble(), (cy - y).toDouble())).toFloat()
        if (deg < 0) deg += 360f
        val before = if (minutesMode) minute else hour
        if (minutesMode) minute = (deg / 6f).roundToInt() % 60
        else {
            val i = (deg / 30f).roundToInt() % 12
            hour = if (hypot(x - cx, y - cy) < r * 0.66f) i + 12 else i
        }
        val now = if (minutesMode) minute else hour
        if (now != before) {
            moved = true
            removeCallbacks(holdPick); postDelayed(holdPick, HOLD_MS)
            onChange?.invoke()
            // al arrastrar sigue al dedo; al tocar salta suave
            moveHand(true)
        }
    }

    private fun commit() {
        removeCallbacks(holdPick)
        ignoreUntilUp = true
        onPick?.invoke(if (minutesMode) minute else hour)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                ignoreUntilUp = false; moved = false
                pickAt(e.x, e.y)
                removeCallbacks(holdPick); postDelayed(holdPick, HOLD_MS)
                moved = true
            }
            MotionEvent.ACTION_MOVE -> if (!ignoreUntilUp) pickAt(e.x, e.y)
            MotionEvent.ACTION_UP -> { if (!ignoreUntilUp) commit(); ignoreUntilUp = false }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(holdPick); ignoreUntilUp = false }
        }
        return true
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(holdPick); handAnim?.cancel(); modeAnim?.cancel() }

    companion object { const val HOLD_MS = 750L }
}

/** Barra de salud de Loomy. */
class HealthBar(ctx: Context) : View(ctx) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    var value = 0f
    var frac = 1f
        set(v) { field = v; invalidate() }
    var color: Int
        get() = fill.color
        set(v) { fill.color = v; invalidate() }

    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); val r = h / 2
        rect.set(0f, 0f, width.toFloat(), h); c.drawRoundRect(rect, r, r, track)
        val w = (width * value * frac).coerceAtLeast(if (value > 0) h else 0f)
        if (w > 0) { rect.set(0f, 0f, w, h); c.drawRoundRect(rect, r, r, fill) }
    }
}

/** Lo que la tarjeta de estudio necesita de la isla. */
interface StudyHost {
    /** Añadir el intervalo; devuelve un error para enseñar o null si se añadió. */
    fun studyAdd(startMin: Int, endMin: Int): String?
    fun studyRemind(min: Int)
    /** Ha acabado el cierre especial de las sub-islas: ya se puede cerrar la isla. */
    fun studyFinished()
    /** Una sub-isla ha llegado volando a la isla. */
    fun studyAbsorb()
    /** Distancia desde lo alto de las sub-islas hasta el centro de la isla. */
    fun studyPillCenter(): Float
}

/**
 * «Nuevo día de estudio»: la cabecera va dentro de la isla y debajo cuelgan las sub-islas
 * (hora de inicio y fin, el reloj, Añadir y Recuérdamelo).
 */
@SuppressLint("SetTextI18n")
class StudyUi(private val ctx: Context, private val host: StudyHost) {
    val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE }
    val subs = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; clipChildren = false; clipToPadding = false }

    private val loomyBg = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF2E2E33.toInt()) }
    private val loomy = ImageView(ctx).apply { background = loomyBg; scaleType = ImageView.ScaleType.FIT_CENTER }
    private val hTitle = TextView(ctx)
    private val hSub = TextView(ctx)

    private val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
    private val startPill = SubPill(ctx, PILL)
    private val endPill = SubPill(ctx, PILL)
    private val startVal = TextView(ctx)
    private val endVal = TextView(ctx)
    private val panelWrap = FrameLayout(ctx).apply { clipChildren = false }
    private val panel = SubPill(ctx, PANEL, ctx.dp(30f))
    private val pTitle = TextView(ctx)
    private val pHH = TextView(ctx)
    private val pMM = TextView(ctx)
    internal val dial = ClockDialView(ctx)
    private val addPill = SubPill(ctx, GREEN)
    private val addText = TextView(ctx)
    private val remindPill = SubPill(ctx, ORANGE)
    private val remindText = TextView(ctx)

    private var card: StudyCard? = null
    var start: Int? = null; private set
    var end: Int? = null; private set
    /** Qué se está eligiendo en el reloj: 0 nada, 1 inicio, 2 fin, 3 recordatorio. */
    var editing = 0; private set
    private var panelH = 0
    private var wrapAnim: ValueAnimator? = null
    private val added = ArrayList<Pair<Int, Int>>()
    private var closing = false
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val autoClose = Runnable { specialClose() }
    val active get() = card != null

    init {
        val c = ctx
        // cabecera
        head.setPadding(c.dpi(14), c.dpi(14), c.dpi(22), c.dpi(14))
        head.addView(loomy, LinearLayout.LayoutParams(c.dpi(64), c.dpi(64)))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        hTitle.setTextColor(Color.WHITE); hTitle.typeface = Typeface.DEFAULT_BOLD; hTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        hSub.setTextColor(0xD9FFFFFF.toInt()); hSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        hTitle.maxLines = 1; hTitle.ellipsize = TextUtils.TruncateAt.END; hSub.maxLines = 3
        col.addView(hTitle); col.addView(hSub, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = c.dpi(3) })
        head.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = c.dpi(16) })

        // inicio | fin
        fun timePill(p: SubPill, label: String, v: TextView, kind: Int) {
            val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            box.addView(TextView(c).apply { text = label; gravity = Gravity.CENTER; setTextColor(0xCCFFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            v.setTextColor(Color.WHITE); v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f); v.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            v.letterSpacing = 0.04f
            v.gravity = Gravity.CENTER
            box.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            p.addView(box, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            p.setOnClickListener { tapTime(kind) }
        }
        timePill(startPill, "Hora inicio", startVal, 1)
        timePill(endPill, "Hora fin", endVal, 2)
        row.addView(startPill, LinearLayout.LayoutParams(0, c.dpi(76), 1f))
        row.addView(endPill, LinearLayout.LayoutParams(0, c.dpi(76), 1f).apply { leftMargin = c.dpi(12) })
        subs.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        // reloj
        val pc = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dpi(22), c.dpi(18), c.dpi(22), c.dpi(20)) }
        pTitle.setTextColor(0xFFCAC4D0.toInt()); pTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        pc.addView(pTitle)
        val hdr = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (t in listOf(pHH, pMM)) {
            t.gravity = Gravity.CENTER; t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f); t.setTextColor(Color.WHITE)
            t.includeFontPadding = false
        }
        pHH.setOnClickListener { if (editing != 0) { dial.setMode(false, true); paintHeader() } }
        pMM.setOnClickListener { if (editing != 0) { dial.setMode(true, true); paintHeader() } }
        hdr.addView(pHH, LinearLayout.LayoutParams(c.dpi(96), c.dpi(68)))
        hdr.addView(TextView(c).apply { text = ":"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f); gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(c.dpi(28), c.dpi(68)))
        hdr.addView(pMM, LinearLayout.LayoutParams(c.dpi(96), c.dpi(68)))
        pc.addView(hdr, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = c.dpi(12) })
        pc.addView(dial, LinearLayout.LayoutParams(c.dpi(250), c.dpi(250)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = c.dpi(18) })
        pc.addView(TextView(c).apply {
            text = "Gira el reloj y suelta (o para un momento) para elegir"
            setTextColor(0x99FFFFFF.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = c.dpi(12) })
        panel.addView(pc, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        panelWrap.addView(panel, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP).apply { topMargin = c.dpi(10) })
        subs.addView(panelWrap, LinearLayout.LayoutParams(MATCH_PARENT, 0))
        dial.onChange = { paintHeader() }
        dial.onPick = { v -> picked(v) }

        // Añadir y Recuérdamelo
        fun action(p: SubPill, t: TextView, label: String, click: () -> Unit) {
            t.text = label; t.setTextColor(Color.WHITE); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); t.gravity = Gravity.CENTER
            p.addView(t, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            p.setOnClickListener { click() }
        }
        action(addPill, addText, "Añadir") { add() }
        action(remindPill, remindText, "") { tapTime(3) }
        subs.addView(addPill, LinearLayout.LayoutParams(MATCH_PARENT, c.dpi(50)).apply { topMargin = c.dpi(10); leftMargin = c.dpi(56); rightMargin = c.dpi(56) })
        subs.addView(remindPill, LinearLayout.LayoutParams(MATCH_PARENT, c.dpi(50)).apply { topMargin = c.dpi(10); leftMargin = c.dpi(56); rightMargin = c.dpi(56) })
        for (p in listOf(startPill, endPill, panel, addPill, remindPill)) p.hideNow()
    }

    private fun dayText(): String {
        val cd = card ?: return "hoy"
        return if (cd.tomorrow) "mañana" else "hoy"
    }

    fun bind(c: StudyCard) {
        val same = card == c
        card = c
        loomy.setImageBitmap(c.pet)
        val p = ctx.dpi(if (c.pet == null) 0 else 6)
        loomy.setPadding(p, p, p, p)
        if (same) return
        start = null; end = null; editing = 0; added.clear(); closing = false
        ui.removeCallbacks(autoClose)
        hTitle.text = "Nuevo día de estudio"
        hSub.text = "Añade intervalos de estudio para ${dayText()}"
        hSub.setTextColor(0xD9FFFFFF.toInt())
        startPill.color = PILL; endPill.color = PILL
        paintValues()
        remindText.text = "Recuérdamelo a las __:__"
    }

    fun setPet(b: Bitmap?) { if (card != null) { loomy.setImageBitmap(b); val p = ctx.dpi(if (b == null) 0 else 6); loomy.setPadding(p, p, p, p) } }

    fun clear() {
        card = null
        ui.removeCallbacks(autoClose)
        hideSubsNow()
        head.visibility = View.GONE
    }

    private fun fmt(v: Int?) = if (v == null) "__:__" else Daily.fmt(v)

    private fun paintValues() {
        startVal.text = fmt(start); endVal.text = fmt(end)
        startPill.color = if (editing == 1) PILL_ON else PILL
        endPill.color = if (editing == 2) PILL_ON else PILL
        remindPill.color = if (editing == 3) ORANGE_ON else ORANGE
    }

    /**
     * Si no la tocas en 5 s, se cierra sola (con el cierre especial). Cada toque vuelve a contar los 5 s;
     * con el reloj abierto no se cierra.
     */
    fun armIdle(extra: Long = 0) {
        ui.removeCallbacks(autoClose)
        if (card != null && !closing && editing == 0) ui.postDelayed(autoClose, AUTO_CLOSE_MS + extra)
    }

    /** Cualquier toque en la tarjeta. */
    fun touched() = armIdle()

    /** Las sub-islas salen una detrás de otra cuando la isla ya está abierta. */
    fun showSubs(animate: Boolean) {
        if (card == null || closing) return
        armIdle(if (animate) 450 else 0)   // 5 s desde que se ve entera
        subs.visibility = View.VISIBLE
        if (!animate) {
            startPill.showNow(); endPill.showNow(); remindPill.showNow()
            if (start != null && end != null) addPill.showNow() else addPill.hideNow()
            setWrap(if (editing != 0) measurePanel() else 0, false)
            if (editing != 0) panel.showNow() else panel.hideNow()
            return
        }
        startPill.appear(0); endPill.appear(90)
        if (start != null && end != null) addPill.appear(180)
        remindPill.appear(if (start != null && end != null) 270 else 180)
    }

    fun hideSubsNow() {
        for (p in listOf(startPill, endPill, panel, addPill, remindPill)) p.hideNow()
        wrapAnim?.cancel(); setWrap(0, false)
        subs.visibility = View.GONE
    }

    // ------------------------------------------------------------ reloj

    internal fun tapTime(kind: Int) {
        if (closing) return
        ui.removeCallbacks(autoClose)
        if (editing == kind) { closePanel(); return }
        val now = java.util.Calendar.getInstance()
        val def = when (kind) {
            1 -> start ?: end?.let { (it - 60 + 1440) % 1440 } ?: (((now.get(java.util.Calendar.HOUR_OF_DAY) + 1) % 24) * 60)
            2 -> end ?: start?.let { (it + 60) % 1440 } ?: (((now.get(java.util.Calendar.HOUR_OF_DAY) + 2) % 24) * 60)
            else -> (((now.get(java.util.Calendar.HOUR_OF_DAY) + 1) % 24) * 60)
        }
        val wasOpen = editing != 0
        editing = kind
        pTitle.text = when (kind) { 1 -> "Hora de inicio"; 2 -> "Hora de fin"; else -> "Recuérdamelo a las" }
        dial.set(false, def / 60, def % 60, animate = wasOpen)
        paintHeader(); paintValues()
        if (!wasOpen) openPanel()
    }

    private fun paintHeader() {
        val c = ctx
        pHH.text = "%02d".format(dial.hour); pMM.text = "%02d".format(dial.minute)
        fun box(t: TextView, on: Boolean) {
            t.background = GradientDrawable().apply { cornerRadius = c.dp(14f); setColor(if (on) BOX_ON else BOX) }
        }
        box(pHH, !dial.minutesMode); box(pMM, dial.minutesMode)
    }

    internal fun picked(v: Int) {
        if (!dial.minutesMode) {
            dial.setMode(true, true)
            paintHeader()
            return
        }
        val value = dial.hour * 60 + dial.minute
        val kind = editing
        when (kind) {
            1 -> start = value
            2 -> end = value
            3 -> { remind(value); return }
        }
        editing = 0
        paintValues()
        pop(if (kind == 1) startVal else endVal)
        closePanel {
            if (kind == 1 && end == null) tapTime(2)
        }
        if (start != null && end != null && !addPill.open) addPill.appear(if (kind == 1) 0 else 120)
    }

    private fun pop(v: View) {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380
            addUpdateListener { val k = 1f + 0.18f * sin(Math.PI * (it.animatedValue as Float)).toFloat(); v.scaleX = k; v.scaleY = k }
            start()
        }
    }

    private fun measurePanel(): Int {
        val w = subs.width.takeIf { it > 0 } ?: subs.layoutParams?.width?.takeIf { it > 0 } ?: ctx.resources.displayMetrics.widthPixels
        panel.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        return panel.measuredHeight + ctx.dpi(10)
    }

    private fun setWrap(h: Int, animate: Boolean, done: (() -> Unit)? = null) {
        wrapAnim?.cancel()
        val lp = panelWrap.layoutParams
        if (!animate || !subs.isAttachedToWindow) { lp.height = h; panelWrap.layoutParams = lp; done?.invoke(); return }
        val from = lp.height
        wrapAnim = ValueAnimator.ofInt(from, h).apply {
            duration = if (h > from) 420 else 320
            interpolator = PathInterpolator(0.3f, 0f, 0.1f, 1f)
            addUpdateListener { lp.height = it.animatedValue as Int; panelWrap.layoutParams = lp }
            addListener(end { done?.invoke() })
            start()
        }
    }

    private fun openPanel() {
        panelH = measurePanel()
        setWrap(panelH, true)
        panel.appear(60)
    }

    private fun closePanel(done: (() -> Unit)? = null) {
        editing = 0
        paintValues()
        armIdle()
        panel.disappear { setWrap(0, true) { done?.invoke() } }
    }

    // ------------------------------------------------------------ acciones

    internal fun add() {
        if (closing) return
        val s = start ?: return
        val e = end ?: return
        val err = host.studyAdd(s, e)
        if (err != null) {
            addPill.shake()
            hSub.text = err
            hSub.setTextColor(0xFFFFB4A8.toInt())
            return
        }
        added.add(s to e)
        hSub.setTextColor(0xD9FFFFFF.toInt())
        hSub.text = "Añadido para ${dayText()}: " + added.joinToString(" · ") { "${Daily.fmt(it.first)}–${Daily.fmt(it.second)}" }
        start = null; end = null
        addText.text = "✓ Añadido"
        pop(addText)
        ui.postDelayed({ addPill.disappear { addText.text = "Añadir" } }, 650)
        paintValues()
        pop(startVal); pop(endVal)
        // si en 5 s no tocas «Hora inicio» para otro intervalo, todo se cierra
        ui.removeCallbacks(autoClose)
        ui.postDelayed(autoClose, AUTO_CLOSE_MS)
    }

    private fun remind(min: Int) {
        host.studyRemind(min)
        remindText.text = "Te lo recuerdo a las ${Daily.fmt(min)}"
        editing = 0
        paintValues()
        pop(remindText)
        closePanel()
        hSub.text = "Vale, te lo vuelvo a preguntar a las ${Daily.fmt(min)}"
        ui.removeCallbacks(autoClose)
        ui.postDelayed(autoClose, 1400)
    }

    /**
     * Cierre especial: de abajo arriba, cada sub-isla se hace bolita y sube volando hasta la isla,
     * que se la traga con un pequeño latido. Luego la isla dice «¡Listo!» y se cierra.
     */
    fun specialClose() {
        if (closing || card == null) return
        closing = true
        ui.removeCallbacks(autoClose)
        val top = host.studyPillCenter()
        val list = listOf(remindPill, addPill, panel, endPill, startPill).filter { it.visibility == View.VISIBLE }
        if (list.isEmpty()) { finishClose(); return }
        var left = list.size
        list.forEachIndexed { i, p ->
            // centro de la sub-isla, en coordenadas de la isla entera
            val y = subs.top + (if (p.parent === subs) 0 else (p.parent as View).top) + p.top + p.height / 2f
            p.flyInto(y - top, i * 110L) {
                host.studyAbsorb()
                if (--left == 0) finishClose()
            }
        }
    }

    private fun finishClose() {
        setWrap(0, false)
        subs.visibility = View.GONE
        if (added.isNotEmpty()) {
            hTitle.text = "¡Listo!"
            hSub.text = "Pausa bloqueará tus apps que distraen " +
                (if (card?.tomorrow == true) "mañana " else "") +
                added.joinToString(" y ") { "de ${Daily.fmt(it.first)} a ${Daily.fmt(it.second)}" }
        }
        ui.postDelayed({ host.studyFinished() }, if (added.isNotEmpty()) 1800 else 500)
    }

    /** Entrada de la cabecera al abrirse la isla (0..1). */
    fun enter(p: Float) {
        fun ease(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).let { it * it * it }
        fun seg(a: Float, b: Float) = ((p - a) / (b - a)).coerceIn(0f, 1f)
        val d = ctx.dp(22f)
        val c = seg(0f, 0.6f)
        val k = 0.4f + 0.6f * ease(c) + 0.14f * sin(Math.PI * c).toFloat()
        loomy.scaleX = k; loomy.scaleY = k; loomy.alpha = ease(seg(0f, 0.3f))
        loomy.rotation = -14f * (1f - ease(c))
        val t = ease(seg(0.15f, 0.75f))
        hTitle.alpha = t; hTitle.translationX = (1f - t) * d * 0.6f
        val t2 = ease(seg(0.3f, 0.9f))
        hSub.alpha = t2; hSub.translationX = (1f - t2) * d * 0.6f
    }

    companion object {
        const val AUTO_CLOSE_MS = 5_000L
        const val PILL = 0xFF3A3A3F.toInt()
        const val PILL_ON = 0xFF4A4A55.toInt()
        const val PANEL = 0xFF26252B.toInt()
        const val BOX = 0xFF35343B.toInt()
        const val BOX_ON = 0xFF2A1FD6.toInt()
        const val GREEN = 0xFF2DB52F.toInt()
        const val ORANGE = 0xFFE89A24.toInt()
        const val ORANGE_ON = 0xFFF2AC3E.toInt()
    }
}
