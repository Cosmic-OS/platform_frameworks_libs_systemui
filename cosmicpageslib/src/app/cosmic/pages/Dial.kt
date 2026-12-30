package app.cosmic.pages

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import androidx.compose.ui.graphics.toArgb
import app.cosmic.world.PhoneTheme

/** A small card with a ring that shows a share, an icon in it and a word below. */
class Dial(context: Context, private val icon: Drawable?, private val name: CharSequence) : View(context) {
    private val density = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 4 * density
    }
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 14.5f * resources.displayMetrics.scaledDensity
    }
    private var word: String = ""
    private var shown = 0f
    private var accent = 0
    private var ink = 0

    init {
        contentDescription = name
        isFocusable = true
        setPadding(0, (14 * density).toInt(), 0, (13 * density).toInt())
        letters.typeface = PageLook.body(context)
    }

    fun follow(theme: PhoneTheme) {
        accent = (if (PageLook.isNight(context) || !theme.world.light) theme.accent else theme.world.accent).toArgb()
        ink = PageLook.cardInk(context)
        invalidate()
    }

    fun say(share: Float, text: String) {
        word = text
        contentDescription = "$name, $text"
        val from = shown
        ValueAnimator.ofFloat(from, share.coerceIn(0f, 1f)).apply {
            duration = 700
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
        }.start()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(
        MeasureSpec.getSize(widthMeasureSpec), (paddingTop + paddingBottom + (46 + 7) * density + letters.fontSpacing).toInt(),
    )

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = paddingTop + 23 * density
        val r = 20 * density
        ring.color = ink and 0xFFFFFF or (0x2E shl 24)
        canvas.drawCircle(x, y, r, ring)
        ring.color = accent
        if (shown > 0.002f) canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 360 * shown, false, ring)
        icon?.run {
            val half = (10 * density).toInt()
            setBounds(x.toInt() - half, y.toInt() - half, x.toInt() + half, y.toInt() + half)
            setTint(ink)
            draw(canvas)
        }
        letters.color = ink
        val most = width - 10 * density
        val wide = letters.measureText(word)
        letters.textScaleX = if (wide > most) most / wide else 1f
        canvas.drawText(word, x, paddingTop + 53 * density - letters.fontMetrics.ascent, letters)
        letters.textScaleX = 1f
    }
}
