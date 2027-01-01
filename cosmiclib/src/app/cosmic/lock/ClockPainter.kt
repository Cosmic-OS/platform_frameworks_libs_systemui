package app.cosmic.lock

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import app.cosmic.lock.LockLook.Clock
import app.cosmic.lock.LockLook.DateLine
import app.cosmic.lock.LockLook.Fill
import app.cosmic.lock.LockLook.Lines
import app.cosmic.lock.LockLook.Place
import app.cosmic.views.Letters
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What a clock reads. */
data class Moment(val hours: String, val minutes: String, val seconds: String?, val date: String) {
    companion object {
        fun of(context: Context, clock: Clock, now: Calendar = Calendar.getInstance()): Moment {
            val whole = clock.whole ?: android.text.format.DateFormat.is24HourFormat(context)
            val hour = if (whole) now.get(Calendar.HOUR_OF_DAY) else now.get(Calendar.HOUR).let { if (it == 0) 12 else it }
            return Moment(
                if (clock.zero) two(hour) else hour.toString(), two(now.get(Calendar.MINUTE)),
                if (clock.seconds) two(now.get(Calendar.SECOND)) else null, dateOf(clock.date, clock.caps, now),
            )
        }

        fun dateOf(line: DateLine, caps: Boolean, now: Calendar = Calendar.getInstance()): String {
            val locale = Locale.getDefault()
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, line.pattern)
            val text = java.text.SimpleDateFormat(pattern, locale).format(now.time)
            return if (caps) text.uppercase(locale) else text
        }

        private fun two(number: Int) = String.format(Locale.ROOT, "%02d", number)
    }
}

/**
 * Draws a [Clock]: its numerals as shapes, its date and somebody's words. It keeps what it has worked out until
 * the time or the look changes, so a frame that only moves it costs next to nothing.
 */
class ClockPainter(private val context: Context) {
    /** What colours that follow something stand for. */
    data class Inks(val light: Int, val accent: Int) {
        fun of(colour: Int) = when (colour) {
            LockLook.LIGHT -> light
            LockLook.ACCENT -> accent
            else -> colour
        }
    }

    private enum class Part { HOURS, MINUTES, SECONDS, COLON }

    private class Digit(val path: Path, val part: Part, val box: RectF, val isNew: Boolean)

    private class Kept(val clock: Clock, val moment: Moment, val before: Moment?, val width: Float, val height: Float) {
        val digits = mutableListOf<Digit>()
        val leaving = mutableListOf<Digit>()
        val box = RectF()

        /** How far some digits of this face hang below the others. */
        var drop = 0f
    }

    private var kept: Kept? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val small = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private val camera = Camera()

    /** Where the numerals and the lines beside them are on a screen of this size, before they are turned. */
    fun bounds(clock: Clock, moment: Moment, width: Float, height: Float): RectF {
        val laid = lay(clock, moment, null, width, height)
        val box = RectF(laid.box)
        val lines = small(clock, moment).size
        if (lines > 0) {
            val text = textSize(clock, width)
            val isBelow = clock.dateAt == Place.BELOW
            val room = away(clock, text, if (isBelow) laid.drop else 0f) + text * 1.35f * lines
            if (isBelow) box.bottom += room else box.top -= room
        }
        return box
    }

    private class Fit(val clock: Clock, val digits: Int, val width: Float, val height: Float, val found: Clock)

    private var fit: Fit? = null

    /** What [find] makes of the clock, which is only asked again when the clock or the screen is another one. */
    fun fits(clock: Clock, moment: Moment, width: Float, height: Float, find: (Clock, Moment, Float, Float, (Clock) -> RectF) -> Clock): Clock {
        fit?.let { if (it.clock == clock && it.digits == moment.hours.length && it.width == width && it.height == height) return it.found }
        val found = find(clock, moment, width, height) { bounds(it, moment, width, height) }
        fit = Fit(clock, moment.hours.length, width, height, found)
        return found
    }

    private var cleared: Fit? = null

