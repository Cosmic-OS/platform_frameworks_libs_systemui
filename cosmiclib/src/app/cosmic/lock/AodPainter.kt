package app.cosmic.lock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.icu.text.MessageFormat
import app.cosmic.lock.LockLook.Aod
import app.cosmic.lock.LockLook.Clock
import app.cosmic.lock.LockLook.Place
import app.cosmic.lock.LockLook.Style
import app.cosmic.views.Letters
import app.cosmic.world.Face
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What an always-on display tells beside the time. */
data class AodNews(val battery: Int = -1, val isCharging: Boolean = false, val song: String? = null, val artist: String? = null)

/**
 * The faces of the always-on display. They are thin, and most of the screen stays black, as every lit point costs
 * battery and wears the screen.
 */
class AodPainter(private val context: Context) {
    private val clock = ClockPainter(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Draws everything but [Style.SAME]'s clock, which is the lock screen's own. [colour] is that of the hands and numerals. */
    fun draw(canvas: Canvas, aod: Aod, look: Clock, news: AodNews, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, now: Calendar = Calendar.getInstance()) {
        if (alpha <= 0.004f) return
        val unit = min(width, height * 0.52f) / 390f
        val seen = alpha * aod.light
        val foot = when (aod.style) {
            Style.SAME -> clock.bounds(look, Moment.of(context, look, now), width, height).bottom + 34 * unit
            Style.THIN -> thin(canvas, aod, look, now, colour, accent, width, height, seen)
            Style.ORBIT -> orbit(canvas, aod, look, now, colour, accent, width, height, seen, unit)
            Style.DIAL -> dial(canvas, aod, look, now, colour, accent, width, height, seen, unit)
            Style.EDGE -> edge(canvas, aod, look, now, colour, accent, width, height, seen, unit)
            Style.ARC -> arc(canvas, aod, look, now, news, colour, accent, width, height, seen, unit)
            Style.WORDS -> words(canvas, aod, look, now, colour, accent, width, height, seen, unit)
            Style.SMALL -> small(canvas, aod, look, now, colour, accent, width, height, seen, unit)
        }
        below(canvas, aod, news, colour, accent, width, foot, seen, unit, height)
    }

    private fun big(aod: Aod) = 0.7f + 0.6f * aod.size

    private fun hair(look: Clock, aod: Aod) = Clock(
        face = ClockFaces.TALL, weight = 0.05f, tall = 1.15f, gap = 0.4f, size = 0.44f * big(aod), y = 0.34f, whole = look.whole, zero = look.zero,
        date = look.date, dateAt = if (aod.date) Place.ABOVE else Place.NONE, dateSize = 0.2f, dateGap = 0.45f, caps = look.caps,
    )

    private fun thin(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, colour: Int, accent: Int, width: Float, height: Float, alpha: Float): Float {
        val clock = hair(look, aod).copy(minutes = LockLook.ACCENT)
        val moment = Moment.of(context, clock, now)
        this.clock.draw(canvas, clock, moment, ClockPainter.Inks(colour, accent), width, height, alpha = alpha)
        return this.clock.bounds(clock, moment, width, height).bottom + 34 * width / 390f
    }

    /** The hour and the minute as two moons on their ways round a planet, with the time in it. */
    private fun orbit(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, unit: Float): Float {
        val x = width / 2
        val y = height * 0.36f
        val r = 118f * big(aod) * unit
        val minute = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f
        val hour = now.get(Calendar.HOUR) + minute / 60f
        line(colour, alpha * 0.28f, 1f * unit)
        canvas.drawCircle(x, y, r, paint)
        canvas.drawCircle(x, y, r * 0.68f, paint)
        // What has passed of the hour is drawn brighter.
        line(accent, alpha, 1.8f * unit)
        canvas.drawArc(x - r, y - r, x + r, y + r, -90f, minute * 6, false, paint)
        moon(canvas, x, y, r, minute / 60f, 6.5f * unit, accent, alpha)
        moon(canvas, x, y, r * 0.68f, hour / 12f, 9.5f * unit, colour, alpha)
        val inner = Clock(
            face = ClockFaces.TALL, weight = 0.08f, tall = 1f, gap = 0.4f, size = r * 0.66f / min(width, height * 0.52f), y = y / height, whole = look.whole, zero = look.zero,
            dateAt = Place.NONE,
        )
        clock.draw(canvas, inner, Moment.of(context, inner, now), ClockPainter.Inks(colour, accent), width, height, alpha = alpha)
        date(canvas, aod, look, now, x, y - r - 26 * unit, colour, alpha, unit)
        return y + r + 40 * unit
    }

    private fun moon(canvas: Canvas, x: Float, y: Float, r: Float, turn: Float, size: Float, colour: Int, alpha: Float) {
        val angle = turn * 2 * PI.toFloat()
        val mx = x + sin(angle) * r
        val my = y - cos(angle) * r
        paint.reset()
        paint.isAntiAlias = true
        // A gap in the ring, so that it goes round the ring and not over it.
        paint.color = LockLook.BLACK
        paint.alpha = (255 * alpha).toInt()
        canvas.drawCircle(mx, my, size * 1.55f, paint)
        paint.color = colour
        paint.alpha = (255 * alpha).toInt()
        canvas.drawCircle(mx, my, size, paint)
    }

    private fun dial(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, unit: Float): Float {
        val x = width / 2
        val y = height * 0.36f
        val r = 122f * big(aod) * unit
        val minute = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f
        val hour = now.get(Calendar.HOUR) + minute / 60f
        repeat(60) { i ->
            val isHour = i % 5 == 0
            line(colour, alpha * if (isHour) 0.85f else 0.3f, (if (isHour) 1.8f else 1f) * unit)
            ray(canvas, x, y, i / 60f, r * (if (isHour) 0.9f else 0.95f), r)
        }
        line(colour, alpha, 5f * unit)
        ray(canvas, x, y, hour / 12f, r * 0.12f, r * 0.5f)
        line(colour, alpha, 2.6f * unit)
        ray(canvas, x, y, minute / 60f, r * 0.12f, r * 0.78f)
        line(accent, alpha, 2f * unit)
        canvas.drawCircle(x, y, 5f * unit, paint)
        date(canvas, aod, look, now, x, y - r - 26 * unit, colour, alpha, unit)
        return y + r + 40 * unit
    }

    private fun ray(canvas: Canvas, x: Float, y: Float, turn: Float, from: Float, to: Float) {
        val angle = turn * 2 * PI.toFloat()
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x + sin(angle) * from, y - cos(angle) * from, x + sin(angle) * to, y - cos(angle) * to, paint)
    }

