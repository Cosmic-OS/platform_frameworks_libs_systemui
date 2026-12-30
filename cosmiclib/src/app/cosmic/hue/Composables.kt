package app.cosmic.hue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView

/** Draws a [colour] to pick as a small planet that fills its place. */
fun Modifier.planetOf(colour: Color): Modifier = drawWithCache {
    val ball = Ball()
    val argb = colour.toArgb()
    onDrawBehind { drawIntoCanvas { ball.draw(it.nativeCanvas, size.width / 2, size.height / 2, size.minDimension / 2, argb, density) } }
}

/** Lights whatever is drawn in a circle here as a small planet. */
fun Modifier.planetLight(): Modifier = drawWithCache {
    val ball = Ball()
    onDrawWithContent {
        drawContent()
        drawIntoCanvas { ball.light(it.nativeCanvas, size.width / 2, size.height / 2, size.minDimension / 2) }
    }
}

/** The colour picker of the phone, for Compose. [ColourDialog] shows it by itself. */
@Composable
fun PickColour(colour: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, opacity: Boolean = false, label: String? = null) {
    val pick by rememberUpdatedState(onPick)
    AndroidView(
        factory = { context -> ColourPicker(context).also { it.onPick = OnPick { next -> pick(next) } } },
        modifier = modifier,
        update = {
            it.opacity = opacity
            it.label = label
            if (it.colour != colour) it.colour = colour
        },
    )
}

/**
 * The planet and its moon for what only knows hues, from 0 to 360. [colourOf] is the colour each of them stands for, and [says]
 * what is read out.
 */
@Composable
fun PickHue(hue: Float, onHue: (Float) -> Unit, modifier: Modifier = Modifier, says: String? = null, colourOf: (Float) -> Int) {
    val pick by rememberUpdatedState(onHue)
    AndroidView(
        factory = { context ->
            OrbitView(context).also {
                it.colourOf = colourOf
                it.onMove = { pick(it.hue) }
            }
        },
        modifier = modifier,
        update = {
            it.show((hue % 360f + 360f) % 360f, 1f, 1f)
            it.stateDescription = says
        },
    )
}
