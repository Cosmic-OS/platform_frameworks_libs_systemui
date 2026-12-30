package app.cosmic.hue

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** A colour as a small planet, lit from the upper left. What is see-through shows a little of the dark and light behind it. */
class Ball {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val place = Matrix()
    private var made = 0
    private var bright = false
    private var skin: Shader? = null
    private val sun by lazy {
        RadialGradient(-0.34f, -0.48f, 1.55f, intArrayOf(0x73FFFFFF, 0xFFFFFF, 0, 0x61000000), floatArrayOf(0f, 0.42f, 0.421f, 1f), Shader.TileMode.CLAMP)
    }

    /** A [bright] one is for moons and other things to take hold of. */
    fun draw(canvas: Canvas, x: Float, y: Float, r: Float, colour: Int, density: Float, bright: Boolean = false) {
        val opacity = colour ushr 24
        if (opacity in 1..254) {
            paint.shader = null
            paint.color = 0x66888892
            canvas.drawArc(x - r, y - r, x + r, y + r, 0f, 90f, true, paint)
            canvas.drawArc(x - r, y - r, x + r, y + r, 180f, 90f, true, paint)
        }
        if (opacity > 0) {
            if (skin == null || made != colour || this.bright != bright) {
                made = colour
                this.bright = bright
                skin = skin(colour, if (bright) 1f else 0.45f)
            }
            place.setScale(r, r)
            place.postTranslate(x, y)
            skin?.setLocalMatrix(place)
            paint.color = 0xFF shl 24
            paint.shader = skin
            canvas.drawCircle(x, y, r, paint)
        }
        // Black on dark glass and white on pale glass would have no edge.
        line.strokeWidth = density
        line.color = if (opacity == 0) 0xB0888892.toInt() else 0x50888892
        canvas.drawCircle(x, y, r - density / 2, line)
        if (opacity == 0) canvas.drawLine(x - r * 0.7f, y + r * 0.7f, x + r * 0.7f, y - r * 0.7f, line)
    }

    /** Makes a planet of whatever is drawn there already, such as a circle of more than one colour. */
    fun light(canvas: Canvas, x: Float, y: Float, r: Float) {
        place.setScale(r, r)
        place.postTranslate(x, y)
        sun.setLocalMatrix(place)
        paint.color = 0xFF shl 24
        paint.shader = sun
        canvas.drawCircle(x, y, r, paint)
    }

    private fun skin(colour: Int, shine: Float): Shader {
        val opacity = colour ushr 24
        fun mixed(with: Int, much: Float) = Hues.mix(colour, with, much) and 0xFFFFFF or (opacity shl 24)
        return RadialGradient(-0.34f, -0.48f, 1.55f, intArrayOf(mixed(WHITE, shine), colour, mixed(BLACK, 0.38f)), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
    }

    companion object {
        internal const val WHITE = -1
        internal const val BLACK = 0xFF shl 24
    }
}

/** A colour as a small planet, for whatever shows pictures. */
class BallDrawable @JvmOverloads constructor(private val colour: Int, private val density: Float, private val size: Int = -1) : Drawable() {
    private val ball = Ball()

    override fun draw(canvas: Canvas) = ball.draw(canvas, bounds.exactCenterX(), bounds.exactCenterY(), minOf(bounds.width(), bounds.height()) / 2f, colour, density)

    override fun getIntrinsicWidth() = size

    override fun getIntrinsicHeight() = size

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The track of a slider that is full of colour, and the moon that is moved along it. */
class HueTrack(private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = 0x66FFFFFF
    }
    private val moon = Moon(density)
    private var colours: IntArray? = null
    private var from = 0f
    private var to = 0f

    /** Draws it from [left] to [right] with the moon [at] between 0 and 1 of the way, both as they are seen on the screen. */
    fun draw(canvas: Canvas, left: Float, right: Float, middle: Float, high: Float, colours: IntArray, at: Float, knob: Int) {
        val r = high / 2
        if (from != left || to != right || !colours.contentEquals(this.colours)) {
            this.colours = colours.copyOf()
            from = left
            to = right
            fill.shader = LinearGradient(left + r, 0f, right - r, 0f, colours, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(left, middle - r, right, middle + r, r, r, fill)
        val inset = rim.strokeWidth / 2
        canvas.drawRoundRect(left + inset, middle - r + inset, right - inset, middle + r - inset, r, r, rim)
        moon.draw(canvas, left + r + (right - left - high) * at, middle, r - 3 * density, knob)
    }
}

/** What is taken hold of to change a colour: a bright ball with a white edge and a shadow. */
internal class Moon(private val density: Float) {
    private val ball = Ball()
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ball.WHITE
        setShadowLayer(5 * density, 0f, 2 * density, 0x73000000)
    }

    fun draw(canvas: Canvas, x: Float, y: Float, r: Float, colour: Int, plain: Boolean = false) {
        canvas.drawCircle(x, y, r + 2.5f * density, edge)
        if (plain) canvas.drawCircle(x, y, r, flat.apply { color = colour or Ball.BLACK }) else ball.draw(canvas, x, y, r, colour or Ball.BLACK, density, bright = true)
    }

    private val flat = Paint(Paint.ANTI_ALIAS_FLAG)
}