    /** A dial so big that only its left edge fits. It turns, and what it reads stands at the mark in the middle. */
    private fun edge(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, unit: Float): Float {
        val r = 250f * unit * (0.8f + 0.4f * aod.size)
        val x = width + r * 0.32f
        val y = height * 0.4f
        val minute = now.get(Calendar.MINUTE)
        val hours = now.get(Calendar.HOUR_OF_DAY)
        for (i in -26..26) {
            val at = (minute + i + 60) % 60
            // Nine o'clock is where the mark is. Later minutes are below it.
            val angle = PI.toFloat() - i * 6f * PI.toFloat() / 180
            val near = 1 - abs(i) / 27f
            val isFive = at % 5 == 0
            line(if (i == 0) accent else colour, alpha * near * (if (isFive || i == 0) 0.95f else 0.4f), (if (i == 0) 2.4f else 1.3f) * unit)
            val from = r * if (isFive) 0.93f else 0.965f
            canvas.drawLine(x + cos(angle) * from, y - sin(angle) * from, x + cos(angle) * r, y - sin(angle) * r, paint)
            if (isFive && i != 0) {
                letters(17f * unit, colour, alpha * near * 0.8f, Paint.Align.CENTER)
                canvas.drawText(String.format(Locale.ROOT, "%02d", at), x + cos(angle) * r * 0.85f, y - sin(angle) * r * 0.85f + 6 * unit, text)
            }
        }
        val clock = Clock(face = ClockFaces.TALL, weight = 0.07f, tall = 1.1f, gap = 0.4f, size = 0.36f * big(aod), x = 0.29f, y = y / height, whole = look.whole, zero = look.zero, minutes = LockLook.ACCENT, dateAt = Place.NONE)
        val moment = Moment.of(context, clock, now)
        this.clock.draw(canvas, clock, moment, ClockPainter.Inks(colour, accent), width, height, alpha = alpha)
        val box = this.clock.bounds(clock, moment, width, height)
        // How much of the day has gone.
        line(colour, alpha * 0.25f, 1.4f * unit)
        val under = box.bottom + 20 * unit
        canvas.drawLine(box.left, under, box.right, under, paint)
        line(accent, alpha, 1.8f * unit)
        canvas.drawLine(box.left, under, box.left + box.width() * (hours * 60 + minute) / 1440f, under, paint)
        if (aod.date) {
            letters(13f * unit, colour, alpha * 0.85f, Paint.Align.LEFT, look.caps)
            val day = Moment.dateOf(look.date, look.caps, now)
            // The marks of the dial begin beside the clock.
            val room = x - r - 14 * unit - box.left
            val wide = text.measureText(day)
            if (wide > room) text.textSize *= room / wide
            canvas.drawText(day, box.left, box.top - 18 * unit, text)
        }
        return y + r * 0.72f
    }

