package app.cosmic.pages

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.cosmic.core.Globe
import app.cosmic.pages.PageLook.lettersOf
import app.cosmic.sky.globe
import app.cosmic.world.PhoneTheme
import app.cosmic.world.wornWith

/** What a page has to say at a glance: something short and big, how full its ring is, and a line below. */
class Reading(val value: CharSequence, val share: Float? = null, val line: CharSequence? = null)

/** A planet that turns slowly. */
class GlobeView(context: Context) : View(context) {
    var globe: Globe? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Its radius in dp, or null to fill the view. */
    var radius: Float? = null
    var pace = 1f

    private val scope = CanvasDrawScope()
    private var turned = 1.2f
    private var drawnAt = 0L
    private val fade = Paint().apply { blendMode = BlendMode.DST_IN }
    private var fadeFor = 0

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        followScenery()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        drawnAt = 0
        if (isVisible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val globe = globe ?: return
        val now = SystemClock.uptimeMillis()
        if (drawnAt != 0L) turned += ((now - drawnAt) / 1000f).coerceAtMost(0.1f) * 0.14f * pace
        drawnAt = now
        val density = resources.displayMetrics.density
        val around = when {
            globe.ring != null -> 1f / (globe.ring!!.outer * 1.05f)
            globe.kind == Globe.Kind.ECLIPSE -> 0.5f
            globe.kind == Globe.Kind.HOLE -> 0.4f
            else -> 0.86f
        }
        val r = radius?.times(density) ?: (minOf(width, height) / 2f * around)
        // Its light goes on for longer than there is room, and ends softly.
        val fades = radius == null && globe.kind == Globe.Kind.HOLE
        if (fades) canvas.saveLayer(null, null)
        scope.draw(Density(density), LayoutDirection.Ltr, ComposeCanvas(canvas), Size(width.toFloat(), height.toFloat())) {
            globe(globe, Offset(size.width / 2, size.height / 2), r, spin = turned)
        }
        if (fades) {
            if (width != fadeFor || fade.shader == null) {
                fadeFor = width
                fade.shader = RadialGradient(width / 2f, height / 2f, minOf(width, height) / 2f, intArrayOf(-1, -1, 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            }
            canvas.drawPaint(fade)
            canvas.restore()
        }
        if (pace > 0 && ValueAnimator.areAnimatorsEnabled()) postInvalidateDelayed(40)
    }
}

/** The planet of a page, in a ring that shows a share, with what the page has to say below. It stands in the list and scrolls away with it. */
class PageHero(context: Context, private var theme: PhoneTheme, private val planet: Globe, private val title: CharSequence) : View(context) {
    private val density = resources.displayMetrics.density
    private val scope = CanvasDrawScope()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 5 * density
    }
    private val big = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var line: StaticLayout? = null
    private var reading: Reading? = null
    private var shown = 0f
    private var grown = 1f
    private var turned = 1.2f
    private var drawnAt = 0L

    /** From the top to the line the big letters stand on. */
    private var base = 0f
    private val bounds = Rect()

    /** How high it is with what it says. The letters of every theme are as high as they look, so what is around them is always the same. */
    var room = 0
        private set(value) {
            if (field == value) return
            field = value
            requestLayout()
            onRoom?.invoke(value)
        }
    var onRoom: ((Int) -> Unit)? = null

    init {
        id = R.id.cosmic_hero
        followScenery()
        paint()
        write()
        if (ValueAnimator.areAnimatorsEnabled() && theme.motion.pace > 0) {
            grown = 0f
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 620
                interpolator = DecelerateInterpolator(2.2f)
                addUpdateListener {
                    grown = it.animatedValue as Float
                    invalidate()
                }
            }.start()
        }
    }

    fun follow(next: PhoneTheme) {
        theme = next
        paint()
        write()
    }

    fun say(next: Reading) {
        val from = shown
        reading = next
        write()
        contentDescription = listOfNotNull(title, next.value.takeIf(CharSequence::isNotEmpty), next.line).joinToString(". ")
        val to = next.share?.coerceIn(0f, 1f) ?: 0f
        if (from == to) return
        ValueAnimator.ofFloat(from, to).apply {
            duration = 700
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
        }.start()
    }

