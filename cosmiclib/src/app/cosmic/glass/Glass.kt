package app.cosmic.glass

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.snapshots.Snapshot
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What stands behind glass: the sky as it was last drawn, once as it is and once blurred. Both are kept on the graphics card,
 * so a pane costs no more than two small pictures. Nothing here knows about the launcher.
 */
class Backdrop {
    private val sharp = RenderNode("CosmicSky").apply { setUseCompositingLayer(true, null) }
    private val soft = RenderNode("CosmicSkySoft").apply { setUseCompositingLayer(true, null) }

    /** Where the sky begins, on the screen. */
    private val place = IntArray(2)

    var isReady = false
        private set

    /** Changes with every new picture of the sky. The system refreshes a shared picture only where it is first seen, so panes ask. */
    var version by mutableIntStateOf(0)
        private set

    private val watchers = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    /** Draws [view] again whenever the sky has changed. */
    fun watch(view: View) {
        watchers += view
    }

    /** Draws a sky of [width] by [height] onto [canvas] and keeps it. */
    fun record(canvas: Canvas, from: View, width: Int, height: Int, density: Float, sky: (Canvas) -> Unit) {
        if (!canvas.isHardwareAccelerated || width <= 0 || height <= 0) return sky(canvas)
        from.getLocationOnScreen(place)
        sharp.setPosition(0, 0, width, height)
        sky(sharp.beginRecording())
        sharp.endRecording()
        val w = (width / COARSE).roundToInt()
        val h = (height / COARSE).roundToInt()
        soft.setPosition(0, 0, w, h)
        soft.beginRecording().apply {
            scale(w / width.toFloat(), h / height.toFloat())
            drawRenderNode(sharp)
        }
        soft.endRecording()
        val blur = BLUR * density / COARSE
        soft.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
        canvas.drawRenderNode(sharp)
        isReady = true
        // Read without being noticed: a sky that saw its own number change would draw itself for ever.
        Snapshot.withoutReadObservation { version++ }
        watchers.forEach { if (it.isShown) it.postInvalidateOnAnimation() }
    }

    fun forget() {
        isReady = false
        sharp.discardDisplayList()
        soft.discardDisplayList()
    }

    /** Draws the sky as it is, and beside it at [apart] the blurred one, seen from something at [fromScreen]. */
    internal fun draw(canvas: Canvas, fromScreen: Matrix, pad: Float, apart: Float, height: Float) {
        for (blurred in 0..1) {
            canvas.save()
            val left = blurred * apart
            canvas.clipRect(left, 0f, left + apart, height)
            canvas.translate(left + pad, pad)
            canvas.concat(fromScreen)
            canvas.translate(place[0].toFloat(), place[1].toFloat())
            if (blurred == 1) {
                canvas.scale(sharp.width / soft.width.toFloat(), sharp.height / soft.height.toFloat())
                canvas.drawRenderNode(soft)
            } else {
                canvas.drawRenderNode(sharp)
            }
            canvas.restore()
        }
    }

    private companion object {
        /** How many times smaller the blurred sky is, and how wide it is blurred in dp. */
        const val COARSE = 5f
        const val BLUR = 13f
    }
}

/** How a pane is made. [CHIP] is for what is small, [SHEET] for what covers half the screen, and [CHOSEN] is full of colour. */
enum class GlassKind(internal val bend: Float, internal val tint: Float, internal val more: Float) {
    CARD(54f, 1f, 0f),
    CHIP(58f, 0.55f, 0f),
    SHEET(54f, 1f, 0.1f),
    CHOSEN(54f, 0f, 0.86f),
}

/** One pane of glass: it bends what is behind it at its edges, frosts it in the middle and catches the light on its rim. */
class GlassPane {
    private val node = RenderNode("CosmicGlass")
    private val shader = RuntimeShader(GLASS)
    private var made: List<Any>? = null
    private val fromScreen = Matrix()

