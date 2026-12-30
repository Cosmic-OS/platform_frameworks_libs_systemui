package app.cosmic.world

import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.runtime.Immutable

/** Which of our own touches somebody wants. Galaxy writes them, and SystemUI follows them. */
@Immutable
data class PhoneChoices(
    /** Whether what is going on shows in a drop round the camera. */
    val drops: Boolean = true,
    /** Whether the drawer has a planet beside the time. */
    val planet: Boolean = true,
    val opens: Opens = Opens.SIDES,
    /** Whether the power menu goes round a black hole. */
    val powerSky: Boolean = true,
    /** Whether an eclipse shows when the phone begins to charge. */
    val chargingSky: Boolean = true,
) {
    /** What a swipe down opens: Alerts on the one side and Controls on the other, or one of them wherever it starts. */
    enum class Opens { SIDES, ALERTS, CONTROLS }

    /** Only what differs from how the phone comes. */
    override fun toString(): String = listOfNotNull(
        "drops=0".takeIf { !drops },
        "planet=0".takeIf { !planet },
        "opens=${opens.name}".takeIf { opens != Opens.SIDES },
        "power=0".takeIf { !powerSky },
        "charging=0".takeIf { !chargingSky },
    ).joinToString(";")

    companion object {
        /** The secure setting that holds them. */
        const val SETTING = "cosmic_choices"

        /** Never fails: whatever is missing or damaged is how the phone comes. */
        fun of(saved: String?): PhoneChoices {
            val parts = saved.orEmpty().split(";").map { it.split("=", limit = 2) }.filter { it.size == 2 }.associate { it[0] to it[1] }
            return PhoneChoices(
                drops = parts["drops"] != "0",
                planet = parts["planet"] != "0",
                opens = Opens.entries.firstOrNull { it.name == parts["opens"] } ?: Opens.SIDES,
                powerSky = parts["power"] != "0",
                chargingSky = parts["charging"] != "0",
            )
        }

        fun read(resolver: ContentResolver): PhoneChoices = of(Settings.Secure.getString(resolver, SETTING))

        fun change(resolver: ContentResolver, how: (PhoneChoices) -> PhoneChoices) {
            Settings.Secure.putString(resolver, SETTING, how(read(resolver)).toString())
        }
    }
}