    private fun paint() {
        big.color = theme.ink.toArgb()
        small.color = theme.muted.toArgb()
        small.typeface = PageLook.body(context)
        small.textSize = 15 * resources.displayMetrics.scaledDensity
        if (theme.world.light) return
        // Readable over the bright parts of a cloud.
        big.setShadowLayer(12 * density, 0f, 0f, 0x66000000)
        small.setShadowLayer(8 * density, 0f, 0f, 0x73000000)
    }

    private fun write() {
        val wide = ((if (width > 0) width else resources.displayMetrics.widthPixels) - 48 * density).toInt()
        if (wide <= 0) return
        big.lettersOf(context, theme, 44f)
        val long = big.measureText(headline().toString())
        if (long > wide) big.textSize *= wide / long
        val told = listOfNotNull(title.takeIf { reading?.value?.isNotEmpty() != false }, reading?.line).joinToString(". ")
        line = StaticLayout.Builder.obtain(told, 0, told.length, small, wide).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END).build()
        headline().toString().let { big.getTextBounds(it, 0, it.length, bounds) }
        base = (CENTRE + RING + ABOVE) * density - bounds.top
        room = (base + lineTop() + (line?.height ?: 0) + BELOW * density).toInt()
        invalidate()
    }

    /** Some letters and old figures reach below the line. */
    private fun lineTop() = maxOf(bounds.bottom, 0) + BETWEEN * density

    private fun headline(): CharSequence = reading?.value?.takeIf(CharSequence::isNotEmpty) ?: title

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), room)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = write()

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        drawnAt = 0
        if (isVisible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (drawnAt != 0L) turned += ((now - drawnAt) / 1000f).coerceAtMost(0.1f) * 0.14f * theme.motion.pace
        drawnAt = now
        val x = width / 2f
        val y = CENTRE * density
        if (reading?.share != null) {
            val r = RING * density
            ring.color = theme.ink.copy(alpha = 0.16f).toArgb()
            canvas.drawCircle(x, y, r, ring)
            ring.color = theme.accent.toArgb()
            if (shown > 0.002f) canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 360 * shown, false, ring)
        }
        val radius = when {
            planet.kind == Globe.Kind.ECLIPSE -> 62f
            planet.ring != null -> 50f
            else -> 74f
        } * density * (0.25f + 0.75f * grown)
        val globe = if (planet.kind == Globe.Kind.ECLIPSE) planet.wornWith(theme.accent) else planet
        scope.draw(Density(density), LayoutDirection.Ltr, ComposeCanvas(canvas), Size(width.toFloat(), height.toFloat())) {
            globe(globe, Offset(x, y), radius, alpha = grown, spin = turned)
        }
        if (reading != null) {
            val head = headline().toString()
            canvas.drawText(head, x - big.measureText(head) / 2, base, big)
            line?.let {
                canvas.save()
                canvas.translate((width - it.width) / 2f, base + lineTop())
                it.draw(canvas)
                canvas.restore()
            }
        }
        if (theme.motion.pace > 0 && ValueAnimator.areAnimatorsEnabled()) postInvalidateDelayed(40)
    }

    companion object {
        /** Where the planet is from the top, and how wide its ring is, in dp. */
        private const val CENTRE = 112f
        private const val RING = 98f

        /** The room above the big letters, between them and the line, and below that, in dp. */
        private const val ABOVE = 24f
        private const val BETWEEN = 14f
        private const val BELOW = 24f

        private val kinds = listOf(Globe.Kind.BANDS, Globe.Kind.ROCK, Globe.Kind.ICE, Globe.Kind.BANDS, Globe.Kind.EARTH)

        /** The planet of the page that is [index]th in the list and known by [colour]. */
        fun planet(colour: Color, index: Int): Globe = Globe(
            kinds[index % 5], mix(colour, Color.White, 0.1f), mix(colour, Color(0xFF141022), 0.5f), mix(colour, Color.White, 0.7f),
            glow = colour, tilt = (index % 7 - 3) / 8f, open = 0.28f,
        )

        /** The same, for whoever doesn't know [Color]. */
        fun planet(colour: Int, index: Int): Globe = planet(Color(colour), index)

        /** The planet of what is about power. */
        fun eclipse(glow: Color) = Globe(Globe.Kind.ECLIPSE, Color(0xFF0C0B10), Color.Black, Color(0xFFFFF0DC), glow = glow)

        private fun mix(a: Color, b: Color, t: Float) =
            Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)
    }
}
