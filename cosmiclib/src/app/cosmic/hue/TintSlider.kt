package app.cosmic.hue

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Bundle
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.widget.SeekBar
import kotlin.math.abs
import kotlin.math.roundToInt

/** A slider whose track shows what each place on it makes of the colour. */
class TintSlider @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val track = HueTrack(density)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var colours = Hues.SPECTRUM
    private var knob = 0
    private var downX = 0f
    private var downY = 0f
    private var held = false

    /** From 0 to 1. */
    var at = 0f
        private set

    /** Told while a finger moves. */
    var onMove: (Float) -> Unit = {}

    init {
        isFocusable = true
    }

    fun show(at: Float, colours: IntArray, knob: Int) {
        this.at = at
        this.colours = colours
        this.knob = knob
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(getDefaultSize(0, widthSpec), resolveSize((48 * density).toInt(), heightSpec))

    private val isFlipped get() = layoutDirection == LAYOUT_DIRECTION_RTL

    override fun onDraw(canvas: Canvas) = track.draw(
        canvas, 0f, width.toFloat(), height / 2f, HIGH * density,
        if (isFlipped) colours.reversedArray() else colours, if (isFlipped) 1 - at else at, knob,
    )

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                held = false
            }
            // Until it goes sideways, it may be the page that is moved.
            MotionEvent.ACTION_MOVE -> {
                if (!held && abs(event.x - downX) > slop && abs(event.x - downX) > abs(event.y - downY)) {
                    held = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (held) follow(event.x)
            }
            MotionEvent.ACTION_UP -> if (!held) follow(event.x)
        }
        return true
    }

    private fun follow(x: Float) {
        val r = HIGH * density / 2
        val along = ((x - r) / (width - 2 * r)).coerceIn(0f, 1f)
        move(if (isFlipped) 1 - along else along)
    }

    private fun move(to: Float): Boolean {
        if (!isEnabled) return false
        at = to.coerceIn(0f, 1f)
        invalidate()
        onMove(at)
        return true
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean = when (code) {
        KeyEvent.KEYCODE_DPAD_RIGHT -> move(at + if (isFlipped) -STEP else STEP)
        KeyEvent.KEYCODE_DPAD_LEFT -> move(at + if (isFlipped) STEP else -STEP)
        else -> super.onKeyDown(code, event)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, (at * 100).roundToInt().toFloat())
        if (!isEnabled) return
        info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
        info.addAction(AccessibilityAction.ACTION_SET_PROGRESS)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> move(at + STEP)
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> move(at - STEP)
        AccessibilityAction.ACTION_SET_PROGRESS.id ->
            arguments?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, -1f)?.takeIf { it >= 0 }?.let { move(it / 100) } ?: false
        else -> super.performAccessibilityAction(action, arguments)
    }

    private companion object {
        const val HIGH = 34f
        const val STEP = 0.05f
    }
}
