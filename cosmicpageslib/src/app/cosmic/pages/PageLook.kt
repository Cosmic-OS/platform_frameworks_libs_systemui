package app.cosmic.pages

import android.content.Context
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontVariationAxis
import android.view.View
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.cosmic.glass.Backdrop
import app.cosmic.glass.GlassDrawable
import app.cosmic.glass.GlassKind
import app.cosmic.glass.GlassPane
import app.cosmic.world.Face
import app.cosmic.world.PhoneTheme

/** The theme the phone wears, as pages need it. Cards are pale by day and dark by night, and what stands on the sky has the sky's ink. */
object PageLook {
    val CORNER = 26.dp

    private val letters = HashMap<Face, Typeface>()
    private val body = Face(app.cosmic.R.font.cosmic_jost, 500, 16f, variable = true)

    fun isNight(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    fun theme(context: Context): PhoneTheme =
        PhoneTheme.read(context.contentResolver).at(isNight(context)).also { GlassPane.solid = it.solid }

    /** What cards are tinted with. */
    fun tint(context: Context, theme: PhoneTheme): Color {
        return if (!isNight(context)) Color(0xFFF7F7FB) else nightTint(theme)
    }

    internal fun nightTint(theme: PhoneTheme): Color {
        val sheet = theme.world.sheet
        return Color((0.05f + sheet.red * 0.72f) / 2, (0.06f + sheet.green * 0.72f) / 2, (0.095f + sheet.blue * 0.72f) / 2)
    }

    /** Text on a card. */
    fun cardInk(context: Context): Int = (if (isNight(context)) Color(0xFFF6F4F2) else Color(0xFF15171E)).toArgb()

    fun glass(view: View, backdrop: Backdrop, theme: PhoneTheme, corner: Dp = CORNER, kind: GlassKind = GlassKind.CARD, tint: Color = tint(view.context, theme)): GlassDrawable =
        GlassDrawable(view, { backdrop }, tint, corner, kind, thickness = theme.glass)

    /** The letters of a theme's clock, for its titles and numbers. */
    fun typeface(context: Context, theme: PhoneTheme): Typeface = typeface(context, theme.face)

    /** The letters of everything else that is ours. */
    fun body(context: Context): Typeface = typeface(context, body)

    fun typeface(context: Context, face: Face): Typeface = synchronized(letters) {
        letters.getOrPut(face) {
            runCatching {
                val font = Font.Builder(context.resources, face.font).setWeight(face.weight)
                if (face.variable) {
                    font.setFontVariationSettings(
                        listOfNotNull(FontVariationAxis("wght", face.weight.toFloat()), face.optical?.let { FontVariationAxis("opsz", it) }).toTypedArray(),
                    )
                }
                Typeface.CustomFallbackBuilder(FontFamily.Builder(font.build()).build()).setSystemFallback("sans-serif").build()
            }.getOrDefault(Typeface.DEFAULT)
        }
    }

    /** The faces differ much in size, so a [size] is what it would be in Launchpad's. */
    fun fit(theme: PhoneTheme, size: Float): Float = size * (theme.face.size / 104f).coerceIn(0.62f, 1.2f)

    internal fun Paint.lettersOf(context: Context, theme: PhoneTheme, dp: Float) {
        typeface = typeface(context, theme)
        textSize = fit(theme, dp) * context.resources.displayMetrics.density
    }
}
