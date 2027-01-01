package app.cosmic.glass

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.snapshots.Snapshot
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.HardwareBufferRenderer
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.WeakHashMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What stands behind glass: the sky as it was last drawn. One picture is made of it, clear and below that blurred, and every
 * pane looks at that picture. So a pane is a single step for the graphics card, however many there are, and can move without
 * anything being made anew. Nothing here knows about the launcher.
 */
class Backdrop {
    private val sharp = RenderNode("CosmicSky").apply { setUseCompositingLayer(true, null) }
    private val soft = RenderNode("CosmicSkySoft").apply { setUseCompositingLayer(true, null) }

    /** Both of them, as they stand in the picture. */
    private val both = RenderNode("CosmicSkyBoth")

    /** Panes still show the last picture while the next is made, so there are two that take turns. */
    private val sheets = arrayOfNulls<Sheet>(2)
    private var turn = 0
    private var picture: BitmapShader? = null

    /** Where the sky begins, on the screen. */
    private val place = IntArray(2)

    /** What the sky was like when it was last kept. Two halves of the same page would keep the same sky twice. */
    private var keptLike: Any? = null

    private var stirredAt = 0L

    /** Whether something in front of the sky is on the move. A sky that drifts by itself rests then, as nobody looks at it. */
    val isStirred get() = SystemClock.uptimeMillis() - stirredAt < CALM

    /** Something in front of the sky has moved. */
    fun stir() {
        stirredAt = SystemClock.uptimeMillis()
    }

    var isReady = false
        private set

    /** Changes with every new picture of the sky, so that panes are drawn again. */
    var version by mutableIntStateOf(0)
        private set

    /** The panes in front of the sky, and where each was when it was last drawn. */
    private val watchers = WeakHashMap<View, IntArray>()
    private val spot = IntArray(2)

    /** Draws [view] again whenever the sky has changed. */
    fun watch(view: View) {
        view.getLocationOnScreen(watchers.getOrPut(view) { IntArray(2) })
    }

    /** Draws panes again that something else has moved, such as a page that scrolls. To be called before each frame. */
    fun followMoves() = watchers.forEach { (view, was) ->
        if (!view.isShown) return@forEach
        view.getLocationOnScreen(spot)
        if (!spot.contentEquals(was)) {
            stir()
            view.invalidate()
        }
    }

    /**
     * Draws a sky of [width] by [height] onto [canvas] and keeps it. If it is only something that stands before a sky, such as
     * a page full of pictures, [under] is that sky, and glass shows both. Whoever can say what the sky is [like] gives that, and it
     * is only kept again when it is like something else.
     */
    fun record(canvas: Canvas, from: View, width: Int, height: Int, density: Float, under: Backdrop? = null, like: () -> Any? = { null }, sky: (Canvas) -> Unit) {
        if (!canvas.isHardwareAccelerated || width <= 0 || height <= 0) return sky(canvas)
        // Android may throw away what a node has to draw once nothing shows it any more.
        val isKept = picture != null && sharp.hasDisplayList() && keptLike != null && like() == keptLike && sharp.width == width && sharp.height == height
        if (isKept && isReady) {
            canvas.drawRenderNode(sharp)
            return
        }
        from.getLocationOnScreen(place)
        if (isKept) {
            isReady = true
        } else {
            keep(width, height, density, under, sky)
            // Asked afterwards, as drawing it may have told what it is like.
            keptLike = like()
        }
        canvas.drawRenderNode(sharp)
        tell()
    }

    /** Keeps something else as what is behind glass, without drawing it: [sky] is at [x] and [y] on the screen. */
    fun hold(x: Int, y: Int, width: Int, height: Int, density: Float, sky: (Canvas) -> Unit) {
        if (width <= 0 || height <= 0) return
        place[0] = x
        place[1] = y
        keep(width, height, density, null, sky)
        tell()
    }

