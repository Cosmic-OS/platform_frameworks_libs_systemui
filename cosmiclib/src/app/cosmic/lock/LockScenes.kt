package app.cosmic.lock

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.cosmic.R
import app.cosmic.lock.LockLook.Clock
import app.cosmic.lock.LockLook.DateLine
import app.cosmic.lock.LockLook.Dust
import app.cosmic.lock.LockLook.Fill
import app.cosmic.lock.LockLook.Lines
import app.cosmic.lock.LockLook.Place
import java.io.File

/**
 * A place the lock screen can show: something far away, the clock, and something near that stands in front of it.
 * [look] is how it comes: a scene is more than its picture, so its clock is set for it too.
 */
class LockScene(
    val id: String,
    @StringRes val name: Int,
    /** The theme it belongs to. */
    val world: String,
    /** What "light" is here: the colour of its brightest part, fit for letters. */
    val light: Color,
    val accent: Color,
    val life: Life,
    look: LockLook,
    /** Whose pictures it shows, and how far their colours are turned in degrees. What is grey stays grey. */
    private val pictures: String = id,
    val turn: Float = 0f,
    /** The colour of letters on the always-on display, for a bright scene whose [light] is dark. It has a picture of its night. */
    val inkByNight: Color? = null,
) {
    /** What moves in it by itself: a surface that boils and what burns around it, a body that floats, air that flows, or nothing. */
    enum class Life {
        BOIL, BURN, FLOAT, FLOW, STILL;

        /** How the picture behind lives, if the one in front lives like this. */
        val behind get() = if (this == BOIL) BURN else this
    }

    val look: LockLook = look.copy(scene = id)

    val back: File get() = File(FOLDER, "$pictures/back.webp")
    val front: File get() = File(FOLDER, "$pictures/front.webp")

    /** The same place by night, which the always-on display shows. Only a bright scene has it, as others are dark enough. */
    val night: File? get() = if (isBright) File(FOLDER, "$pictures/night.webp") else null

    /** Whether what the system writes on it has to be dark. */
    val isBright: Boolean get() = inkByNight != null

    companion object {
        /** Where the system keeps the pictures. */
        const val FOLDER = "/product/media/cosmic/scenes"
    }
}

object LockScenes {
    /** The scene of whatever theme is worn. */
    const val THEME = "theme"

    /** Somebody's own picture. */
    const val PHOTO = "photo"

    private fun argb(value: Long) = (0xFF000000 or value).toInt()

    private fun c(value: Long) = Color(0xFF000000 or value)

