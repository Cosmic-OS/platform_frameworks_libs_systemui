package app.cosmic.pages

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.RenderNode
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.cosmic.glass.Backdrop
import app.cosmic.world.Hero
import app.cosmic.world.PhoneTheme
import app.cosmic.world.drawAwayGas
import app.cosmic.world.drawAwayWorld
import java.time.LocalTime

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

    private val hour get() = LocalTime.now().run { hour + minute / 60f }
    private val gas = RenderNode("CosmicPageGas").apply { setUseCompositingLayer(true, null) }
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
        backdrop.record(canvas, this, width, height, resources.displayMetrics.density) { sky ->
            if (sky.isHardwareAccelerated) drawGas(sky, hour) else draw(sky) { drawAwayGas(theme, time, hour) }
            draw(sky) { drawAwayWorld(theme, time, hour, hero = at) }
        }
        // Somebody may leave the phone at a page for long, so the sky comes to rest.
        val moves = theme.motion.pace > 0 && ValueAnimator.areAnimatorsEnabled() && now - openedAt < MOVES_FOR
        if (moves) postInvalidateDelayed(FRAME) else drawnAt = 0
    }

    /** The cloud has no edges, so a third of the pixels will do. */
    private fun drawGas(sky: Canvas, hour: Float) {
        val detail = if (theme.world.dunes) 0.75f else 0.34f
        val w = (width * detail).toInt().coerceAtLeast(1)
        val h = (height * detail).toInt().coerceAtLeast(1)
        gas.setPosition(0, 0, w, h)
        val small = gas.beginRecording()
        small.scale(w / width.toFloat(), h / height.toFloat())
        draw(small) { drawAwayGas(theme, time, hour) }
        gas.endRecording()
        sky.save()
        sky.scale(width / w.toFloat(), height / h.toFloat())
        sky.drawRenderNode(gas)
        sky.restore()
    }

    private fun draw(canvas: Canvas, what: DrawScope.() -> Unit) =
        scope.draw(Density(context), LayoutDirection.Ltr, ComposeCanvas(canvas), Size(width.toFloat(), height.toFloat()), what)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(moves)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        viewTreeObserver.removeOnPreDrawListener(moves)
        backdrop.forget()
        gas.discardDisplayList()
    }

    companion object {
        private const val FRAME = 32L
        private const val MOVES_FOR = 30_000L

        /** One clock for all pages, so that the sky goes on from one to the next. */
        private var time = 12f

        /** Beside the title. */
        val HOME = Hero(0.8f, 0.2f, 0.29f)

        /** Rising from below, as on About phone. */
        val RISING = Hero(0.5f, 1.03f, 0.86f)

        /** Out of the picture, for pages with a planet of their own. */
        val NONE = Hero(0.5f, -2f, 0.3f)
    }
}