    /**
     * Draws a pane of [width] by [height] at the canvas's origin. [toScreen] is where that is on the screen, [glass] how thick
     * it is from 0 to 1, and [press] where a finger rests and how firmly. False if there is nothing to see through.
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
    ): Boolean {
        if (!behind.isReady || !canvas.isHardwareAccelerated || width < 1f || height < 1f) return false
        if (!toScreen.invert(fromScreen)) return false
        val pad = PAD * density
        val apart = kotlin.math.ceil(width + 2 * pad)
        val high = kotlin.math.ceil(height + 2 * pad)
        val now = listOf(width, height, corner, tint, kind, glass, pressX, pressY, press)
        node.setPosition(0, 0, (apart * 2).toInt(), high.toInt())
        behind.draw(node.beginRecording(), fromScreen, pad, apart, high)
        node.endRecording()
        if (now != made) {
            made = now
            val pale = tint.luminance() > 0.5f
            val shade = if (pale || kind == GlassKind.CHOSEN || kind == GlassKind.SHEET) 1f else 0.8f
            val fill = ((0.06f + 0.56f * glass + if (pale) 0.3f else 0f) * kind.tint + kind.more).coerceAtMost(0.92f)
            shader.setFloatUniform("uApart", apart, high)
            shader.setFloatUniform("uR", pad, pad, width, height)
            shader.setFloatUniform("uC", min(corner, min(width, height) / 2))
            shader.setFloatUniform("uT", tint.red * shade, tint.green * shade, tint.blue * shade, fill)
            shader.setFloatUniform("uF", if (kind == GlassKind.CHIP) 0.15f + 0.55f * glass else 0.2f + 0.75f * glass)
            shader.setFloatUniform("uX", density)
            shader.setFloatUniform("uBend", kind.bend)
            shader.setFloatUniform("uL", -0.522f, -0.853f)
            shader.setFloatUniform("uP", pressX + pad, pressY + pad, press)
            node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "sky"))
        }
        canvas.save()
        canvas.translate(-pad, -pad)
        canvas.clipRect(0f, 0f, apart, high)
        canvas.drawRenderNode(node)
        canvas.restore()
        return true
    }

    private companion object {
        /** Room for the shadow around a pane, in dp. */
        const val PAD = 26f

        /** The glass of v5's design, line for line. */
        const val GLASS =
            """
uniform shader sky;
uniform float2 uApart;
uniform float4 uR;
uniform float4 uT;
uniform float uC;
uniform float uF;
uniform float uX;
uniform float uBend;
uniform float2 uL;
uniform float3 uP;
float3 seen(float2 p, float f) {
  p = clamp(p, float2(1.0), uApart - 1.0);
  float3 a = float3(sky.eval(p).rgb);
  float3 b = float3(sky.eval(p + float2(uApart.x, 0.0)).rgb);
  return mix(a, b, clamp(f * 2.0, 0.0, 1.0));
}
float sd(float2 p) {
  float2 h = uR.zw * 0.5;
  float2 d = abs(p - uR.xy - h) - h + uC;
  return min(max(d.x, d.y), 0.0) + length(max(d, float2(0.0))) - uC;
}
half4 main(float2 q) {
  if (q.x > uApart.x) return half4(0.0);
  float d = sd(q);
  float2 g = float2(sd(q + float2(1.0, 0.0)) - sd(q - float2(1.0, 0.0)), sd(q + float2(0.0, 1.0)) - sd(q - float2(0.0, 1.0)));
  g /= max(length(g), 0.001);
  float within = 1.0 - smoothstep(-0.75, 0.75, d);
  float shadow = exp(-max(d, 0.0) / (9.0 * uX)) * 0.26 * (1.0 - within);
  if (within <= 0.0) return half4(0.0, 0.0, 0.0, half(shadow));
  float w = min(22.0 * uX, min(uR.z, uR.w) * 0.5);
  float t = clamp(1.0 + d / w, 0.0, 1.0);
  float f = 1.0 - sqrt(max(0.0, 1.0 - t * t));
  float2 off = -g * f * uBend * uX;
  float fr = uF * (1.0 - 0.8 * t * t);
  float3 c = float3(seen(q + off * 0.88, fr).r, seen(q + off, fr).g, seen(q + off * 1.12, fr).b);
  c = max(mix(float3(dot(c, float3(0.3, 0.59, 0.11))), c, 1.3), float3(0.0));
  c = mix(c, uT.rgb, uT.a);
  c += 0.035 * (1.0 - (q.y - uR.y) / max(uR.w, 1.0));
  float li = dot(g, uL);
  float e = 1.0 - smoothstep(0.0, 1.5 * uX, abs(d + 0.9 * uX));
  c += e * (0.08 + 0.62 * pow(max(li, 0.0), 2.0) + 0.3 * pow(max(-li, 0.0), 2.0)) + pow(t, 5.0) * (0.05 + 0.1 * max(li, 0.0));
  c += uP.z * 0.3 * exp(-dot(q - uP.xy, q - uP.xy) / (3600.0 * uX * uX));
  return half4(half3(clamp(c, 0.0, 1.0) * within), half(within + shadow));
}
"""
    }
}

