package app.cosmic.pages

import androidx.compose.ui.graphics.Color
import app.cosmic.core.Globe

/** The planets of Galaxy, in the order they stand in its ring. */
object GalaxyPlanets {
    private fun c(value: Long) = Color(0xFF000000 or value)

    val ATMOSPHERE = Globe(Globe.Kind.BANDS, c(0xE8B98A), c(0xB5614C), c(0xFFE0B8), glow = c(0xFFB48A), tilt = 0.3f, open = 0.3f)
    val HORIZON = Globe(Globe.Kind.EARTH, c(0x123A66), c(0x48724A), c(0xF4F6F7), glow = c(0x7DB7FF), tilt = 0.4f, open = 0.25f)
    val CONTROL = Globe(Globe.Kind.ROCK, c(0x9AA2B6), c(0x5B6276), c(0xDFE3EE), glow = c(0xAAB4D0), tilt = 0.2f, open = 0.2f)
    val GRAVITY = Globe(Globe.Kind.ROCK, c(0xC0623F), c(0x5A2618), c(0xE2A883), glow = c(0xFF8A5C), tilt = 0.4f, open = 0.2f)
    val ORBIT = Globe(
        Globe.Kind.BANDS, c(0xD9B98A), c(0xA97F55), c(0xF2DFBA), glow = c(0xF0C98C),
        ring = Globe.Ring(1.26f, 2.1f, c(0xD9C6A4)), tilt = -0.35f, open = 0.36f,
    )
}
