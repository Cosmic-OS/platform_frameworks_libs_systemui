package app.cosmic.core

import androidx.compose.ui.graphics.Color
import app.cosmic.sky.Light

/** A world seen from afar. The colours are its main one, a second for its bands or land, and its brightest. */
class Globe(
    val kind: Kind,
    val main: Color,
    val second: Color,
    val bright: Color,
    val glow: Color = Color.Transparent,
    val ring: Ring? = null,
    /** How it leans to one side, in radians, and how far you look down on it: 0 is level, 1 from above. */
    val tilt: Float = 0f,
    val open: Float = 0.3f,
    /** Null is from the upper left. */
    val light: Light? = null,
) {
    enum class Kind { BANDS, ICE, ECLIPSE, NEBULA, EARTH, ROCK, HOLE, SUN }

    /** From [inner] to [outer] times the globe's radius. */
    class Ring(val inner: Float, val outer: Float, val color: Color)
}
