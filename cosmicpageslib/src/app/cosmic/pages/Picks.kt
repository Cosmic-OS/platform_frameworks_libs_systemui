package app.cosmic.pages

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import app.cosmic.core.Globe
import app.cosmic.hue.BallDrawable
import app.cosmic.hue.ColourDialog
import app.cosmic.hue.Hues
import app.cosmic.views.Segments
import app.cosmic.world.PhoneTheme
import app.cosmic.world.Tint
import app.cosmic.world.World
import app.cosmic.world.Worlds
import app.cosmic.world.wornWith
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** A setting with everything there is to pick in sight. */
abstract class PicksPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {
    init {
        layoutResource = R.layout.cosmic_picks
        isSelectable = false
        isPersistent = false
    }

    /** Made anew whenever the row is shown, as it is cheap and nothing can be out of date then. */
    protected abstract fun picks(theme: PhoneTheme): View

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val room = holder.findViewById(R.id.cosmic_picks) as FrameLayout
        room.removeAllViews()
        room.addView(picks(PageLook.theme(context)), FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    protected fun dp(size: Int) = (size * context.resources.displayMetrics.density).toInt()
}

/** One of a few, side by side, with a pill that slides to the one that is chosen. */
class ChoicePreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : PicksPreference(context, attrs) {
    var names: List<CharSequence> = emptyList()
    var values: List<String> = emptyList()

    private var chosen: String? = null

    /** The value that is chosen, or null if it is none of these. */
    var value: String?
        get() = chosen
        set(value) {
            if (chosen == value) return
            chosen = value
            notifyChanged()
        }

    init {
        context.obtainStyledAttributes(attrs, R.styleable.ChoicePreference).apply {
            names = getTextArray(R.styleable.ChoicePreference_android_entries)?.toList().orEmpty()
            values = getTextArray(R.styleable.ChoicePreference_android_entryValues)?.map(CharSequence::toString).orEmpty()
            recycle()
        }
    }

    override fun picks(theme: PhoneTheme): View = Segments(context, names, values.indexOf(value), theme, PageLook.cardInk(context)) { at ->
        val next = values[at]
        if (next == value || !callChangeListener(next)) return@Segments false
        // The pill is on its way already, and a new row would stop it.
        chosen = next
        true
    }
}

/** Something to pick with its name below: a planet, or a drop of colour. */
private class Pick(context: Context, private val isChosen: Boolean, theme: PhoneTheme, name: CharSequence, high: Int, picture: View, onClick: () -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = theme.accent.toArgb()
    }
    private val high = high * density

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setWillNotDraw(false)
        addView(picture, LayoutParams(MATCH_PARENT, (high * density).toInt()))
        val label = TextView(context)
        label.text = name
        label.textSize = 13.5f
        label.maxLines = 1
        label.gravity = Gravity.CENTER
        label.typeface = PageLook.body(context)
        label.setTextColor(PageLook.cardInk(context))
        label.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        addView(label, LayoutParams(MATCH_PARENT, (22 * density).toInt()))
        contentDescription = name
        isFocusable = true
        setOnClickListener { onClick() }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = RadioButton::class.java.name
        info.isCheckable = true
        info.setChecked(if (isChosen) AccessibilityNodeInfo.CHECKED_STATE_TRUE else AccessibilityNodeInfo.CHECKED_STATE_FALSE)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (isChosen) canvas.drawCircle(width / 2f, high / 2, high / 2 - 2 * density, ring)
    }
}

/** The eight themes as their planets. */
class WorldsPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : PicksPreference(context, attrs) {
    var onChoose: (World) -> Unit = { PhoneTheme.ask(context.contentResolver, it) }

    override fun picks(theme: PhoneTheme): View {
        val worn = theme.world.id
        val grid = LinearLayout(context)
        grid.orientation = LinearLayout.VERTICAL
        Worlds.all.chunked(4).forEachIndexed { i, some ->
            val row = LinearLayout(context)
            some.forEach { world ->
                val picture = GlobeView(context)
                val globe = world.globe
                picture.globe = globe.wornWith(world.accent)
                picture.pace = theme.motion.pace
                picture.radius = 23f * when {
                    globe.ring != null -> 0.6f
                    globe.kind == Globe.Kind.HOLE -> 0.5f
                    globe.kind == Globe.Kind.ECLIPSE -> 0.72f
                    else -> 0.94f
                }
                row.addView(Pick(context, world.id == worn, theme, world.name, 64, picture) { if (world.id != worn) onChoose(world) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            grid.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = if (i == 0) 0 else dp(10) })
        }
        return grid
    }
}

/** The colours the theme can be worn in. */
class TintsPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : PicksPreference(context, attrs) {
    var onChoose: (Tint) -> Unit = { PhoneTheme.askLook(context.contentResolver, tint = it) }

