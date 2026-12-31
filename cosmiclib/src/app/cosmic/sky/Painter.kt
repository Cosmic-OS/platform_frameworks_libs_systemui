package app.cosmic.sky

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.cosmic.core.Globe

/**
 * One shader of ours. It is made once, and only its numbers change from frame to frame. Android 13 is the
 * first that has them, so whoever draws needs something plainer for before.
 */
private class Painter(private val source: String) {
    private val paint = Paint()

    @get:RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private val shader by lazy {
        runCatching { RuntimeShader(source) }.onFailure { Log.e("CosmicSky", "A shader was refused", it) }.getOrNull()?.also { paint.shader = it }
    }

    /** False if this phone can't, and then nothing has been drawn. */
    fun draw(scope: DrawScope, bounds: Rect, alpha: Float, set: Numbers.() -> Unit): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val shader = shader ?: return false
        // The lock screen's still may be drawn while the home screen is.
        synchronized(this) {
            Numbers(shader).set()
            paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            scope.drawIntoCanvas { it.nativeCanvas.drawRect(bounds.left, bounds.top, bounds.right, bounds.bottom, paint) }
        }
        return true
    }
}

private class Numbers(private val shader: RuntimeShader) {
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    operator fun set(name: String, value: Float) = shader.setFloatUniform(name, value)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun set(name: String, x: Float, y: Float) = shader.setFloatUniform(name, x, y)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun set(name: String, x: Float, y: Float, z: Float) = shader.setFloatUniform(name, x, y, z)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    operator fun set(name: String, color: Color) = shader.setFloatUniform(name, color.red, color.green, color.blue)
}

private val globes = Painter(GLOBE)
private val nebulas = Painter(NEBULA)
private val rings = Painter(RING)
private val holes = Painter(HOLE)
private val dunes = Painter(DUNES)

private fun around(centre: Offset, wide: Float, high: Float = wide) =
    Rect(centre.x - wide, centre.y - high, centre.x + wide, centre.y + high)

/** Where the sun is: to the right, down, and towards you. */
class Light(val x: Float, val y: Float, val z: Float)

private val FROM_THE_LEFT = Light(-0.6f, -0.45f, 0.65f)

/** Draws a world. [flare] is how far an eclipse's corona reaches, 1 being usual. */
fun DrawScope.globe(
    globe: Globe,
    centre: Offset,
    radius: Float,
    alpha: Float = 1f,
    spin: Float = 0f,
    light: Light = globe.light ?: FROM_THE_LEFT,
    flare: Float = 1f,
) {
    if (radius < 0.5f || alpha <= 0.01f) return
    val done = if (globe.kind == Globe.Kind.HOLE) {
        holes.draw(this, around(centre, radius * 4.9f, radius * 4.2f), alpha) {
            set("uCentre", centre.x, centre.y)
            set("uRadius", radius)
            set("uSpin", spin)
            set("uTilt", globe.tilt)
            set("uOpen", globe.open)
            set("uA", globe.main)
            set("uB", globe.second)
        }
    } else {
        val reach = when {
            globe.kind == Globe.Kind.ECLIPSE -> 4.2f * flare
            globe.ring != null -> globe.ring.outer * 1.05f
            else -> 1.5f
        }
        globes.draw(this, around(centre, radius * reach), alpha) {
            set("uCentre", centre.x, centre.y)
            set("uRadius", radius)
            set("uSpin", spin)
            set("uTilt", globe.tilt)
            set("uOpen", globe.open)
            set("uLight", light.x, light.y, light.z)
            set("uKind", globe.kind.ordinal.toFloat())
            set("uA", globe.main)
            set("uB", globe.second)
            set("uC", globe.bright)
            set("uGlow", globe.glow)
            set("uRing", globe.ring?.inner ?: 0f, globe.ring?.outer ?: 0f)
            set("uRingColor", globe.ring?.color ?: Color.White)
            set("uFlare", flare)
        }
    }
    if (!done) paintedGlobe(globe, centre, radius, alpha)
}

/** A soft cloud of gas filling the space, with a shell around [centre]. Give it a third of the pixels. */
fun DrawScope.nebula(base: Color, heart: Color, shell: Color, outer: Color, centre: Offset, radius: Float, time: Float) =
    gas(nebulas, base, heart, shell, outer, centre, radius, time)

/** The same as a ring nebula, whose gas is made of strands. Give it half of the pixels. */
fun DrawScope.ringNebula(base: Color, heart: Color, shell: Color, outer: Color, centre: Offset, radius: Float, time: Float) =
    gas(rings, base, heart, shell, outer, centre, radius, time)

private fun DrawScope.gas(painter: Painter, base: Color, heart: Color, shell: Color, outer: Color, centre: Offset, radius: Float, time: Float) {
    val done = painter.draw(this, canvas, 1f) {
        set("uSize", size.width, size.height)
        set("uCentre", centre.x, centre.y)
        set("uScale", radius)
        set("uTime", time)
        set("uBase", base)
        set("uInner", heart)
        set("uShell", shell)
        set("uOuter", outer)
        if (painter === nebulas) set("uStrength", 1f)
    }
    if (done) return
    drawRect(base, canvas.topLeft, canvas.size)
    drawRect(
        Brush.radialGradient(
            0f to heart.copy(alpha = 0.4f), 0.5f to shell.copy(alpha = 0.45f), 1f to outer.copy(alpha = 0f),
            center = centre, radius = radius * 1.9f,
        ),
        canvas.topLeft, canvas.size,
    )
}

/** A red desert in layers: [dig] of them have been pulled down, and [day] is 0 at night and 1 at noon. */
fun DrawScope.dunes(dig: Float, day: Float, page: Float, zoom: Float, time: Float, tint: Color) {
    val done = dunes.draw(this, canvas, 1f) {
        set("uSize", size.width, size.height)
        set("uDig", dig)
        set("uDay", day)
        set("uPage", page)
        set("uZoom", zoom)
        set("uTime", time)
        set("uTint", tint)
    }
    if (done) return
    val sky = androidx.compose.ui.graphics.lerp(Color(0xFF150D12), Color(0xFFE0B080), day)
    drawRect(Brush.verticalGradient(listOf(sky, Color(0xFF442119))), canvas.topLeft, canvas.size)
}