    private fun keep(width: Int, height: Int, density: Float, under: Backdrop?, sky: (Canvas) -> Unit) {
        sharp.setPosition(0, 0, width, height)
        val kept = sharp.beginRecording()
        if (under != null && under.isReady) {
            kept.save()
            kept.translate((under.place[0] - place[0]).toFloat(), (under.place[1] - place[1]).toFloat())
            kept.drawRenderNode(under.sharp)
            kept.restore()
        }
        sky(kept)
        sharp.endRecording()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val wide = (width * FINE).roundToInt().coerceAtLeast(1)
        val high = (height * FINE).roundToInt().coerceAtLeast(1)
        val w = (width / COARSE).roundToInt().coerceAtLeast(1)
        val h = (height / COARSE).roundToInt().coerceAtLeast(1)
        soft.setPosition(0, 0, w, h)
        soft.beginRecording().apply {
            scale(w / width.toFloat(), h / height.toFloat())
            drawRenderNode(sharp)
        }
        soft.endRecording()
        val blur = BLUR * density / COARSE
        soft.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
        both.setPosition(0, 0, wide, high + h)
        both.beginRecording().apply {
            save()
            scale(wide / width.toFloat(), high / height.toFloat())
            drawRenderNode(sharp)
            restore()
            translate(0f, high.toFloat())
            drawRenderNode(soft)
        }
        both.endRecording()
        turn = 1 - turn
        val sheet = sheets[turn]?.takeIf { it.width == wide && it.height == high + h } ?: Sheet(wide, high + h).also {
            sheets[turn]?.close()
            sheets[turn] = it
        }
        // The graphics card does one thing after the other, so this is done before anything is drawn that looks at it.
        val seen = sheet.draw(both) ?: return
        picture = BitmapShader(seen, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
        size[0] = wide.toFloat()
        size[1] = high.toFloat()
        size[2] = w.toFloat()
        size[3] = h.toFloat()
        isReady = true
    }

    /** How large the clear and the blurred sky are in the picture. */
    private val size = FloatArray(4)

    private fun tell() {
        // Read without being noticed: a sky that saw its own number change would draw itself for ever.
        Snapshot.withoutReadObservation { version++ }
        watchers.keys.forEach { if (it.isShown) it.postInvalidateOnAnimation() }
    }

    /** Nobody sees the sky for now. Its picture is kept, so that it is there at once the next time. */
    fun rest() {
        isReady = false
        val spare = 1 - turn
        sheets[spare]?.close()
        sheets[spare] = null
    }

    fun forget() {
        isReady = false
        keptLike = null
        picture = null
        sharp.discardDisplayList()
        soft.discardDisplayList()
        both.discardDisplayList()
        for (i in sheets.indices) {
            sheets[i]?.close()
            sheets[i] = null
        }
    }

    private val toSky = Matrix()
    private val numbers = FloatArray(9)

    /**
     * Lets [shader] look at the sky from a pane that stands at [toScreen], with [pad] around it. It mirrors what is up to [reach]
     * above it. False if there is nothing to see.
     */
    internal fun showIn(shader: RuntimeShader, toScreen: Matrix, pad: Float, reach: Float): Boolean {
        val picture = picture ?: return false
        toSky.set(toScreen)
        toSky.preTranslate(-pad, -pad)
        toSky.postTranslate(-place[0].toFloat(), -place[1].toFloat())
        toSky.postScale(size[0] / sharp.width, size[1] / sharp.height)
        toSky.getValues(numbers)
        val down = numbers[Matrix.MSCALE_Y]
        // A pane that has just begun to grow has no size, and nothing in it can be seen.
        if (down == 0f || numbers[Matrix.MSCALE_X] == 0f && numbers[Matrix.MSKEW_X] == 0f) return false
        shader.setInputShader("sky", picture)
        shader.setFloatUniform("uTurn", numbers[Matrix.MSCALE_X], numbers[Matrix.MSKEW_Y], numbers[Matrix.MSKEW_X], down)
        shader.setFloatUniform("uMove", numbers[Matrix.MTRANS_X], numbers[Matrix.MTRANS_Y])
        shader.setFloatUniform("uSky", size[0], size[1], size[2], size[3])
        // Nothing is above the sky, so a pane at its top mirrors what is around it.
        shader.setFloatUniform("uAbove", max(pad - reach, -numbers[Matrix.MTRANS_Y] / down), reach)
        return true
    }

    /** One picture of the sky that the graphics card can draw into and look at. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private class Sheet(val width: Int, val height: Int) {
        private val buffer = HardwareBuffer.create(width, height, HardwareBuffer.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        private val renderer = HardwareBufferRenderer(buffer)

        fun draw(what: RenderNode): Bitmap? {
            renderer.setContentRoot(what)
            renderer.obtainRenderRequest().setColorSpace(SRGB).draw({ it.run() }) { it.fence.close() }
            // A new one each time, or the graphics card might go on showing what it has seen in it before.
            return Bitmap.wrapHardwareBuffer(buffer, SRGB)
        }

        fun close() {
            renderer.setContentRoot(null)
            renderer.close()
            buffer.close()
        }
    }

    private companion object {
        val SRGB: ColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)

        /** What share of its pixels the clear sky has behind glass, which enlarges and bends it anyway. */
        const val FINE = 0.75f

        /** How many times smaller the blurred sky is, and how wide it is blurred in dp. */
        const val COARSE = 5f
        const val BLUR = 10f

        /** How long after the last move the sky rests, in ms. */
        const val CALM = 180L
    }
}

