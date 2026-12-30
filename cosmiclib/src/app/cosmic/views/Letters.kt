package app.cosmic.views

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontVariationAxis
import app.cosmic.R
import app.cosmic.world.Face

/** The letters of the themes, for views. */
object Letters {
    private val made = HashMap<Face, Typeface>()
    private val body = Face(R.font.cosmic_jost, 500, 16f, variable = true)

    /** The letters of everything that is ours, other than titles and numbers. */
    fun body(context: Context): Typeface = of(context, body)

    fun of(context: Context, face: Face): Typeface = synchronized(made) {
        made.getOrPut(face) {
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
}
