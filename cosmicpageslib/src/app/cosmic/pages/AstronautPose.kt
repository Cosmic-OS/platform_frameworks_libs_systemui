package app.cosmic.pages

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The bones of the astronaut and how poses move them. y is up, and they look along z. P is their left side, N the right one. */
internal class AstronautBones {
    private val quats = Array(COUNT) { floatArrayOf(0f, 0f, 0f, 1f) }

    /** Where each bone is, as rotation matrices by column and places. */
    private val worldQuats = Array(COUNT) { FloatArray(4) }
    private val worldPlaces = Array(COUNT) { FloatArray(3) }

    /** What moves the corners of the suit, one 4x4 matrix by columns after the other. */
    val matrices = FloatArray(COUNT * 16)

    /** Points every limb where [p] says: see [AstronautPoses]. */
    fun apply(p: FloatArray) {
        for (limb in LIMBS) {
            val up = quats[limb.up]
            between(limb.bindUp, unit(p[limb.from], p[limb.from + 1], p[limb.from + 2]), up)
            val along = rotate(up, limb.bindLow)
            val low = multiply(between(along, unit(p[limb.from + 3], p[limb.from + 4], p[limb.from + 5])), up)
            var q = multiply(inverse(up), low)
            if (limb.twist >= 0) {
                val half = p[limb.twist] / 4
                val twist = floatArrayOf(limb.bindLow[0] * sin(half), limb.bindLow[1] * sin(half), limb.bindLow[2] * sin(half), cos(half))
                q = multiply(q, twist)
                twist.copyInto(quats[limb.end])
            }
            q.copyInto(quats[limb.low])
        }
        euler(p[26], p[27], p[28], quats[HEAD])
        euler(p[29], p[30], p[31], quats[CHEST])
    }

    /** Closes the hands round a ball: its place, then for each hand the way the palm looks, the way the fingers point and how much of it. */
    fun hold(grip: FloatArray, radius: Float) {
        for (arm in ARMS) {
            val o = arm.grip
            val weight = grip[o + 6]
            if (weight < 0.001f) continue
            val palm = unit(grip[o], grip[o + 1], grip[o + 2])
            val pointing = floatArrayOf(grip[o + 3], grip[o + 4], grip[o + 5])
            val fingers = unit(add(pointing, palm, -dot(pointing, palm)))
            val chest = JOINTS[CHEST]
            var to = floatArrayOf(grip[0] - chest[0] - arm.shoulder[0], grip[1] - chest[1] - arm.shoulder[1], grip[2] - chest[2] - arm.shoulder[2])
            to = add(add(to, palm, -(radius + grip[3] + 0.034f)), fingers, -0.12f)
            val far = min(length(to), (arm.upper + arm.fore) * 0.996f)
            to = unit(to)
            val a = (arm.upper * arm.upper - arm.fore * arm.fore + far * far) / (2 * far)
            val h = sqrt(maxOf(arm.upper * arm.upper - a * a, 0f))
            val out = unit(add(arm.pole, to, -dot(arm.pole, to)))
            val elbow = add(scale(to, a), out, h)
            val rest = unit(add(scale(to, far), elbow, -1f))
            val up = between(arm.bindUp, unit(elbow))
            var fore = multiply(between(rotate(up, arm.axis), rest), up)
            val hand = fromAxes(arm.glove, fingers, palm, cross(fingers, palm))
            // The sleeve takes a part of the turn of the wrist, so that it doesn't wring.
            var turn = multiply(inverse(fore), hand)
            if (turn[3] < 0) turn = floatArrayOf(-turn[0], -turn[1], -turn[2], -turn[3])
            val k = turn[0] * arm.axis[0] + turn[1] * arm.axis[1] + turn[2] * arm.axis[2]
            val twist = normal(floatArrayOf(arm.axis[0] * k, arm.axis[1] * k, arm.axis[2] * k, turn[3]))
            fore = multiply(fore, slerp(floatArrayOf(0f, 0f, 0f, 1f), twist, 0.55f))
            slerp(quats[arm.up], up, weight).copyInto(quats[arm.up])
            slerp(quats[arm.low], multiply(inverse(up), fore), weight).copyInto(quats[arm.low])
            slerp(quats[arm.end], multiply(inverse(fore), hand), weight).copyInto(quats[arm.end])
        }
    }

