package app.cosmic.core

import kotlin.math.min

/**
 * The part of a screen a world is drawn for. Phones give it all of theirs. A tablet is too wide, so there the
 * world stands in the middle and only its sky goes on to the sides. An unfolded phone shows two pages at once,
 * and its first one is the left half.
 */
data class Column(val left: Float, val width: Float) {
    companion object {
        /** The widest shape, as a share of the height: that of the screen everything is drawn for. */
        private const val WIDEST = 390f / 844f

        fun of(width: Float, height: Float, twoPages: Boolean = false): Column {
            val room = if (twoPages) width / 2 else width
            val wide = min(room, height * WIDEST)
            return Column((room - wide) / 2, wide)
        }
    }
}
