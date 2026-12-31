package app.cosmic.pages

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.core.graphics.ColorUtils
import kotlin.random.Random

/** A small planet in one colour, for somebody without a photo. The same [seed] always gives the same planet. */
object PlanetTile {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val round = Path()

    @JvmStatic
    fun draw(canvas: Canvas, x: Float, y: Float, radius: Float, colour: Int, seed: Int) {
        if (radius <= 0) return
        val chance = Random(seed)
        val ground = Color.argb(255, Color.red(colour), Color.green(colour), Color.blue(colour))
        val dark = ColorUtils.blendARGB(ground, 0xFF07060F.toInt(), 0.62f)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = ground
        canvas.drawCircle(x, y, radius, paint)

        // Belts of clouds, a little aslant.
        canvas.save()
        round.rewind()
        round.addCircle(x, y, radius, Path.Direction.CW)
        canvas.clipPath(round)
        canvas.rotate(-24f + 20 * chance.nextFloat(), x, y)
        var at = y - radius
        while (at < y + radius) {
            val high = radius * (0.12f + 0.26f * chance.nextFloat())
            paint.color = ColorUtils.setAlphaComponent(if (chance.nextBoolean()) Color.WHITE else dark, 14 + chance.nextInt(34))
            canvas.drawRoundRect(x - radius * 1.2f, at, x + radius * 1.2f, at + high, high / 2, high / 2, paint)
            at += high * (0.9f + chance.nextFloat())
        }
        canvas.restore()

        // Day on one side, night on the other.
        paint.color = Color.BLACK
        paint.shader = RadialGradient(
            x - 0.42f * radius, y - 0.46f * radius, 1.62f * radius,
            intArrayOf(0x4DFFFFFF, 0x14FFFFFF, 0, ColorUtils.setAlphaComponent(dark, 150), ColorUtils.setAlphaComponent(dark, 235)),
            floatArrayOf(0f, 0.28f, 0.5f, 0.8f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, radius, paint)

        // The air catches the light at its edge.
        val rim = maxOf(1f, radius * 0.045f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rim
        paint.shader = SweepGradient(x, y, intArrayOf(0, 0, 0xB3FFFFFF.toInt(), 0x33FFFFFF, 0), floatArrayOf(0f, 0.45f, 0.64f, 0.82f, 0.95f))
        canvas.drawCircle(x, y, radius - rim / 2, paint)
        paint.shader = null
        paint.style = Paint.Style.FILL
    }
}