/**
 * How a pane is made. [CHIP] is for what is small, [SHEET] for what covers half the screen, [CHOSEN] is full of colour,
 * and [SMOKED] is a card whose text would be lost on what is behind it, as pale text is on ice.
 * [bend] is how far things at its edge are moved, counted in widths of the edge that bends, [zoom] how much larger things look through its middle, and [guard] how much more tint there is where
 * what is behind would swallow the text.
 */
enum class GlassKind(internal val bend: Float, internal val tint: Float, internal val more: Float, internal val zoom: Float, internal val guard: Float) {
    CARD(2.1f, 1f, 0f, 0.05f, 0.36f),
    CHIP(2f, 0.5f, 0f, 0.06f, 0.24f),
    SHEET(2f, 1f, 0.12f, 0f, 0.24f),
    CHOSEN(1.8f, 0f, 0.74f, 0.04f, 0f),
    SMOKED(2.1f, 1f, 0.46f, 0.05f, 0.36f),
}

/**
 * The corner of a pane as the shader wants it: how far along the edges it reaches, and how square its curve is. A curve that
 * begins early looks calmer than a part of a circle, but needs a straight edge to begin on, so pills stay round.
 */
internal fun cornerOf(corner: Float, width: Float, height: Float): Pair<Float, Float> {
    val half = min(width, height) / 2
    val round = min(corner, half)
    val early = if (round < 1f) 1f else (0.8f * half / round).coerceIn(1f, EARLIEST)
    return round * early to 2f + 1.34f * (early - 1f) / (EARLIEST - 1f)
}

private const val EARLIEST = 1.53f

/**
 * One pane of glass: it bends what is behind it at its edges, is clear in the middle with a breath of frost, catches the light on its rim and
 * mirrors the sky above it, most of all where it is dark behind.
 */
class GlassPane {
    private val shader = RuntimeShader(GLASS)
    private val glass = Paint()
    private var made: List<Any>? = null
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Draws a pane of [width] by [height] at the canvas's origin. [toScreen] is where that is on the screen, [glass] how thick
     * it is from 0 to 1, [press] where a finger rests and how firmly, [fade] how far down the light from above reaches, and [alpha] how
     * much of the pane there is at all.
     * False if there is nothing to see through.
     */
    fun draw(
        canvas: Canvas,
        behind: Backdrop,
        toScreen: Matrix,
        width: Float,
        height: Float,
        corner: Float,
        tint: Color,
        kind: GlassKind,
        density: Float,
        glass: Float = 0.5f,
        pressX: Float = 0f,
        pressY: Float = 0f,
        press: Float = 0f,
        fade: Float = 0.9f * height,
        alpha: Float = 1f,
    ): Boolean {
        if (width < 1f || height < 1f) return false
        if (solid) {
            val round = min(corner, min(width, height) / 2)
            canvas.drawRoundRect(0f, 0f, width, height, round, round, paper.apply { color = tint.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb() })
            return true
        }
        if (!behind.isReady || !canvas.isHardwareAccelerated) return false
        val pad = PAD * density
        if (!behind.showIn(shader, toScreen, pad, REACH * density)) return false
        val now = listOf(width, height, corner, tint, kind, glass, pressX, pressY, press, fade)
        if (now != made) {
            made = now
            val pale = tint.luminance() > 0.5f
            val shade = if (pale || kind == GlassKind.CHOSEN || kind == GlassKind.SHEET) 1f else 0.8f
            val fill = ((0.02f + 0.28f * glass + if (pale) 0.1f else 0f) * kind.tint + kind.more).coerceAtMost(0.92f)
            shader.setFloatUniform("uS", maxOf(fade, 1f))
            shader.setFloatUniform("uR", pad, pad, width, height)
            val (reach, square) = cornerOf(corner, width, height)
            shader.setFloatUniform("uC", reach, square)
            shader.setFloatUniform("uT", tint.red * shade, tint.green * shade, tint.blue * shade, fill)
            // What is small has little to read on it, and stays clear.
            val small = 1f - ((min(width, height) / density - 60f) / 140f).coerceIn(0f, 1f)
            // Glass is seen through, so it is clear unless somebody wants milk. Only a sheet stands on other text, which must not be read through it.
            val frost = when (kind) {
                GlassKind.CHIP -> (0.1f + 0.5f * glass) * (1f - 0.45f * small)
                GlassKind.SHEET -> 0.2f + 0.5f * glass
                else -> (0.04f + 0.6f * glass * glass) * (1f - 0.3f * small)
            }
            shader.setFloatUniform("uF", frost)
            shader.setFloatUniform("uX", density)
            shader.setFloatUniform("uBend", kind.bend)
            shader.setFloatUniform("uZoom", kind.zoom)
            shader.setFloatUniform("uGuard", if (pale) 1f else 0f, kind.guard * if (pale) 1.35f else 1f)
            shader.setFloatUniform("uL", LIGHT_X, LIGHT_Y)
            shader.setFloatUniform("uP", pressX + pad, pressY + pad, press)
        }
        // Its numbers are read when it is given to the paint, so that has to be done again.
        this.glass.shader = shader
        this.glass.alpha = (255 * alpha).roundToInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(-pad, -pad)
        canvas.drawRect(0f, 0f, width + 2 * pad, height + 2 * pad, this.glass)
        canvas.restore()
        return true
    }

