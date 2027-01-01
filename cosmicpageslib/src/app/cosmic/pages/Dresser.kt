package app.cosmic.pages

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.drawable.VectorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toolbar
import androidx.appcompat.widget.Toolbar as SupportToolbar
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.cardview.widget.CardView
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.ViewPager
import androidx.viewpager2.widget.ViewPager2
import app.cosmic.glass.GlassKind
import app.cosmic.glass.KnobDrawable
import app.cosmic.views.Segments
import app.cosmic.world.PhoneTheme
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch

/** Puts one activity under the theme's sky: its title on the sky, its groups of settings on glass, and the planet of its page above them. */
class Dresser internal constructor(val activity: Activity, private val book: PageBook) {
    private class Dressed(val list: RecyclerView, val groups: GlassGroups, val page: Page?, val hero: PageHero?)

    private val lists = HashMap<Fragment, Dressed>()
    private val panes = mutableListOf<Pair<View, () -> Unit>>()

    /** The views of fragments whose title is on the sky already. */
    private val titled = HashSet<View>()
    private var isDressed = false
    private val density get() = activity.resources.displayMetrics.density

    /** The theme that is worn here, by day or by night. */
    var theme: PhoneTheme = PageLook.theme(activity)
        private set

    val sky by lazy { SkyView(activity) }

    internal fun dress() {
        if (isDressed) return
        isDressed = true
        val window = activity.window
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        // Behind the content and not in it, as pages give that room for the bars of the system.
        val decor = window.decorView as ViewGroup
        decor.addView(sky, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // Some apps keep the bars of the system clear by giving the whole window room there, but the sky is behind them too.
        decor.clipToPadding = false
        decor.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> sky.post(::spread) }
        window.setBackgroundDrawable(ColorDrawable(theme.world.top.toArgb()))
        sky.joinSetup(window)
        window.isNavigationBarContrastEnforced = false
        // Apps that are made for an older Android paint the bars of the system themselves.
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        // The theme has its own colours for the night.
        decor.isForceDarkAllowed = false
        content.background = null
        bars()
        if (activity !is FragmentActivity || activity.supportFragmentManager.fragments.isEmpty()) book.planetOf(activity, null)?.let(sky::show)
        if (book.dress(activity, null, content, this)) return
        // The bar of some pages is beside their content.
        head(decor)
        cards(content)
        // A page without fragments is one sheet, below its title.
        if (activity !is FragmentActivity || activity.supportFragmentManager.fragments.isEmpty()) {
            val page = activity.findViewById<ViewGroup>(com.android.settingslib.collapsingtoolbar.R.id.content_frame)?.getChildAt(0)
            // Fragments may have come by then, and dress themselves.
            if (page is ViewGroup) page.doOnLayout { if (activity !is FragmentActivity || activity.supportFragmentManager.fragments.isEmpty()) sheet(page) }
        }
    }

    private fun spread() {
        val decor = activity.window.decorView
        val room = sky.layoutParams as? FrameLayout.LayoutParams ?: return
        if (room.leftMargin == -decor.paddingLeft && room.topMargin == -decor.paddingTop && room.rightMargin == -decor.paddingRight && room.bottomMargin == -decor.paddingBottom) return
        room.setMargins(-decor.paddingLeft, -decor.paddingTop, -decor.paddingRight, -decor.paddingBottom)
        sky.layoutParams = room
    }

    internal fun dress(fragment: Fragment, view: View) {
        if (fragment is DialogFragment && fragment.showsDialog) return
        // It only holds the pages, which come and go.
        if (view is FragmentContainerView) return
        val holder = fragment.parentFragment
        if (holder == null || holder.view is FragmentContainerView) sky.show(book.planetOf(activity, fragment))
        if (book.dress(activity, fragment, view, this)) return
        when {
            fragment is PreferenceFragmentCompat -> list(fragment)
            holder is PreferenceFragmentCompat || view !is ViewGroup -> Unit
            // A page with a title of its own, and another fragment below that.
            view.findViewById<View>(com.android.settingslib.collapsingtoolbar.R.id.content_frame) != null -> Unit
            else -> {
                cards(view)
                view.doOnLayout { sheet(view) }
            }
        }
    }