    /** The battery as a ring round the time. */
    private fun arc(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, news: AodNews, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, unit: Float): Float {
        val x = width / 2
        val y = height * 0.36f
        val r = 116f * big(aod) * unit
        val box = RectF(x - r, y - r, x + r, y + r)
        line(colour, alpha * 0.22f, 3f * unit)
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(box, 130f, 280f, false, paint)
        line(accent, alpha, 3f * unit)
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(box, 130f, 280f * news.battery.coerceIn(0, 100) / 100f, false, paint)
        val inner = Clock(face = ClockFaces.TALL, weight = 0.07f, tall = 1.15f, gap = 0.4f, size = r * 1.1f / min(width, height * 0.52f), y = y / height, whole = look.whole, zero = look.zero, dateAt = Place.NONE)
        clock.draw(canvas, inner, Moment.of(context, inner, now), ClockPainter.Inks(colour, accent), width, height, alpha = alpha)
        date(canvas, aod, look, now, x, y - r - 26 * unit, colour, alpha, unit)
        return y + r + 36 * unit
    }

    /** The time as it is said, in the phone's language. */
    private fun words(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, unit: Float): Float {
        val whole = look.whole ?: android.text.format.DateFormat.is24HourFormat(context)
        val hour = if (whole) now.get(Calendar.HOUR_OF_DAY) else now.get(Calendar.HOUR).let { if (it == 0) 12 else it }
        val said = MessageFormat("{0,spellout}", Locale.getDefault())
        val minute = now.get(Calendar.MINUTE)
        // On the hour, the hour says it all.
        val lines = listOfNotNull(hour, minute.takeIf { it != 0 }).map { said.format(arrayOf<Any>(it)) }
        letters(50f * big(aod) * unit, colour, alpha, Paint.Align.LEFT)
        text.typeface = Letters.of(context, FINE)
        val left = width * 0.09f
        val widest = lines.maxOf { text.measureText(it) }
        if (widest > width * 0.82f) text.textSize *= width * 0.82f / widest
        var y = height * 0.32f
        lines.forEachIndexed { i, line ->
            text.color = if (i == 0) colour else accent
            text.alpha = (255 * alpha).toInt()
            canvas.drawText(line, left, y, text)
            y += text.textSize * 1.12f
        }
        val foot = y
        if (aod.date) {
            letters(14f * unit, colour, alpha * 0.8f, Paint.Align.LEFT, look.caps)
            canvas.drawText(Moment.dateOf(look.date, look.caps, now), left, foot - 14 * unit, text)
        }
        return foot + 30 * unit
    }

    private fun small(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, colour: Int, accent: Int, width: Float, height: Float, alpha: Float, unit: Float): Float {
        val clock = Clock(face = ClockFaces.TALL, weight = 0.1f, tall = 0.95f, gap = 0.4f, size = 0.2f * big(aod), x = 0.5f, y = 0.42f, whole = look.whole, zero = look.zero, dateAt = Place.NONE)
        val moment = Moment.of(context, clock, now)
        this.clock.draw(canvas, clock, moment, ClockPainter.Inks(colour, accent), width, height, alpha = alpha)
        val box = this.clock.bounds(clock, moment, width, height)
        date(canvas, aod, look, now, width / 2, box.top - 20 * unit, colour, alpha, unit)
        return box.bottom + 34 * unit
    }

    private fun date(canvas: Canvas, aod: Aod, look: Clock, now: Calendar, x: Float, y: Float, colour: Int, alpha: Float, unit: Float) {
        if (!aod.date) return
        letters(13f * unit, colour, alpha * 0.85f, Paint.Align.CENTER, look.caps)
        canvas.drawText(Moment.dateOf(look.date, look.caps, now), x, y, text)
    }