    companion object {
        /** Whether this app draws plain cards in place of glass, see [app.cosmic.world.PhoneTheme.solid]. */
        @Volatile var solid = false

        /** Room for the shadow around a pane, in dp. */
        private const val PAD = 26f

        /** How far above itself a pane mirrors the sky, in dp. */
        private const val REACH = 340f

        /** The glass of v5's design, with finer light, calmer corners, colours that part under a finger and tint only where it is needed. */
        private const val GLASS =
            """
uniform shader sky;
uniform float2x2 uTurn;
uniform float2 uMove;
uniform float4 uSky;
uniform float2 uAbove;
uniform float4 uR;
uniform float4 uT;
uniform float2 uC;
uniform float uF;
uniform float uX;
uniform float uBend;
uniform float uZoom;
uniform float uS;
uniform float2 uGuard;
uniform float2 uL;
uniform float3 uP;
const float3 EYE = float3(0.2126, 0.7152, 0.0722);
float3 clearly(float2 p) {
  return float3(sky.eval(clamp(uTurn * p + uMove, float2(0.5), uSky.xy - 0.5)).rgb);
}
float3 softly(float2 p) {
  float2 at = (uTurn * p + uMove) / uSky.xy * uSky.zw;
  return float3(sky.eval(float2(0.0, uSky.y) + clamp(at, float2(0.5), uSky.zw - 0.5)).rgb);
}
float3 seen(float2 p, float f) {
  return mix(clearly(p), softly(p), clamp(f * 2.0, 0.0, 1.0));
}
""" + SHAPE + """
half4 main(float2 q) {
  float3 s = shape(q);
  float d = s.x;
  float2 g = s.yz;
  float within = 1.0 - smoothstep(-0.75, 0.75, d);
  float close = max(d, 0.0) / uX;
  float below = max(shape(q - float2(0.0, 5.0 * uX)).x, 0.0) / uX;
  float shadow = (0.1 * exp(-close / 3.0) + 0.17 * exp(-below / 10.0)) * (1.0 - smoothstep(10.0, 24.0, close)) * (1.0 - within);
  if (within <= 0.0) return half4(0.0, 0.0, 0.0, half(shadow));
  float2 out1 = q - uR.xy - uR.zw * 0.5;
  float2 at = q - out1 * uZoom;
  if (uP.z > 0.0) {
    float2 v = q - uP.xy;
    float near = 1.0 - smoothstep(0.0, 90.0 * uX, length(v));
    at -= v * near * near * 0.16 * uP.z;
  }
  float small = min(uR.z, uR.w);
  float w = clamp(small * 0.32, 8.0 * uX, 32.0 * uX);
  float t = clamp(1.0 + d / w, 0.0, 1.0);
  float fr = uF * (1.0 - 0.94 * smoothstep(0.1, 0.8, t));
  float3 c;
  if (t <= 0.0) {
    c = seen(at, fr);
  } else {
    float f = 1.0 - sqrt(max(0.0, 1.0 - t * t));
    float2 way = g + 0.6 * smoothstep(100.0, 220.0, small / uX) * out1 / max(length(out1), 1.0);
    float2 off = -way / max(length(way), 0.001) * f * uBend * w;
    if (uP.z < 0.01) {
      // Even at rest the rim parts the colours a little.
      c = float3(seen(at + off * 0.91, fr).r, seen(at + off, fr).g, seen(at + off * 1.09, fr).b);
    } else {
      float3 sum = float3(0.0);
      float3 many = float3(0.0);
      for (int i = 0; i < 6; i++) {
        float u = float(i) / 5.0;
        float3 m = max(float3(u * 1.6 - 0.6, 1.0 - abs(u - 0.5) * 2.2, 1.0 - u * 1.6), float3(0.0));
        sum += seen(at + off * (1.0 + 0.36 * (u - 0.5) * uP.z), fr) * m;
        many += m;
      }
      c = sum / many;
    }
  }
  // Both edges look up, the closer to them the farther, and the sides look inwards.
  float edge = 0.5 + abs(out1.y) / uR.w;
  float2 m = float2(q.x - g.x * t * t * 60.0 * uX, 0.92 - 0.75 * (0.35 * min(edge, 1.0) + 0.65 * t));
  float3 mirror = softly(float2(m.x, uAbove.x + m.y * uAbove.y));
  mirror = max(mix(float3(dot(mirror, EYE)), mirror, 1.6), float3(0.0));
  float most = max(mirror.r, max(mirror.g, mirror.b));
  mirror = mirror / max(most, 0.25) * min(most * 1.5 + 0.12, 1.0);
  float dark = 1.0 - smoothstep(0.1, 0.55, dot(c, EYE));
  c = max(mix(float3(dot(c, EYE)), c, 1.5), float3(0.0));
  // Orange would turn olive if only its red were cut off.
  c /= max(1.0, max(c.r, max(c.g, c.b)));
  float bright = clamp(dot(c, EYE), 0.0, 1.0);
  // What is too bright for the text on it gets more of the tint, but never so much that it ends up darker than what is less bright.
  float glare = uGuard.x > 0.5 ? 1.0 - bright : bright;
  float least = 1.0 / (1.0 - min(uGuard.y, 0.94));
  float clear = (1.0 - uT.a) / sqrt(1.0 + (least * least - 1.0) * glare * glare);
  c = mix(c, uT.rgb, min(1.0 - clear, 0.94));
  c += mirror * (0.1 + 0.3 * t * t * t) * (0.3 + 0.7 * dark) * max(1.0 - c, float3(0.0));
  c += 0.05 * (1.0 - smoothstep(0.0, uS, q.y - uR.y));
  float deep = max(-d, 0.0) / uX;
  // The light that went through gathers along the lower edge.
  float pool = (deep - 3.2) / 2.2;
  float low = max(g.y, 0.0);
  c += (mirror * 1.2 + 0.15) * (0.16 * exp(-pool * pool) * low * low * (0.35 + 0.65 * dark));
  float li = dot(g, uL);
  float lobe = li > 0.0 ? li : -0.7 * li;
  float hair = 1.0 - smoothstep(0.35, 1.25, deep);
  float sheen = 1.0 - smoothstep(0.0, 8.0, deep);
  c += hair * (0.12 + 0.58 * lobe * lobe) + sheen * sheen * (0.03 + 0.17 * lobe);
  if (uP.z > 0.0) {
    // Pressed glass is thicker in the middle, and its upper edge throws a shadow into it.
    float into = smoothstep(-9.0, 2.0, shape(q - float2(0.0, 5.0 * uX)).x / uX);
    c *= 1.0 - 0.2 * uP.z * into * (1.0 - hair);
    c += uP.z * (0.03 + 0.2 * exp(-dot(q - uP.xy, q - uP.xy) / (3600.0 * uX * uX)));
  }
  c += (fract(sin(dot(q, float2(12.9898, 78.233))) * 43758.5453) - 0.5) / 160.0;
  return half4(half3(clamp(c, 0.0, 1.0) * within), half(within + shadow));
}
"""
    }
}

