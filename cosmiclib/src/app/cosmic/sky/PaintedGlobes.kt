package app.cosmic.sky

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import app.cosmic.core.Globe
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A world without shaders, for phones before Android 13. Lit from the upper left. */
internal fun DrawScope.paintedGlobe(globe: Globe, centre: Offset, radius: Float, alpha: Float) {
    when (globe.kind) {
        Globe.Kind.NEBULA -> cloud(globe, centre, radius, alpha)
        Globe.Kind.ECLIPSE -> eclipse(globe, centre, radius, alpha)
        Globe.Kind.HOLE -> hole(globe, centre, radius, alpha)
        else -> planet(globe, centre, radius, alpha)
    }
}

private fun DrawScope.halo(color: Color, centre: Offset, from: Float, to: Float, alpha: Float) = drawCircle(
    Brush.radialGradient(
        0f to color.copy(alpha = 0f), from / to * 0.98f to color.copy(alpha = 0f), from / to to color, 1f to color.copy(alpha = 0f),
        center = centre, radius = to,
    ),
    to, centre, alpha = alpha, blendMode = BlendMode.Plus,
)

private fun DrawScope.planet(globe: Globe, centre: Offset, radius: Float, alpha: Float) {
    globe.ring?.let { ring(it, globe, centre, radius, alpha, behind = true) }
    if (globe.glow != Color.Transparent) halo(globe.glow.copy(alpha = 0.4f), centre, radius, radius * 1.22f, alpha)
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(centre, radius)) }
    clipPath(disc) {
        drawCircle(globe.main, radius, centre, alpha)
        when (globe.kind) {
            Globe.Kind.EARTH -> {
                land(globe.second, centre, radius, alpha)
                clouds(globe.bright, centre, radius, alpha)
            }

            Globe.Kind.ROCK -> spots(globe, centre, radius, alpha)

            Globe.Kind.ICE -> cracks(globe.bright, centre, radius, alpha)

            else -> bands(globe, centre, radius, alpha)
        }
        // The side turned away from the light, and the light itself.
        drawCircle(
            Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.22f), 0.45f to Color.Transparent, 0.75f to Color.Black.copy(alpha = 0.45f), 1f to Color.Black.copy(alpha = 0.86f),
                center = centre + Offset(-radius * 0.42f, -radius * 0.42f), radius = radius * 1.62f,
            ),
            radius, centre, alpha,
        )
    }
    globe.ring?.let { ring(it, globe, centre, radius, alpha, behind = false) }
}

private fun DrawScope.bands(globe: Globe, centre: Offset, radius: Float, alpha: Float) = rotate(-18f, centre) {
    listOf(-0.72f to 0.12f, -0.38f to 0.2f, 0.04f to 0.13f, 0.34f to 0.24f, 0.74f to 0.12f).forEachIndexed { i, (y, high) ->
        drawRect(
            (if (i % 2 == 0) globe.second else globe.bright).copy(alpha = 0.6f),
            centre + Offset(-radius, y * radius - high * radius / 2), Size(radius * 2, high * radius), alpha,
        )
    }
}

private fun DrawScope.blob(color: Color, centre: Offset, radius: Float, x: Float, y: Float, wide: Float, high: Float, turn: Float, alpha: Float) =
    rotate(turn, centre + Offset(x, y) * radius) {
        drawOval(color, centre + Offset(x - wide / 2, y - high / 2) * radius, Size(wide * radius, high * radius), alpha)
    }

private fun DrawScope.land(color: Color, centre: Offset, radius: Float, alpha: Float) {
    blob(color, centre, radius, -0.38f, -0.32f, 0.72f, 0.5f, 24f, alpha)
    blob(color, centre, radius, -0.18f, 0.32f, 0.36f, 0.68f, -14f, alpha)
    blob(color, centre, radius, 0.52f, -0.1f, 0.5f, 0.62f, 12f, alpha)
}

private fun DrawScope.clouds(color: Color, centre: Offset, radius: Float, alpha: Float) {
    val white = color.copy(alpha = 0.6f)
    blob(white, centre, radius, -0.1f, -0.58f, 1.1f, 0.1f, -10f, alpha)
    blob(white, centre, radius, 0.22f, 0.08f, 0.94f, 0.09f, 12f, alpha)
    blob(white, centre, radius, -0.32f, 0.56f, 0.8f, 0.1f, 8f, alpha)
}