    /** Some pages bring their title along, with a button to go back that is only there by now. */
    internal fun started(fragment: Fragment) {
        val view = fragment.view ?: return
        if (view is FragmentContainerView) return
        if (isDressed && view.findViewById<View>(com.android.settingslib.collapsingtoolbar.R.id.content_parent) != null && titled.add(view)) head(view)
    }

    internal fun forget(fragment: Fragment) {
        lists.remove(fragment)
        forget(fragment.view)
    }

    internal fun forget(view: View?) {
        if (view !is ViewGroup) return
        titled.remove(view)
        val gone = view.descendants.toHashSet<View>() + view
        panes.removeAll { it.first in gone }
    }

    /** Wears what the phone wears now. */
    internal fun follow() {
        val next = PageLook.theme(activity)
        if (next == theme) return
        theme = next
        Dye.wear(activity, PhoneTheme.read(activity.contentResolver))
        if (!isDressed) return
        sky.follow(next)
        if (!sky.isBehind) activity.window.setBackgroundDrawable(ColorDrawable(next.world.top.toArgb()))
        bars()
        panes.forEach { it.second() }
        lists.values.forEach { dressed ->
            dressed.groups.follow(next)
            dressed.hero?.follow(next)
            dressed.list.children.forEach { paint(dressed.groups, it) }
        }
    }

    internal fun readAgain() = lists.values.forEach(::read)

    /** Keeps [dress] in step with the theme for as long as [view] is there. */
    fun wear(view: View, dress: () -> Unit) {
        panes += view to dress
        dress()
    }

    /** Puts [view] on a pane of glass. */
    fun glass(view: View, corner: Float = PageLook.CORNER.value, kind: GlassKind = GlassKind.CARD) = wear(view) {
        val (l, t, r, b) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        view.background = PageLook.glass(view, sky.backdrop, theme, corner.dp, kind)
        view.setPadding(l, t, r, b)
    }

    private fun bars() {
        val light = APPEARANCE_LIGHT_STATUS_BARS or APPEARANCE_LIGHT_NAVIGATION_BARS
        activity.window.insetsController?.setSystemBarsAppearance(if (theme.world.light) light else 0, light)
    }

    // ---- The title

    /** Puts the bars and titles of [page] on the sky. */
    fun head(page: View) {
        page.findViewById<View>(com.android.settingslib.collapsingtoolbar.R.id.content_parent)?.background = null
        (page as? ViewGroup)?.descendants?.toList()?.forEach { view ->
            if (view.id == barFrame || view.id == androidx.appcompat.R.id.action_bar_container) view.background = null
            when (view) {
                is AppBarLayout -> clear(view)
                is CollapsingToolbarLayout -> title(view)
                is Toolbar -> toolbar(view)
                is SupportToolbar -> toolbar(view)
            }
        }
    }

    /** What holds the bar that a window brings along. */
    @get:SuppressLint("DiscouragedApi")
    private val barFrame by lazy { activity.resources.getIdentifier("action_bar_container", "id", "android") }

    private fun clear(bar: AppBarLayout) {
        bar.setBackgroundColor(AndroidColor.TRANSPARENT)
        bar.statusBarForeground = null
        bar.isLiftOnScroll = false
        bar.setLiftable(false)
        bar.elevation = 0f
        bar.stateListAnimator = null
    }

    private fun title(bar: CollapsingToolbarLayout) = wear(bar) {
        bar.contentScrim = null
        bar.statusBarScrim = null
        bar.background = null
        bar.setExpandedTitleColor(theme.ink.toArgb())
        bar.setCollapsedTitleTextColor(titleInk(bar))
        bar.setExpandedTitleTypeface(PageLook.typeface(activity, theme))
        bar.setCollapsedTitleTypeface(PageLook.typeface(activity, theme))
    }

    /** The name of a page is not said twice: while its planet is there with the name below, there is none in the bar. */
    private fun titleInk(bar: View): Int {
        val ink = theme.ink.toArgb()
        val dressed = lists.values.firstOrNull { it.hero != null && it.list.isShown } ?: return ink
        val hero = dressed.hero ?: return ink
        val gone = (-hero.translationY / hero.room * 2.4f - 1f).coerceIn(0f, 1f)
        return ColorUtils.setAlphaComponent(ink, (gone * 255).toInt())
    }