    /** Puts the bones together. */
    fun settle() {
        for (i in 0 until COUNT) {
            val parent = PARENTS[i]
            val joint = JOINTS[i]
            if (parent < 0) {
                quats[i].copyInto(worldQuats[i])
                joint.copyInto(worldPlaces[i])
            } else {
                val from = JOINTS[parent]
                val moved = rotate(worldQuats[parent], floatArrayOf(joint[0] - from[0], joint[1] - from[1], joint[2] - from[2]))
                for (k in 0..2) worldPlaces[i][k] = worldPlaces[parent][k] + moved[k]
                multiply(worldQuats[parent], quats[i]).copyInto(worldQuats[i])
            }
            matrix(worldQuats[i], worldPlaces[i], joint, i * 16)
        }
    }

    /** Where a point of the chest, given as in the suit at rest, is now. */
    fun ofChest(point: FloatArray): FloatArray {
        val c = JOINTS[CHEST]
        val moved = rotate(worldQuats[CHEST], floatArrayOf(point[0] - c[0], point[1] - c[1], point[2] - c[2]))
        return add(moved, worldPlaces[CHEST], 1f)
    }

    private fun matrix(q: FloatArray, place: FloatArray, joint: FloatArray, at: Int) {
        val (x, y, z, w) = q
        val m = matrices
        m[at] = 1 - 2 * (y * y + z * z); m[at + 1] = 2 * (x * y + z * w); m[at + 2] = 2 * (x * z - y * w); m[at + 3] = 0f
        m[at + 4] = 2 * (x * y - z * w); m[at + 5] = 1 - 2 * (x * x + z * z); m[at + 6] = 2 * (y * z + x * w); m[at + 7] = 0f
        m[at + 8] = 2 * (x * z + y * w); m[at + 9] = 2 * (y * z - x * w); m[at + 10] = 1 - 2 * (x * x + y * y); m[at + 11] = 0f
        val back = rotate(q, joint)
        for (k in 0..2) m[at + 12 + k] = place[k] - back[k]
        m[at + 15] = 1f
    }

    private class Limb(val up: Int, val low: Int, val end: Int, val from: Int, val twist: Int) {
        val bindUp = unit(add(JOINTS[low], JOINTS[up], -1f))
        val bindLow = unit(add(JOINTS[end], JOINTS[low], -1f))
    }

    private class Arm(val up: Int, val low: Int, val end: Int, val grip: Int, side: Float) {
        val shoulder = add(JOINTS[up], JOINTS[CHEST], -1f)
        val upper = length(add(JOINTS[low], JOINTS[up], -1f))
        val fore = length(add(JOINTS[end], JOINTS[low], -1f))
        val bindUp = unit(add(JOINTS[low], JOINTS[up], -1f))
        val axis = unit(add(JOINTS[end], JOINTS[low], -1f))

        /** The glove's own axes at rest. */
        val glove = unit(floatArrayOf(axis[1] * side, -axis[0] * side, 0f)).let { arrayOf(axis, it, cross(axis, it)) }
        val pole = floatArrayOf(0.75f * side, -0.62f, -0.22f)
    }

    companion object {
        /** In the order the suit was baked in. */
        const val COUNT = 15
        private const val CHEST = 1
        private const val HEAD = 2
        private val PARENTS = intArrayOf(-1, 0, 1, 1, 3, 4, 0, 6, 7, 1, 9, 10, 0, 12, 13)
        private val JOINTS = arrayOf(
            floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0.16f, 0f), floatArrayOf(0f, 0.6f, 0f),
            floatArrayOf(0.265f, 0.475f, 0f), floatArrayOf(0.475f, 0.265f, 0.005f), floatArrayOf(0.668f, 0.062f, 0.03f),
            floatArrayOf(0.118f, -0.14f, 0f), floatArrayOf(0.142f, -0.545f, 0.015f), floatArrayOf(0.152f, -0.93f, 0f),
            floatArrayOf(-0.265f, 0.475f, 0f), floatArrayOf(-0.475f, 0.265f, 0.005f), floatArrayOf(-0.668f, 0.062f, 0.03f),
            floatArrayOf(-0.118f, -0.14f, 0f), floatArrayOf(-0.142f, -0.545f, 0.015f), floatArrayOf(-0.152f, -0.93f, 0f),
        )
        private val LIMBS = arrayOf(Limb(3, 4, 5, 0, 24), Limb(9, 10, 11, 6, 25), Limb(6, 7, 8, 12, -1), Limb(12, 13, 14, 18, -1))
        private val ARMS = arrayOf(Arm(3, 4, 5, 4, 1f), Arm(9, 10, 11, 11, -1f))