private fun DrawScope.spots(globe: Globe, centre: Offset, radius: Float, alpha: Float) {
    blob(globe.second, centre, radius, 0.1f, 0.12f, 1.3f, 0.42f, -10f, alpha * 0.8f)
    blob(globe.bright.copy(alpha = 0.5f), centre, radius, -0.3f, -0.36f, 0.8f, 0.34f, 14f, alpha)
    blob(globe.bright, centre, radius, 0f, -0.94f, 0.7f, 0.2f, 0f, alpha)
}

private fun DrawScope.cracks(color: Color, centre: Offset, radius: Float, alpha: Float) = listOf(-58f, -20f, 18f, 47f).forEachIndexed { i, turn ->
    rotate(turn, centre) {
        drawArc(
            color.copy(alpha = 0.55f), 200f, 140f, false, centre + Offset(-radius * 1.1f, radius * (0.1f - i * 0.22f)),
            Size(radius * 2.2f, radius * 0.9f), alpha, Stroke(radius * 0.028f),
        )
    }
}

/** Half of a ring: the far one goes behind its planet. */
private fun DrawScope.ring(ring: Globe.Ring, globe: Globe, centre: Offset, radius: Float, alpha: Float, behind: Boolean) =
    rotate((globe.tilt * 180 / PI).toFloat(), centre) {
        val steps = if (ring.outer - ring.inner < 0.1f) 1 else 7
        repeat(steps) { i ->
            val reach = radius * (ring.inner + (ring.outer - ring.inner) * (i + 0.5f) / steps)
            // Cassini's division, near enough.
            val solid = if (steps > 1 && i == 4) 0.12f else 0.75f - 0.05f * i
            drawArc(
                ring.color.copy(alpha = solid), if (behind) 180f else 0f, 180f, false, centre - Offset(reach, reach * globe.open),
                Size(reach * 2, reach * globe.open * 2), alpha, Stroke(radius * (ring.outer - ring.inner) / steps * 0.8f),
            )
        }
    }

private fun DrawScope.cloud(globe: Globe, centre: Offset, radius: Float, alpha: Float) {
    fun light(vararg stops: Pair<Float, Color>, size: Float = 1f) =
        drawCircle(Brush.radialGradient(*stops, center = centre, radius = radius * size), radius * size, centre, alpha, blendMode = BlendMode.Plus)
    light(0f to globe.second.copy(alpha = 0f), 0.5f to globe.second.copy(alpha = 0.5f), 1f to globe.second.copy(alpha = 0f), size = 1.3f)
    light(0.35f to globe.bright.copy(alpha = 0f), 0.62f to globe.bright.copy(alpha = 0.85f), 0.94f to globe.bright.copy(alpha = 0f))
    light(0f to globe.main.copy(alpha = 0.35f), 0.42f to globe.main.copy(alpha = 0.8f), 0.72f to globe.main.copy(alpha = 0f))
}

private fun DrawScope.eclipse(globe: Globe, centre: Offset, radius: Float, alpha: Float) {
    halo(globe.glow.copy(alpha = 0.75f), centre, radius * 0.96f, radius * 1.75f, alpha)
    halo(globe.bright.copy(alpha = 0.9f), centre, radius * 0.96f, radius * 1.2f, alpha)
    drawCircle(lerp(globe.main, Color.Black, 0.4f), radius, centre, alpha)
    val bead = centre + Offset(cos(-0.9f), sin(-0.9f)) * radius
    drawCircle(Brush.radialGradient(listOf(Color.White, globe.bright.copy(alpha = 0f)), bead, radius * 0.4f), radius * 0.4f, bead, alpha, blendMode = BlendMode.Plus)
}

private fun DrawScope.hole(globe: Globe, centre: Offset, radius: Float, alpha: Float) {
    halo(globe.second, centre, radius * 0.9f, radius * 1.4f, alpha)
    val disc = Globe.Ring(1.3f, 2.3f, lerp(globe.second, globe.main, 0.4f))
    ring(disc, globe, centre, radius, alpha, behind = true)
    drawCircle(Color.Black, radius, centre, alpha)
    drawCircle(globe.main, radius * 1.02f, centre, alpha, Stroke(radius * 0.06f))
    ring(disc, globe, centre, radius, alpha, behind = false)
}