    /** Somebody's words, what plays, and the battery. */
    private fun below(canvas: Canvas, aod: Aod, news: AodNews, colour: Int, accent: Int, width: Float, from: Float, alpha: Float, unit: Float, height: Float) {
        val isLeft = aod.style == Style.WORDS || aod.style == Style.EDGE
        val x = if (isLeft) width * (if (aod.style == Style.WORDS) 0.09f else 0.11f) else width / 2
        val align = if (isLeft) Paint.Align.LEFT else Paint.Align.CENTER
        var y = min(from, height * 0.8f) + 6 * unit
        if (aod.words.isNotBlank()) {
            letters(15f * unit, colour, alpha * 0.9f, align)
            canvas.drawText(cut(aod.words, width * 0.82f), x, y, text)
            y += 28 * unit
        }
        if (news.song != null && aod.music != LockLook.Music.NONE) {
            if (aod.music == LockLook.Music.WAVE) {
                wave(canvas, if (isLeft) x else x - 34 * unit, y - 4 * unit, accent, alpha, unit)
                y += 26 * unit
            }
            letters(15f * unit, colour, alpha, align)
            canvas.drawText(cut(news.song, width * 0.78f), x, y, text)
            y += 20 * unit
            if (!news.artist.isNullOrBlank()) {
                letters(13f * unit, colour, alpha * 0.65f, align)
                canvas.drawText(cut(news.artist, width * 0.78f), x, y, text)
                y += 26 * unit
            }
        }
        if (aod.battery && news.battery >= 0 && (aod.style != Style.ARC || news.isCharging)) {
            letters(13f * unit, if (news.isCharging) accent else colour, alpha * 0.85f, align)
            val number = java.text.NumberFormat.getPercentInstance().format(news.battery / 100.0)
            canvas.drawText(number, x + if (isLeft) 26 * unit else 13 * unit, y, text)
            val wide = text.measureText(number)
            val at = if (isLeft) x else x + 13 * unit - wide / 2 - 26 * unit
            battery(canvas, at, y - 9.5f * unit, news.battery, if (news.isCharging) accent else colour, alpha * 0.85f, unit)
        }
    }

    private fun battery(canvas: Canvas, x: Float, y: Float, level: Int, colour: Int, alpha: Float, unit: Float) {
        line(colour, alpha, 1.2f * unit)
        canvas.drawRoundRect(x, y, x + 18 * unit, y + 10 * unit, 3 * unit, 3 * unit, paint)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(x + 2.4f * unit, y + 2.4f * unit, x + 2.4f * unit + 13.2f * unit * level.coerceIn(4, 100) / 100f, y + 7.6f * unit, 1.4f * unit, 1.4f * unit, paint)
        canvas.drawRoundRect(x + 19.2f * unit, y + 3.4f * unit, x + 20.8f * unit, y + 6.6f * unit, 0.8f * unit, 0.8f * unit, paint)
    }

    /** It stands still, as the screen only wakes once a minute, and has another shape every time. */
    private fun wave(canvas: Canvas, x: Float, y: Float, colour: Int, alpha: Float, unit: Float) {
        val seed = Calendar.getInstance().get(Calendar.MINUTE)
        line(colour, alpha, 2.4f * unit)
        paint.strokeCap = Paint.Cap.ROUND
        repeat(12) { i ->
            val high = (3f + 9f * abs(sin(i * 1.7f + seed * 0.9f) * cos(i * 0.6f + seed))) * unit
            canvas.drawLine(x + i * 6.2f * unit, y - high, x + i * 6.2f * unit, y + high, paint)
        }
    }

    private fun line(colour: Int, alpha: Float, wide: Float) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = wide
        paint.color = colour
        paint.alpha = (255 * alpha).toInt()
    }

    private fun letters(size: Float, colour: Int, alpha: Float, align: Paint.Align, isSpaced: Boolean = false) {
        text.typeface = Letters.of(context, ClockFaces.text)
        text.textSize = size
        text.color = colour
        text.alpha = (255 * alpha).toInt()
        text.textAlign = align
        text.letterSpacing = if (isSpaced) 0.16f else 0.02f
    }

    private fun cut(line: String, room: Float): String {
        val fits = text.breakText(line, true, room, null)
        return if (fits >= line.length) line else line.take(max(1, fits - 1)).trimEnd() + "…"
    }

    private companion object {
        val FINE = Face(app.cosmic.R.font.cosmic_jost, 250, 50f, variable = true)
    }
}
