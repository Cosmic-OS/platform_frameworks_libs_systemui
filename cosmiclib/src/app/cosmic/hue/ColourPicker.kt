package app.cosmic.hue

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Parcel
import android.os.Parcelable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import app.cosmic.R
import app.cosmic.views.Letters
import app.cosmic.views.Segments
import kotlin.math.roundToInt

/**
 * The colour picker of the whole phone. A colour is picked by tinting a small planet, with sliders, from colours that are ready,
 * or by its code, and those of the theme and the last ones are always at hand. It has no background, as it stands on glass.
 *
 * [ColourDialog] shows it by itself. What takes only some colours has [ColourGrid], and what knows only hues has [OrbitView].
 */
class ColourPicker @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    /** Told of every change, also while a finger moves. */
    var onPick: OnPick? = null

    /** Whether the colour may be see-through. */
    var opacity = false
        set(value) {
            if (field == value) return
            field = value
            code.filters = codeFilters()
            if (!value) opaque = 255
            build()
        }

    /** What the colour is for, in small letters below its name. */
    var label: CharSequence? = null
        set(value) {
            field = value
            what.text = value
            what.visibility = if (value.isNullOrEmpty()) GONE else VISIBLE
        }

    /** The colour, which is opaque unless [opacity] says otherwise. */
    var colour: Int
        get() = now
        set(value) {
            val next = if (opacity) value else value or (0xFF shl 24)
            before = next
            take(next, animate = false)
        }

    private val density = resources.displayMetrics.density
    private val theme = Hues.theme(context)
    private val ink = Hues.ink(context)
    private val faint = ink and 0xFFFFFF or (0xA8 shl 24)
    private val well = ink and 0xFFFFFF or (0x17 shl 24)

    /** Kept apart from the colour, as grey has no hue and black no strength, and both would be lost on the way there. */
    private var hue = 0f
    private var strength = 0f
    private var light = 1f
    private var opaque = 255
    private var now = Ball.WHITE
    private var before = Ball.WHITE
    private var way = Way.PLANET

    private enum class Way(val label: Int) { PLANET(R.string.cosmic_hue_planet), SLIDERS(R.string.cosmic_hue_sliders), COLOURS(R.string.cosmic_hue_colours) }

    private val name = text(22f, ink)
    private val what = text(14f, faint)
    private val halves = Halves(context)
    private val code = EditText(context)
    private val body = FrameLayout(context)
    private val near = ArrayList<Swatch>()
    private var orbit: OrbitView? = null
    private var grid: ColourGrid? = null
    private val sliders = ArrayList<Pair<TintSlider, TextView>>()

    init {
        orientation = VERTICAL
        // Or the code would have the focus, and the keyboard with it.
        isFocusableInTouchMode = true
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS
        defaultFocusHighlightEnabled = false
        addView(head(), row())
        val ways = Way.entries.map { context.getString(it.label) }
        addView(Segments(context, ways, way.ordinal, theme, ink) {
            way = Way.entries[it]
            build()
            true
        }, row(16))
        addView(body, row(14))
        addView(nearby(), row(10))
        what.visibility = GONE
        build()
    }

    private fun dp(size: Int) = (size * density).roundToInt()

    private fun row(top: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun text(size: Float, colour: Int) = TextView(context).apply {
        textSize = size
        setTextColor(colour)
        typeface = Letters.body(context)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun head(): View {
        val names = LinearLayout(context)
        names.orientation = VERTICAL
        name.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        names.addView(name)
        names.addView(what)

        code.apply {
            background = null
            setPadding(dp(8), 0, dp(14), 0)
            textSize = 15f
            setTextColor(ink)
            typeface = Letters.body(context)
            letterSpacing = 0.03f
            textDirection = TEXT_DIRECTION_LTR
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = codeFilters()
            contentDescription = context.getString(R.string.cosmic_hue_code)
            gravity = Gravity.CENTER_VERTICAL
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (!hasFocus()) return
                    Hues.read(s.toString(), opacity)?.takeIf { it != colour }?.let { take(it, animate = true, tell = true) }
                }
            })
            setOnEditorActionListener { _, _, _ ->
                this@ColourPicker.requestFocus()
                true
            }
            setOnFocusChangeListener { _, has ->
                if (has) return@setOnFocusChangeListener
                context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
                write()
            }
        }
        halves.setOnClickListener { take(before, animate = true, tell = true) }

        val pill = LinearLayout(context)
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.background = GradientDrawable().apply {
            cornerRadius = 20 * density
            setColor(well)
        }
        pill.addView(halves, LayoutParams(dp(38), dp(40)))
        pill.addView(code, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)))

        val head = LinearLayout(context)
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(names, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
        head.addView(pill)
        return head
    }

    private fun codeFilters() = arrayOf(
        InputFilter { from, start, end, _, _, _ -> from.subSequence(start, end).filter { it == '#' || it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } },
        InputFilter.LengthFilter(if (opacity) 9 else 7),
    )

    /** The colours of the theme, and the last ones if there are any. */
    private fun nearby(): View {
        val recent = Hues.recent(context)
        val box = LinearLayout(context)
        box.orientation = VERTICAL
        box.addView(View(context).apply { setBackgroundColor(well) }, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))
        val titles = LinearLayout(context)
        titles.addView(text(14f, faint).apply { setText(R.string.cosmic_hue_theme) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 4f))
        titles.addView(text(14f, faint).apply { if (recent.isNotEmpty()) setText(R.string.cosmic_hue_recent) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 3f))
        box.addView(titles, row(10))
        val row = LinearLayout(context)
        val themed = Hues.ofTheme(theme)
        for (i in 0 until 7) {
            val colour = if (i < 4) themed.getOrNull(i) else recent.getOrNull(i - 4)
            val item = if (colour == null) View(context) else Swatch(context, colour, null, false, ink, theme.accent.toArgb()).also { swatch ->
                swatch.setOnClickListener { take(colour, animate = true, tell = true) }
                near += swatch
            }
            row.addView(item, LayoutParams(0, dp(46), 1f))
        }
        box.addView(row, row(2))
        return box
    }

    private fun build() {
        body.removeAllViews()
        sliders.clear()
        orbit = null
        grid = null
        val view: View = when (way) {
            Way.PLANET -> OrbitView(context).also { planet ->
                orbit = planet
                planet.onMove = {
                    hue = planet.hue
                    strength = planet.strength
                    light = planet.light
                    mixed()
                }
            }
            Way.SLIDERS -> LinearLayout(context).also { box ->
                box.orientation = VERTICAL
                slider(box, R.string.cosmic_hue_colour) { hue = it * 359.9f }
                slider(box, R.string.cosmic_hue_strength) { strength = it }
                slider(box, R.string.cosmic_hue_light) { light = it }
                if (opacity) slider(box, R.string.cosmic_hue_opacity) { opaque = (it * 255).roundToInt() }
            }
            Way.COLOURS -> ColourGrid(context).also { ready ->
                grid = ready
                ready.show(Hues.READY, columns = 8)
                ready.onPick = OnPick { take(it, animate = false, tell = true) }
            }
        }
        // All ways are equally high, or everything would jump.
        body.minimumHeight = dp(286)
        body.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
        show(animate = false)
    }

    private fun slider(box: LinearLayout, title: Int, onMove: (Float) -> Unit) {
        val line = LinearLayout(context)
        val value = text(15f, faint)
        line.addView(text(15f, ink).apply { setText(title) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        line.addView(value)
        line.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val slider = TintSlider(context)
        slider.contentDescription = context.getString(title)
        slider.onMove = {
            onMove(it)
            mixed()
        }
        box.addView(line, row(if (box.childCount == 0) 0 else 10))
        box.addView(slider, row())
        sliders += slider to value
    }

    /** Takes a whole colour, from a drop, a code or whoever opened this. */
    private fun take(next: Int, animate: Boolean, tell: Boolean = false) {
        val parts = FloatArray(3)
        Color.colorToHSV(next, parts)
        if (parts[1] > 0 && parts[2] > 0) hue = parts[0]
        if (parts[2] > 0) strength = parts[1]
        light = parts[2]
        opaque = if (opacity) next ushr 24 else 255
        changed(if (opacity) next else next or (0xFF shl 24), animate, tell)
    }

    /** Goes on with what the planet or the sliders were moved to. */
    private fun mixed() = changed(Color.HSVToColor(opaque, floatArrayOf(hue, strength, light)), animate = false, tell = true)

    private fun changed(next: Int, animate: Boolean, tell: Boolean) {
        now = next
        show(animate)
        if (tell) onPick?.onPick(next)
    }

    private fun show(animate: Boolean) {
        name.text = Hues.name(context, now)
        halves.show(before, now)
        if (!code.hasFocus()) write()
        near.forEach { it.isChosen = it.colour == now }
        grid?.chosen = now
        orbit?.show(hue, strength, light, animate)
        orbit?.stateDescription = name.text
        if (sliders.isEmpty()) return
        val solid = now or (0xFF shl 24)
        val bright = light.coerceAtLeast(0.35f)
        fun set(i: Int, at: Float, colours: IntArray, knob: Int, says: String) {
            val (slider, value) = sliders[i]
            slider.show(at, colours, knob)
            slider.stateDescription = says
            value.text = says
        }
        fun percent(part: Float) = "${(part * 100).roundToInt()}%"
        set(0, hue / 359.9f, Hues.SPECTRUM, Hues.of(hue, 1f, 1f), "${hue.roundToInt()}°")
        set(1, strength, intArrayOf(Hues.of(hue, 0f, bright), Hues.of(hue, 1f, bright)), solid, percent(strength))
        set(2, light, intArrayOf(Ball.BLACK, Hues.of(hue, strength, 1f)), solid, percent(light))
        if (opacity) set(3, opaque / 255f, intArrayOf(now and 0xFFFFFF, solid), solid, percent(opaque / 255f))
    }

    private fun write() {
        val text = Hues.code(now, opacity)
        if (code.text.toString() != text) code.setText(text)
    }

    /** Keeps the colour among the last ones. To be called when somebody is done. */
    fun remember() = Hues.remember(context, now)

    override fun onSaveInstanceState(): Parcelable = Saved(super.onSaveInstanceState(), now, before)

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state !is Saved) return super.onRestoreInstanceState(state)
        super.onRestoreInstanceState(state.superState)
        before = state.before
        take(state.now, animate = false)
    }

    private class Saved(from: Parcelable?, val now: Int, val before: Int) : BaseSavedState(from) {
        override fun writeToParcel(out: Parcel, flags: Int) {
            super.writeToParcel(out, flags)
            out.writeInt(now)
            out.writeInt(before)
        }
    }

    /** The colour from before beside the new one. A touch goes back to it. */
    @SuppressLint("ViewConstructor")
    private inner class Halves(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var old = 0
        private var new = 0

        init {
            contentDescription = context.getString(R.string.cosmic_hue_before)
        }

        fun show(old: Int, new: Int) {
            this.old = old
            this.new = new
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val r = 14 * density
            val x = width / 2f
            val y = height / 2f
            paint.style = Paint.Style.FILL
            paint.color = old
            canvas.drawArc(x - r, y - r, x + r, y + r, 90f, 180f, true, paint)
            paint.color = new
            canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 180f, true, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            paint.color = 0x8CFFFFFF.toInt()
            canvas.drawCircle(x, y, r - paint.strokeWidth / 2, paint)
        }
    }
}
