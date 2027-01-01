package app.cosmic.pages

import android.animation.ValueAnimator
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.cosmic.core.Globe
import app.cosmic.glass.Backdrop
import app.cosmic.sky.Scenery
import app.cosmic.sky.globe
import app.cosmic.world.Hero
import app.cosmic.world.PhoneTheme
import app.cosmic.world.airOf
import app.cosmic.world.drawAwayGas
import app.cosmic.world.drawAwayWorld
import java.time.LocalTime

/** Draws this again when a picture arrives that it has had to do without. To be called once, before it is attached. */
fun View.followScenery() {
    val again = { invalidate() }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Scenery.listen(again)
        override fun onViewDetachedFromWindow(view: View) = Scenery.ignore(again)
    })
}

/** The sky of the theme the phone wears, behind a page. What it draws is kept for the glass in front of it. */
class SkyView(context: Context) : View(context) {
    val backdrop = Backdrop()

    /** Where the theme's planet is. */
    var hero = HOME
        set(value) {
            field = value
            invalidate()
        }

    var theme: PhoneTheme = PageLook.theme(context)
        private set

    /** Whether this is a step of the setup. All of those have the same planet in the same place, whichever app they are from. */
    var isStep = false
        private set

    /** Whether the wallpaper draws the sky, and this only keeps it for the glass. */
    var isBehind = false
        private set
    private val place = IntArray(2)

    /** The planet of the page, which has risen as far as [risen], and stands where the theme's own would. */
    private var planet: Globe? = null
    private var risen = 1f
    private var rising: ValueAnimator? = null

    private val hour get() = LocalTime.now().run { hour + minute / 60f }
    private val scope = CanvasDrawScope()
    private var openedAt = SystemClock.uptimeMillis()
    private var drawnAt = 0L

    private val moves = ViewTreeObserver.OnPreDrawListener {
        backdrop.followMoves()
        true
    }

    init {
        id = R.id.cosmic_sky
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        followScenery()
    }

    /** Makes this the sky of the setup, if the phone is being set up. The wizard has it as the wallpaper, which stays where it is when pages come and go. */
    fun joinSetup(window: Window) {
        if (Settings.Secure.getInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 1) != 0) return
        show(null)
        hero = STEP
        isStep = true
        if (WallpaperManager.getInstance(context).wallpaperInfo?.packageName != WIZARD) return
        isBehind = true
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
    }

    /** Goes over to [next]. */
    fun follow(next: PhoneTheme) {
        if (next == theme) return
        val same = next.world.id == theme.world.id
        theme = next
        openedAt = SystemClock.uptimeMillis()
        if (!same && isShown && ValueAnimator.areAnimatorsEnabled()) {
            alpha = 0f
            animate().alpha(1f).setDuration(420)
        }
        invalidate()
    }

    /** Lets [next] rise beside the title, or the theme's own planet if it is null. */
    fun show(next: Globe?) {
        if (next === planet || isStep) return
        planet = next
        rising?.cancel()
        openedAt = SystemClock.uptimeMillis()
        if (next == null || theme.motion.pace == 0f || !ValueAnimator.areAnimatorsEnabled()) {
            risen = 1f
            return invalidate()
        }
        rising = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 760
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener {
                risen = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        openedAt = SystemClock.uptimeMillis()
        drawnAt = 0
        if (isVisible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        val now = SystemClock.uptimeMillis()
        if (drawnAt != 0L) time += ((now - drawnAt) / 1000f).coerceAtMost(0.1f) * theme.motion.pace
        drawnAt = now
        // On a wide screen the planet keeps the size it has on a phone.
        val wide = (height * 0.62f / width).coerceAtMost(1f)
        val at = if (wide == 1f) hero else Hero(hero.x, hero.y, hero.radius * wide)
        val hour = hour
        val sky = { sky: Canvas ->
            draw(sky) { drawAwayGas(theme, time, hour) }
            val planet = planet
            draw(sky) { drawAwayWorld(theme, time, hour, hero = at, planet = planet == null) }
            if (planet != null) draw(sky) { drawPlanet(planet, wide) }
        }
        val density = resources.displayMetrics.density
        if (isBehind) {
            getLocationOnScreen(place)
            backdrop.hold(place[0], place[1], width, height, density, sky)
        } else {
            backdrop.record(canvas, this, width, height, density, sky = sky)
        }
        // Somebody may leave the phone at a page for long, so the sky comes to rest.
        val moves = theme.motion.pace > 0 && ValueAnimator.areAnimatorsEnabled() && now - openedAt < MOVES_FOR
        when {
            !moves -> drawnAt = 0
            // Somebody scrolls the page, and every frame belongs to that.
            backdrop.isStirred -> waitForCalm()
            else -> postInvalidateDelayed(FRAME)
        }
    }

    private fun waitForCalm() {
        postDelayed({ if (backdrop.isStirred) waitForCalm() else invalidate() }, REST)
    }

    private fun DrawScope.drawPlanet(planet: Globe, wide: Float) {
        val far = if (planet.ring != null) 0.66f else 1f
        val radius = size.width * PAGE.radius * wide * far * (0.6f + 0.4f * risen)
        val centre = Offset(size.width * (if (layoutDirection == LayoutDirection.Rtl) 1 - PAGE.x else PAGE.x), size.height * PAGE.y + (1 - risen) * radius * 0.7f)
        globe(planet, centre, radius, alpha = risen, spin = time * 0.14f + 1.2f, air = airOf(theme))
    }

    private fun draw(canvas: Canvas, what: DrawScope.() -> Unit) =
        scope.draw(Density(context), if (layoutDirection == LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr, ComposeCanvas(canvas), Size(width.toFloat(), height.toFloat()), what)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(moves)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        viewTreeObserver.removeOnPreDrawListener(moves)
        backdrop.forget()
    }

    companion object {
        private const val FRAME = 32L
        private const val REST = 200L
        private const val MOVES_FOR = 30_000L
        private const val WIZARD = "com.cosmic.setupwizard"

        /** One clock for all pages, so that the sky goes on from one to the next. */
        private var time = 12f

        /** Beside the title. */
        val HOME = Hero(0.8f, 0.2f, 0.29f)

        /** The planet of a page, a little out of the picture so that the title has room. */
        private val PAGE = Hero(0.88f, 0.125f, 0.19f)

        /** As on the pages of the wizard. */
        private val STEP = Hero(0.92f, 0.70f, 0.44f)

        /** Rising from below, as on About phone. */
        val RISING = Hero(0.5f, 1.03f, 0.86f)

        /** Out of the picture, for pages with a planet of their own. */
        val NONE = Hero(0.5f, -2f, 0.3f)
    }
}