    private fun toolbar(bar: Toolbar) = wear(bar) {
        val ink = theme.ink.toArgb()
        bar.background = null
        bar.setTitleTextColor(ink)
        bar.setSubtitleTextColor(theme.muted.toArgb())
        bar.overflowIcon?.mutate()?.setTint(ink)
        if (bar.navigationIcon != null) bar.navigationIcon = back(ink)
        bar.doOnLayout { bar.children.filterIsInstance<ImageButton>().forEach(::round) }
        tools(bar, { bar.title }) { bar.overflowIcon }
    }

    private fun toolbar(bar: SupportToolbar) = wear(bar) {
        val ink = theme.ink.toArgb()
        bar.background = null
        bar.setTitleTextColor(ink)
        bar.setSubtitleTextColor(theme.muted.toArgb())
        bar.overflowIcon?.mutate()?.setTint(ink)
        if (bar.navigationIcon != null) bar.navigationIcon = back(ink)
        bar.doOnLayout { bar.children.filterIsInstance<ImageButton>().forEach(::round) }
        tools(bar, { bar.title }) { bar.overflowIcon }
    }

    private fun back(ink: Int) = activity.getDrawable(R.drawable.cosmic_back)?.mutate()?.apply { setTint(ink) }

    /** The button to go back is a drop of glass. */
    private fun round(button: ImageButton) {
        val size = (46 * density).toInt()
        button.minimumWidth = size
        button.scaleType = ImageView.ScaleType.CENTER
        button.layoutParams = button.layoutParams.apply {
            width = size
            height = size
            // A bar without room at its side would have the drop at the very edge of the screen.
            if (this is ViewGroup.MarginLayoutParams && marginStart == 0 && button.left == 0 && (button.parent as View).run { left == 0 && paddingStart == 0 }) marginStart = (10 * density).toInt()
        }
        button.background = PageLook.glass(button, sky.backdrop, theme, 23.dp, GlassKind.CHIP)
    }

