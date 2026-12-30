package app.cosmic.hue

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import app.cosmic.views.Letters

/** Told which colour somebody picked. */
fun interface OnPick {
    fun onPick(colour: Int)
}

/** One colour to pick, as a planet, with a ring round it when it is chosen and maybe its name below. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
internal class Swatch(context: Context, val colour: Int, name: CharSequence?, isNamed: Boolean, private val ink: Int, accent: Int) : TextView(context) {
    private val density = resources.displayMetrics.density
    private val ball = Ball()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        // Many accents are as pale as the glass of the day.
        color = if (Hues.isNight(context)) accent else ink
    }

    var isChosen = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        contentDescription = name ?: Hues.name(context, colour)
        isFocusable = true
        setPadding(0, (HIGH * density).toInt(), 0, 0)
        includeFontPadding = false
        gravity = Gravity.CENTER_HORIZONTAL
        maxLines = 1
        typeface = Letters.body(context)
        setTextColor(ink)
        textSize = 13f
        if (isNamed) {
            text = name
            setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        minHeight = ((if (isNamed) HIGH + 20 else HIGH) * density).toInt()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val x = width / 2f
        val y = HIGH / 2 * density
        val r = minOf(17 * density, x - 5 * density)
        ball.draw(canvas, x, y, r, colour, density)
        if (isChosen || isFocused && !isInTouchMode) canvas.drawCircle(x, y, r + 3.6f * density, ring)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = RadioButton::class.java.name
        info.isCheckable = true
        info.setChecked(if (isChosen) AccessibilityNodeInfo.CHECKED_STATE_TRUE else AccessibilityNodeInfo.CHECKED_STATE_FALSE)
    }

    private companion object {
        const val HIGH = 46f
    }
}

/**
 * Colours that are ready, as planets in rows. It is also the picker for what takes only some colours, such as calendars. What
 * is a choice but no colour, such as none at all, is written out above them.
 */
class ColourGrid @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val swatches = ArrayList<Swatch>()
    private val words = ArrayList<Word>()

    var onPick: OnPick? = null

    /** The colour with the ring, or null. */
    var chosen: Int? = null
        set(value) {
            field = value
            swatches.forEach { it.isChosen = it.colour == value }
            words.forEach { it.isChosen = it.colour == value }
        }

    init {
        orientation = VERTICAL
    }

    /** Fills it. Names are written below only when there are few colours and each has one, and are read out in any case. */
    @JvmOverloads
    fun show(colours: IntArray, names: Array<out CharSequence?>? = null, columns: Int = 0) {
        removeAllViews()
        swatches.clear()
        words.clear()
        val theme = Hues.theme(context)
        val ink = Hues.ink(context)
        val all = colours.toList().mapIndexed { i, colour -> colour to names?.getOrNull(i) }
        val (none, real) = all.partition { (colour, name) -> colour ushr 24 == 0 && name != null }
        if (none.isNotEmpty()) {
            val row = LinearLayout(context)
            none.forEachIndexed { i, (colour, name) ->
                val word = Word(context, colour, name!!, ink, theme.accent.toArgb(), theme.onAccent.toArgb())
                word.setOnClickListener { pick(colour) }
                words += word
                row.addView(word, LayoutParams(0, (40 * density).toInt(), 1f).apply { if (i > 0) marginStart = (8 * density).toInt() })
            }
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = (10 * density).toInt() })
        }
        val isNamed = real.size <= FEW && real.all { it.second != null }
        val across = when {
            columns > 0 -> columns
            !isNamed -> 6
            real.size % 3 == 0 && real.size % 4 != 0 -> 3
            else -> 4
        }
        real.chunked(across).forEach { some ->
            val row = LinearLayout(context)
            some.forEach { (colour, name) ->
                val swatch = Swatch(context, colour, name, isNamed, ink, theme.accent.toArgb())
                swatch.setOnClickListener { pick(colour) }
                swatches += swatch
                row.addView(swatch, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
            repeat(across - some.size) { row.addView(View(context), LayoutParams(0, 1, 1f)) }
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { if (isNamed) bottomMargin = (8 * density).toInt() })
        }
        chosen = chosen
    }

    private fun pick(colour: Int) {
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        chosen = colour
        onPick?.onPick(colour)
    }

    /** A choice that is no colour, on a pill. */
    @SuppressLint("ViewConstructor", "AppCompatCustomView")
    private class Word(context: Context, val colour: Int, name: CharSequence, private val ink: Int, accent: Int, private val onAccent: Int) : TextView(context) {
        private val pill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val plain = ink and 0xFFFFFF or (0x17 shl 24)
        private val full = accent

        var isChosen = false
            set(value) {
                field = value
                setTextColor(if (value) onAccent else ink)
                invalidate()
            }

        init {
            text = name
            textSize = 15f
            maxLines = 1
            gravity = Gravity.CENTER
            typeface = Letters.body(context)
            setTextColor(ink)
            isFocusable = true
        }

        override fun onDraw(canvas: Canvas) {
            pill.color = if (isChosen) full else plain
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, pill)
            super.onDraw(canvas)
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = RadioButton::class.java.name
            info.isCheckable = true
            info.setChecked(if (isChosen) AccessibilityNodeInfo.CHECKED_STATE_TRUE else AccessibilityNodeInfo.CHECKED_STATE_FALSE)
        }
    }

    private companion object {
        const val FEW = 12
    }
}
