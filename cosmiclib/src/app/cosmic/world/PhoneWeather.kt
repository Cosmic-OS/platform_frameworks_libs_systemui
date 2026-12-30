package app.cosmic.world

import androidx.compose.runtime.Immutable

/**
 * The weather in a few words, for whoever has room for them. The launcher has the forecast and writes this whenever it
 * gets a new one: the words as they are shown, and never the place.
 */
@Immutable
data class PhoneWeather(val at: Long, val text: String) {
    /** An old forecast is worse than none. */
    fun isFresh(now: Long = System.currentTimeMillis()) = now - at in -MINUTE..STALE

    override fun toString() = "$at;$text"

    companion object {
        /** The secure setting that holds it. */
        const val SETTING = "cosmic_weather"

        private const val MINUTE = 60_000L
        private const val STALE = 6 * 60 * MINUTE

        /** Null if there is none, or if it can't be read. */
        fun of(saved: String?): PhoneWeather? {
            val (at, text) = saved?.split(";", limit = 2)?.takeIf { it.size == 2 } ?: return null
            return PhoneWeather(at.toLongOrNull() ?: return null, text.trim().take(40).ifEmpty { return null })
        }
    }
}