    override fun picks(theme: PhoneTheme): View {
        val worn = PhoneTheme.read(context.contentResolver)
        val row = LinearLayout(context)
        Worlds.byId(worn.world.id).tints.forEach { tint ->
            row.addView(
                Pick(context, tint.accent.toArgb() == worn.accent.toArgb(), theme, context.getString(tint.name), 50, Drop(context, tint)) { onChoose(tint) },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
            )
        }
        return row
    }

    /** A drop of the colour, half of it the gas that goes along. */
    private class Drop(context: Context, private val tint: Tint) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            val r = height / 2f - 7 * resources.displayMetrics.density
            val x = width / 2f
            val y = height / 2f
            paint.color = tint.accent.toArgb()
            canvas.drawCircle(x, y, r, paint)
            val colours = listOfNotNull(tint.shell, tint.heart).map(Color::toArgb)
            colours.forEachIndexed { i, colour ->
                paint.color = colour
                canvas.drawArc(x - r, y - r, x + r, y + r, 60f + i * 90f, 90f, true, paint)
            }
        }
    }
}

/** A setting that is a colour. The row shows it as a small planet, and a touch opens the picker of the phone. It is kept as a number. */
class ColourPreference @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : Preference(context, attrs) {
    /** Whether the colour may be see-through. */
    var opacity = false

    private var picked = Worlds.all.first().accent.toArgb()
    private var dialog: ColourDialog? = null

    var colour: Int
        get() = picked
        set(value) {
            if (picked == value) return
            picked = value
            persistInt(value)
            notifyChanged()
        }

    init {
        widgetLayoutResource = R.layout.cosmic_colour
    }

    override fun getSummary(): CharSequence? = super.getSummary() ?: Hues.name(context, picked)

    override fun onGetDefaultValue(from: TypedArray, index: Int): Any = from.getColor(index, picked)

    override fun onSetInitialValue(default: Any?) {
        picked = getPersistedInt(default as? Int ?: picked)
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        (holder.findViewById(R.id.cosmic_colour) as ImageView).setImageDrawable(BallDrawable(picked, context.resources.displayMetrics.density))
    }

    override fun onClick() {
        if (dialog?.isShowing == true) return
        dialog = ColourDialog(context, title, picked, opacity) { if (callChangeListener(it)) colour = it }.also { it.show() }
    }

    override fun onDetached() {
        super.onDetached()
        dialog?.dismiss()
        dialog = null
    }
}

/** Makes Material's dialogs of the glass of the system's. They bring a background of their own, which no style can change. */
class GlassDialogBuilder(context: Context) : MaterialAlertDialogBuilder(context) {
    init {
        ColourDialog.glass(context)?.let {
            setBackground(it)
            // The glass has room round it already.
            val side = (SIDE * context.resources.displayMetrics.density).toInt()
            setBackgroundInsetStart(side)
            setBackgroundInsetEnd(side)
        }
    }

    private companion object {
        /** In dp. */
        const val SIDE = 8
    }
}

/** The glass of the system's dialogs behind a dialog or a menu that is made with Compose. It frosts what is behind its window. */
fun Modifier.systemGlass(corner: Dp): Modifier = this then SystemGlass(corner)

private data class SystemGlass(val corner: Dp) : ModifierNodeElement<SystemGlassNode>() {
    override fun create() = SystemGlassNode(corner)

    override fun update(node: SystemGlassNode) {
        node.corner = corner
        node.invalidateDraw()
    }
}

private class SystemGlassNode(var corner: Dp) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var glass: GradientDrawable? = null
    private var isNight = false

    override fun ContentDrawScope.draw() {
        // That of the dialog's own window, which the frost belongs to.
        val view = currentValueOf(LocalView)
        val night = PageLook.isNight(view.context)
        if (glass?.callback !== view || isNight != night) {
            // The system's has room round it, for a window.
            glass = (ColourDialog.glass(view.context) as? InsetDrawable)?.drawable?.mutate() as? GradientDrawable
            glass?.callback = view
            isNight = night
        }
        glass?.let {
            it.cornerRadius = corner.toPx()
            it.setBounds(0, 0, size.width.toInt(), size.height.toInt())
            it.draw(drawContext.canvas.nativeCanvas)
        }
        drawContent()
    }
}
