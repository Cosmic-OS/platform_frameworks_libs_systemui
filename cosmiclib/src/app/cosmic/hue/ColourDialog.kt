package app.cosmic.hue

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import app.cosmic.R
import app.cosmic.views.Letters

/** Lets somebody pick a colour on a sheet of glass. [onPick] is told only once they are done. */
class ColourDialog @JvmOverloads constructor(
    context: Context,
    /** What the colour is for. */
    private val label: CharSequence?,
    private val colour: Int,
    private val opacity: Boolean = false,
    private val onPick: OnPick,
) : Dialog(context, look(context)) {
    private lateinit var picker: ColourPicker

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val density = context.resources.displayMetrics.density
        fun dp(size: Int) = (size * density).toInt()
        picker = ColourPicker(context)
        picker.id = android.R.id.edit
        picker.opacity = opacity
        picker.label = label
        picker.colour = colour

        val theme = Hues.theme(context)
        val ink = Hues.ink(context)
        fun button(name: Int, text: Int, fill: Int, onClick: () -> Unit) = TextView(context).apply {
            setText(name)
            textSize = 16f
            typeface = Letters.body(context)
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(text)
            background = GradientDrawable().apply {
                cornerRadius = 24 * density
                setColor(fill)
            }
            isFocusable = true
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Button::class.java.name
                }
            }
            setOnClickListener { onClick() }
        }
        val buttons = LinearLayout(context)
        buttons.addView(button(android.R.string.cancel, ink, ink and 0xFFFFFF or (0x17 shl 24)) { cancel() }, LinearLayout.LayoutParams(0, dp(48), 1f))
        buttons.addView(button(R.string.cosmic_hue_use, theme.onAccent.toArgb(), theme.accent.toArgb()) {
            picker.remember()
            onPick.onPick(picker.colour)
            dismiss()
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(10) })

        val sheet = LinearLayout(context)
        sheet.orientation = LinearLayout.VERTICAL
        sheet.setPadding(dp(20), dp(20), dp(20), dp(18))
        sheet.addView(picker)
        sheet.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        val scroll = ScrollView(context)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(sheet)
        setContentView(scroll)

        window?.apply {
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            val screen = context.resources.displayMetrics.widthPixels
            setLayout(minOf(screen, dp(WIDEST)), WRAP_CONTENT)
        }
    }

    companion object {
        /** In dp, with the room round the glass. */
        private const val WIDEST = 440

        /** The dialogs of the system are of glass already, pale by day and dark by night. */
        private fun look(context: Context) =
            if (Hues.isNight(context)) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

        /** The glass of the system's dialogs, for one that an app makes itself. */
        @JvmStatic
        fun glass(context: Context): Drawable? {
            val themed = ContextThemeWrapper(context, look(context))
            val found = TypedValue()
            return if (themed.theme.resolveAttribute(android.R.attr.windowBackground, found, true) && found.resourceId != 0) themed.getDrawable(found.resourceId) else null
        }
    }
}
