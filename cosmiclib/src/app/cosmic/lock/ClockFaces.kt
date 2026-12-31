package app.cosmic.lock

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.cosmic.R
import app.cosmic.views.Letters
import app.cosmic.world.Face
import app.cosmic.world.Worlds
import kotlin.math.max
import kotlin.math.min

/** The numerals a big clock can be set in. All of them become paths, so that each can be filled, traced or made of glass. */
object ClockFaces {
    /** Ours: narrow, of one even stroke, however tall it gets. */
    const val TALL = "tall"
    const val SQUARE = "square"

    private val letters: Map<String, Face> = Worlds.all.associate { it.id to it.face } + mapOf(
        "slab" to Face(R.font.cosmic_big_shoulders, 900, 136f, variable = true),
        "fine" to Face(R.font.cosmic_jost, 100, 118f, variable = true),
        "cockpit" to Face(R.font.cosmic_b612, 400, 96f),
    )

    val all: List<String> = listOf(TALL, SQUARE) + letters.keys

    fun isOurs(id: String) = id == TALL || id == SQUARE || id !in letters

    /** The face for whole lines of small text beside these numerals. */
    internal val text = Face(R.font.cosmic_jost, 500, 16f, variable = true)

    internal class Glyph(val path: Path, val width: Float, val height: Float)

    /** One digit, 1 wide or less, with its top left at 0. [weight] and [tall] are as in [LockLook.Clock]. */
    internal fun glyph(context: Context, id: String, char: Char, weight: Float, tall: Float): Glyph {
        val face = letters[id]
        if (face == null) return stroke(char, weight, tall, if (id == SQUARE) 0.22f else 1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = UNIT
            typeface = Letters.of(context, if (face.variable) Face(face.font, (100 + weight * 800).toInt(), face.size, true, face.optical) else face)
        }
        val box = android.graphics.Rect()
        paint.getTextBounds("0", 0, 1, box)
        val text = char.toString()
        val path = Path()
        paint.getTextPath(text, 0, 1, 0f, 0f, path)
        val bounds = RectF().also { path.computeBounds(it, true) }
        // A digit takes the room of its own ink, so that the gap between two of them is the one that was asked for.
        val scale = 1f / max(1, box.width())
        path.transform(android.graphics.Matrix().apply {
            postTranslate(-bounds.left, -box.top.toFloat())
            postScale(scale, scale * tall)
        })
        return Glyph(path, bounds.width() * scale, box.height() * scale * tall)
    }

    private class Drop(val id: String, val weight: Float, val tall: Float, val much: Float)

    private var dropped: Drop? = null

    /** How far the lowest digit of a face hangs below its nought, in the same measure as [glyph]. That is the same all day. */
    internal fun drop(context: Context, id: String, weight: Float, tall: Float): Float {
        if (letters[id] == null) return 0f
        dropped?.let { if (it.id == id && it.weight == weight && it.tall == tall) return it.much }
        val box = RectF()
        val much = "34579".maxOf { char ->
            val glyph = glyph(context, id, char, weight, tall)
            glyph.path.computeBounds(box, true)
            box.bottom - glyph.height
        }
        // Round digits always reach a little further than flat ones.
        return (if (much > 0.06f) much else 0f).also { dropped = Drop(id, weight, tall, it) }
    }

