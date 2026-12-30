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
) {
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
    ).joinToString(";")

    companion object {
        /** What the phone wears, written by the launcher. */
        const val WORN = "cosmic_theme"

        /** The id of a theme somebody asks the launcher for. */
        const val ASKED = "cosmic_theme_asked"

        /** The apps somebody wants in the dock, as component keys with [DOCK_SEPARATOR] between them. [DOCK_KEPT] says that it may stay as it is. */
        const val DOCK_ASKED = "cosmic_dock_asked"
        const val DOCK_SEPARATOR = ";"
        const val DOCK_KEPT = "kept"

        /** How many apps the dock of every theme holds. */
        const val DOCK_SIZE = 5

        /** Never fails: whatever is missing or damaged falls back to how the theme comes. */
        fun of(saved: String?): PhoneTheme {
            val parts = saved.orEmpty().split(";").mapNotNull { it.split("=", limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()
            val world = Worlds.byId(parts["world"])
            fun colour(key: String) = parts[key]?.toIntOrNull()?.let { Color(it).copy(alpha = 1f) }
            val glass = parts["glass"]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0.5f
            return PhoneTheme(world, colour("accent") ?: world.accent, colour("shell"), colour("heart"), glass.coerceIn(0f, 1f))
        }

        fun read(resolver: ContentResolver): PhoneTheme = of(Settings.Secure.getString(resolver, WORN))
    }
}