/** The light on the edge of a pane without the pane, for glass that the system frosts because it is over another app. */
class GlassLight {
    private val shader = RuntimeShader(LIGHT)
    private val paint = Paint().apply { shader = this@GlassLight.shader }

    fun draw(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, corner: Float, density: Float, alpha: Float = 1f) {
        if (right - left < 1f || bottom - top < 1f || !canvas.isHardwareAccelerated) return
        shader.setFloatUniform("uR", left, top, right - left, bottom - top)
        // The system can only cut its frost along a circle.
        shader.setFloatUniform("uC", min(corner, min(right - left, bottom - top) / 2), 2f)
        shader.setFloatUniform("uX", density)
        shader.setFloatUniform("uL", LIGHT_X, LIGHT_Y)
        shader.setFloatUniform("uA", alpha)
        paint.shader = shader
        canvas.drawRect(left, top, right, bottom, paint)
    }

    private companion object {
        const val LIGHT =
            """
uniform float4 uR;
uniform float2 uC;
uniform float uX;
uniform float2 uL;
uniform float uA;
""" + SHAPE + """
half4 main(float2 q) {
  float3 s = shape(q);
  float within = 1.0 - smoothstep(-0.75, 0.75, s.x);
  float deep = max(-s.x, 0.0) / uX;
  float li = dot(s.yz, uL);
  float lobe = li > 0.0 ? li : -0.7 * li;
  float hair = 1.0 - smoothstep(0.35, 1.25, deep);
  float sheen = 1.0 - smoothstep(0.0, 8.0, deep);
  float a = hair * (0.12 + 0.58 * lobe * lobe) + sheen * sheen * (0.03 + 0.17 * lobe);
  a += 0.05 * (1.0 - smoothstep(0.0, 0.9, (q.y - uR.y) / uR.w));
  return half4(half(clamp(a, 0.0, 1.0) * within * uA));
}
"""
    }
}

