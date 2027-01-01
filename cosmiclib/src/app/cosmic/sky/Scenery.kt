package app.cosmic.sky

import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import app.cosmic.lock.LivingPicture
import app.cosmic.lock.LockScene
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The rendered pictures of the lock screen's scenes, and those made for home and for the skies of every
 * other page from the same models. They are read away from the screen's thread, and what Compose draws with one is drawn again
 * once it is there. Views ask with [listen].
 */
object Scenery {
    /** Enough for the sky of a page and its planets, for the largest home, and for that and the one that is being left. In kB. */
    private const val PAGE = 64 * 1024
    private const val HOME = 56 * 1024
    private const val TWO_HOMES = 150 * 1024
    private val kept = object : LruCache<String, LivingPicture>(PAGE) {
        override fun sizeOf(key: String, value: LivingPicture) = value.image.width * value.image.height / 256
    }
    private val asked = mutableSetOf<String>()

    /** Changes whenever a picture has arrived. */
    var arrived by mutableIntStateOf(0)
        private set

    /** How often a picture was asked for that wasn't there. What is drawn in between without any more of them is complete. */
    var missed = 0
        private set

    /** The picture [name], such as "sun/back", or null while it is on its way. [small] is a share of its size, for when it is far away. */
    fun of(name: String, life: LockScene.Life = LockScene.Life.STILL, small: Int = 1): LivingPicture? {
        arrived
        val key = "$name $life $small"
        kept[key]?.let { return it }
        // A still for the lock screen is drawn on a thread of its own, once and for all.
        if (!Looper.getMainLooper().isCurrentThread) return read(key, name, life, small)
        missed++
        synchronized(asked) { if (!asked.add(key)) return null }
        thread(name = "Scenery") {
            // What can't be read isn't asked for again.
            if (read(key, name, life, small) != null) synchronized(asked) { asked -= key }
            arrived++
            Handler(Looper.getMainLooper()).post { listeners.forEach { it() } }
        }
        return null
    }

    /** Makes room for whole homes. Only the home screen needs that. */
    fun keepHomes() = kept.resize(TWO_HOMES)

    /** Nobody sees the home screen, so only what it showed last is kept. */
    fun keepLast() = kept.trimToSize(HOME)

    /** Lets go of everything that is read again when somebody asks for it. A home screen has to be there at once. */
    fun letGo() = if (kept.maxSize() == TWO_HOMES) keepLast() else kept.evictAll()

    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    /** Tells [listener], on the screen's thread, whenever a picture has arrived. */
    fun listen(listener: () -> Unit) {
        listeners += listener
    }

    fun ignore(listener: () -> Unit) {
        listeners -= listener
    }

    private fun read(key: String, name: String, life: LockScene.Life, small: Int): LivingPicture? = runCatching {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(LockScene.FOLDER, "$name.webp"))) { decoder, info, _ ->
            if (small > 1) decoder.setTargetSize(info.size.width / small, info.size.height / small)
        }
        LivingPicture(bitmap.asImageBitmap(), life).also { kept.put(key, it) }
    }.onFailure { Log.w("Scenery", "Could not read $name", it) }.getOrNull()
}

/** Something that stands free, [width] wide, with the place [anchor] of it at [at]. Turned by [turn] degrees. */
fun DrawScope.sprite(
    picture: LivingPicture?, at: Offset, width: Float, turn: Float = 0f, alpha: Float = 1f, filter: ColorFilter? = null, anchor: Offset = Offset(0.5f, 0.5f),
) {
    if (picture == null || width <= 0f || alpha <= 0.004f) return
    val image = picture.image
    val by = width / image.width
    withTransform({
        rotate(turn, at)
        translate(at.x - anchor.x * width, at.y - anchor.y * image.height * by)
        scale(by, by, Offset.Zero)
    }) { drawImage(image, alpha = alpha.coerceIn(0f, 1f), colorFilter = filter, filterQuality = FilterQuality.Medium) }
}

/** Changes the colours of a picture, for a theme that is worn in another one of its own. */
object Dyes {
    private var last: Pair<List<Any>, ColorFilter?>? = null

    /** What glows in [from] glows in [to] instead, on top of [always], in degrees. Null if nothing changes, or [to] has no colour. */
    fun turn(from: Color, to: Color, always: Float = 0f): ColorFilter? {
        val asked = listOf(from, to, always)
        last?.let { if (it.first == asked) return it.second }
        val (one, two) = FloatArray(3) to FloatArray(3)
        AndroidColor.colorToHSV(from.toArgb(), one)
        AndroidColor.colorToHSV(to.toArgb(), two)
        val by = two[0] - one[0]
        val turn = always + if (two[1] < 0.08f || abs(by) < 3f) 0f else by
        val made = if (turn == 0f) null else ColorFilter.colorMatrix(turned(turn))
        last = asked to made
        return made
    }

    /** Turns every colour by [degrees] and keeps how bright it is, as the lock screen does. */
    private fun turned(degrees: Float): ColorMatrix {
        val c = cos(Math.toRadians(degrees.toDouble())).toFloat()
        val s = sin(Math.toRadians(degrees.toDouble())).toFloat()
        return ColorMatrix(
            floatArrayOf(
                0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f, 0f, 0f,
                0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0f, 0f,
                0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }

    /** Turns one colour into another and a second one into a third, and leaves white white. */
    fun swap(one: Color, first: Color, two: Color, second: Color): ColorFilter {
        val from = Matrix3(one, two)
        val to = Matrix3(first, second)
        val m = to * from.inverse()
        return ColorFilter.colorMatrix(
            ColorMatrix(floatArrayOf(m[0, 0], m[0, 1], m[0, 2], 0f, 0f, m[1, 0], m[1, 1], m[1, 2], 0f, 0f, m[2, 0], m[2, 1], m[2, 2], 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        )
    }

    /**
     * Gives a picture of gas its colours: what is red in it glows in [one], what is green in [two], and what is blue, the dust
     * before them, in [three]. All of it lies on [base].
     */
    fun gas(base: Color, one: Color, two: Color, three: Color = Color.Black): ColorFilter = ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                one.red - base.red * 0.5f, two.red - base.red * 0.5f, three.red, 0f, base.red * 255,
                one.green - base.green * 0.5f, two.green - base.green * 0.5f, three.green, 0f, base.green * 255,
                one.blue - base.blue * 0.5f, two.blue - base.blue * 0.5f, three.blue, 0f, base.blue * 255,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )

    /** Two colours and white, each in a column. */
    private class Matrix3(val v: FloatArray) {
        constructor(a: Color, b: Color) : this(floatArrayOf(a.red, b.red, 1f, a.green, b.green, 1f, a.blue, b.blue, 1f))

        operator fun get(row: Int, column: Int) = v[row * 3 + column]

        operator fun times(o: Matrix3) = Matrix3(FloatArray(9) { i -> (0..2).sumOf { k -> (this[i / 3, k] * o[k, i % 3]).toDouble() }.toFloat() })

        fun inverse(): Matrix3 {
            fun minor(r: Int, c: Int) = this[(r + 1) % 3, (c + 1) % 3] * this[(r + 2) % 3, (c + 2) % 3] - this[(r + 1) % 3, (c + 2) % 3] * this[(r + 2) % 3, (c + 1) % 3]
            val whole = (0..2).sumOf { (this[0, it] * minor(0, it)).toDouble() }.toFloat()
            return Matrix3(FloatArray(9) { i -> minor(i % 3, i / 3) / whole })
        }
    }
}
