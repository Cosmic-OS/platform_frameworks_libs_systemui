package app.cosmic.world

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import app.cosmic.core.Globe
import app.cosmic.sky.Dyes
import app.cosmic.sky.Light
import app.cosmic.sky.Scenery
import app.cosmic.sky.daylight
import app.cosmic.sky.globe
import app.cosmic.sky.sprite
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
 * A theme's sky away from home, made of the pictures its home and its lock screen are made of, so that all of the phone is
 * in one place. It is quieter than home, as there is always something to read on it.
 */
fun DrawScope.drawAwayGas(theme: PhoneTheme, time: Float, hour: Float) {
    val world = theme.world
    if (world.dunes) return desert(hour)
    if (world.id == "europa") return ice(theme)
    if (world.gas != null) return ring(theme, world.gas)
    val isDusty = world.id == "voyager"
    val top = if (world.hours) hourTop(hour) else if (isDusty) Color(0xFF07090E) else world.top
    val foot = if (world.hours) mix(top, world.bottom, 0.45f) else if (isDusty) Color(0xFF11141D) else world.bottom
    drawRect(Brush.verticalGradient(listOf(top, foot)))
    val gas = Scenery.of("globes/gas") ?: return
    val one = theme.accent
    // The gas has the colours of what is at home: violet over Launchpad's planet, the dust of the Milky Way behind Voyager, and
    // near a sun, a ring or a black hole no more than their own light.
    val (near, deep) = when {
        world.id == "launchpad" -> mix(Color.Black, mix(one, Color(0xFF6A3FC0), 0.35f), 0.52f) to mix(Color.Black, if (one.red > one.blue) Color(0xFF4B55B8) else world.globe.glow, 0.46f)
        isDusty -> mix(Color.Black, Color(0xFFB09482), 0.46f) to mix(Color.Black, Color(0xFF5E6C90), 0.40f)
        // Yellow would look green in the dark.
        else -> mix(Color.Black, if (one.red > one.blue) mix(one, Color(0xFFD0703C), 0.35f) else one, 0.34f) to mix(Color.Black, mix(one, Color(0xFF5C5660), 0.55f), 0.28f)
    }
    val filter = Dyes.gas(mix(top, foot, 0.5f), near, deep, Color.Black)
    // Every theme sees another part of the same cloud, and it drifts past so slowly that nobody sees it move.
    val at = Worlds.all.indexOfFirst { it.id == world.id }
    val scale = maxOf(size.width / gas.image.width, size.height / gas.image.height) * 1.3f
    val room = Offset((gas.image.width * scale - size.width) / 2, (gas.image.height * scale - size.height) / 2)
    withTransform({
        translate(size.width / 2 + room.x * sin(at * 2.4f + time * 0.012f), size.height / 2 + room.y * cos(at * 1.7f + time * 0.009f))
        scale(if (at % 2 == 0) scale else -scale, scale, Offset.Zero)
    }) {
        translate(-gas.image.width / 2f, -gas.image.height / 2f) { drawImage(gas.image, alpha = 0.8f, colorFilter = filter, filterQuality = FilterQuality.Medium) }
    }
}

/** The ring of Lyra, nearer than at home and beside the time, so that its brightest part shines through the cards. */
private fun DrawScope.ring(theme: PhoneTheme, gas: List<Color>) {
    drawRect(gas[0])
    val picture = Scenery.of("lyra/back") ?: return
    val (shell, heart) = (theme.shell ?: gas[2]) to (theme.heart ?: gas[1])
    val filter = if (shell == gas[2] && heart == gas[1]) null else Dyes.swap(gas[2], shell, gas[1], heart)
    val scale = maxOf(size.width / picture.image.width, size.height / picture.image.height) * 1.5f
    val wide = picture.image.width * scale
    val high = picture.image.height * scale
    sprite(picture, Offset(size.width / 2 + (wide - size.width) / 2, size.height / 2 - (high - size.height) / 2 * 0.86f), wide, filter = filter)
    drawRect(gas[0], alpha = 0.42f)
}

/** Where Europa's home is: a pale sky, or stars at night, over the ice with its cracks. */
private fun DrawScope.ice(theme: PhoneTheme) {
    val day = theme.world.light
    drawRect(Brush.verticalGradient(if (day) listOf(Color(0xFFE6EEF4), Color(0xFFB4CBDB)) else listOf(theme.world.top, theme.world.bottom)))
    val ice = Scenery.of("europa/front") ?: return
    val scale = maxOf(size.width / ice.image.width, size.height / ice.image.height)
    val high = ice.image.height * scale
    // A little lower than at home, as there is more to read here.
    val at = Offset(size.width / 2, size.height / 2 + maxOf(0f, high - size.height) / 2 + size.height * 0.07f)
    sprite(ice, at, ice.image.width * scale, filter = if (day) null else NIGHT)
    val foot = at.y + high / 2
    if (foot < size.height) drawRect(if (day) Color(0xFFC3D2DC) else Color(0xFF26343F), Offset(0f, foot), Size(size.width, size.height - foot))
}

private val NIGHT = ColorFilter.lighting(Color(0.2f, 0.27f, 0.34f), Color.Black)

/** Jupiter, as it stands in Europa's sky. */
private val jupiter = Globe(Globe.Kind.BANDS, Color(0xFFE3C4A4), Color(0xFFB0714A), Color(0xFFFFF8EA), glow = Color(0xFFF0E6DC), tilt = -0.25f, open = 0.12f, light = Light(-0.8f, 0.02f, 0.5f))

