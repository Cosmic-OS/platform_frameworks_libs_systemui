package app.cosmic.world

import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/**
 * The theme the whole phone wears. It is kept in one secure setting, so that every part of the phone reads the same. The
 * launcher writes it, as that is where themes are changed. Anyone else asks for another theme through [ASKED].
 */
@Immutable
data class PhoneTheme(
    val world: World,
    val accent: Color = world.accent,
    /** A nebula's shell and heart, which go with its accent. */
    val shell: Color? = null,
    val heart: Color? = null,
    /** From clear to milky. */
    val glass: Float = 0.5f,
    val motion: Motion = Motion.FULL,
    /** Plain cards in place of glass, for whoever reads better on them. */
    val solid: Boolean = false,
    /** Whether the big letters are plain rather than the theme's own. */
    val plain: Boolean = false,
) {
    /** How lively the skies are. */
    enum class Motion(val pace: Float) { FULL(1f), CALM(0.4f), STILL(0f) }

    val face: Face get() = if (plain) Worlds.plainFace else world.face
    val ink: Color get() = world.ink
    val muted: Color get() = world.ink.copy(alpha = 0.74f)
    val onAccent: Color get() = if (accent.luminance() > 0.42f) Color(0xFF17120C) else Color.White

    /** The same theme on a phone that is dark or not. A bright world shows its night side then, so that light text can be read. */
    fun at(night: Boolean): PhoneTheme =
        if (night && world.light) copy(world = Worlds.europaByNight, accent = if (accent == world.accent) Worlds.europaByNight.accent else accent) else this

    override fun toString(): String = listOfNotNull(
        "world=${world.id}",
        "accent=${accent.toArgb()}",
        shell?.let { "shell=${it.toArgb()}" },
        heart?.let { "heart=${it.toArgb()}" },
        "glass=$glass",
        if (motion != Motion.FULL) "motion=${motion.name}" else null,
        if (solid) "solid=1" else null,
        if (plain) "plain=1" else null,
    ).joinToString(";")

    companion object {
        /** What the phone wears, written by the launcher. */
        const val WORN = "cosmic_theme"

        /** The id of a theme somebody asks the launcher for. */
        const val ASKED = "cosmic_theme_asked"

        /** What somebody wants to change about the theme that is worn, written by [askLook]. */
        const val LOOK_ASKED = "cosmic_look_asked"

        /** The apps somebody wants in the dock, as component keys with [DOCK_SEPARATOR] between them. [DOCK_KEPT] says that it may stay as it is. */
        const val DOCK_ASKED = "cosmic_dock_asked"
        const val DOCK_SEPARATOR = ";"
        const val DOCK_KEPT = "kept"

        /** How many apps the dock of every theme holds. */
        const val DOCK_SIZE = 5

        /** Never fails: whatever is missing or damaged falls back to how the theme comes. */
        fun of(saved: String?): PhoneTheme {
            val parts = partsOf(saved)
            val world = Worlds.byId(parts["world"])
            fun colour(key: String) = parts[key]?.toIntOrNull()?.let { Color(it).copy(alpha = 1f) }
            val glass = parts["glass"]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0.5f
            return PhoneTheme(world, colour("accent") ?: world.accent, colour("shell"), colour("heart"), glass.coerceIn(0f, 1f), motionOf(parts["motion"]) ?: Motion.FULL, parts["solid"] == "1", parts["plain"] == "1")
        }

        private fun partsOf(saved: String?): Map<String, String> =
            saved.orEmpty().split(";").mapNotNull { it.split("=", limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()

        private fun motionOf(name: String?) = Motion.entries.firstOrNull { it.name == name }

        fun read(resolver: ContentResolver): PhoneTheme = of(Settings.Secure.getString(resolver, WORN))

        /**
         * Lets the whole phone go to [world]. Everything follows at once, and the launcher, which keeps the themes, is asked to
         * go there too. It answers when it next runs if it doesn't now.
         */
        fun ask(resolver: ContentResolver, world: World) {
            val now = read(resolver)
            if (now.world.id == world.id) return
            Settings.Secure.putString(resolver, WORN, PhoneTheme(world, motion = now.motion, solid = now.solid).toString())
            Settings.Secure.putString(resolver, ASKED, world.id)
        }

        /** Changes how the theme that is worn looks. What is null stays. */
        fun askLook(resolver: ContentResolver, tint: Tint? = null, glass: Float? = null, motion: Motion? = null, solid: Boolean? = null, plain: Boolean? = null) {
            val now = read(resolver)
            val dyed = if (tint == null) now else now.copy(accent = tint.accent, shell = tint.shell, heart = tint.heart)
            val next = dyed.copy(glass = glass ?: now.glass, motion = motion ?: now.motion, solid = solid ?: now.solid, plain = plain ?: now.plain)
            if (next == now) return
            // More may have been asked before the launcher came to answer.
            val asked = partsOf(Settings.Secure.getString(resolver, LOOK_ASKED)).filterKeys { it != "world" }.toMutableMap()
            asked["world"] = now.world.id
            tint?.let { asked["tint"] = it.key }
            glass?.let { asked["glass"] = it.toString() }
            motion?.let { asked["motion"] = it.name }
            solid?.let { asked["solid"] = if (it) "1" else "0" }
            plain?.let { asked["plain"] = if (it) "1" else "0" }
            Settings.Secure.putString(resolver, WORN, next.toString())
            Settings.Secure.putString(resolver, LOOK_ASKED, asked.entries.joinToString(";") { "${it.key}=${it.value}" })
        }

        /** What [saved] asks for, for the launcher. */
        fun lookAsked(saved: String?): LookAsked? = partsOf(saved).takeIf { it.isNotEmpty() }?.let {
            LookAsked(it["world"], it["tint"], it["glass"]?.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(0f, 1f), motionOf(it["motion"]), it["solid"]?.let { on -> on == "1" }, it["plain"]?.let { on -> on == "1" })
        }
    }
}

/** What somebody wants to change about how the theme called [world] looks. */
class LookAsked(val world: String?, val tint: String?, val glass: Float?, val motion: PhoneTheme.Motion?, val solid: Boolean?, val plain: Boolean?)
