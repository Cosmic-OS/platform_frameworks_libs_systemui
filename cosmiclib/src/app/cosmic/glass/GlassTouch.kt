package app.cosmic.glass

import android.animation.ValueAnimator
import android.graphics.Matrix
import android.view.Choreographer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * How glass gives way under a finger: it swells a little, leans after the finger and springs back when it is let go, as
 * something soft does. [moved] is called for every step of that.
 */
class GlassTouch(private val moved: () -> Unit) : Choreographer.FrameCallback {
    private val press = Spring(300f, 0.5f)
    private val leanX = Spring(300f, 0.5f)
    private val leanY = Spring(300f, 0.5f)
    private var fromX = 0f
    private var fromY = 0f
    private var last = 0L
    private var isMoving = false

    /** Where the finger is, or was last. */
    var x = 0f
        private set

    var y = 0f
        private set

    /** How firmly it is pressed, from 0 to 1. */
    val firmness get() = press.at.coerceIn(0f, 1f)

    val isAtRest get() = !isMoving && press.at == 0f && press.to == 0f

    fun down(x: Float, y: Float) {
        this.x = x
        this.y = y
        fromX = x
        fromY = y
        press.to = 1f
        go()
    }

    fun move(x: Float, y: Float) {
        this.x = x
        this.y = y
        if (press.to == 0f) return
        leanX.to = x - fromX
        leanY.to = y - fromY
        go()
    }

    fun up() {
        press.to = 0f
        leanX.to = 0f
        leanY.to = 0f
        go()
    }

    /** Back to rest at once. */
    fun drop() {
        Choreographer.getInstance().removeFrameCallback(this)
        isMoving = false
        for (spring in listOf(press, leanX, leanY)) spring.rest(0f)
    }

    private fun go() {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            press.rest(press.to)
            leanX.rest(0f)
            leanY.rest(0f)
            return moved()
        }
        if (isMoving) return
        isMoving = true
        last = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(now: Long) {
        val step = if (last == 0L) 1 / 120f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        val isDone = press.move(step, 0.002f) and leanX.move(step, 0.3f) and leanY.move(step, 0.3f)
        isMoving = !isDone
        moved()
        if (isMoving) Choreographer.getInstance().postFrameCallback(this)
    }

    /** How much wider and higher a pane of [width] by [height] is now. What is large hardly changes. */
    fun swellX(width: Float, height: Float, density: Float) = 1f + grow(width, height, density) * (press.at + pull(leanX.at, width, height))

    fun swellY(width: Float, height: Float, density: Float) = 1f + grow(width, height, density) * (press.at + pull(leanY.at, width, height))

    fun leanX(density: Float) = lean(leanX.at, density)

    fun leanY(density: Float) = lean(leanY.at, density)

    /** Puts all of it into [into], for a pane that begins at zero. */
    fun shape(into: Matrix, width: Float, height: Float, density: Float) {
        into.setScale(swellX(width, height, density), swellY(width, height, density), width / 2, height / 2)
        into.postTranslate(leanX(density), leanY(density))
    }

    private fun grow(width: Float, height: Float, density: Float) = min(MOST, ROOM * density / max(max(width, height), 1f))

    private fun pull(lean: Float, width: Float, height: Float) = min(abs(lean) / max(max(width, height), 1f), 1f) * 0.8f

    /** The farther it is pulled, the less it follows. */
    private fun lean(by: Float, density: Float) = FAR * density * tanh(0.05f * by / (FAR * density))

    private companion object {
        /** How much larger something small becomes, and by how much in dp everything else. */
        const val MOST = 0.07f
        const val ROOM = 6f

        /** How far it leans at most, in dp. */
        const val FAR = 10f
    }
}

/** A weight on a spring of a given [stiffness]. Below 1 for [damping] it swings past its end. */
internal class Spring(private val stiffness: Float, damping: Float) {
    private val brake = 2f * damping * sqrt(stiffness)
    private var speed = 0f
    var at = 0f
        private set
    var to = 0f

    fun rest(there: Float) {
        at = there
        to = there
        speed = 0f
    }

    /** Goes on for [seconds], and says whether it has come to rest. */
    fun move(seconds: Float, near: Float): Boolean {
        // In small steps, or a frame that came late would make it fly off.
        var left = seconds
        while (left > 0f) {
            val step = min(left, 1 / 240f)
            speed += (stiffness * (to - at) - brake * speed) * step
            at += speed * step
            left -= step
        }
        if (abs(to - at) > near || abs(speed) > near * 20f) return false
        rest(to)
        return true
    }
}