    /** Draws a digit along the middle of its stroke, and hands back the shape of that stroke. */
    private fun stroke(char: Char, weight: Float, tall: Float, round: Float): Glyph {
        val s = 0.05f + 0.33f * weight
        val high = 2.1f * tall
        val narrow = char == '1'
        if (char == ':') {
            val path = Path()
            path.addRoundRect(0f, high * 0.34f, s, high * 0.34f + s, s * 0.5f * round, s * 0.5f * round, Path.Direction.CW)
            path.addRoundRect(0f, high * 0.66f - s, s, high * 0.66f, s * 0.5f * round, s * 0.5f * round, Path.Direction.CW)
            return Glyph(path, s, high)
        }
        val w = 1f - s
        val h = high - s
        val r = min(w / 2, h / 4) * round
        val m = h / 2
        val line = Path()
        Pen(line).run {
            when (char) {
                '0' -> path.addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW)
                '1' -> {
                    moveTo(0f, 0f)
                    lineTo(w * 0.36f, 0f)
                    lineTo(w * 0.36f, h + s / 2)
                }
                '2' -> {
                    head(w, r)
                    lineTo(w, m - r)
                    corner(w, m, w - r, m)
                    lineTo(r, m)
                    corner(0f, m, 0f, m + r)
                    lineTo(0f, h)
                    lineTo(w + s / 2, h)
                }
                '3' -> {
                    head(w, r)
                    lineTo(w, m - r)
                    corner(w, m, w - r, m)
                    lineTo(w * 0.3f, m)
                    moveTo(w - r, m)
                    corner(w, m, w, m + r)
                    foot(w, h, r)
                }
                '4' -> {
                    moveTo(0f, -s / 2)
                    lineTo(0f, h * 0.62f - r)
                    corner(0f, h * 0.62f, r, h * 0.62f)
                    lineTo(w, h * 0.62f)
                    moveTo(w, -s / 2)
                    lineTo(w, h + s / 2)
                }
                '5' -> {
                    moveTo(w + s / 2, 0f)
                    lineTo(0f, 0f)
                    lineTo(0f, h * 0.44f)
                    lineTo(w - r, h * 0.44f)
                    corner(w, h * 0.44f, w, h * 0.44f + r)
                    foot(w, h, r)
                }
                '6', '9' -> {
                    head(w, r, back = true)
                    lineTo(0f, h - r)
                    corner(0f, h, r, h)
                    lineTo(w - r, h)
                    corner(w, h, w, h - r)
                    lineTo(w, h * 0.42f + r)
                    corner(w, h * 0.42f, w - r, h * 0.42f)
                    lineTo(r, h * 0.42f)
                    corner(0f, h * 0.42f, 0f, h * 0.42f + r)
                }
                '7' -> {
                    moveTo(-s / 2, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h * 0.22f)
                    lineTo(w * 0.34f, h + s / 2)
                }
                '8' -> {
                    path.addRoundRect(0f, 0f, w, m, r, r, Path.Direction.CW)
                    path.addRoundRect(0f, m, w, h, r, r, Path.Direction.CW)
                }
                else -> {
                    moveTo(0f, m)
                    lineTo(w, m)
                }
            }
        }
        if (char == '9') line.transform(android.graphics.Matrix().apply { setRotate(180f, w / 2, h / 2) })
        val shape = Path()
        Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = s
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.MITER
            strokeMiter = 10f
        }.getFillPath(line, shape)
        shape.offset(s / 2, s / 2)
        // Where a stroke crosses itself nothing may be left out, or drawn twice when only the rim is seen.
        val whole = Path()
        whole.op(shape, whole, Path.Op.UNION)
        return Glyph(whole, if (narrow) w * 0.36f + s else 1f, high)
    }

    /** A path that remembers where it is. */
    private class Pen(val path: Path) {
        private var x = 0f
        private var y = 0f

        fun moveTo(toX: Float, toY: Float) = path.moveTo(toX, toY).also { x = toX; y = toY }

        fun lineTo(toX: Float, toY: Float) = path.lineTo(toX, toY).also { x = toX; y = toY }

        /** A quarter of a circle round the corner at [cx], [cy]. */
        fun corner(cx: Float, cy: Float, toX: Float, toY: Float) {
            path.cubicTo(x + (cx - x) * QUARTER, y + (cy - y) * QUARTER, toX + (cx - toX) * QUARTER, toY + (cy - toY) * QUARTER, toX, toY)
            x = toX
            y = toY
        }

        /** The round top of a digit, from its left to its right or back. */
        fun head(w: Float, r: Float, back: Boolean = false) {
            moveTo(if (back) w else 0f, r * 1.25f)
            lineTo(if (back) w else 0f, r)
            if (back) corner(w, 0f, w - r, 0f) else corner(0f, 0f, r, 0f)
            lineTo(if (back) r else w - r, 0f)
            if (back) corner(0f, 0f, 0f, r) else corner(w, 0f, w, r)
        }

        fun foot(w: Float, h: Float, r: Float) {
            lineTo(w, h - r)
            corner(w, h, w - r, h)
            lineTo(r, h)
            corner(0f, h, 0f, h - r)
            lineTo(0f, h - r * 1.25f)
        }
    }

    private const val QUARTER = 0.5523f
    private const val UNIT = 200f
}