    /** The clock moved down as far as the lines above it need to stay under [top], where the status bar is. */
    fun clear(clock: Clock, moment: Moment, width: Float, height: Float, top: Float): Clock {
        if (clock.dateAt != Place.ABOVE || small(clock, moment).isEmpty()) return clock
        cleared?.let { if (it.clock == clock && it.digits == moment.hours.length && it.width == width && it.height == height) return it.found }
        // Measured with the narrowest time, which is the tallest, so that the clock has one place all day.
        val tallest = moment.copy(hours = "1".repeat(moment.hours.length), minutes = "11")
        val over = top - bounds(clock, tallest, width, height).top
        val found = if (over > 0f) clock.copy(y = clock.y + over / height) else clock
        cleared = Fit(clock, moment.hours.length, width, height, found)
        return found
    }

    /**
     * [thin] goes from 0, as the clock was made, to 1, the hairlines of the always-on display. [glass] is painted inside
     * numerals of glass. [turned] is how far a digit has changed from [before] to [moment].
     */
    fun draw(
        canvas: Canvas,
        clock: Clock,
        moment: Moment,
        inks: Inks,
        width: Float,
        height: Float,
        thin: Float = 0f,
        alpha: Float = 1f,
        glass: Shader? = null,
        before: Moment? = null,
        turned: Float = 1f,
    ) {
        if (alpha <= 0.004f || width <= 0 || height <= 0) return
        val drawn = if (thin <= 0f) clock else clock.thinned(thin)
        val laid = lay(drawn, moment, before.takeIf { turned < 1f }, width, height)
        val box = laid.box
        val saved = canvas.save()
        turn(canvas, drawn, box)
        val seen = alpha * drawn.opacity
        val fading = drawn.fade > 0.01f
        val reach = box.height() * 0.6f
        if (fading) canvas.saveLayerAlpha(box.left - reach, box.top - reach, box.right + reach, box.bottom + reach * 2, (255 * seen).toInt())
        val strength = if (fading) 1f else seen
        if (drawn.shadow > 0.01f && thin < 1f) shadow(canvas, laid, drawn, inks, strength * (1 - thin))
        digits(canvas, laid, drawn, inks, strength, glass, thin, turned)
        if (fading) {
            paint.reset()
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            val from = box.bottom - box.height() * (0.25f + 0.85f * drawn.fade)
            paint.shader = LinearGradient(0f, from, 0f, box.bottom, LockLook.BLACK, 0, Shader.TileMode.CLAMP)
            canvas.drawRect(box.left - reach, box.top - reach, box.right + reach, box.bottom + reach * 2, paint)
            canvas.restore()
        }
        if (drawn.mirror && thin < 1f) mirror(canvas, laid, drawn, inks, seen * (1 - thin))
        text(canvas, drawn, moment, inks, box, laid.drop, width, alpha)
        canvas.restoreToCount(saved)
    }

    private fun Clock.thinned(thin: Float) = copy(
        weight = weight + (min(weight, HAIR) - weight) * thin,
        fade = fade * (1 - thin * 0.6f),
        opacity = opacity + (1 - opacity) * thin,
    )

    private fun lay(clock: Clock, moment: Moment, before: Moment?, width: Float, height: Float): Kept {
        kept?.let { if (it.clock == clock && it.moment == moment && it.before == before && it.width == width && it.height == height) return it }
        val laid = Kept(clock, moment, before, width, height)
        val now = place(clock, moment, before, width, height, laid.box) { laid.drop = it }
        laid.digits += now
        if (before != null && before.hours.length == moment.hours.length) {
            laid.leaving += place(clock, before, moment, width, height, RectF()).filter { it.isNew }
        }
        kept = laid
        return laid
    }