/** Where the light comes from: above, and a little from the left. */
private const val LIGHT_X = -0.26f
private const val LIGHT_Y = -0.966f

/** How far a point is from the edge of the pane, below zero inside it, and which way the nearest edge faces. */
private const val SHAPE =
    """
float3 shape(float2 p) {
  float2 h = uR.zw * 0.5;
  float2 c = p - uR.xy - h;
  float2 side = float2(c.x < 0.0 ? -1.0 : 1.0, c.y < 0.0 ? -1.0 : 1.0);
  float2 k = abs(c) - h + uC.x;
  if (k.x > 0.0 && k.y > 0.0) {
    float most = max(k.x, k.y);
    float2 u = k / most;
    float g = most * pow(pow(u.x, uC.y) + pow(u.y, uC.y), 1.0 / uC.y);
    float2 slope = pow(k / g, float2(uC.y - 1.0));
    float steep = max(length(slope), 0.001);
    return float3((g - uC.x) / steep, side * slope / steep);
  }
  return float3(max(k.x, k.y) - uC.x, side * (k.x > k.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
}
"""

/** What glass looks through here. Null where there is no sky of ours, and then panes are plain. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Keeps what this draws for the glass in front of it, before the sky [under] it if there is one. [moving] reads whatever makes
 * it move. [like] says what the sky is like, if it can: as long as that is the same, it isn't kept again.
 */
@Composable
fun Modifier.keepFor(backdrop: Backdrop, view: View, under: Backdrop? = null, like: () -> Any? = { null }, moving: () -> Unit): Modifier {
    val alike by rememberUpdatedState(like)
    return this then
        remember(backdrop, view, under) {
            // A layer of its own, so that glass in front of it can change without the sky being drawn again.
            Modifier.then(KeeperElement(backdrop, under)).graphicsLayer().drawWithContent {
                moving()
                val scope = this
                under?.version
                backdrop.record(drawContext.canvas.nativeCanvas, view, size.width.roundToInt(), size.height.roundToInt(), density, under, alike) { canvas ->
                    draw(this, layoutDirection, ComposeCanvas(canvas), size) { scope.drawContent() }
                }
            }
        }
}

/**
 * A pane of glass under what this draws. [plain] stands in for it where glass can't be. A row of a long list draws its part of
 * a pane that goes on [above] and [below] it, so that together the rows look like one. A pane that is a button gives way under
 * a finger if it is told of its [touch].
 */
fun Modifier.glass(
    corner: Dp,
    tint: Color,
    kind: GlassKind = GlassKind.CARD,
    thickness: Float = 0.5f,
    plain: Color = tint,
    above: Dp = 0.dp,
    below: Dp = 0.dp,
    touch: InteractionSource? = null,
): Modifier = this then GlassElement(corner, tint, kind, thickness, plain, above, below, touch)

/** Marks what is kept for [backdrop], so that glass within it can tell. */
private data class KeeperElement(val backdrop: Backdrop, val under: Backdrop?) : ModifierNodeElement<KeeperNode>() {
    override fun create() = KeeperNode(backdrop, under)

    override fun update(node: KeeperNode) {
        node.backdrop = backdrop
        node.under = under
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "keptForGlass"
    }
}

private class KeeperNode(var backdrop: Backdrop, var under: Backdrop?) : Modifier.Node(), TraversableNode {
    override val traverseKey get() = KEEPER
}

private const val KEEPER = "app.cosmic.glass.keeper"

/** How far down the light reaches in a pane made of rows, in dp. */
private const val FADE = 48f

private data class GlassElement(
    val corner: Dp,
    val tint: Color,
    val kind: GlassKind,
    val thickness: Float,
    val plain: Color,
    val above: Dp,
    val below: Dp,
    val touch: InteractionSource?,
) :
    ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(this)

    override fun update(node: GlassNode) {
        val isOther = node.look.touch !== touch
        node.look = this
        if (isOther) node.feel()
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glass"
    }
}

