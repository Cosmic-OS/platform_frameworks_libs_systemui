package app.cosmic.world

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.cosmic.core.Globe
import app.cosmic.sky.Light
import app.cosmic.sky.daylight
import app.cosmic.sky.dunes
import app.cosmic.sky.globe
import app.cosmic.sky.minuteLight
import app.cosmic.sky.nebula
import app.cosmic.sky.ringNebula
import app.cosmic.sky.stars
import app.cosmic.sky.twilight
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Where a theme's planet stands once home is left behind, in shares of the screen's width and height. */
class Hero(val x: Float, val y: Float, val radius: Float) {
    companion object {
        /** Beside the clock at the top of the drawer. */
        val DRAWER = Hero(0.81f, 0.215f, 0.29f)
    }
}

/**
 * A theme's sky away from home, as v5 draws it: a soft cloud in its colours, so that glass has light to bend, then stars and
 * the planet. The cloud has no edges and can be drawn with a third of the pixels, so it comes apart from [drawAwayWorld].
 */
fun DrawScope.drawAwayGas(theme: PhoneTheme, time: Float, hour: Float) {
    val world = theme.world
    val gas = world.gas
    if (world.dunes) return dunes(0f, daylight(hour), 1f, 1f, time, theme.accent)
    if (gas != null) {
        val centre = Offset(size.width * Hero.DRAWER.x, size.height * Hero.DRAWER.y)
        return ringNebula(gas[0], theme.heart ?: gas[1], theme.shell ?: gas[2], gas[3], centre, size.width * Hero.DRAWER.radius * 1.5f, time)
    }
    val top = if (world.light) Color(0xFFE9F1F6) else if (world.hours) hourTop(hour) else world.top
    val one = theme.accent
    val two = when {
        world.light -> Color(0xFF7FB2D6)
        one.red > one.blue -> Color(0xFF4B55B8)
        else -> world.globe.glow
    }
    val much = if (world.light) 0.5f else 0.62f
    nebula(
        top,
        mix(top, mix(one, Color(0xFF3A2A6A), if (world.light) 0f else 0.55f), much),
        mix(top, one, much * 0.9f),
        mix(top, mix(two, Color(0xFF2A2F6E), if (world.light) 0f else 0.4f), much),
        Offset(size.width * 0.62f, size.height * 0.46f), size.width * 0.62f, time * 1.6f + Worlds.all.indexOf(world) * 40,
    )
}

/** The stars and the planet. [far] is 1 when the sky has arrived, and less while it is on its way. */
fun DrawScope.drawAwayWorld(theme: PhoneTheme, time: Float, hour: Float, far: Float = 1f, hero: Hero = Hero.DRAWER, planet: Boolean = true) {
    val world = theme.world
    stars(world.stars * if (world.dunes) 1 - daylight(hour) else 1f, page = 0.6f, below = if (world.dunes) 0.4f else 1f)
    if (world.gas != null || !planet) return
    val centre = Offset(size.width * hero.x, size.height * hero.y)
    val seen = when (world.globe.kind) {
        Globe.Kind.HOLE -> 0.45f
        Globe.Kind.ECLIPSE -> 0.8f
        else -> if (world.globe.ring != null) 0.72f else 1f
    }
    val radius = size.width * hero.radius * seen * (0.5f + 0.5f * far)
    val globe = world.globe.wornWith(theme.accent)
    val light = when {
        globe.kind == Globe.Kind.ECLIPSE -> minuteLight()
        else -> globe.light ?: hourLight(hour)
    }
    if (world.id == "cassini") moons(centre, radius, time, front = false, far)
    globe(globe, centre, radius, alpha = far, spin = time * 0.14f + 1.2f, light = light)
    if (world.id == "cassini") moons(centre, radius, time, front = true, far)
}

/** An eclipse and a black hole glow in the colour that was chosen. */
fun Globe.wornWith(accent: Color): Globe = when (kind) {
    Globe.Kind.ECLIPSE -> Globe(kind, main, second, bright, mix(glow, accent, 0.55f), ring, tilt, open, light)
    Globe.Kind.HOLE -> Globe(kind, mix(Color.White, accent, 0.22f), accent, bright, glow, ring, tilt, open, light)
    else -> this
}

private val saturnMoons = listOf(
    Globe(Globe.Kind.ROCK, Color(0xFFCFC6B8), Color(0xFF8F867A), Color(0xFFEEE8DC), glow = Color.Black),
    Globe(Globe.Kind.BANDS, Color(0xFFE5A549), Color(0xFFD8923A), Color(0xFFF0BD6C), glow = Color(0xFFFFC875)),
    Globe(Globe.Kind.ICE, Color(0xFFF4F9FC), Color(0xFFC6DCEA), Color(0xFF6FA3C4), glow = Color(0xFFCFEAFF)),
    Globe(Globe.Kind.ROCK, Color(0xFFA7A5A3), Color(0xFF6F6D6C), Color(0xFFD4D2CF), glow = Color.Black),
    Globe(Globe.Kind.ROCK, Color(0xFF4A3A2E), Color(0xFFD8CDB9), Color(0xFF8B745C), glow = Color.Black),
)

private fun DrawScope.moons(centre: Offset, radius: Float, time: Float, front: Boolean, alpha: Float) = saturnMoons.forEachIndexed { i, moon ->
    val turn = i / 5f * 2 * PI.toFloat() + time * 0.05f
    val near = (cos(turn) + 1) / 2
    if (near >= 0.5f != front) return@forEachIndexed
    val x = sin(turn) * 1.64f * radius
    val y = cos(turn) * 0.757f * radius
    globe(
        moon, Offset(centre.x + x * 0.94f + y * 0.34f, centre.y - x * 0.34f + y * 0.94f), (0.1f + 0.135f * near) * radius,
        alpha = alpha, spin = time * 0.2f + i * 2, light = Light(-0.7f, -0.4f, 0.55f),
    )
}

/** The sun goes from left to right by day. At night it stands behind, and leaves a crescent. */
private fun hourLight(hour: Float): Light {
    val day = daylight(hour)
    val across = -cos(((hour - 6) / 12).coerceIn(0f, 1f) * PI.toFloat()) * 0.7f
    return Light(across * day - 0.75f * (1 - day), -0.45f, 0.2f + 0.45f * day)
}

private fun hourTop(hour: Float) = mix(mix(Color(0xFF0B151F), Color(0xFF24444F), daylight(hour)), Color(0xFF2C2743), twilight(hour) * 0.75f)

/** As the design mixes colours, by their plain numbers. */
private fun mix(a: Color, b: Color, t: Float) =
    Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)
