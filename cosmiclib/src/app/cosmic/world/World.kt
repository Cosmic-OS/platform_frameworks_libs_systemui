package app.cosmic.world

import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.cosmic.R
import app.cosmic.core.Globe
import app.cosmic.sky.Light

/** How a theme sets its clock. The [size] is in dp on a screen 390 wide, as v5 draws it on the home screen. */
class Face(@FontRes val font: Int, val weight: Int, val size: Float, val variable: Boolean = false, val optical: Float? = null) {
    /** Whether its strokes get lost when it is small. */
    val isFine: Boolean get() = optical != null || weight < 300 || font == R.font.cosmic_cormorant_garamond

    val family: FontFamily = FontFamily(
        if (!variable) {
            Font(font, FontWeight(weight))
        } else {
            val axes = listOfNotNull(FontVariation.weight(weight), optical?.let { FontVariation.Setting("opsz", it) })
            Font(font, FontWeight(weight), variationSettings = FontVariation.Settings(*axes.toTypedArray()))
        },
    )
}

/**
 * One of the eight themes, as any part of the phone needs to know it. What a home screen adds, such as pages and docks,
 * is the launcher's own.
 */
class World(
    val id: String,
    val name: String,
    /** The planet it is known by. */
    val globe: Globe,
    val accent: Color,
    /** What cards are tinted with. */
    val sheet: Color,
    val ink: Color,
    val top: Color,
    val bottom: Color,
    val stars: Float,
    val face: Face,
    /** Whether it is a bright world with dark text. */
    val light: Boolean = false,
    /** The gas of a nebula: its base, its heart, its shell and what is outside. */
    val gas: List<Color>? = null,
    /** Whether it is a desert, and whether its sky follows the hour. */
    val dunes: Boolean = false,
    val hours: Boolean = false,
    /** The colours it can be worn in. It arrives in the first. */
    val tints: List<Tint> = emptyList(),
)

/** One of the colours of a world. In a nebula the gas changes with it. */
@Immutable
class Tint(val key: String, @StringRes val name: Int, val accent: Color, val shell: Color? = null, val heart: Color? = null)

private fun c(value: Long) = Color(0xFF000000 or value)

object Worlds {
    const val LAUNCHPAD = "launchpad"

    /** The letters for whoever would rather have the same quiet ones in every theme. */
    val plainFace = Face(R.font.cosmic_jost, 400, 104f, variable = true)

