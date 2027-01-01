package app.cosmic.pages

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import app.cosmic.glass.Backdrop
import app.cosmic.glass.GlassKind
import app.cosmic.world.PhoneTheme

/** The look of a [Dresser] in words that Java knows too. */
object AppLook {
    /** Text on the sky, and quieter text there. */
    @JvmStatic fun ink(dresser: Dresser): Int = dresser.theme.ink.toArgb()
    @JvmStatic fun muted(dresser: Dresser): Int = dresser.theme.muted.toArgb()
    @JvmStatic fun accent(dresser: Dresser): Int = dresser.theme.accent.toArgb()
    @JvmStatic fun onAccent(dresser: Dresser): Int = dresser.theme.onAccent.toArgb()

    /** Text on a card. */
    @JvmStatic fun cardInk(view: View): Int = PageLook.cardInk(view.context)

    /** The accent as it can be read on a card, which is pale by day. */
    @JvmStatic
    fun cardAccent(dresser: Dresser, view: View): Int =
        if (PageLook.isNight(view.context)) dresser.theme.accent.toArgb() else Dye.readable(dresser.theme.accent, Color(0xFFE6E4EA), 4.5).toArgb()

    /** The letters of the theme's clock. */
    @JvmStatic fun typeface(dresser: Dresser, view: View): Typeface = PageLook.typeface(view.context, dresser.theme)

    /** The same for small keys, on which the finest letters would be lost. */
    @JvmStatic
    fun keyface(dresser: Dresser, view: View): Typeface =
        if (dresser.theme.face.isFine) PageLook.body(view.context) else typeface(dresser, view)

    /** Keeps [dress] in step with the theme for as long as [view] is there. */
    @JvmStatic fun wear(dresser: Dresser, view: View, dress: Runnable) = dresser.wear(view, dress::run)

    /** Gives the colours of the theme to what an app paints without a page at hand, such as the pictures of people. */
    @JvmStatic fun dye(app: Context) = Dye.wear(app, PhoneTheme.read(app.contentResolver))

    /** The glass that [view] would stand on, for one that changes what is behind it by itself. */
    @JvmStatic
    @JvmOverloads
    fun pane(dresser: Dresser, view: View, corner: Float, tint: Int? = null): Drawable =
        PageLook.glass(view, dresser.sky.backdrop, dresser.theme, corner.dp, GlassKind.CARD, tint?.let(::Color) ?: PageLook.tint(view.context, dresser.theme))

    /** Puts [view] on glass with corners of [corner] dp, through which [behind] is seen, or the sky. */
    @JvmStatic
    @JvmOverloads
    fun glass(dresser: Dresser, view: View, corner: Float, kind: GlassKind = GlassKind.CARD, behind: Backdrop? = null) = dresser.wear(view) {
        val (l, t, r, b) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        val tint = if (kind == GlassKind.CHOSEN) dresser.theme.accent else PageLook.tint(view.context, dresser.theme)
        view.background = PageLook.glass(view, behind ?: dresser.sky.backdrop, dresser.theme, corner.dp, kind, tint)
        view.setPadding(l, t, r, b)
    }

    /** Puts a whole [list], or anything else that is one page, on one card. The card is only as high as it has to be if it [wraps]. */
    @JvmStatic
    @JvmOverloads
    fun sheet(dresser: Dresser, list: View, wraps: Boolean = false) {
        val side = (12 * list.resources.displayMetrics.density).toInt()
        (list.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.setMargins(side, maxOf(it.topMargin, side / 2), side, side)
            if (wraps) {
                it.height = ViewGroup.LayoutParams.WRAP_CONTENT
                (it as? LinearLayout.LayoutParams)?.weight = 0f
            }
            list.layoutParams = it
        }
        list.clipToOutline = true
        (list as? AbsListView)?.cacheColorHint = 0
        glass(dresser, list, PageLook.CORNER.value)
    }

    /** A title in the letters of the theme, on the sky. [size] is what it would be in the letters of the system. */
    @JvmStatic
    fun title(dresser: Dresser, view: TextView, size: Float) = dresser.wear(view) {
        view.typeface = PageLook.typeface(view.context, dresser.theme)
        view.textSize = PageLook.fit(dresser.theme, size)
        view.setTextColor(dresser.theme.ink.toArgb())
    }

    /** Glass that fills with the accent while [view] is checked. */
    @JvmStatic
    fun choice(dresser: Dresser, view: View, corner: Float) = dresser.wear(view) {
        val (l, t, r, b) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        fun pane(kind: GlassKind, tint: Color) = PageLook.glass(view, dresser.sky.backdrop, dresser.theme, corner.dp, kind, tint)
        view.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), pane(GlassKind.CHOSEN, dresser.theme.accent))
            addState(intArrayOf(), pane(GlassKind.CHIP, PageLook.tint(view.context, dresser.theme)))
        }
        view.setPadding(l, t, r, b)
    }

    /** Puts the planet of the theme in the place of [image], which a page shows while there is nothing on it. */
    @JvmStatic
    fun planet(dresser: Dresser, image: ImageView) {
        val room = image.parent as? LinearLayout ?: return
        val at = room.indexOfChild(image)
        if (room.getChildAt(at - 1) is GlobeView) return
        val view = GlobeView(image.context)
        dresser.wear(view) {
            view.globe = dresser.theme.world.globe
            view.pace = dresser.theme.motion.pace
        }
        // A phone that lies on its side has little room below it.
        val high = if (image.resources.configuration.screenHeightDp < 480) 84 else 150
        val size = (high * image.resources.displayMetrics.density).toInt()
        val old = image.layoutParams as LinearLayout.LayoutParams
        room.addView(view, at, LinearLayout.LayoutParams(size, size).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = maxOf(old.topMargin, 0)
        })
        // The app still says when it is to be seen.
        image.layoutParams = LinearLayout.LayoutParams(0, 0)
    }

    /** A quiet round key on a card, which lights up when it is pressed. */
    @JvmStatic
    fun key(view: View, corner: Float) {
        val round = corner * view.resources.displayMetrics.density
        val ink = PageLook.cardInk(view.context)
        fun shape(colour: Int) = GradientDrawable().apply {
            cornerRadius = round
            setColor(colour)
        }
        view.background = RippleDrawable(ColorStateList.valueOf(faded(ink, 0.22f)), shape(faded(ink, 0.07f)), shape(-1))
    }

    /** Colours for what can be [chosen], and for what isn't. */
    @JvmStatic
    fun choices(chosen: Int, other: Int) =
        ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf(android.R.attr.state_selected), intArrayOf()), intArrayOf(chosen, chosen, other))

    @JvmStatic fun faded(colour: Int, much: Float): Int = Color(colour).copy(alpha = much).toArgb()
}