    /** What pages add to the bar later stands on the sky too. */
    private fun tools(bar: ViewGroup, title: () -> CharSequence?, more: () -> Drawable?) {
        if (bar.getTag(R.id.cosmic_ink) != null) return
        bar.setTag(R.id.cosmic_ink, true)
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val ink = theme.ink.toArgb()
            more()?.mutate()?.setTint(ink)
            bar.children.filterIsInstance<TextView>().firstOrNull { it.text.isNotEmpty() && it.text.toString() == title()?.toString() }?.typeface = PageLook.typeface(activity, theme)
            bar.descendants.filter { it is android.widget.SearchView || it is androidx.appcompat.widget.SearchView }.flatMap { (it as ViewGroup).descendants }.forEach { part ->
                if (part is EditText) {
                    part.setTextColor(ink)
                    part.setHintTextColor(theme.muted.toArgb())
                } else if (part is ImageView) {
                    part.imageTintList = ColorStateList.valueOf(ink)
                }
            }
            bar.descendants.filterIsInstance<TextView>().filter { it !is EditText && it !is com.google.android.material.button.MaterialButton }.forEach { item ->
                if (item.currentTextColor != ink && item.background !is ColorDrawable) item.setTextColor(ink)
                item.compoundDrawables.forEach { it?.setTint(ink) }
            }
        }
    }

    // ---- Settings

    private fun list(fragment: PreferenceFragmentCompat) {
        val list = fragment.listView ?: return
        val groups = GlassGroups(list, sky.backdrop, theme)
        val page = book.pageOf(activity, fragment)?.takeIf { activity.resources.configuration.screenHeightDp >= TALL }
        val room = list.parent as? FrameLayout
        val hero = if (page != null && room != null) PageHero(activity, theme, page.planet, activity.title ?: "") else null
        list.addItemDecoration(groups, 0)
        list.background = null
        fragment.view?.let(::cards)
        // What a page says when there is nothing on it.
        (fragment.view?.findViewById<View>(android.R.id.empty) as? TextView)?.let(::ink)
        list.clipToPadding = false
        list.isVerticalFadingEdgeEnabled = true
        list.setFadingEdgeLength((22 * density).toInt())
        // Rows get their room once they have a place, and are laid out again before anybody sees them.
        val fresh = mutableSetOf<View>()
        beforeFrames(list) {
            // Rows that go on behind the bar of the system would fade above it, and be there again below.
            val fades = list.paddingBottom == 0
            if (list.isVerticalFadingEdgeEnabled != fades) list.isVerticalFadingEdgeEnabled = fades
            val moved = fresh.count { it.isAttachedToWindow && groups.room(it) }
            fresh.clear()
            moved == 0
        }
        list.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(row: View) {
                // Rows are cut to the shape of what is behind them. That is the pane of the group here, and the row itself has no shape.
                row.outlineProvider = null
                // Pages may add it later.
                if (hero != null) (list.adapter as? PreferenceGroupAdapter)?.getItem(list.getChildAdapterPosition(row).coerceAtLeast(0))?.takeIf { it.javaClass.simpleName in SAID }?.let { list.post { it.isVisible = false } }
                paint(groups, row)
                cards(row)
                aside(list, row)
                fresh += row
            }

            override fun onChildViewDetachedFromWindow(row: View) = Unit
        })
        // Nothing goes on below the bar at the bottom, where it would not fade.
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> list.clipBounds = Rect(0, 0, list.width, list.height) }
        // Rows that are written anew where they are get their own colours back.
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> list.children.forEach { paint(groups, it) } }
        // The planet says the same, and has a ring for it.
        if (hero != null) fragment.preferenceScreen?.let(::unsaid)
        val dressed = Dressed(list, groups, page, hero)
        lists[fragment] = dressed
        // Too low a window for the planet above the list.
        if (page != null && hero == null) sky.show(page.planet)
        if (hero != null) {
            sky.hero = SkyView.NONE
            sky.show(null)
            groups.above = hero.room
            room!!.addView(hero, 0, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            hero.onRoom = { room -> list.post { groups.above = room } }
            val bars = (activity.findViewById<View>(android.R.id.content) as? ViewGroup)?.descendants?.filterIsInstance<CollapsingToolbarLayout>()?.toList().orEmpty()
            val follow = {
                // Rows that are on their way out still are children of the list, but have no place in it any more.
                val rows = list.layoutManager
                val first = rows?.findViewByPosition(0)
                val y = when {
                    first != null -> (rows.getDecoratedTop(first) - (first.layoutParams as ViewGroup.MarginLayoutParams).topMargin).toFloat()
                    rows == null || rows.childCount == 0 -> 0f
                    else -> -hero.room.toFloat()
                }
                if (hero.translationY != y || y == 0f) {
                    hero.translationY = y
                    hero.alpha = (1f + y / hero.room * 1.3f).coerceIn(0f, 1f)
                    bars.forEach { it.setCollapsedTitleTextColor(titleInk(it)) }
                }
            }
            list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(list: RecyclerView, dx: Int, dy: Int) = follow()
            })
            list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> follow() }
        }
        read(dressed)
    }

    /** Asks [look] before every frame for as long as [view] is there. The frame is given up if it says no. */
    fun beforeFrames(view: View, look: () -> Boolean) {
        val watch = ViewTreeObserver.OnPreDrawListener(look)
        if (view.isAttachedToWindow) view.viewTreeObserver.addOnPreDrawListener(watch)
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(watch)

            override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnPreDrawListener(watch)
        })
    }

    private fun unsaid(group: PreferenceGroup) {
        (0 until group.preferenceCount).map(group::getPreference).forEach {
            if (it is PreferenceGroup) unsaid(it) else if (it.javaClass.simpleName in SAID) it.isVisible = false
        }
    }

    private fun read(dressed: Dressed) {
        val page = dressed.page ?: return
        val hero = dressed.hero ?: return
        val context = activity
        CosmicPages.read {
            val reading = runCatching { page.read(context) }.getOrElse { Reading("") }
            hero.post { hero.say(reading) }
        }
    }

    /** Whether [paint] shows nothing until it is touched. */
    private fun isBare(paint: Drawable?): Boolean = when (paint) {
        null -> true
        is RippleDrawable -> (0 until paint.numberOfLayers).all { paint.getId(it) == android.R.id.mask || isBare(paint.getDrawable(it)) }
        is ColorDrawable -> paint.alpha == 0
        // A ring around what the keyboard is at.
        else -> paint.javaClass.simpleName == "FocusRingDrawable"
    }

    /** Whether there is no card between [part] and the sky. */
    private fun isOnSky(part: View): Boolean =
        generateSequence(part.parent as? View) { it.parent as? View }.takeWhile { it !is RecyclerView && it.id != android.R.id.content }.all { isBare(it.background) }

    /** A small sign in one colour, or what is behind one, and not a picture. */
    private fun isSign(image: ImageView): Boolean {
        val paint = image.drawable as? VectorDrawable ?: return false
        return paint.intrinsicWidth <= SIGN * density || (image.parent as ViewGroup).children.any { it !== image && it.id == android.R.id.icon }
    }

    /** Text without a card behind it stands on the sky, and has its colour. */
    fun ink(row: View) {
        if (!isBare(row.background) || row.getTag(R.id.cosmic_ink) != null) return
        when (row) {
            is Button, is EditText -> Unit
            is TextView -> {
                val isTitle = row.id == android.R.id.title
                row.setTextColor((if (isTitle) theme.ink else theme.muted).toArgb())
                row.setLinkTextColor(theme.accent.toArgb())
            }
            is ImageView -> if (row.id == android.R.id.icon || isSign(row)) {
                row.imageTintList = ColorStateList.valueOf(theme.muted.toArgb())
                // This would win over the tint.
                if (row.drawable?.colorFilter != null) row.setColorFilter(theme.muted.toArgb())
            }
            is RecyclerView, is AppBarLayout -> Unit
            is ViewGroup -> row.children.forEach(::ink)
        }
    }

    /** Rows that were on the sky when they came, and may get a card a moment later. */
    private val skied = java.util.WeakHashMap<View, Boolean>()

    private fun paint(groups: GlassGroups, row: View) {
        if (groups.isOnPane(row)) {
            inkOnCard(row, isCard = skied.remove(row) != null)
        } else {
            skied[row] = true
            ink(row)
        }
    }

    /** Text in a [row] on a pane. The rows of Settings have a card and its colours themselves, but those of other apps don't. */
    private fun inkOnCard(row: View, isCard: Boolean = false) {
        if (!isCard && !isBare(row.background) || row.getTag(R.id.cosmic_ink) != null) return
        val ink = PageLook.cardInk(activity)
        fun shades(much: Int) = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(ColorUtils.setAlphaComponent(ink, 0x61), ColorUtils.setAlphaComponent(ink, much)))
        when (row) {
            // What is chosen lies on the accent, and has a colour for that.
            is Button, is EditText, is Segments -> Unit
            is TextView -> row.setTextColor(shades(if (row.id == android.R.id.title) 0xFF else 0xAD))
            is ImageView -> if (row.id == android.R.id.icon || isSign(row)) row.imageTintList = shades(0xAD)
            is RecyclerView -> Unit
            is ViewGroup -> row.children.forEach { inkOnCard(it) }
        }
    }

    /** What is on [page] with a card, a bar or a wide button of its own gets glass for that. Icons and what calls out keep their colour. */
    private fun cards(page: View) {
        if (page is ViewGroup) page.descendants.toList().forEach(::card)
    }

    private fun card(part: View) {
        bare(part)
        if (part.getTag(R.id.cosmic_pane) != null) return
        when {
            // The rows of a page see to themselves. Those of a list on the page come later.
            part is RecyclerView -> if (part.id != androidx.preference.R.id.recycler_view) {
                part.setTag(R.id.cosmic_pane, true)
                part.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                    override fun onChildViewAttachedToWindow(row: View) {
                        card(row)
                        cards(row)
                    }

                    override fun onChildViewDetachedFromWindow(row: View) = Unit
                })
            }
            part is MaterialCardView -> {
                part.setCardBackgroundColor(AndroidColor.TRANSPARENT)
                part.strokeWidth = 0
                part.cardElevation = 0f
                pane(part, PageLook.CORNER.value)
            }
            part is CardView -> if (part.cardBackgroundColor.defaultColor in quiet) choice(part)
            part.javaClass.simpleName == "BannerMessageView" -> pane(part, PageLook.CORNER.value)
            part is MaterialButton -> if (part.backgroundTintList?.defaultColor in quiet) {
                part.backgroundTintList = null
                pane(part, Float.MAX_VALUE, GlassKind.CHIP)
                wear(part) {
                    part.setTextColor(inks())
                    part.iconTint = inks()
                }
            }
            part is MaterialSwitch -> knob(part)
            part is ImageView || part is CompoundButton || part is ProgressBar -> Unit
            else -> painted(part)
        }
    }

    /** The knob of a switch turns into a drop of glass while it is held and while it moves. */
    private fun knob(switch: MaterialSwitch) {
        switch.setTag(R.id.cosmic_pane, true)
        val size = switch.thumbDrawable?.intrinsicWidth?.takeIf { it > 0 } ?: (32 * density).toInt()
        switch.thumbDrawable = KnobDrawable(switch, size, { switch.trackDrawable?.bounds ?: Rect() }) { share ->
            val isOn = android.R.attr.state_checked
            val others = switch.drawableState.filter { it != isOn }.toIntArray()
            val colours = switch.trackTintList
            if (colours == null) theme.accent.toArgb() else ColorUtils.blendARGB(colours.getColorForState(others, 0), colours.getColorForState(others + isOn, 0), share)
        }
    }

    /** A [card] to pick lights up in the accent when it is the one, and the picture on it has no ground of its own. */
    private fun choice(card: CardView) {
        val corner = (card.radius / density).dp
        card.setTag(R.id.cosmic_pane, true)
        card.cardElevation = 0f
        wear(card) {
            val (l, t, r, b) = listOf(card.paddingLeft, card.paddingTop, card.paddingRight, card.paddingBottom)
            card.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_selected), PageLook.glass(card, sky.backdrop, theme, corner, GlassKind.CHOSEN, lerp(PageLook.tint(activity, theme), theme.accent, 0.36f)))
                addState(intArrayOf(), PageLook.glass(card, sky.backdrop, theme, corner))
            }
            card.setPadding(l, t, r, b)
            card.descendants.forEach { part ->
                if (part is ImageView) shapeOf(part.background)?.takeIf { it.shape == GradientDrawable.RECTANGLE }?.let { (it.mutate() as GradientDrawable).setColor(ColorUtils.setAlphaComponent(PageLook.cardInk(activity), 0x1A)) }
                if (part is TextView && part !is Button) part.setTextColor(inks())
            }
        }
    }

    /** Takes the paint off [part] if that is one of the usual colours for cards. */
    private fun painted(part: View) {
        val shape = shapeOf(part.background) ?: return
        if (shape.shape != GradientDrawable.RECTANGLE || shape.color?.defaultColor !in quiet) return
        val isAlone = part.background.let { it === shape || it is RippleDrawable && it.numberOfLayers == 1 && it.getDrawable(0) === shape }
        if (isAlone) {
            pane(part, (shape.cornerRadii?.max() ?: shape.cornerRadius) / density, if (part is TextView) GlassKind.CHIP else GlassKind.CARD)
        } else {
            // There is more in it than the shape, such as an arrow, and room around it.
            part.setTag(R.id.cosmic_pane, true)
            wear(part) { shapeOf(part.background.mutate())?.setColor(ColorUtils.setAlphaComponent(if (isOnSky(part)) theme.ink.toArgb() else PageLook.cardInk(activity), 0x24)) }
        }
        val texts = (if (part is ViewGroup) part.descendants else sequenceOf(part)).filter { it is TextView && it !is Button }
        wear(part) { texts.forEach { if (!isAlone && isOnSky(part)) (it as TextView).setTextColor(theme.ink.toArgb()) else (it as TextView).setTextColor(inks()) } }
    }

    private fun shapeOf(paint: Drawable?): GradientDrawable? = when (paint) {
        is GradientDrawable -> paint
        is DrawableWrapper -> shapeOf(paint.drawable)
        is LayerDrawable -> (0 until paint.numberOfLayers).filter { paint.getId(it) != android.R.id.mask }.firstNotNullOfOrNull { shapeOf(paint.getDrawable(it)) }
        else -> null
    }

    private fun pane(part: View, corner: Float, kind: GlassKind = GlassKind.CARD) {
        part.setTag(R.id.cosmic_pane, true)
        // More than half the height makes round ends. The height itself isn't known yet, or changes with what is on the card.
        glass(part, minOf(corner, ROUND), kind)
    }

    /** The colour of text on glass, and the one for what is off. */
    private fun inks(): ColorStateList {
        val ink = PageLook.cardInk(activity)
        return ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(ColorUtils.setAlphaComponent(ink, 0x61), ink))
    }

    /** The colours of cards, and of bars and buttons that don't call out. */
    private val quiet: Set<Int> by lazy {
        listOf(
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurfaceBright,
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurfaceContainer,
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurfaceContainerHigh,
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorSecondaryContainer,
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorPrimaryContainer,
        ).map(activity::getColor).toSet()
    }

    /** Text at the top of a page keeps clear of the planet in the corner. */
    private fun aside(list: RecyclerView, row: View) {
        // It may have been somewhere else before.
        (row.getTag(R.id.cosmic_aside) as? Int)?.let { own ->
            row.setPaddingRelative(row.paddingStart, row.paddingTop, own, row.paddingBottom)
            row.setTag(R.id.cosmic_aside, null)
        }
        // The app has seen to that itself.
        if (row.getTag(R.id.cosmic_pane) != null || sky.isStep) return
        val at = list.getChildAdapterPosition(row)
        if (at !in 0..3 || row.background != null || lists.values.any { it.list === list && it.hero != null }) return
        if (row !is ViewGroup || row.descendants.none { it is TextView && it.isVisible && it.text.length > LONG }) return
        // Neither does what a page has made for the top of itself.
        if (row.descendants.any { it.getTag(R.id.cosmic_ink) != null }) return
        fun move() {
            val room = (PageLook.PLANET * density).toInt()
            if (row.paddingEnd >= room || row.getTag(R.id.cosmic_aside) != null) return
            row.setTag(R.id.cosmic_aside, row.paddingEnd)
            row.setPaddingRelative(row.paddingStart, row.paddingTop, room, row.paddingBottom)
        }
        // What is before it may be hidden and take no room.
        if (at == 0) move() else row.post { if (row.isAttachedToWindow && !list.canScrollVertically(-1) && row.top < CLEAR * density) move() }
    }

    // ---- Anything else

    /** A page that isn't made of preferences is one sheet of glass, so that all that is on it can be read. */
    private fun sheet(view: View) {
        if (view.background is app.cosmic.glass.GlassDrawable || view.height == 0 || view.id == android.R.id.content) return
        val inside = (view as ViewGroup).descendants
        if (inside.any { it is ViewPager || it is ViewPager2 || it.javaClass.name.endsWith("ComposeView") || it.id == androidx.preference.R.id.recycler_view }) return
        // One that has cards already doesn't need another around them.
        if (inside.any { it.javaClass.simpleName.endsWith("MainSwitchBar") }) {
            cards(view)
            return ink(view)
        }
        val margin = view.layoutParams as? ViewGroup.MarginLayoutParams
        if (margin != null) {
            val side = (12 * density).toInt()
            margin.setMargins(margin.leftMargin + side, margin.topMargin, margin.rightMargin + side, margin.bottomMargin)
            view.layoutParams = margin
        }
        view.clipToOutline = true
        glass(view)
        inside.toList().forEach { part ->
            bare(part)
            if (part is RecyclerView) part.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(row: View) = bare(row)
                override fun onChildViewDetachedFromWindow(row: View) = Unit
            })
        }
    }

    /** Lets the glass be seen through a [view] that is painted in the colour of an ordinary page. */
    private fun bare(view: View) {
        val paint = view.background as? ColorDrawable ?: return
        if (paint.color in grounds) view.background = null
    }

    /** What ordinary pages are painted with. */
    private val grounds: Set<Int> by lazy {
        val kinds = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground))
        val own = try { kinds.getColor(0, 0) } finally { kinds.recycle() }
        setOf(own) + listOf(
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurface, com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurfaceContainer,
            com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurfaceContainerLow, com.android.settingslib.widget.theme.R.color.settingslib_materialColorSurfaceBright,
        ).map(activity::getColor) - AndroidColor.TRANSPARENT
    }

    private companion object {
        /** Corners that make anything as low as a bar round at the ends, in dp. */
        const val ROUND = 60f

        /** How large a sign is at most, in dp. */
        const val SIGN = 48f

        /** What says the same as the heading: how full something is, and how the battery does. */
        val SAID = setOf("UsageProgressBarPreference", "BatteryHeaderTextPreference")

        /** How tall a window has to be in dp for a planet to have room. */
        const val TALL = 560

        /** How many letters make more than a heading. */
        const val LONG = 28

        /** Text that begins this far down in dp is below the planet. */
        const val CLEAR = 72f
    }
}
