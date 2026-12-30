package app.cosmic.sky

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** Draws with fewer pixels and scales the result up. */
fun Modifier.coarse(detail: Float) = if (detail >= 1f) {
    this
} else {
    layout { measurable, constraints ->
        val placed = measurable.measure(
            Constraints.fixed((constraints.maxWidth * detail).roundToInt(), (constraints.maxHeight * detail).roundToInt()),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.placeWithLayer(0, 0) {
                scaleX = constraints.maxWidth / placed.width.toFloat()
                scaleY = constraints.maxHeight / placed.height.toFloat()
                transformOrigin = TransformOrigin(0f, 0f)
                compositingStrategy = CompositingStrategy.Offscreen
            }
        }
    }
}
