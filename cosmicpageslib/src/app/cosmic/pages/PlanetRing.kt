package app.cosmic.pages

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.SeekBar
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.cosmic.core.Globe
import app.cosmic.sky.globe
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Planets that stand in a ring round whoever looks at them. Dragged, the ring turns; let go, it comes to rest with one of them in front. */
class PlanetRing(context: Context, private val planets: List<Globe>, private val names: List<CharSequence>) : View(context) {
    /** Called when another planet comes to the front. */
    var onFront: (Int) -> Unit = {}
    var onOpen: (Int) -> Unit = {}
    var pace = 1f

    /** The planet in front, counted on without end when the ring goes round. */
    private var at = 0f
    var front = 0
        private set

    private val scope = CanvasDrawScope()
    private var rest: ValueAnimator? = null
    private var turned = 1.2f
    private var drawnAt = 0L
    private val scale get() = width / WIDE
    private val places = Array(planets.size) { FloatArray(3) }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            rest?.cancel()
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            parent.requestDisallowInterceptTouchEvent(true)
            go(at + distanceX / (STEP * scale))
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            settle((at - velocityX / (STEP * scale) * 0.16f).roundToInt())
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val hit = planets.indices.filter { hypot(e.x - places[it][0], e.y - places[it][1]) < maxOf(places[it][2], 26 * scale) }.maxByOrNull { places[it][2] } ?: return false
            if (hit == front) onOpen(hit) else settle(nearest(hit))
            return true
        }
    })

    init {
        followScenery()
        isFocusable = true
        say()
    }

    /** Brings the planet [index] to the front at once. */
    fun show(index: Int) {
        at = index.toFloat()
        front = index
        say()
        invalidate()
    }

    private fun nearest(index: Int): Int {
        val away = Math.floorMod(index - front, planets.size)
        return at.roundToInt() + if (away > planets.size / 2) away - planets.size else away
    }

    private fun go(to: Float) {
        at = to
        val next = Math.floorMod(to.roundToInt(), planets.size)
        if (next != front) {
            front = next
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
            say()
            onFront(next)
        }
        invalidate()
    }

    private fun say() {
        contentDescription = names.getOrNull(front)
    }

    private fun settle(to: Int) {
        rest?.cancel()
        rest = ValueAnimator.ofFloat(at, to.toFloat()).apply {
            duration = 420
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { go(it.animatedValue as Float) }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val taken = gestures.onTouchEvent(event)
        if ((event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) && rest?.isRunning != true) settle(at.roundToInt())
        return taken || super.onTouchEvent(event)
    }

    override fun getAccessibilityClassName(): CharSequence = SeekBar::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> settle(at.roundToInt() + 1)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> settle(at.roundToInt() - 1)
            AccessibilityNodeInfo.ACTION_CLICK -> onOpen(front)
            else -> return super.performAccessibilityAction(action, arguments)
        }
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wide = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(wide, (HIGH * wide / WIDE).toInt())
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        drawnAt = 0
        if (isVisible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (drawnAt != 0L) turned += ((now - drawnAt) / 1000f).coerceAtMost(0.1f) * 0.14f * pace
        drawnAt = now
        val near = FloatArray(planets.size) { i -> (cos((i - at) / planets.size * 2 * PI.toFloat()) + 1) / 2 }
        scope.draw(Density(scale), LayoutDirection.Ltr, ComposeCanvas(canvas), Size(width.toFloat(), height.toFloat())) {
            planets.indices.sortedBy { near[it] }.forEach { i ->
                val d = near[i]
                val planet = planets[i]
                // The farthest one is behind the one in front.
                val round = FRONT * lerp(0.17f, 1f, d * d * d * d)
                val x = 195 + sin((i - at) / planets.size * 2 * PI.toFloat()) * lerp(118f, 178f, d)
                val y = 214 + d * d * d * 172 - TOP
                val share = when {
                    planet.ring != null -> 0.62f
                    planet.kind == Globe.Kind.ECLIPSE -> 0.8f
                    else -> 1f
                }
                places[i][0] = x * scale
                places[i][1] = y * scale
                places[i][2] = round * scale
                globe(planet, Offset(x * scale, y * scale), round * share * scale, alpha = lerp(0.75f, 1f, d), spin = turned + i)
            }
        }
        if (pace > 0 && ValueAnimator.areAnimatorsEnabled()) postInvalidateDelayed(32)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private companion object {
        /** The screen the ring was drawn for, and the part of it that this is. */
        const val WIDE = 390f
        const val TOP = 170f
        const val HIGH = 350f
        const val FRONT = 118f

        /** How far a finger goes from one planet to the next. */
        const val STEP = 150f
    }
}
