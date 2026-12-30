package app.cosmic.sky

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.cosmic.core.Column
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** From 0 to 1 with soft ends, as [x] goes from [from] to [to]. */
fun smooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Where a layer draws: [size] is the world's [Column], and the canvas goes on for [left] and [right] beside it and [below] under it. */
class SkyScope(scope: DrawScope, val left: Float, val right: Float, val below: Float = 0f) : DrawScope by scope

/** Everything there is to draw on, seen from the world's column. */
val DrawScope.canvas: Rect
    get() = if (this is SkyScope) Rect(-left, 0f, size.width + right, size.height + below) else Rect(Offset.Zero, size)

/** Skies are drawn for a screen of 390 by 844. This is one of its units, whatever the size of the canvas. */
val DrawScope.unit: Float get() = Column.of(size.width, size.height).width / 390f

/** The empty sky behind everything. */
fun DrawScope.wash(top: Color, bottom: Color) =
    drawRect(Brush.verticalGradient(listOf(top, bottom), endY = size.height * 1.05f), canvas.topLeft, canvas.size)

private class Star(val x: Float, val y: Float, val depth: Float, val light: Float)

private val stars = Random(7).let { dice ->
    List(170) { Star(dice.nextFloat() * 1.5f - 0.2f, dice.nextFloat() * 1.2f - 0.1f, dice.nextFloat(), 0.25f + dice.nextFloat() * 0.75f) }
}

/** Stars at many depths, which part when moving in and close up when moving out. */
fun DrawScope.stars(alpha: Float, zoom: Float = 1f, page: Float = 0f, below: Float = 1f) {
    if (alpha <= 0.01f) return
    val sky = canvas
    stars.forEach { star ->
        val near = 0.25f + star.depth * star.depth
        val spread = 1 + (zoom - 1) * near * 1.5f
        val y = (star.y - 0.5f) * spread + 0.5f
        if (y > below) return@forEach
        val x = (star.x - 0.5f) * spread + 0.5f - page * 0.1f * near
        drawCircle(
            Color.White, (0.55f + star.depth * star.depth * 1.05f) * unit, Offset(sky.left + x * sky.width, y * size.height),
            alpha = (alpha * star.light).coerceIn(0f, 1f),
        )
    }
}

/** Where the sun stands for an Earth below: overhead at one, and behind it at night. */
fun sunlight(hour: Float): Light {
    val a = (hour - 13) / 24 * 2 * PI.toFloat()
    return Light(sin(a) * 0.9f, -0.05f - 0.5f * cos(a), 0.1f + 0.8f * cos(a))
}

/** The bead of light that goes round once an hour. */
fun minuteLight(): Light {
    val a = LocalTime.now().minute / 60f * 2 * PI.toFloat() - PI.toFloat() / 2
    return Light(cos(a), sin(a), 0.2f)
}

fun daylight(hour: Float): Float = smooth(5.5f, 8.5f, hour) * (1 - smooth(17f, 20f, hour))

fun twilight(hour: Float): Float = max(0f, max(1 - abs(hour - 6.7f) / 1.9f, 1 - abs(hour - 18.7f) / 1.9f))