/** What the air of a world lays over the dark side of a planet in its sky, which is never quite black. */
fun airOf(theme: PhoneTheme): Color = if (theme.world.light) Color(0xFF9AB0C0) else mix(Color.Black, mix(theme.world.top, theme.world.bottom, 0.5f), 0.7f)

/** The desert of Olympus: its sky with the small sun, the mountain, and a ridge or two at the foot. */
private fun DrawScope.desert(hour: Float) {
    val light = 0.34f + 0.26f * daylight(hour)
    val filter = ColorFilter.lighting(Color(light, light, minOf(1f, light * 1.06f)), Color.Black)
    drawRect(mix(Color.Black, Color(0xFF8A5638), light))
    val sky = Scenery.of("mars/back") ?: return
    val scale = maxOf(size.width / sky.image.width, size.height / sky.image.height)
    sprite(sky, center, sky.image.width * scale, filter = filter)
    val wide = minOf(size.width, size.height * 0.62f)
    sprite(Scenery.of("mars/mesa", small = 2), Offset(size.width * 0.44f, size.height * 0.72f), maxOf(size.width, wide) * 1.34f, filter = filter, anchor = Offset(0.5f, 1f))
    for ((name, y) in RIDGES) {
        val dune = Scenery.of("mars/$name", small = 2) ?: continue
        val by = maxOf(size.width, wide) * 1.5f
        sprite(dune, Offset(size.width * 0.5f, size.height * y), by, filter = filter, anchor = Offset(0.5f, 130f / dune.image.height))
        val foot = size.height * y + by * (dune.image.height - 130f) / dune.image.width
        if (foot < size.height) drawRect(mix(Color.Black, Color(0xFF5B1E00), light), Offset(0f, foot - 1f), Size(size.width, size.height - foot + 1f))
    }
}

private val RIDGES = listOf("dune1" to 0.70f, "dune0" to 0.84f)

/** Asks for the pictures of a theme's sky, so that they are there when it is first seen. */
fun fetchAwaySky(theme: PhoneTheme) {
    val world = theme.world
    when {
        world.dunes -> {
            Scenery.of("mars/back")
            Scenery.of("mars/mesa", small = 2)
            RIDGES.forEach { Scenery.of("mars/${it.first}", small = 2) }
        }
        world.gas != null -> Scenery.of("lyra/back")
        world.id == "europa" -> Scenery.of("europa/front")
        else -> Scenery.of("globes/gas")
    }
    when (world.id) {
        "cassini" -> Scenery.of("saturn/home", small = 2)
        "cygnus" -> Scenery.of("hole/home", small = 2)
        "umbra" -> Scenery.of("globes/sun", small = 2)
        "launchpad", "voyager", "europa" -> Scenery.of("globes/giant", small = 2)
    }
}

/** The stars and the planet. [far] is 1 when the sky has arrived, and less while it is on its way. */
fun DrawScope.drawAwayWorld(theme: PhoneTheme, time: Float, hour: Float, far: Float = 1f, hero: Hero = Hero.DRAWER, planet: Boolean = true) {
    val world = theme.world
    // The pictures of the ring and of the desert have their own.
    if (world.gas == null && !world.dunes) stars(world.stars, page = 0.6f, below = 1f)
    if (world.gas != null || !planet) return
    val centre = Offset(size.width * hero.x, size.height * hero.y)
    val seen = when (world.globe.kind) {
        Globe.Kind.HOLE -> 0.45f
        Globe.Kind.ECLIPSE -> 0.86f
        else -> if (world.globe.ring != null) 0.72f else if (world.dunes) 0.5f else 1f
    }
    val radius = size.width * hero.radius * seen * (0.5f + 0.5f * far)
    when (world.id) {
        "cassini" -> Scenery.of("saturn/home", small = 2)?.let {
            moons(centre, radius, time, front = false, far)
            sprite(it, centre, radius * SATURN, alpha = far)
            return moons(centre, radius, time, front = true, far)
        }
        "cygnus" -> Scenery.of("hole/home", small = 2)?.let {
            return sprite(it, centre, radius * HOLE, turn = sin(time * 0.05f) * 2f, alpha = far, filter = Dyes.turn(world.accent, theme.accent))
        }
        "olympus" -> Scenery.of("mars/phobos", small = 2)?.let {
            val light = 0.55f + 0.4f * daylight(hour)
            return sprite(it, centre, radius * 2.13f, turn = time * 0.4f, alpha = far, filter = ColorFilter.lighting(Color(light, light, light), Color.Black))
        }
    }
    val globe = if (world.id == "europa") jupiter else if (world.globe.kind == Globe.Kind.ECLIPSE) sunOf(theme.accent) else world.globe.wornWith(theme.accent)
    val light = globe.light ?: hourLight(hour)
    globe(globe, centre, radius, alpha = far, spin = time * (if (globe.kind == Globe.Kind.SUN) 0.03f else 0.05f) + 1.2f, light = light, air = airOf(theme))
}

/** How wide the pictures of Saturn and of the black hole are, in radii of the planet and of the hole. */
private const val SATURN = 2400f / 520f
private const val HOLE = 2000f / 217f * 0.82f

/** The sun that Umbra goes round, burning in [accent]. */
fun sunOf(accent: Color) = Globe(Globe.Kind.SUN, accent, accent, Color(0xFFFFF0D2), glow = mix(accent, Color(0xFFFF5A1E), if (accent.red > accent.blue) 0.45f else 0f), tilt = 0.2f, open = 0.15f)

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
