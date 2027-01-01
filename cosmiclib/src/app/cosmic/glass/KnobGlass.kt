package app.cosmic.glass

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * The knob of a switch or a slider. At rest it is solid. While somebody holds or moves it, it swells to a drop of clear glass
 * that bends the track it is on.
 */
class KnobGlass {
    private val shader = RuntimeShader(KNOB)
    private val paint = Paint()

    /**
     * Draws a knob round [x] and [y] that is [size] wide at rest and has the colour [solid] then. [clear] is how much of it is
     * glass, and [haste] how far it is drawn out by being moved fast, both from 0 to 1. The [track] has the colour [on] up to
     * [until], and [off] after it. The knob stays within [room].
     */
    fun draw(canvas: Canvas, x: Float, y: Float, size: Float, solid: Int, clear: Float, haste: Float, track: RectF, on: Int, off: Int, until: Float, room: RectF, density: Float) {
        val high = min(size + (LENS_HIGH * density - size) * clear, room.height()) * (1f - 0.12f * haste)
        val wide = min(size + (LENS_WIDE * density - size) * clear, room.width()) * (1f + 0.2f * haste)
        val left = (x - wide / 2).coerceIn(room.left, maxOf(room.left, room.right - wide))
        val top = (y - high / 2).coerceIn(room.top, maxOf(room.top, room.bottom - high))
        if (!canvas.isHardwareAccelerated) {
            paint.shader = null
            paint.isAntiAlias = true
            paint.color = solid
            canvas.drawRoundRect(left, top, left + wide, top + high, high / 2, high / 2, paint)
            return
        }
        shader.setFloatUniform("uK", left, top, wide, high)
        shader.setFloatUniform("uTrack", track.left, track.top, track.width(), track.height())
        shader.setColorUniform("uOn", on)
        shader.setColorUniform("uOff", off)
        shader.setColorUniform("uSolid", solid)
        shader.setFloatUniform("uUntil", until)
        shader.setFloatUniform("uClear", clear)
        shader.setFloatUniform("uX", density)
        paint.shader = shader
        val pad = PAD * density
        canvas.drawRect(left - pad, top - pad, left + wide + pad, top + high + pad, paint)
    }

    private companion object {
        /** How large the drop is, in dp. */
        const val LENS_WIDE = 40f
        const val LENS_HIGH = 34f

        /** Room for the shadow. */
        const val PAD = 8f

        const val KNOB = """
uniform float4 uK;
uniform float4 uTrack;
layout(color) uniform half4 uOn;
layout(color) uniform half4 uOff;
layout(color) uniform half4 uSolid;
uniform float uUntil;
uniform float uClear;
uniform float uX;
float3 pill(float2 p, float4 r) {
  float2 h = r.zw * 0.5;
  float c = min(h.x, h.y);
  float2 v = p - r.xy - h;
  float2 u = v - clamp(v, -(h - c), h - c);
  float far = length(u);
  return float3(far - c, far > 0.001 ? u / far : float2(0.0));
}
float4 behind(float2 p) {
  float on = smoothstep(0.75, -0.75, p.x - uUntil);
  float4 c = mix(float4(uOff), float4(uOn), on);
  return float4(c.rgb * c.a, c.a) * smoothstep(0.75, -0.75, pill(p, uTrack).x);
}
half4 main(float2 q) {
  float3 s = pill(q, uK);
  float d = s.x;
  float2 g = s.yz;
  float within = smoothstep(0.75, -0.75, d);
  float below = max(pill(q - float2(0.0, 1.5 * uX), uK).x, 0.0) / uX;
  float shadow = 0.22 * uClear * exp(-below / 2.2) * (1.0 - within);
  if (within <= 0.0) return half4(0.0, 0.0, 0.0, half(shadow));
  float2 mid = uK.xy + uK.zw * 0.5;
  float deep = max(-d, 0.0) / uX;
  float w = uK.w * 0.42;
  float t = clamp(1.0 + d / w, 0.0, 1.0);
  float bend = (1.0 - sqrt(max(0.0, 1.0 - t * t))) * w * 1.7 * uClear;
  // The middle enlarges, and the rim shows what is on the other side.
  float2 at = mid + (q - mid) * (1.0 - 0.12 * uClear) - g * bend;
  float4 c = behind(at);
  c.r = behind(at - g * bend * 0.14).r;
  c.b = behind(at + g * bend * 0.14).b;
  float li = dot(g, float2(-0.26, -0.966));
  float lobe = li > 0.0 ? li : -0.7 * li;
  float hair = 1.0 - smoothstep(0.35, 1.25, deep);
  float sheen = 1.0 - smoothstep(0.0, 7.0, deep);
  float light = 0.1 + hair * (0.25 + 0.6 * lobe * lobe) + sheen * sheen * (0.06 + 0.26 * lobe);
  // Under the upper rim it is darker, as the drop is thick there.
  float inner = smoothstep(-5.0, 1.5, pill(q - float2(0.0, 3.5 * uX), uK).x / uX);
  c.rgb *= 1.0 - 0.2 * inner;
  c.a = c.a + (1.0 - c.a) * 0.08 * inner;
  c += (1.0 - c) * light;
  float4 solid = float4(uSolid.rgb * uSolid.a, uSolid.a);
  return half4(mix(solid, clamp(c, 0.0, 1.0), smoothstep(0.0, 0.7, uClear)) * within);
}
"""
    }
}