    val all: List<World> = listOf(
        World(
            LAUNCHPAD, "Launchpad",
            Globe(Globe.Kind.BANDS, c(0x33207A), c(0x160B3D), c(0x6A3FC0), glow = c(0xD58BFF), tilt = 0.3f, open = 0.25f, light = Light(-0.35f, -0.8f, 0.45f)),
            c(0xFFCF8A), c(0x1A1533), Color.White, c(0x05030D), c(0x0C0424), 0.5f,
            Face(R.font.cosmic_jost, 500, 104f, variable = true),
            tints = listOf(
                Tint("comet", R.string.cosmic_palette_comet, c(0xFFCF8A)),
                Tint("dust", R.string.cosmic_palette_dust, c(0xFF9DB4)),
                Tint("ion", R.string.cosmic_palette_ion, c(0x9FC4FF)),
            ),
        ),
        World(
            "lyra", "Lyra",
            Globe(Globe.Kind.NEBULA, c(0x1B7F88), c(0x8A3F6B), c(0xF3937F)),
            c(0xF29C96), c(0x16252B), c(0xEFE6D8), c(0x081319), c(0x081319), 0.75f,
            Face(R.font.cosmic_cormorant_garamond, 400, 124f),
            gas = listOf(c(0x081319), c(0x1D7F86), c(0xD9705F), c(0x4A2D63)),
            tints = listOf(
                Tint("vega", R.string.cosmic_palette_vega, c(0xF29C96), c(0xD9705F), c(0x1D7F86)),
                Tint("sheliak", R.string.cosmic_palette_sheliak, c(0x9FE0C4), c(0x3F9C86), c(0x28506E)),
                Tint("sulafat", R.string.cosmic_palette_sulafat, c(0xF3C27C), c(0xB9743A), c(0x5A3470)),
            ),
        ),
        World(
            "umbra", "Umbra",
            Globe(Globe.Kind.ECLIPSE, c(0x0C0B10), c(0x000000), c(0xFFF0DC), glow = c(0xE9A184)),
            c(0xFF7D5C), c(0x1A171B), c(0xF1E7DA), c(0x050406), c(0x120C10), 0.45f,
            Face(R.font.cosmic_anton, 400, 128f),
            tints = listOf(
                Tint("corona", R.string.cosmic_palette_corona, c(0xFF7D5C)),
                Tint("penumbra", R.string.cosmic_palette_penumbra, c(0xA9B9FF)),
                Tint("blood_moon", R.string.cosmic_palette_blood_moon, c(0xFF4D4F)),
            ),
        ),
        World(
            "cassini", "Cassini",
            Globe(
                Globe.Kind.BANDS, c(0xD9B98A), c(0xA97F55), c(0xF2DFBA), glow = c(0xF0C98C),
                ring = Globe.Ring(1.26f, 2.24f, c(0xD9C6A4)), tilt = -0.35f, open = 0.36f,
            ),
            c(0xEFC27A), c(0x221C17), c(0xF4EAD6), c(0x070607), c(0x17110D), 0.7f,
            Face(R.font.cosmic_jost, 200, 118f, variable = true),
            tints = listOf(
                Tint("titan", R.string.cosmic_palette_titan, c(0xEFC27A)),
                Tint("enceladus", R.string.cosmic_palette_enceladus, c(0x9FD6F2)),
                Tint("mimas", R.string.cosmic_palette_mimas, c(0xF29A78)),
            ),
        ),
        World(
            "europa", "Europa",
            Globe(Globe.Kind.ICE, c(0xF1F6F9), c(0xB4CDDD), c(0x7D4A37), glow = c(0xDCEFFF), tilt = 0.2f, open = 0.2f, light = Light(-0.25f, -0.62f, 0.75f)),
            c(0xA8512F), c(0xF3F6F8), c(0x1D2A34), c(0xEEF4F8), c(0xC3D6E3), 0f,
            Face(R.font.cosmic_bodoni_moda, 400, 112f, variable = true, optical = 96f), light = true,
            tints = listOf(
                Tint("rust", R.string.cosmic_palette_rust, c(0xA8512F)),
                Tint("deep", R.string.cosmic_palette_deep, c(0x1F5F8B)),
                Tint("moss", R.string.cosmic_palette_moss, c(0x4E6B3A)),
            ),
        ),
        World(
            "voyager", "Voyager",
            Globe(Globe.Kind.BANDS, c(0x2C50CF), c(0x4A78EE), c(0xE2EBFF), glow = c(0x8FB0FF), tilt = 0.35f, open = 0.3f),
            c(0xF0CF86), c(0x1D2733), c(0xE9EEF6), c(0x1B2F3A), c(0x5B6886), 0.5f,
            Face(R.font.cosmic_space_mono, 400, 80f), hours = true,
            tints = listOf(
                Tint("gold", R.string.cosmic_palette_gold, c(0xF0CF86)),
                Tint("signal", R.string.cosmic_palette_signal, c(0xA7E3FF)),
                Tint("beacon", R.string.cosmic_palette_beacon, c(0xFFAB9A)),
            ),
        ),
        World(
            "cygnus", "Cygnus",
            Globe(Globe.Kind.HOLE, c(0xFFF0D8), c(0xFF8A3C), Color.White, tilt = -0.16f, open = 0.2f),
            c(0xFFA45C), c(0x191412), c(0xF7EFE6), c(0x020203), c(0x080507), 0.6f,
            Face(R.font.cosmic_michroma, 400, 72f * 0.93f),
            tints = listOf(
                Tint("accretion", R.string.cosmic_palette_accretion, c(0xFFA45C)),
                Tint("blueshift", R.string.cosmic_palette_blueshift, c(0x8FC0FF)),
                Tint("pulsar", R.string.cosmic_palette_pulsar, c(0xA5F0CF)),
            ),
        ),
        World(
            "olympus", "Olympus",
            Globe(Globe.Kind.ROCK, c(0xC0623F), c(0x7A3825), c(0xE2A883), glow = c(0xFFB596), tilt = 0.4f, open = 0.2f),
            c(0xFFB38A), c(0x2A1613), c(0xFBEADB), c(0x0D090F), c(0x442119), 0.6f,
            Face(R.font.cosmic_big_shoulders, 800, 136f, variable = true), dunes = true,
            tints = listOf(
                Tint("rust", R.string.cosmic_palette_rust, c(0xFFB38A)),
                Tint("sunset", R.string.cosmic_palette_sunset, c(0xA9D0EE)),
                Tint("dust", R.string.cosmic_palette_dust, c(0xF3D79B)),
            ),
        ),
    )

    /** The night side of the ice, for a phone that is dark. */
    internal val europaByNight = all.first { it.id == "europa" }.let {
        World(
            it.id, it.name,
            Globe(it.globe.kind, c(0xC9DCE8), c(0x5E7F96), c(0x7D4A37), glow = c(0x7FB2D6), tilt = 0.2f, open = 0.2f, light = Light(-0.75f, -0.5f, 0.25f)),
            c(0xE08A62), c(0x1C2A36), c(0xEAF2F7), c(0x0B141C), c(0x1B2F3D), 0.5f, it.face, tints = it.tints,
        )
    }

    fun byId(id: String?): World = all.firstOrNull { it.id == id } ?: all.first()
}