        // ---- Vectors and quaternions

        private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        private fun length(a: FloatArray) = sqrt(dot(a, a))
        private fun scale(a: FloatArray, k: Float) = floatArrayOf(a[0] * k, a[1] * k, a[2] * k)
        private fun add(a: FloatArray, b: FloatArray, k: Float) = floatArrayOf(a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k)
        private fun unit(a: FloatArray) = scale(a, 1 / length(a).coerceAtLeast(1e-6f))
        private fun unit(x: Float, y: Float, z: Float) = unit(floatArrayOf(x, y, z))
        private fun cross(a: FloatArray, b: FloatArray) =
            floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

        private fun multiply(a: FloatArray, b: FloatArray) = floatArrayOf(
            a[0] * b[3] + a[3] * b[0] + a[1] * b[2] - a[2] * b[1],
            a[1] * b[3] + a[3] * b[1] + a[2] * b[0] - a[0] * b[2],
            a[2] * b[3] + a[3] * b[2] + a[0] * b[1] - a[1] * b[0],
            a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2],
        )

        private fun inverse(q: FloatArray) = floatArrayOf(-q[0], -q[1], -q[2], q[3])

        private fun normal(q: FloatArray): FloatArray {
            val k = 1 / sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]).coerceAtLeast(1e-6f)
            return floatArrayOf(q[0] * k, q[1] * k, q[2] * k, q[3] * k)
        }

        private fun rotate(q: FloatArray, v: FloatArray): FloatArray {
            val t = scale(cross(q, v), 2f)
            return add(add(v, t, q[3]), cross(q, t), 1f)
        }

        /** The shortest turn from [a] to [b]. */
        private fun between(a: FloatArray, b: FloatArray, into: FloatArray = FloatArray(4)): FloatArray {
            val r = dot(a, b) + 1
            val q = if (r < 1e-6f) {
                if (abs(a[0]) > abs(a[2])) floatArrayOf(-a[1], a[0], 0f, 0f) else floatArrayOf(0f, -a[2], a[1], 0f)
            } else {
                val c = cross(a, b)
                floatArrayOf(c[0], c[1], c[2], r)
            }
            return normal(q).copyInto(into)
        }

        private fun slerp(a: FloatArray, b: FloatArray, t: Float): FloatArray {
            if (t <= 0f) return a.copyOf()
            if (t >= 1f) return b.copyOf()
            var d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]
            val sign = if (d < 0) -1f else 1f
            d *= sign
            // Close together, a straight line is as good.
            val (ka, kb) = if (d > 0.9995f) 1 - t to t * sign else {
                val angle = kotlin.math.acos(d)
                sin((1 - t) * angle) / sin(angle) to sin(t * angle) / sin(angle) * sign
            }
            return normal(FloatArray(4) { a[it] * ka + b[it] * kb })
        }

        private fun euler(x: Float, y: Float, z: Float, into: FloatArray) {
            val qx = floatArrayOf(sin(x / 2), 0f, 0f, cos(x / 2))
            val qy = floatArrayOf(0f, sin(y / 2), 0f, cos(y / 2))
            val qz = floatArrayOf(0f, 0f, sin(z / 2), cos(z / 2))
            multiply(multiply(qx, qy), qz).copyInto(into)
        }

        /** The turn that takes the axes [from] to [x], [y] and [z]. */
        private fun fromAxes(from: Array<FloatArray>, x: FloatArray, y: FloatArray, z: FloatArray): FloatArray {
            fun m(row: Int, column: Int) = x[row] * from[0][column] + y[row] * from[1][column] + z[row] * from[2][column]
            val trace = m(0, 0) + m(1, 1) + m(2, 2)
            return normal(
                when {
                    trace > 0 -> {
                        val s = 0.5f / sqrt(trace + 1)
                        floatArrayOf((m(2, 1) - m(1, 2)) * s, (m(0, 2) - m(2, 0)) * s, (m(1, 0) - m(0, 1)) * s, 0.25f / s)
                    }
                    m(0, 0) > m(1, 1) && m(0, 0) > m(2, 2) -> {
                        val s = 2 * sqrt(1 + m(0, 0) - m(1, 1) - m(2, 2))
                        floatArrayOf(0.25f * s, (m(0, 1) + m(1, 0)) / s, (m(0, 2) + m(2, 0)) / s, (m(2, 1) - m(1, 2)) / s)
                    }
                    m(1, 1) > m(2, 2) -> {
                        val s = 2 * sqrt(1 + m(1, 1) - m(0, 0) - m(2, 2))
                        floatArrayOf((m(0, 1) + m(1, 0)) / s, 0.25f * s, (m(1, 2) + m(2, 1)) / s, (m(0, 2) - m(2, 0)) / s)
                    }
                    else -> {
                        val s = 2 * sqrt(1 + m(2, 2) - m(0, 0) - m(1, 1))
                        floatArrayOf((m(0, 2) + m(2, 0)) / s, (m(1, 2) + m(2, 1)) / s, 0.25f * s, (m(1, 0) - m(0, 1)) / s)
                    }
                },
            )
        }
    }
}

