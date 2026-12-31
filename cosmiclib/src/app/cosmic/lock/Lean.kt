package app.cosmic.lock

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs

/**
 * How the phone leans against the way it was held a moment ago, each way from -1 to 1. It comes back to the middle by itself,
 * so that whoever reads lying down sees the picture straight.
 */
@Composable
fun rememberLean(isWanted: Boolean): State<Offset> {
    val context = LocalContext.current
    val lean = remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(isWanted) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gravity = if (isWanted) sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) else null
        val listener = object : SensorEventListener {
            private val turned = FloatArray(9)
            private val now = FloatArray(3)
            private var restX = Float.NaN
            private var restY = 0f

            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(turned, event.values)
                SensorManager.getOrientation(turned, now)
                val pitch = now[1]
                val roll = now[2]
                if (restX.isNaN() || abs(roll - restX) > FAR) {
                    restX = roll
                    restY = pitch
                }
                restX += (roll - restX) * BACK
                restY += (pitch - restY) * BACK
                val want = Offset(((roll - restX) / MOST).coerceIn(-1f, 1f), ((pitch - restY) / MOST).coerceIn(-1f, 1f))
                val next = lean.value + (want - lean.value) * 0.16f
                if ((next - lean.value).getDistanceSquared() > 1e-7f) lean.value = next
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        if (gravity != null) sensors?.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sensors?.unregisterListener(listener)
            lean.value = Offset.Zero
        }
    }
    return lean
}

/** The angle, in radians, at which the picture has moved as far as it can. */
private const val MOST = 0.38f

/** Beyond this it isn't a lean, but a phone that was turned round. */
private const val FAR = 1.4f
private const val BACK = 0.012f