private class GlassNode(var look: GlassElement) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode, ViewTreeObserver.OnPreDrawListener {
    private val pane = GlassPane()
    private var view: View? = null
    private var here: LayoutCoordinates? = null
    private val place = Matrix()
    private val whole = Matrix()
    private val now = Matrix()

    override fun onAttach() {
        view = currentValueOf(LocalView).also { it.viewTreeObserver.addOnPreDrawListener(this) }
        feel()
    }

    private val give = GlassTouch { if (isAttached) invalidateDraw() }
    private var feeling: Job? = null
    private val form = Matrix()

    /** Listens to whatever presses this. */
    fun feel() {
        feeling?.cancel()
        give.drop()
        val touch = look.touch ?: return
        feeling = coroutineScope.launch {
            var held: PressInteraction.Press? = null
            touch.interactions.collect {
                when (it) {
                    is PressInteraction.Press -> {
                        held = it
                        give.down(it.pressPosition.x, it.pressPosition.y)
                    }
                    is PressInteraction.Release -> if (it.press === held) give.up()
                    is PressInteraction.Cancel -> if (it.press === held) give.up()
                }
            }
        }
    }

    /**
     * What this looks through. A pane that is itself part of that would show itself for ever, and the graphics card would never
     * be done, so it looks through to what is behind it instead.
     */
    private fun behind(): Backdrop? {
        var behind = currentValueOf(LocalBackdrop) ?: return null
        var isClear = true
        traverseAncestors(KEEPER) {
            if (it is KeeperNode && it.backdrop === behind) {
                val under = it.under
                if (under == null) isClear = false else behind = under
            }
            isClear
        }
        return behind.takeIf { isClear }
    }

    override fun onDetach() {
        view?.viewTreeObserver?.removeOnPreDrawListener(this)
        give.drop()
        view = null
        here = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        here = coordinates
        look()
    }

    /** Pages and menus move without anything being drawn again, but what is behind them changes. */
    override fun onPreDraw(): Boolean {
        look()
        return true
    }

    /** Works out where this is on the screen, and draws it again if that is somewhere else. */
    private fun look() {
        val view = view ?: return
        val here = here?.takeIf { it.isAttached && it.size.width > 0 && it.size.height > 0 } ?: return
        val from = here.localToRoot(Offset.Zero)
        val to = here.localToRoot(Offset(here.size.width.toFloat(), here.size.height.toFloat()))
        now.reset()
        view.transformMatrixToGlobal(now)
        now.preTranslate(from.x, from.y)
        now.preScale((to.x - from.x) / here.size.width, (to.y - from.y) / here.size.height)
        if (now == place) return
        place.set(now)
        currentValueOf(LocalBackdrop)?.stir()
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val behind = behind()
        val canvas = drawContext.canvas.nativeCanvas
        behind?.version
        val above = look.above.toPx()
        val height = size.height + above + look.below.toPx()
        val isPart = height != size.height
        whole.set(place)
        if (isPart) {
            whole.preTranslate(0f, -above)
            canvas.save()
            // Beside the row there is room for the shadow.
            canvas.clipRect(-size.width, if (above > 0) 0f else -size.height, 2 * size.width, if (look.below > 0.dp) size.height else 2 * size.height)
            canvas.translate(0f, -above)
        }
        val isGiving = !isPart && !give.isAtRest
        if (isGiving) {
            give.shape(form, size.width, height, density)
            whole.preConcat(form)
            canvas.save()
            canvas.concat(form)
        }
        val drawn =
            behind != null &&
                pane.draw(
                    canvas, behind, whole, size.width, height, look.corner.toPx(), look.tint, look.kind, density, look.thickness,
                    // The light has to end within the first row, or every row of a group would begin with it again.
                    fade = if (isPart) FADE * density else 0.9f * height,
                    pressX = give.x, pressY = give.y, press = if (isGiving) give.firmness else 0f,
                )
        if (!drawn) {
            val round = min(look.corner.toPx(), min(size.width, height) / 2)
            drawRoundRect(look.plain, size = Size(size.width, height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(round))
        }
        if (isPart) canvas.restore()
        drawContent()
        if (isGiving) canvas.restore()
    }
}

/** Glass behind an Android view, as its background. */
class GlassDrawable(
    private val view: View,
    private val behind: () -> Backdrop?,
    private val tint: Color,
    private val corner: Dp = 26.dp,
    private val kind: GlassKind = GlassKind.CARD,
    /** How far it goes on past the view's edges, for what ends outside the screen: left, top, right and bottom. */
    private val beyond: Rect = Rect(),
    private val thickness: Float = 0.5f,
) : android.graphics.drawable.Drawable() {
    private val pane = GlassPane()
    private val plain = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = tint.toArgb() }
    private val at = Matrix()
    private val shape = android.graphics.Path()
    private val touch = GlassTouch(::give)