/**
 * Where the limbs point: upper and lower arm on both sides, thigh and shin on both sides, then the turn of the wrists, of the
 * head and of the chest. Any two poses blend.
 */
internal object AstronautPoses {
    val FLOAT = floatArrayOf(
        0.78f, -0.5f, 0.36f, 0.5f, -0.35f, 0.8f, -0.72f, -0.55f, 0.42f, -0.3f, 0.1f, 0.95f, 0.2f, -0.93f, 0.3f, 0.12f, -0.82f, -0.55f,
        -0.16f, -0.98f, 0.08f, -0.12f, -0.86f, -0.5f, 0f, 0f, 0.05f, 0.1f, 0.04f, 0f, 0f, 0f,
    )
    val CATCH = floatArrayOf(
        0.42f, -0.12f, 0.9f, -0.28f, 0.24f, 0.93f, -0.42f, -0.12f, 0.9f, 0.28f, 0.24f, 0.93f, 0.22f, -0.8f, 0.55f, 0.12f, -0.8f, -0.6f,
        -0.2f, -0.95f, 0.2f, -0.12f, -0.8f, -0.6f, 0.5f, -0.5f, 0.14f, 0f, 0f, 0.08f, 0f, 0f,
    )
    val WAVE = floatArrayOf(
        0.86f, 0.12f, 0.4f, 0.34f, 0.92f, 0.2f, -0.66f, -0.66f, 0.36f, -0.2f, 0.05f, 0.98f, 0.2f, -0.95f, 0.22f, 0.1f, -0.9f, -0.42f,
        -0.17f, -0.97f, 0.1f, -0.12f, -0.9f, -0.42f, 1.5f, 0f, 0.04f, 0.06f, -0.1f, 0f, 0f, -0.05f,
    )
    val CHEER = floatArrayOf(
        0.55f, 0.78f, 0.2f, 0.24f, 0.96f, 0.1f, -0.6f, -0.7f, 0.36f, -0.3f, -0.5f, 0.8f, 0.2f, -0.97f, 0.06f, 0.05f, -0.99f, -0.08f,
        -0.2f, -0.97f, 0.02f, -0.05f, -0.99f, -0.05f, 1.5f, 0f, -0.24f, 0.05f, 0f, -0.06f, 0f, 0f,
    )

    /** Both hands round a ball before the chest. */
    val HOLD = floatArrayOf(0f, 0.31f, 0.47f, 0f, -0.93f, 0.36f, 0f, -0.1f, 0.3f, 0.95f, 1f, 0.93f, 0.36f, 0f, 0.1f, 0.3f, 0.95f, 1f)
}
