package app.cosmic.pages

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.loader.ResourcesLoader
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import app.cosmic.world.PhoneTheme
import com.google.android.material.color.ColourTable

/**
 * Android makes its palette from the accent of a theme, and makes it paler. This gives the pages of an app the accent itself,
 * and greys that go with their cards. All colours of a page come from the ones of the system, so nothing else has to change.
 */
internal object Dye {
    private const val TAG = "CosmicPages"
    private val PALE = Color(0xFFF7F7FB)
    private val loader by lazy { ResourcesLoader() }
    private var dyed: PhoneTheme? = null

    /** The names of all tones of a palette, and how light each is. */
    private val tones = listOf(0 to 100.0, 10 to 98.5, 50 to 95.0, 100 to 90.0, 200 to 80.0, 300 to 70.0, 400 to 60.0, 500 to 49.0, 600 to 40.0, 700 to 30.0, 800 to 20.0, 900 to 10.0, 1000 to 0.0)

    /** Lets everything that [context] shows have the colours of [theme], which is the phone's own and not one for the night. */
    fun wear(context: Context, theme: PhoneTheme) {
        try {
            if (theme != dyed) {
                val table = ColourTable.of(context, colours(context, theme)) ?: return
                // Whoever has the loader already has the new colours at once.
                loader.providers = table.providers
                dyed = theme
            }
            context.resources.addLoaders(loader)
        } catch (e: RuntimeException) {
            // Such as resources that are not Android's own, in a test. The colours of the system are fine too.
            Log.w(TAG, "The colours of the theme can't be used", e)
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun colours(context: Context, theme: PhoneTheme): Map<Int, Int> {
        val all = HashMap<Int, Int>()
        fun put(name: String, colour: Int) {
            val id = context.resources.getIdentifier("system_$name", "color", "android")
            if (id != 0) all[id] = colour
        }
        for (night in listOf(false, true)) {
            val worn = theme.at(night)
            val roles = roles(worn.accent, card(worn, night), night)
            roles.forEach { (name, colour) -> put(name + if (night) "_dark" else "_light", colour.toArgb()) }
        }
        val accent = theme.accent
        // What is older than the roles takes a tone.
        for ((name, strength) in listOf("accent1" to 1f, "accent2" to 0.4f, "accent3" to 0.75f, "neutral1" to 0.08f, "neutral2" to 0.14f)) {
            for ((tone, light) in tones) {
                val colour = tone(accent, light, strength)
                put("${name}_$tone", colour)
                put("${name}_${tone}_light", colour)
                put("${name}_${tone}_dark", colour)
            }
        }
        return all
    }

    private fun card(theme: PhoneTheme, night: Boolean): Color = if (night) PageLook.nightTint(theme) else PALE

    private fun roles(accent: Color, card: Color, night: Boolean): Map<String, Color> {
        val ink = if (night) Color(0xFFF6F4F2) else Color(0xFF15171E)
        fun pane(much: Float) = mix(card, mix(ink, accent, 0.6f), much)
        // What can be read on the pane that is the furthest from the card can be read on all of them.
        val far = pane(0.12f)
        val main = readable(accent, far, 3.2)
        val second = mix(main, ink, 0.35f)
        val box = mix(card, accent, if (night) 0.3f else 0.26f)
        val softBox = mix(card, accent, if (night) 0.2f else 0.16f)
        val onBox = readable(mix(ink, accent, 0.2f), box, 7.0)
        val onSoftBox = readable(mix(ink, accent, 0.12f), softBox, 7.0)
        val pale = mix(accent, Color.White, 0.62f)
        val dim = mix(accent, Color.White, 0.36f)
        val onPale = on(dim)
        return buildMap {
            for (name in listOf("primary", "tertiary")) {
                put(name, main)
                put("${name}_dim", mix(main, card, 0.18f))
                put("on_$name", on(main))
                put("${name}_container", box)
                put("on_${name}_container", onBox)
            }
            put("secondary", second)
            put("secondary_dim", mix(second, card, 0.18f))
            put("on_secondary", on(second))
            put("secondary_container", softBox)
            put("on_secondary_container", onSoftBox)
            for (name in listOf("primary", "secondary", "tertiary")) {
                put("${name}_fixed", pale)
                put("${name}_fixed_dim", dim)
                put("on_${name}_fixed", onPale)
                put("on_${name}_fixed_variant", onPale)
            }
            put("surface_tint", main)
            put("control_activated", main)
            put("background", card)
            put("on_background", ink)
            put("surface", card)
            put("on_surface", ink)
            put("on_surface_variant", readable(mix(ink, card, 0.28f), far, 4.6))
            put("surface_bright", card)
            put("surface_dim", far)
            put("surface_container_lowest", mix(card, if (night) Color.Black else Color.White, if (night) 0.25f else 0.6f))
            put("surface_container_low", pane(0.03f))
            put("surface_container", pane(0.05f))
            put("surface_container_high", pane(0.08f))
            put("surface_container_highest", far)
            put("surface_variant", far)
            put("outline", readable(mix(card, ink, 0.45f), card, 3.0))
            put("outline_variant", mix(card, ink, 0.18f))
            put("inverse_surface", mix(ink, card, 0.1f))
            put("inverse_on_surface", card)
            put("inverse_primary", readable(accent, ink, 3.4))
        }
    }

    /** Black or white, whichever is easier to read on [ground]. */
    private fun on(ground: Color): Color = if (ColorUtils.calculateLuminance(ground.toArgb()) > MIDDLE) Color.Black else Color.White

    /** Black and white are read equally well on what is this light. */
    private const val MIDDLE = 0.179

    /** [colour], as little darker or lighter as it takes to be seen on [ground]. */
    internal fun readable(colour: Color, ground: Color, contrast: Double): Color {
        val away = if (ColorUtils.calculateLuminance(ground.toArgb()) > MIDDLE) Color.Black else Color.White
        var t = 0f
        while (t < 0.95f) {
            val next = mix(colour, away, t)
            if (ColorUtils.calculateContrast(next.toArgb(), ground.toArgb()) >= contrast) return next
            t += 0.05f
        }
        return away
    }

    private fun tone(accent: Color, light: Double, strength: Float): Int {
        val lab = DoubleArray(3)
        ColorUtils.colorToLAB(accent.toArgb(), lab)
        // There is no strong colour close to white and black.
        val room = (minOf(light, 100 - light) / 35).coerceAtMost(1.0) * strength
        return ColorUtils.LABToColor(light, lab[1] * room, lab[2] * room)
    }

    internal fun mix(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)
}