    private fun place(clock: Clock, moment: Moment, other: Moment?, width: Float, height: Float, box: RectF, dropped: (Float) -> Unit = {}): List<Digit> {
        class Raw(val glyph: ClockFaces.Glyph, val part: Part, val x: Float, val row: Int, val isNew: Boolean)

        val rows: List<List<Pair<Part, String>>> = when (clock.lines) {
            Lines.ONE, Lines.SIDEWAYS -> listOf(
                listOfNotNull(
                    Part.HOURS to moment.hours, (Part.COLON to ":").takeIf { clock.colon }, Part.MINUTES to moment.minutes,
                    (Part.COLON to ":").takeIf { clock.colon && moment.seconds != null }, moment.seconds?.let { Part.SECONDS to it },
                ),
            )
            Lines.TWO -> listOfNotNull(listOf(Part.HOURS to moment.hours), listOf(Part.MINUTES to moment.minutes), moment.seconds?.let { listOf(Part.SECONDS to it) })
        }
        val gap = 0.04f + 0.5f * clock.gap
        val raws = mutableListOf<Raw>()
        val widths = rows.mapIndexed { row, parts ->
            var x = 0f
            parts.forEach { (part, text) ->
                val old = other?.let { if (part == Part.HOURS) it.hours else if (part == Part.MINUTES) it.minutes else if (part == Part.SECONDS) it.seconds else null }
                text.forEachIndexed { i, char ->
                    val glyph = ClockFaces.glyph(context, clock.face, char, clock.weight, clock.tall)
                    // A one is narrow. In rows that stand above each other every digit keeps the same room.
                    val room = if (clock.lines == Lines.TWO && char != ':') max(1f, glyph.width) else glyph.width
                    raws += Raw(glyph, part, x + (room - glyph.width) / 2, row, old != null && old.getOrNull(i) != char)
                    x += room + gap
                }
            }
            x - gap
        }
        val high = raws.maxOf { it.glyph.height }
        val lead = high * (0.03f + 0.4f * clock.lead)
        val widest = widths.max()
        // A time with many ones, or with one digit for the hour, is narrow. It is larger than others for that, but not so
        // much that it runs into what is around it.
        val leastWide = if (clock.lines != Lines.ONE) 0f else {
            val zero = ClockFaces.glyph(context, clock.face, '0', clock.weight, clock.tall).width
            val full = widest + raws.filter { it.part != Part.COLON }.map { max(0f, zero - it.glyph.width) }.sum()
            if (moment.hours.length == 1) (full + zero + gap) / GROWTH_SHORT else full / GROWTH
        }
        val tallest = high * rows.size + lead * (rows.size - 1)
        val isSideways = clock.lines == Lines.SIDEWAYS
        // On a wide screen the clock keeps the size it has on a phone of that height.
        val room = min(width, height * 0.52f)
        var scale = room * clock.size / (if (isSideways) tallest else max(widest, leastWide))
        scale = min(scale, height * 0.72f / (if (isSideways) widest else tallest))
        val centreX = width * clock.x
        val centreY = height * clock.y
        val wide = (if (isSideways) tallest else widest) * scale
        val tall = (if (isSideways) widest else tallest) * scale
        box.set(centreX - wide / 2, centreY - tall / 2, centreX + wide / 2, centreY + tall / 2)
        if (!isSideways) dropped(ClockFaces.drop(context, clock.face, clock.weight, clock.tall) * scale)
        return raws.map { raw ->
            val x = (raw.x - widths[raw.row] / 2) * scale
            val y = (raw.row * (high + lead) - tallest / 2) * scale
            matrix.setScale(scale, scale)
            matrix.postTranslate(x, y)
            if (isSideways) matrix.postRotate(90f)
            matrix.postTranslate(centreX, centreY)
            val path = Path(raw.glyph.path).apply { transform(matrix) }
            Digit(path, raw.part, RectF().also { path.computeBounds(it, true) }, raw.isNew)
        }
    }

    private fun turn(canvas: Canvas, clock: Clock, box: RectF) {
        val x = box.centerX()
        val y = box.centerY()
        if (clock.tilt != 0f || clock.pan != 0f) {
            camera.save()
            // Far enough away that a digit near the edge isn't blown up.
            camera.setLocation(0f, 0f, -16f)
            camera.rotateX(clock.tilt)
            camera.rotateY(clock.pan)
            camera.getMatrix(matrix)
            camera.restore()
            matrix.preTranslate(-x, -y)
            matrix.postTranslate(x, y)
            canvas.concat(matrix)
        }
        if (clock.turn != 0f) canvas.rotate(clock.turn, x, y)
        if (clock.lean != 0f) {
            canvas.translate(x, y)
            canvas.skew(-kotlin.math.tan(Math.toRadians(clock.lean.toDouble())).toFloat(), 0f)
            canvas.translate(-x, -y)
        }
    }

    private fun colour(clock: Clock, part: Part, inks: Inks) = inks.of(if (part == Part.HOURS) clock.hours else clock.minutes)