    /** How much larger and where the view was made last, to notice when something else moves it. */
    private var wide = 1f
    private var high = 1f
    private var aside = 0f
    private var down = 0f
    private var homeX = 0f
    private var homeY = 0f
    private var isOurs = false

    override fun isStateful() = true

    override fun setHotspot(x: Float, y: Float) = touch.move(x, y)

    override fun onStateChange(state: IntArray): Boolean {
        val now = android.R.attr.state_pressed in state
        if (now == isPressed) return false
        isPressed = now
        if (now) {
            // Sheets and what has a size of its own just now stay as they are.
            if (touch.isAtRest) {
                isOurs = kind != GlassKind.SHEET && beyond.isEmpty && view.isClickable && view.scaleX == 1f && view.scaleY == 1f
                homeX = view.translationX
                homeY = view.translationY
                wide = 1f
                high = 1f
                aside = homeX
                down = homeY
            }
            touch.down(touch.x, touch.y)
        } else {
            touch.up()
        }
        return true
    }

    /** Another background takes its place, which won't hear that the finger is gone. */
    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        if (!visible && !touch.isAtRest) touch.up()
        return super.setVisible(visible, restart)
    }

    private var isPressed = false

    /** Lets the view follow the finger, with all that is on it. */
    private fun give() {
        invalidateSelf()
        if (!isOurs) return
        if (view.scaleX != wide || view.scaleY != high || view.translationX != aside || view.translationY != down) {
            // Something else moves it now. What that leaves alone goes back to how it was.
            isOurs = false
            if (view.scaleX == wide) view.scaleX = 1f
            if (view.scaleY == high) view.scaleY = 1f
            if (view.translationX == aside) view.translationX = homeX
            if (view.translationY == down) view.translationY = homeY
            return
        }
        val density = view.resources.displayMetrics.density
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        view.scaleX = touch.swellX(w, h, density)
        view.scaleY = touch.swellY(w, h, density)
        view.translationX = homeX + touch.leanX(density)
        view.translationY = homeY + touch.leanY(density)
        wide = view.scaleX
        high = view.scaleY
        aside = view.translationX
        down = view.translationY
        if (touch.isAtRest) isOurs = false
    }

    override fun draw(canvas: Canvas) {
        val density = view.resources.displayMetrics.density
        val box = Rect(bounds.left - beyond.left, bounds.top - beyond.top, bounds.right + beyond.right, bounds.bottom + beyond.bottom)
        at.reset()
        view.transformMatrixToGlobal(at)
        at.preTranslate(box.left.toFloat(), box.top.toFloat())
        canvas.save()
        canvas.translate(box.left.toFloat(), box.top.toFloat())
        val backdrop = behind()?.also { it.watch(view) }
        val w = box.width().toFloat()
        val h = box.height().toFloat()
        val round = corner.value * density
        if (isCut()) {
            shape.rewind()
            shape.addRoundRect(0f, 0f, w, h, round, round, android.graphics.Path.Direction.CW)
            canvas.clipPath(shape)
        }
        if (backdrop == null || !pane.draw(canvas, backdrop, at, w, h, round, tint, kind, density, thickness, pressX = touch.x - box.left, pressY = touch.y - box.top, press = touch.firmness)) {
            canvas.drawRoundRect(0f, 0f, w, h, round, round, plain)
        }
        canvas.restore()
    }

    /** Whether the shadow would end at the edges of the view, where it is seen as a square on a bright sky. */
    private fun isCut() = bounds.left == 0 && bounds.top == 0 && bounds.width() == view.width && bounds.height() == view.height &&
        beyond.isEmpty && (view.parent as? android.view.ViewGroup)?.clipChildren != false

    /** What is in the view can be cut to the shape of the glass. It has no shadow, which would be seen through it. */
    override fun getOutline(outline: android.graphics.Outline) {
        val round = min(corner.value * view.resources.displayMetrics.density, min(bounds.width(), bounds.height()) / 2f)
        outline.setRoundRect(bounds.left - beyond.left, bounds.top - beyond.top, bounds.right + beyond.right, bounds.bottom + beyond.bottom, round)
        outline.alpha = 0f
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
