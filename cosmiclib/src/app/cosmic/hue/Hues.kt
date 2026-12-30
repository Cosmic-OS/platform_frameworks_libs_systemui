package app.cosmic.hue

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.provider.Settings
import androidx.compose.ui.graphics.toArgb
import app.cosmic.R
import app.cosmic.world.PhoneTheme
import app.cosmic.world.Worlds
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.pow

/** What there is to know about colours that somebody picks: their names, the ones that are ready, and the last ones that were used. */
object Hues {
    /** The last colours somebody picked, newest first, for all pickers of the phone. */
    private const val RECENT = "cosmic_colours"
    private const val KEPT = 3
    private const val FROM_THEME = 4

    /** Red through all colours and back to red, a little softened so that they don't glare. */
    val SPECTRUM = intArrayOf(0xFFFF5050.toInt(), 0xFFFFFF50.toInt(), 0xFF50FF50.toInt(), 0xFF50FFFF.toInt(), 0xFF5050FF.toInt(), 0xFFFF50FF.toInt(), 0xFFFF5050.toInt())

    /** Colours that are ready to use, in rows of eight, from pale to deep and then without colour. */
    val READY: IntArray = run {
        val hues = floatArrayOf(352f, 22f, 45f, 95f, 165f, 205f, 250f, 310f)
        val rows = listOf(0.28f to 1f, 0.55f to 1f, 0.82f to 0.95f, 0.85f to 0.68f)
        val greys = intArrayOf(0xFFFFFF, 0xD9D9E0, 0xB0B1BB, 0x83848F, 0x5A5B66, 0x383943, 0x1D1E26, 0x000000)
        rows.flatMap { (strength, light) -> hues.map { of(it, strength, light) } }.toIntArray() + greys.map { it or (0xFF shl 24) }
    }

    fun of(hue: Float, strength: Float, light: Float): Int = Color.HSVToColor(floatArrayOf(hue, strength, light))

    /** [one] with a part of [other] in it, opaque. */
    fun mix(one: Int, other: Int, part: Float): Int {
        fun mixed(shift: Int) = ((one shr shift and 0xFF) * (1 - part) + (other shr shift and 0xFF) * part).toInt() shl shift
        return (0xFF shl 24) or mixed(16) or mixed(8) or mixed(0)
    }

    fun isNight(context: Context) =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Text on a card of glass, which is pale by day and dark by night. */
    fun ink(context: Context): Int = if (isNight(context)) 0xFFF6F4F2.toInt() else 0xFF15171E.toInt()

    /** An app that may not read what the phone wears gets the first theme. */
    fun theme(context: Context): PhoneTheme =
        runCatching { PhoneTheme.read(context.contentResolver) }.getOrDefault(PhoneTheme(Worlds.all.first())).at(isNight(context))

    /** What a colour is called: whatever in space looks most like it. */
    fun name(context: Context, colour: Int): String {
        val names = context.resources.getStringArray(R.array.cosmic_hue_names)
        val to = lab(colour)
        val nearest = context.resources.getIntArray(R.array.cosmic_hues).withIndex().minBy { (_, known) ->
            val from = lab(known)
            hypot(hypot(from[0] - to[0], from[1] - to[1]), from[2] - to[2])
        }
        return names[nearest.index]
    }

    /** How a colour is written, with how opaque it is only if [opacity] says so. */
    fun code(colour: Int, opacity: Boolean = false): String =
        if (opacity) "#%08X".format(java.util.Locale.ROOT, colour) else "#%06X".format(java.util.Locale.ROOT, colour and 0xFFFFFF)

    /** The colour that is written as [code], or null as long as it isn't one. */
    fun read(code: String, opacity: Boolean = false): Int? {
        val digits = code.removePrefix("#")
        val value = digits.toLongOrNull(16) ?: return null
        return when {
            digits.length == 6 -> value.toInt() or (0xFF shl 24)
            digits.length == 8 && opacity -> value.toInt()
            else -> null
        }
    }

    /** The colours of the theme that is worn: the one it is worn in, then the others it comes in. */
    fun ofTheme(theme: PhoneTheme): List<Int> {
        val tints = Worlds.byId(theme.world.id).tints
        val gas = listOfNotNull(theme.shell, theme.heart) + theme.world.gas.orEmpty() + theme.world.globe.let { listOf(it.bright, it.second) }
        return (listOf(theme.accent) + tints.map { it.accent } + gas).map { it.toArgb() or (0xFF shl 24) }.distinct().take(FROM_THEME)
    }

    fun recent(context: Context): List<Int> = runCatching {
        Settings.Secure.getString(context.contentResolver, RECENT).orEmpty().split(";").mapNotNull { it.toIntOrNull() }.take(KEPT)
    }.getOrDefault(emptyList())

    /** Keeps [colour] for the next time somebody picks one. Apps that may not write settings do without. */
    fun remember(context: Context, colour: Int) {
        val next = (listOf(colour) + recent(context)).distinct().take(KEPT)
        runCatching { Settings.Secure.putString(context.contentResolver, RECENT, next.joinToString(";")) }
    }

    /** A colour as eyes see it, where equal steps look equally far apart. */
    private fun lab(colour: Int): FloatArray {
        fun linear(part: Int) = (part / 255f).let { if (it > 0.04045f) ((it + 0.055f) / 1.055f).pow(2.4f) else it / 12.92f }
        fun bent(t: Float) = if (t > 0.008856f) cbrt(t) else 7.787f * t + 16f / 116f
        val r = linear(Color.red(colour))
        val g = linear(Color.green(colour))
        val b = linear(Color.blue(colour))
        val x = bent((0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.9505f)
        val y = bent(0.2126f * r + 0.7152f * g + 0.0722f * b)
        val z = bent((0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.089f)
        return floatArrayOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
    }
}
