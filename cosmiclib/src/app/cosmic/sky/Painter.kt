package app.cosmic.sky

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.cosmic.core.Globe
import java.util.WeakHashMap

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
    fun set(name: String, picture: BitmapShader) = shader.setInputShader(name, picture)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    operator fun set(name: String, color: Color) = shader.setFloatUniform(name, color.red, color.green, color.blue)
}

private val globes = Painter(GLOBE)
private val mapped = Painter(MAPPED_GLOBE)
private val holes = Painter(HOLE)

private fun around(centre: Offset, wide: Float, high: Float = wide) =
    Rect(centre.x - wide, centre.y - high, centre.x + wide, centre.y + high)

/** Where the sun is: to the right, down, and towards you. */
class Light(val x: Float, val y: Float, val z: Float)

private val FROM_THE_LEFT = Light(-0.6f, -0.45f, 0.65f)

/** The grounds of the worlds, made ready for the shader. */
private val grounds = WeakHashMap<ImageBitmap, BitmapShader>()

/** The ground of [kind], as large as a world of [radius] shows it. Null if it has none, or it isn't there yet. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun ground(kind: Globe.Kind, radius: Float): ImageBitmap? {
    val name = when (kind) {
        Globe.Kind.BANDS -> "giant"
        Globe.Kind.ICE -> "ice"
        Globe.Kind.EARTH -> "cloud"
        Globe.Kind.ROCK -> "rock"
        Globe.Kind.SUN -> "sun"
        else -> return null
    }
    // A small world with a large map would glitter as it turns.
    return Scenery.of("globes/$name", small = if (radius > 380f) 1 else if (radius > 90f) 2 else 8)?.image
}

/** Draws a world. [flare] is how far an eclipse's corona reaches, 1 being usual. A [painted] one has no real ground, as on the home of Europa. */
fun DrawScope.globe(
    globe: Globe,
    centre: Offset,
    radius: Float,
    alpha: Float = 1f,
    spin: Float = 0f,
    light: Light = globe.light ?: FROM_THE_LEFT,
    flare: Float = 1f,
    painted: Boolean = false,
    air: Color = Color.Black,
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
            globe.kind == Globe.Kind.SUN -> 2.6f
            else -> 1.5f
        }
        val map = if (painted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) null else ground(globe.kind, radius)
        (if (map == null) globes else mapped).draw(this, around(centre, radius * reach), alpha) {
            if (map != null) {
                set("uMapSize", map.width.toFloat(), map.height.toFloat())
                set("uMap", grounds.getOrPut(map) { BitmapShader(map.asAndroidBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR } })
            }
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
            set("uAir", air)
        }
    }
    if (!done) paintedGlobe(globe, centre, radius, alpha)
}