/**
 * The knob of an Android [view] that is a switch, as its drawable. It knows what it is doing by being pressed and moved about.
 * [track] is where the track is in the view, and [colour] what colour that has when the knob is so much of the way to being on.
 */
class KnobDrawable(private val view: View, private val size: Int, private val track: () -> Rect, private val colour: (Float) -> Int) : Drawable() {
    private val knob = KnobGlass()
    private val touch = GlassTouch(::invalidateSelf)
    private val haste = GlassTouch(::invalidateSelf)
    private val lane = RectF()
    private val room = RectF()
    private var tint: ColorStateList? = null
    private var isPressed = false
    private var touchedAt = 0L
    private var wasAt = Int.MIN_VALUE

    /** It slides to the other side after the finger is gone, and is glass until it is there. */
    private val settle = Runnable {
        haste.up()
        if (!isPressed) touch.up()
    }

    override fun getIntrinsicWidth() = size

    override fun getIntrinsicHeight() = size

    override fun isStateful() = true

    override fun setTintList(tint: ColorStateList?) {
        this.tint = tint
        invalidateSelf()
    }

    override fun onStateChange(state: IntArray): Boolean {
        val now = android.R.attr.state_pressed in state && android.R.attr.state_enabled in state
        if (now != isPressed) {
            isPressed = now
            touchedAt = SystemClock.uptimeMillis()
            view.removeCallbacks(settle)
            if (now) touch.down(0f, 0f) else view.postDelayed(settle, STILL)
        }
        return true
    }

    override fun onBoundsChange(bounds: Rect) {
        val before = wasAt
        wasAt = bounds.centerX()
        if (before == Int.MIN_VALUE || before == wasAt || SystemClock.uptimeMillis() - touchedAt > RECENT && !isPressed) return
        touchedAt = SystemClock.uptimeMillis()
        if (abs(wasAt - before) > view.resources.displayMetrics.density) haste.down(0f, 0f)
        view.removeCallbacks(settle)
        view.postDelayed(settle, STILL)
    }

    override fun draw(canvas: Canvas) {
        val density = view.resources.displayMetrics.density
        lane.set(track())
        // The view is cut at its edges.
        room.set(lane)
        room.inset(0f, -SPILL * density)
        val along = ((bounds.exactCenterX() - lane.left - lane.height() / 2) / maxOf(lane.width() - lane.height(), 1f)).coerceIn(0f, 1f)
        val colour = colour(if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1f - along else along)
        val solid = tint?.getColorForState(state, tint!!.defaultColor) ?: Color.WHITE
        knob.draw(
            canvas, bounds.exactCenterX(), bounds.exactCenterY(), REST * density, solid, touch.firmness, haste.firmness, lane, colour, colour, 0f, room, density,
        )
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        /** How large it is at rest, in dp. */
        const val REST = 24f

        /** How far the drop goes beyond the track, in dp. */
        const val SPILL = 1f

        /** How long it has to be still to have arrived, and how long a touch is remembered, in ms. */
        const val STILL = 110L
        const val RECENT = 400L
    }
}
