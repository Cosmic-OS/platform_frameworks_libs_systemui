package app.cosmic.views

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import app.cosmic.world.PhoneTheme

/** One of a few, side by side, with a pill that slides to the one that is chosen. [ink] is what text on its card is written in. */
@SuppressLint("ViewConstructor")
class Segments(context: Context, names: List<CharSequence>, private var at: Int, theme: PhoneTheme, private val ink: Int, private val onChoose: (Int) -> Boolean) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink and 0xFFFFFF or (0x17 shl 24) }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.accent.toArgb() }
    private val onPill = theme.onAccent.toArgb()
    private var shown = at.toFloat()

    init {
        setWillNotDraw(false)
        minimumHeight = (44 * density).toInt()
        val inset = (4 * density).toInt()
        setPadding(inset, inset, inset, inset)
        names.forEachIndexed { i, name ->
            val item = object : TextView(context) {
                override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(info)
                    info.className = RadioButton::class.java.name
                    info.isCheckable = true
                    info.setChecked(if (at == i) AccessibilityNodeInfo.CHECKED_STATE_TRUE else AccessibilityNodeInfo.CHECKED_STATE_FALSE)
                }
            }
            item.text = name
            item.textSize = 15f
            item.typeface = Letters.body(context)
            item.gravity = Gravity.CENTER
            item.maxLines = 1
            item.setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, TypedValue.COMPLEX_UNIT_SP)
            item.setPadding(inset, 0, inset, 0)
            item.setOnClickListener { choose(i) }
            addView(item, LayoutParams(0, (36 * density).toInt(), 1f))
        }
        paint()
    }

    private fun choose(next: Int) {
        if (next == at || !onChoose(next)) return
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        val from = if (at < 0) next.toFloat() else shown
        at = next
        paint()
        ValueAnimator.ofFloat(from, next.toFloat()).apply {
            duration = 260
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
        }.start()
    }

    private fun paint() {
        for (i in 0 until childCount) (getChildAt(i) as TextView).setTextColor(if (i == at) onPill else ink)
    }

    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, track)
        if (at < 0 || childCount == 0) return
        val wide = (width - paddingLeft - paddingRight) / childCount.toFloat()
        val place = if (layoutDirection == LAYOUT_DIRECTION_RTL) childCount - 1 - shown else shown
        val left = paddingLeft + wide * place
        canvas.drawRoundRect(left, paddingTop.toFloat(), left + wide, (height - paddingBottom).toFloat(), r, r, pill)
    }
}