    val all: List<LockScene> = listOf(
        LockScene(
            "sun", R.string.cosmic_scene_sun, "umbra", c(0xFFF3E4), c(0xFF6A2C), LockScene.Life.BOIL,
            LockLook(
                clock = Clock(size = 0.66f, tall = 1.45f, weight = 0.3f, gap = 0.32f, y = 0.3f, hours = argb(0xFFF3E4), minutes = argb(0xFF7A38), fade = 0.42f, dateSize = 0.2f, dateGap = 0.5f),
                dust = Dust.EMBERS,
            ),
        ),
        LockScene(
            "mars", R.string.cosmic_scene_mars, "olympus", c(0xFBE3CE), c(0xE8824E), LockScene.Life.FLOW,
            LockLook(
                clock = Clock(size = 0.6f, tall = 1.75f, weight = 0.26f, gap = 0.34f, y = 0.36f, hours = argb(0xFBE3CE), minutes = argb(0xFBE3CE), into = argb(0xD96B3A), fade = 0.25f, dateSize = 0.2f, dateGap = 0.5f),
                dust = Dust.MOTES,
            ),
        ),
        LockScene(
            "orbit", R.string.cosmic_scene_orbit, "launchpad", c(0xF7F4FC), c(0xB79CF0), LockScene.Life.FLOAT,
            LockLook(
                clock = Clock(lines = Lines.TWO, size = 0.45f, tall = 1.05f, weight = 0.3f, gap = 0.3f, lead = 0.18f, y = 0.325f, hours = argb(0xF7F4FC), minutes = argb(0xC4B0F0), dateSize = 0.2f, dateGap = 0.45f),
                dust = Dust.NONE,
            ),
            // The planet of Launchpad's home screen, seen from nearer.
            pictures = "astronaut", turn = 40f,
        ),
        LockScene(
            "astronaut", R.string.cosmic_scene_astronaut, "launchpad", c(0xF4F6FA), c(0x8FB4E8), LockScene.Life.FLOAT,
            LockLook(
                clock = Clock(lines = Lines.TWO, size = 0.45f, tall = 1.05f, weight = 0.3f, gap = 0.3f, lead = 0.18f, y = 0.325f, hours = argb(0xF4F6FA), minutes = argb(0x9DB8DE), dateSize = 0.2f, dateGap = 0.45f),
                dust = Dust.NONE,
            ),
        ),
        LockScene(
            "saturn", R.string.cosmic_scene_saturn, "cassini", c(0xF6EAD2), c(0xE3B26C), LockScene.Life.STILL,
            LockLook(clock = Clock(face = "cassini", size = 0.68f, tall = 1.25f, weight = 0.12f, gap = 0.24f, y = 0.27f, hours = argb(0xF6EAD2), minutes = argb(0xE3B26C), dateSize = 0.2f, dateGap = 0.5f)),
        ),
        LockScene(
            "voyager", R.string.cosmic_scene_voyager, "voyager", c(0xE9EEF6), c(0xF0CF86), LockScene.Life.FLOAT,
            LockLook(clock = Clock(face = ClockFaces.SQUARE, size = 0.62f, tall = 0.8f, weight = 0.18f, gap = 0.3f, y = 0.26f, hours = argb(0xE9EEF6), minutes = argb(0xF0CF86), date = DateLine.YEAR, dateSize = 0.2f, dateGap = 0.45f)),
        ),
        LockScene(
            "hole", R.string.cosmic_scene_hole, "cygnus", c(0xFFEBD2), c(0xFFA45C), LockScene.Life.STILL,
            LockLook(clock = Clock(size = 0.56f, tall = 1.2f, weight = 0.16f, gap = 0.4f, y = 0.24f, hours = argb(0xFFEBD2), minutes = argb(0xFFA45C), fill = Fill.SOLID, fade = 0.2f, dateSize = 0.2f, dateGap = 0.5f)),
        ),
        LockScene(
            "europa", R.string.cosmic_scene_europa, "europa", c(0x1D2A34), c(0xA8512F), LockScene.Life.STILL,
            // The clock stands where it does at home, in the same letters, and goes from ink to light as night falls.
            LockLook(
                clock = Clock(
                    lines = Lines.TWO, face = "europa", size = 0.33f, gap = 0.06f, lead = 0.1f, x = 0.235f, y = 0.225f, weight = 0.3f, zero = false,
                    dateAt = Place.BELOW, dateSize = 0.45f, dateGap = 0.35f, caps = false,
                ),
            ),
            inkByNight = c(0xF3FAFF),
        ),
        LockScene(
            "lyra", R.string.cosmic_scene_lyra, "lyra", c(0xF6E9DA), c(0xF29C96), LockScene.Life.FLOW,
            LockLook(clock = Clock(face = "lyra", size = 0.6f, tall = 1.2f, gap = 0.1f, y = 0.28f, hours = argb(0xF6E9DA), minutes = argb(0xF6E9DA), dateAt = Place.BELOW, caps = false, dateSize = 0.45f, dateGap = 0.35f), dust = Dust.STARS),
        ),
    )

    fun byId(id: String): LockScene? = all.firstOrNull { it.id == id }

    fun ofWorld(world: String): LockScene = all.firstOrNull { it.world == world } ?: all.first()

    /** The scene a [look] shows on a phone that wears [world], or null for a picture of somebody's own or none at all. */
    fun shown(look: LockLook, world: String): LockScene? = if (look.scene == THEME) ofWorld(world) else byId(look.scene)

    /**
     * What is really shown. While the lock screen follows the theme, and nobody set the clock, it is set as the scene of
     * that theme sets it.
     */
    fun worn(look: LockLook, world: String): LockLook {
        if (look.scene != THEME || look.clock != Clock()) return look
        val scene = ofWorld(world)
        return look.copy(clock = scene.look.clock, dust = if (look.dust == Dust.NONE) scene.look.dust else look.dust)
    }

    fun inks(look: LockLook, world: String, accent: Color): ClockPainter.Inks {
        val scene = shown(look, world)
        return ClockPainter.Inks((scene?.light ?: Color.White).toArgb(), accent.toArgb())
    }

    /** The same on the always-on display, which is dark whatever the scene is. */
    fun inksByNight(look: LockLook, world: String, accent: Color): ClockPainter.Inks {
        val scene = shown(look, world)
        return ClockPainter.Inks((scene?.inkByNight ?: scene?.light ?: Color.White).toArgb(), accent.toArgb())
    }

    /** Whether the lock screen is so bright that what the system writes on it has to be dark. */
    fun isBright(look: LockLook, world: String): Boolean = look.isOn && look.dim < 0.4f && shown(look, world)?.isBright == true
}