/** What glass looks through here. Null where there is no sky of ours, and then panes are plain. */
val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Keeps what this draws for the glass in front of it. [moving] reads whatever makes the sky move. */
@Composable
fun Modifier.keepFor(backdrop: Backdrop, view: View, moving: () -> Unit): Modifier =
    this then
        remember(backdrop, view) {
            // A layer of its own, so that glass in front of it can change without the sky being drawn again.
            Modifier.graphicsLayer().drawWithContent {
                moving()
                val scope = this
                backdrop.record(drawContext.canvas.nativeCanvas, view, size.width.roundToInt(), size.height.roundToInt(), density) { canvas ->
                    draw(this, layoutDirection, ComposeCanvas(canvas), size) { scope.drawContent() }
                }
            }
        }

/** A pane of glass under what this draws. [plain] stands in for it where glass can't be. */
fun Modifier.glass(corner: Dp, tint: Color, kind: GlassKind = GlassKind.CARD, thickness: Float = 0.5f, plain: Color = tint): Modifier =
    this then GlassElement(corner, tint, kind, thickness, plain)

private data class GlassElement(val corner: Dp, val tint: Color, val kind: GlassKind, val thickness: Float, val plain: Color) :
    ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(this)

    override fun update(node: GlassNode) {
        node.look = this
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
    private val now = Matrix()

    override fun onAttach() {
        view = currentValueOf(LocalView).also { it.viewTreeObserver.addOnPreDrawListener(this) }
    }

    override fun onDetach() {
        view?.viewTreeObserver?.removeOnPreDrawListener(this)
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
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val behind = currentValueOf(LocalBackdrop)
        val canvas = drawContext.canvas.nativeCanvas
        behind?.version
        val drawn =
            behind != null &&
                pane.draw(canvas, behind, place, size.width, size.height, look.corner.toPx(), look.tint, look.kind, density, look.thickness)
        if (!drawn) {
            val round = min(look.corner.toPx(), min(size.width, size.height) / 2)
            drawRoundRect(look.plain, cornerRadius = androidx.compose.ui.geometry.CornerRadius(round))
        }
        drawContent()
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
    private var glow = 0f
    private var x = 0f
    private var y = 0f
    private var glowing: ValueAnimator? = null

    override fun isStateful() = true

    override fun setHotspot(x: Float, y: Float) {
        this.x = x
        this.y = y
    }

    override fun onStateChange(state: IntArray): Boolean {
        val to = if (android.R.attr.state_pressed in state) 1f else 0f
        if (glowing?.isRunning != true && glow == to) return false
        glowing?.cancel()
        glowing = ValueAnimator.ofFloat(glow, to).apply {
            duration = if (to > 0) 120 else 360
            addUpdateListener {
                glow = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
        return true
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
        if (backdrop == null || !pane.draw(canvas, backdrop, at, w, h, round, tint, kind, density, thickness, pressX = x - box.left, pressY = y - box.top, press = glow)) {
            canvas.drawRoundRect(0f, 0f, w, h, round, round, plain)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