    private fun digits(canvas: Canvas, laid: Kept, clock: Clock, inks: Inks, alpha: Float, glass: Shader?, thin: Float, turned: Float) {
        val unit = laid.width / 390f
        laid.leaving.forEach { one(canvas, it, laid.box, clock, inks, alpha * (1 - turned), glass, thin, -turned * it.box.height() * 0.16f, unit) }
        laid.digits.forEach { digit ->
            val arriving = if (digit.isNew && turned < 1f) turned else 1f
            one(canvas, digit, laid.box, clock, inks, alpha * arriving, glass, thin, (1 - arriving) * digit.box.height() * 0.16f, unit)
        }
    }

    private fun one(canvas: Canvas, digit: Digit, box: RectF, clock: Clock, inks: Inks, alpha: Float, glass: Shader?, thin: Float, down: Float, unit: Float) {
        if (alpha <= 0.004f) return
        canvas.save()
        canvas.translate(0f, down)
        val colour = colour(clock, digit.part, inks)
        val isGlass = clock.fill == Fill.GLASS && thin < 1f
        // Glass and rims turn solid on their way to the always-on display, where a rim would be two lines beside each other.
        val solid = if (clock.fill == Fill.SOLID) 1f else thin
        if (isGlass) {
            paint.reset()
            paint.isAntiAlias = true
            if (glass != null) {
                paint.shader = glass
                paint.alpha = (255 * alpha * (1 - thin)).toInt()
                canvas.drawPath(digit.path, paint)
            }
            paint.shader = null
            paint.color = colour
            // Small numerals have little glass to be seen by, so theirs is milk, and their finest lines are stronger.
            val milk = ((1 - digit.box.height() / (110f * unit)) * 2.4f).coerceIn(0f, 1f)
            val clear = if (glass != null) 40 else 70
            paint.alpha = ((clear + (240 - clear) * milk) * alpha * (1 - thin)).toInt()
            if (milk > 0f) {
                paint.style = Paint.Style.FILL_AND_STROKE
                paint.strokeWidth = 1.1f * unit * milk
            }
            canvas.drawPath(digit.path, paint)
            // Light falls on it from the upper left and leaves at the lower right.
            canvas.save()
            canvas.clipPath(digit.path)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.6f * unit
            paint.shader = LinearGradient(
                digit.box.left, digit.box.top, digit.box.right, digit.box.bottom,
                intArrayOf(0xF2FFFFFF.toInt(), 0x30FFFFFF, 0x18FFFFFF, 0xA6FFFFFF.toInt()), floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP,
            )
            paint.alpha = (255 * alpha * (1 - thin)).toInt()
            canvas.drawPath(digit.path, paint)
            canvas.restore()
        }
        if (solid > 0f) {
            paint.reset()
            paint.isAntiAlias = true
            paint.color = colour
            clock.into?.let { paint.shader = ramp(box, colour, inks.of(it), clock.angle) }
            paint.alpha = (255 * alpha * solid).toInt()
            // Glass loses its rim here, and with it what made the finest lines of its numerals strong enough.
            if (clock.fill == Fill.GLASS && clock.rim > 0.01f) {
                paint.style = Paint.Style.FILL_AND_STROKE
                paint.strokeJoin = Paint.Join.ROUND
                paint.strokeWidth = clock.rim * 6f * unit
            }
            canvas.drawPath(digit.path, paint)
        }
        val rim = if (clock.fill == Fill.OUTLINE) max(clock.rim, 0.12f) else clock.rim
        if (rim > 0.01f && thin < 1f) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = rim * 9f * unit
            val own = if (clock.fill == Fill.OUTLINE) colour else inks.of(clock.rimColour)
            paint.color = own
            if (clock.fill == Fill.OUTLINE) clock.into?.let { paint.shader = ramp(box, own, inks.of(it), clock.angle) }
            paint.alpha = (255 * alpha * (1 - thin)).toInt()
            canvas.drawPath(digit.path, paint)
        }
        canvas.restore()
    }

    private fun ramp(box: RectF, from: Int, to: Int, angle: Float): Shader {
        val turn = Math.toRadians(angle.toDouble())
        val x = cos(turn).toFloat() * box.width() / 2
        val y = sin(turn).toFloat() * box.height() / 2
        return LinearGradient(box.centerX() - x, box.centerY() - y, box.centerX() + x, box.centerY() + y, from, to, Shader.TileMode.CLAMP)
    }

    private fun shadow(canvas: Canvas, laid: Kept, clock: Clock, inks: Inks, alpha: Float) {
        val unit = laid.width / 390f
        paint.reset()
        paint.isAntiAlias = true
        paint.color = inks.of(clock.shadowColour)
        paint.alpha = (190 * alpha * min(1f, clock.shadow * 1.6f)).toInt()
        paint.maskFilter = BlurMaskFilter((3f + 30f * clock.shadow) * unit, BlurMaskFilter.Blur.NORMAL)
        canvas.save()
        canvas.translate(0f, 10f * clock.shadow * unit)
        laid.digits.forEach { canvas.drawPath(it.path, paint) }
        canvas.restore()
    }

    private fun mirror(canvas: Canvas, laid: Kept, clock: Clock, inks: Inks, alpha: Float) {
        val box = laid.box
        val foot = box.bottom + box.height() * 0.03f
        val reach = box.height() * 0.55f
        canvas.saveLayer(box.left, foot, box.right, foot + reach, null)
        canvas.save()
        canvas.scale(1f, -1f, 0f, foot)
        laid.digits.forEach { one(canvas, it, box, clock.copy(fill = if (clock.fill == Fill.GLASS) Fill.SOLID else clock.fill), inks, alpha * 0.32f, null, 0f, 0f, laid.width / 390f) }
        canvas.restore()
        paint.reset()
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        paint.shader = LinearGradient(0f, foot, 0f, foot + reach, LockLook.BLACK, 0, Shader.TileMode.CLAMP)
        canvas.drawRect(box.left, foot, box.right, foot + reach, paint)
        canvas.restore()
    }

    private fun small(clock: Clock, moment: Moment): List<String> =
        if (clock.dateAt == Place.NONE) listOf(clock.words).filter { it.isNotBlank() } else listOf(moment.date, clock.words).filter { it.isNotBlank() }

    private fun textSize(clock: Clock, width: Float) = (9f + 18f * clock.dateSize) * width / 390f

    /** The room between the numerals and the date in letters of [size], which keep clear of digits that hang [drop] below the others. */
    private fun away(clock: Clock, size: Float, drop: Float) = max(size * (0.4f + 2.2f * clock.dateGap), if (drop > 0f) drop + size * 0.5f else 0f)

    private fun text(canvas: Canvas, clock: Clock, moment: Moment, inks: Inks, box: RectF, drop: Float, width: Float, alpha: Float) {
        val lines = small(clock, moment)
        if (lines.isEmpty()) return
        small.color = inks.of(clock.dateColour)
        small.alpha = (235 * alpha).toInt()
        small.typeface = Letters.of(context, ClockFaces.text)
        small.textAlign = Paint.Align.CENTER
        small.letterSpacing = if (clock.caps) 0.18f else 0.02f
        small.textSize = textSize(clock, width)
        val widest = lines.maxOf { small.measureText(it) }
        if (widest > width * 0.9f) small.textSize *= width * 0.9f / widest
        val step = small.textSize * 1.35f
        val isBelow = clock.dateAt == Place.BELOW
        val away = away(clock, small.textSize, if (isBelow) drop else 0f)
        // Letters that are set apart have the space of one after the last, which would pull them to the left.
        val x = (box.centerX() + small.letterSpacing * small.textSize / 2).coerceIn(min(widest, width * 0.9f) / 2 + width * 0.04f, width - min(widest, width * 0.9f) / 2 - width * 0.04f)
        if (isBelow) {
            lines.forEachIndexed { i, line -> canvas.drawText(line, x, box.bottom + away + small.textSize * 0.75f + i * step, small) }
        } else {
            lines.forEachIndexed { i, line -> canvas.drawText(line, x, box.top - away - (lines.size - 1 - i) * step, small) }
        }
    }

    private companion object {
        /** The weight of a line on the always-on display. */
        const val HAIR = 0.03f

        /** How much larger than a time as wide as 20:00 a narrow one may be, and one with a single digit for the hour. */
        const val GROWTH = 1.12f
        const val GROWTH_SHORT = 1.25f
    }
}
