package app.cosmic.hue

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.SweepGradient
import android.os.Bundle
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.animation.DecelerateInterpolator
import android.widget.SeekBar
import app.cosmic.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A small planet that is tinted. The moon on its orbit picks the colour, and a finger on the planet makes it paler, fuller or
 * darker: full to the right, light at the top.
 */
class OrbitView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    /** From 0 to 360, and from 0 to 1. */
    var hue = 0f
        private set
    var strength = 1f
        private set
    var light = 1f
        private set

    /** For what only knows hues: the colour of each. The planet is all of that colour then, and can't be made paler or darker. */
    var colourOf: ((Float) -> Int)? = null
        set(value) {
            field = value
            sweep = null
            invalidate()
        }

    /** Told while a finger moves. */
    var onMove: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val planet = RuntimeShader(PLANET)
    private val paint = Paint()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x59FFFFFF
    }
    private val moon = Moon(density)
    private val puck = Moon(density)
    private var sweep: SweepGradient? = null
    private var going: ValueAnimator? = null
    private var held = Held.NOTHING
    private var ticked = 0

    private enum class Held { NOTHING, MOON, PLANET }

    /** The hue as the moon shows it, which can be on its way. */
    private var shownHue = 0f
    private var shownStrength = 1f
    private var shownLight = 1f

    init {
        isFocusable = true
        contentDescription = context.getString(R.string.cosmic_hue_colour)
    }

    /** Goes to a colour, all the way round by the shorter side if [animate]. */
    fun show(hue: Float, strength: Float, light: Float, animate: Boolean = false) {
        if (this.hue == hue && this.strength == strength && this.light == light) return
        this.hue = hue
        this.strength = strength
        this.light = light
        going?.cancel()
        if (!animate || !isLaidOut) return settle()
        val fromHue = shownHue
        val turn = ((hue - fromHue + 540f) % 360f) - 180f
        val fromStrength = shownStrength
        val fromLight = shownLight
        going = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                val t = it.animatedValue as Float
                shownHue = (fromHue + turn * t + 360f) % 360f
                shownStrength = fromStrength + (strength - fromStrength) * t
                shownLight = fromLight + (light - fromLight) * t
                invalidate()
            }
            start()
        }
    }

    private fun settle() {
        shownHue = hue
        shownStrength = strength
        shownLight = light
        invalidate()
    }

    override fun onDetachedFromWindow() {
        going?.cancel()
        settle()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        var side = (SIZE * density).toInt()
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) side = minOf(side, MeasureSpec.getSize(widthSpec))
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) side = minOf(side, MeasureSpec.getSize(heightSpec))
        val wide = if (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(widthSpec) else side
        setMeasuredDimension(wide, side)
    }

    /** One dp of the drawing, which is smaller where there is less room. */
    private val unit get() = minOf(width, height) / SIZE

    private fun colourAt(hue: Float) = colourOf?.invoke(hue) ?: Hues.of(hue, 1f, 1f)

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val u = unit
        if (sweep == null) {
            val colours = if (colourOf == null) Hues.SPECTRUM else IntArray(13) { colourAt(it * 30f % 360f) }
            sweep = SweepGradient(0f, 0f, colours, null)
        }
        sweep?.setLocalMatrix(Matrix().apply {
            setRotate(-90f)
            postTranslate(x, y)
        })
        ring.shader = sweep
        ring.strokeWidth = WIDE * u
        canvas.drawCircle(x, y, ORBIT * u, ring)
        rim.strokeWidth = density
        canvas.drawCircle(x, y, (ORBIT + WIDE / 2) * u - density / 2, rim)
        canvas.drawCircle(x, y, (ORBIT - WIDE / 2) * u + density / 2, rim)

        val whole = colourOf?.invoke(shownHue)
        planet.setFloatUniform("uAt", x, y)
        planet.setFloatUniform("uR", GLOBE * u)
        planet.setFloatUniform("uHue", shownHue / 360f)
        planet.setFloatUniform("uAll", if (whole == null) 0f else 1f)
        planet.setFloatUniform("uTint", Color.red(whole ?: 0) / 255f, Color.green(whole ?: 0) / 255f, Color.blue(whole ?: 0) / 255f)
        paint.shader = planet
        val far = GLOBE * GLOW * u
        canvas.drawRect(x - far, y - far, x + far, y + far, paint)

        if (whole == null) {
            val down = 1 - 2 * shownLight
            val across = (2 * shownStrength - 1) * sqrt((1 - down * down).coerceAtLeast(0f))
            puck.draw(canvas, x + across * GLOBE * u, y + down * GLOBE * u, 13 * u, Hues.of(shownHue, shownStrength, shownLight), plain = true)
        }
        val angle = shownHue / 180f * PI.toFloat()
        moon.draw(canvas, x + sin(angle) * ORBIT * u, y - cos(angle) * ORBIT * u, 15 * u, colourAt(shownHue))
        if (isFocused && !isInTouchMode) canvas.drawCircle(x, y, (ORBIT + WIDE) * u, rim)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = (event.x - width / 2f) / unit
        val y = (event.y - height / 2f) / unit
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val away = hypot(x, y)
                held = when {
                    !isEnabled || away > ORBIT + REACH -> Held.NOTHING
                    away > ORBIT - REACH -> Held.MOON
                    colourOf == null -> Held.PLANET
                    else -> Held.NOTHING
                }
                if (held == Held.NOTHING) return false
                going?.cancel()
                settle()
                // What it is in may scroll, but not while the moon is moved.
                parent?.requestDisallowInterceptTouchEvent(true)
                follow(x, y)
            }
            MotionEvent.ACTION_MOVE -> if (held != Held.NOTHING) follow(x, y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = Held.NOTHING
        }
        return true
    }

    private fun follow(x: Float, y: Float) {
        if (held == Held.MOON) {
            hue = (atan2(x, -y) / PI.toFloat() * 180f + 360f) % 360f
            val tick = (hue / 15f).toInt()
            if (tick != ticked) performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
            ticked = tick
        } else {
            val away = hypot(x, y) / GLOBE
            val down = y / GLOBE / away.coerceAtLeast(1f)
            val across = x / GLOBE / away.coerceAtLeast(1f)
            light = ((1 - down) / 2).coerceIn(0f, 1f)
            strength = ((across / sqrt((1 - down * down).coerceAtLeast(1e-4f))).coerceIn(-1f, 1f) + 1) / 2
        }
        settle()
        onMove()
    }

    private fun turn(by: Float): Boolean {
        if (!isEnabled) return false
        going?.cancel()
        hue = (hue + by + 360f) % 360f
        settle()
        onMove()
        return true
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PLUS -> turn(STEP)
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MINUS -> turn(-STEP)
        else -> super.onKeyDown(code, event)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, 359f, hue.roundToInt().coerceAtMost(359).toFloat())
        if (!isEnabled) return
        info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
        info.addAction(AccessibilityAction.ACTION_SET_PROGRESS)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> turn(STEP)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> turn(-STEP)
        AccessibilityAction.ACTION_SET_PROGRESS.id ->
            arguments?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, -1f)?.takeIf { it >= 0 }?.let { if (abs(it - hue) < 0.5f) false else turn(it - hue) } ?: false
        else -> super.performAccessibilityAction(action, arguments)
    }

    private companion object {
        /** All in dp of the full size. */
        const val SIZE = 286f
        const val ORBIT = 123f
        const val WIDE = 13f
        const val GLOBE = 81f
        const val REACH = 26f

        /** How far the glow round the planet goes, in its radius. */
        const val GLOW = 1.25f
        const val STEP = 10f

        const val PLANET = """
            uniform float2 uAt;
            uniform float uR;
            uniform float uHue;
            uniform float uAll;
            uniform float3 uTint;

            float3 hsv(float h, float s, float v) {
                float3 k = mod(float3(5.0, 3.0, 1.0) + h * 6.0, 6.0);
                return v - v * s * clamp(min(k, 4.0 - k), 0.0, 1.0);
            }
            half4 main(float2 p) {
                float2 q = (p - uAt) / uR;
                float d = length(q);
                float z = sqrt(max(0.0, 1.0 - d * d));
                float across = clamp(q.x / sqrt(max(0.0001, 1.0 - q.y * q.y)), -1.0, 1.0);
                float up = clamp((1.0 - q.y) * 0.5, 0.0, 1.0);
                float3 c = mix(hsv(uHue, (across + 1.0) * 0.5, up), uTint * (0.42 + 0.66 * clamp(0.62 * z - 0.42 * q.x - 0.62 * q.y, 0.0, 1.0)), uAll);
                float band = sin((q.y * 0.95 + q.x * 0.22) * 15.0 + sin(q.x * 3.1 + q.y * 4.0) * 0.9) * 0.5 + sin((q.y + q.x * 0.24) * 37.0 + 1.3) * 0.22;
                c *= 0.86 + 0.14 * min(1.0, z * 2.1);
                c += band * 0.05 * z * (0.35 + 0.65 * up);
                float2 s = q - float2(-0.45, -0.52);
                c += exp(-dot(s, s) / 0.05) * 0.18;
                float edge = 1.0 - z;
                c += edge * edge * edge * edge * edge * (0.055 + 0.31 * clamp((-0.5 * q.x - 0.85 * q.y) * 1.4 + 0.15, 0.0, 1.0));
                float on = 1.0 - smoothstep(1.0 - 0.75 / uR, 1.0 + 0.75 / uR, d);
                float3 air = mix(hsv(uHue, 0.62, 1.0), uTint, uAll);
                float glow = exp(-max(d - 1.0, 0.0) * 13.0) * 0.55 * clamp(1.0 - (d - 1.0) / 0.24, 0.0, 1.0) * (1.0 - on);
                return half4(half3(clamp(c, 0.0, 1.0) * on + air * glow), half(on + glow));
            }
        """
    }
}
