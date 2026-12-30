package app.cosmic.pages

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.TextureView
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** The astronaut with the comet Halley in their hands. Dragged, they turn; touched, they wave. */
class AstronautView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    /** The colour of the light behind them. */
    @Volatile var accent: Color = Color(0xFFFFCF8A)

    /** Whether they stand still. */
    @Volatile var still = false

    @Volatile private var turn = 0.22f
    @Volatile private var drift = 0f
    @Volatile private var held = false
    @Volatile private var pose = AstronautPoses.CATCH
    @Volatile private var until = 0L
    private var painter: Painter? = null

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (!held && abs(distanceX) < abs(distanceY)) return false
            held = true
            parent.requestDisallowInterceptTouchEvent(true)
            turn -= distanceX / width * 3.4f
            painter?.wake()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (held) drift = velocityX / width * 0.9f
            return held
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            performClick()
            return true
        }
    })

    init {
        isOpaque = false
        surfaceTextureListener = this
        isClickable = true
    }

    fun wave() = act(AstronautPoses.WAVE, 2600)
    fun cheer() = act(AstronautPoses.CHEER, 3600)

    private fun act(next: FloatArray, time: Long) {
        pose = next
        until = SystemClock.uptimeMillis() + time
        painter?.wake()
    }

    override fun performClick(): Boolean {
        super.performClick()
        wave()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) held = false
        return true
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        painter?.isSeen = isVisible
        painter?.wake()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        painter = Painter(surface, width, height).also(Thread::start)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        painter?.run {
            wide = width
            high = height
            wake()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        painter?.end()
        painter = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    /** Draws on a thread of its own, thirty times a second and more often only while somebody turns them. */
    private inner class Painter(private val surface: SurfaceTexture, @Volatile var wide: Int, @Volatile var high: Int) : Thread("Astronaut") {
        @Volatile var isSeen = true
        @Volatile private var isOver = false
        private val lock = Object()

        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var gl: EGLContext = EGL14.EGL_NO_CONTEXT
        private var window: EGLSurface = EGL14.EGL_NO_SURFACE

        private val bones = AstronautBones()
        private val now = AstronautPoses.CATCH.copyOf()
        private var grip = 1f

        fun wake() = synchronized(lock) { lock.notifyAll() }

        fun end() {
            isOver = true
            wake()
            join(400)
        }

        override fun run() {
            try {
                if (!open()) return
                val scene = Scene()
                var last = SystemClock.uptimeMillis()
                val began = last
                var drawn = false
                while (!isOver) {
                    val isResting = still || !ValueAnimator.areAnimatorsEnabled()
                    if (!isSeen || (isResting && drawn && !held && pose === AstronautPoses.CATCH)) {
                        synchronized(lock) { if (!isOver) lock.wait(500) }
                        last = SystemClock.uptimeMillis()
                        if (!isSeen) continue
                    }
                    val at = SystemClock.uptimeMillis()
                    val dt = min((at - last) / 1000f, 0.1f)
                    last = at
                    if (pose !== AstronautPoses.CATCH && at > until) pose = AstronautPoses.CATCH
                    turn += drift * dt
                    drift *= 1 - min(1f, dt * 3)
                    scene.draw(if (isResting) 0f else (at - began) / 1000f, dt)
                    drawn = true
                    if (!EGL14.eglSwapBuffers(display, window)) return
                    val spent = SystemClock.uptimeMillis() - at
                    if (!held && spent < 30) sleep(30 - spent)
                }
            } catch (e: Exception) {
                Log.w("Astronaut", "They can't be drawn", e)
            } finally {
                close()
            }
        }

        private fun open(): Boolean {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return false
            val config = config(4) ?: config(0) ?: return false
            gl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            return gl != EGL14.EGL_NO_CONTEXT && window != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, window, window, gl)
        }

        private fun config(samples: Int): EGLConfig? {
            val wanted = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE,
            )
            val found = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            return if (EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, count, 0) && count[0] > 0) found[0] else null
        }

        private fun close() {
            if (display == EGL14.EGL_NO_DISPLAY) return
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
            if (gl != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, gl)
            // The display is shared with the rest of the app and stays.
            EGL14.eglReleaseThread()
        }

        private inner class Scene {
            private val suit: ByteBuffer
            private val corners: Int
            private val sides: Int
            private val far: Float
            private val cloth = program(CLOTH_V, CLOTH_F)
            private val light = program(LIGHT_V, LIGHT_F)
            private val arrays = IntArray(1)
            private val view = FloatArray(16)
            private val lens = FloatArray(16)
            private val both = FloatArray(16)
            private val body = FloatArray(16)

            init {
                val bytes = resources.openRawResource(R.raw.cosmic_astronaut).use { it.readBytes() }
                suit = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { position(0) }
                corners = suit.getInt(0)
                sides = suit.getInt(4)
                far = suit.getFloat(8)
                glGenVertexArrays(1, arrays, 0)
                glBindVertexArray(arrays[0])
                val buffers = IntArray(2).also { glGenBuffers(2, it, 0) }
                glBindBuffer(GL_ARRAY_BUFFER, buffers[0])
                suit.position(HEAD)
                glBufferData(GL_ARRAY_BUFFER, corners * STRIDE, suit, GL_STATIC_DRAW)
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[1])
                suit.position(HEAD + corners * STRIDE)
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, sides * 2, suit, GL_STATIC_DRAW)
                fun part(at: Int, size: Int, type: Int, isShare: Boolean, from: Int) {
                    glEnableVertexAttribArray(at)
                    glVertexAttribPointer(at, size, type, isShare, STRIDE, from)
                }
                part(0, 3, GL_SHORT, true, 0)
                part(1, 2, GL_UNSIGNED_BYTE, true, 6)
                part(2, 4, GL_BYTE, false, 8)
                part(3, 4, GL_UNSIGNED_BYTE, true, 12)
                glEnableVertexAttribArray(4)
                glVertexAttribIPointer(4, 4, GL_UNSIGNED_BYTE, STRIDE, 16)
                part(5, 4, GL_UNSIGNED_BYTE, true, 20)
                glBindVertexArray(0)
                glEnable(GL_DEPTH_TEST)
            }

            fun draw(t: Float, dt: Float) {
                val to = pose
                val k = if (dt == 0f) 1f else min(1f, dt * 5)
                for (i in now.indices) now[i] += (to[i] - now[i]) * k
                val p = now.copyOf()
                val breath = sin(t * 0.9f) * 0.05f
                p[1] += breath
                p[7] += breath * 0.8f
                p[13] += sin(t * 0.7f) * 0.03f
                p[19] += sin(t * 0.8f + 1) * 0.03f
                p[27] += sin(t * 0.4f) * 0.06f
                if (to === AstronautPoses.WAVE) p[3] += sin(t * 6) * 0.28f
                bones.apply(p)
                grip += ((if (to === AstronautPoses.CATCH) 1f else 0f) - grip) * min(1f, dt * 6)
                if (grip > 0.02f) {
                    val held = AstronautPoses.HOLD.copyOf()
                    held[10] *= grip
                    held[17] *= grip
                    bones.hold(held, 0.1f)
                }
                bones.settle()

                glViewport(0, 0, wide, high)
                glClearColor(0f, 0f, 0f, 0f)
                glDepthMask(true)
                glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
                Matrix.perspectiveM(lens, 0, 26f, wide / high.toFloat().coerceAtLeast(1f), 0.1f, 50f)
                Matrix.setLookAtM(view, 0, 0f, LOW + 0.15f, DISTANCE, 0f, LOW, 0f, 0f, 1f, 0f)
                Matrix.multiplyMM(both, 0, lens, 0, view, 0)
                Matrix.setIdentityM(body, 0)
                Matrix.translateM(body, 0, 0f, sin(t * 0.8f) * 0.035f, 0f)
                Matrix.rotateM(body, 0, turn * 180 / PI.toFloat(), 0f, 1f, 0f)

                val back = accent
                glUseProgram(cloth)
                glUniformMatrix4fv(at(cloth, "uBones"), AstronautBones.COUNT, false, bones.matrices, 0)
                glUniformMatrix4fv(at(cloth, "uBody"), 1, false, body, 0)
                glUniformMatrix4fv(at(cloth, "uView"), 1, false, both, 0)
                glUniform1f(at(cloth, "uFar"), far)
                glUniform3f(at(cloth, "uEye"), 0f, LOW + 0.15f, DISTANCE)
                glUniform3f(at(cloth, "uBack"), back.red, back.green, back.blue)
                glDisable(GL_BLEND)
                glBindVertexArray(arrays[0])
                glDrawElements(GL_TRIANGLES, sides, GL_UNSIGNED_SHORT, 0)

                // The comet flies free while the hands are busy.
                val palm = bones.ofChest(AstronautPoses.HOLD)
                val ball = FloatArray(4)
                Matrix.multiplyMV(ball, 0, body, 0, floatArrayOf(palm[0], palm[1], palm[2], 1f), 0)
                val free = 1 - grip
                ball[0] += free * (0.62f + 0.1f * sin(t))
                ball[1] += free * (0.5f + 0.06f * sin(t * 1.3f))
                glUseProgram(light)
                glUniformMatrix4fv(at(light, "uView"), 1, false, both, 0)
                glUniform3f(at(light, "uBall"), ball[0], ball[1], ball[2])
                glUniform1f(at(light, "uTime"), t)
                glEnable(GL_BLEND)
                quad(0, GL_ONE_MINUS_SRC_ALPHA)
                glDepthMask(false)
                quad(1, GL_ONE)
                quad(2, GL_ONE)
                glBindVertexArray(0)
                val wrong = glGetError()
                check(wrong == GL_NO_ERROR) { "GL error $wrong" }
            }

            private fun quad(kind: Int, over: Int) {
                glBlendFunc(GL_ONE, over)
                glUniform1i(at(light, "uKind"), kind)
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            }

            private val places = HashMap<String, Int>()
            private fun at(program: Int, name: String) = places.getOrPut("$program$name") { glGetUniformLocation(program, name) }

            private fun program(vertex: String, fragment: String): Int {
                val program = glCreateProgram()
                for ((kind, code) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
                    val shader = glCreateShader(kind)
                    glShaderSource(shader, code)
                    glCompileShader(shader)
                    glAttachShader(program, shader)
                }
                glLinkProgram(program)
                val linked = IntArray(1)
                glGetProgramiv(program, GL_LINK_STATUS, linked, 0)
                check(linked[0] != 0) { glGetProgramInfoLog(program) }
                return program
            }
        }
    }

    private companion object {
        /** How the suit was baked: a head, then the corners, then the triangles. */
        const val HEAD = 16
        const val STRIDE = 24
        const val DISTANCE = 5.4f
        const val LOW = -0.12f

        const val CLOTH_V = """#version 300 es
layout(location = 0) in vec3 aPlace;
layout(location = 1) in vec2 aMatter;
layout(location = 2) in vec4 aNormal;
layout(location = 3) in vec4 aTint;
layout(location = 4) in uvec4 aBones;
layout(location = 5) in vec4 aWeights;
uniform mat4 uBones[15];
uniform mat4 uBody;
uniform mat4 uView;
uniform float uFar;
out vec3 vPlace;
out vec3 vNormal;
out vec4 vTint;
out vec2 vMatter;
flat out float vKind;
void main() {
    mat4 m = uBones[aBones.x] * aWeights.x + uBones[aBones.y] * aWeights.y + uBones[aBones.z] * aWeights.z + uBones[aBones.w] * aWeights.w;
    vec4 place = uBody * (m * vec4(aPlace * uFar, 1.));
    vPlace = place.xyz;
    vNormal = mat3(uBody) * (mat3(m) * (aNormal.xyz / 127.));
    vTint = aTint;
    vMatter = aMatter;
    vKind = aNormal.w;
    gl_Position = uView * place;
}"""

        const val CLOTH_F = """#version 300 es
precision highp float;
in vec3 vPlace;
in vec3 vNormal;
in vec4 vTint;
in vec2 vMatter;
flat in float vKind;
uniform vec3 uEye;
uniform vec3 uBack;
out vec4 colour;

float panel(vec3 d, vec3 to, float wide, float soft) { return smoothstep(wide - soft, wide + soft, dot(d, normalize(to))); }

// The studio the design lights them in: grey walls, a big light above and one on either side.
vec3 room(vec3 d, float rough) {
    float soft = .06 + rough * .6;
    float l = .26 + panel(d, vec3(0., 9.5, .1), .9, soft) * 5.5 + panel(d, vec3(-9., 1., 5.), .93, soft) * 4. + panel(d, vec3(9., 0., 6.), .94, soft) * 2.4 + panel(d, vec3(0., -9., 4.), .93, soft) * .7;
    return vec3(.94, .97, 1.08) * l;
}

vec3 shine(vec3 n, vec3 v, vec3 l, vec3 f0, float rough) {
    vec3 h = normalize(l + v);
    float a = rough * rough, a2 = a * a, nh = max(dot(n, h), 0.), nl = max(dot(n, l), 0.), nv = max(dot(n, v), .05);
    float d = a2 / (3.14159 * pow(nh * nh * (a2 - 1.) + 1., 2.));
    float g = .5 / mix(2. * nl * nv, nl + nv, a);
    return (f0 + (1. - f0) * pow(1. - max(dot(v, h), 0.), 5.)) * d * g * nl;
}

void main() {
    vec3 n = normalize(vNormal), v = normalize(uEye - vPlace);
    bool isVisor = vKind > 1.5, isCloth = vKind < .5;
    vec3 base = pow(vTint.rgb, vec3(2.2)) * (isCloth ? mix(.22, 1., vTint.a) : 1.);
    float metal = vMatter.x, glow = isCloth ? 0. : vMatter.y * 4.;
    float rough = isVisor ? .09 : isCloth ? mix(1., .82, vTint.a) : .34;
    vec3 f0 = mix(vec3(.04), base, metal), dull = base * (1. - metal);
    vec3 sun = normalize(vec3(-3., 4., 4.)), back = normalize(vec3(4., 1.5, -3.));
    vec3 sunlight = vec3(1., .82, .65) * 1.35, backlight = pow(uBack, vec3(2.2)) * 2.6;
    vec3 c = dull / 3.14159 * (sunlight * max(dot(n, sun), 0.) + backlight * max(dot(n, back), 0.));
    c += shine(n, v, sun, f0, rough) * sunlight + shine(n, v, back, f0, rough) * backlight;
    c += dull * (mix(vec3(.01, .005, .03), vec3(.26, .33, 1.), n.y * .5 + .5) * .35 / 3.14159 + room(n, 1.) * .3 * .8);
    float edge = pow(1. - max(dot(n, v), 0.), 5.);
    c += (f0 + (1. - rough) * (1. - f0) * edge) * room(reflect(-v, n), rough) * (isVisor ? 2.6 : .3);
    c += base * glow;
    c = c * (1. + c * .12) / (1. + c * .5);
    colour = vec4(pow(c * 1.35, vec3(1. / 2.2)), 1.);
}"""

        const val LIGHT_V = """#version 300 es
uniform mat4 uView;
uniform vec3 uBall;
uniform int uKind;
out vec2 v;
void main() {
    v = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2. - 1.;
    vec2 p = uKind == 0 ? v * .1 : uKind == 1 ? v * .55 : vec2(v.x * .75 + .75, v.y * .25);
    if (uKind == 2) p = mat2(cos(.62), sin(.62), -sin(.62), cos(.62)) * p;
    gl_Position = uView * vec4(uBall + vec3(p, 0.), 1.);
}"""

        /** Halley: a nucleus of gold, its glow and its tail. */
        const val LIGHT_F = """#version 300 es
precision highp float;
in vec2 v;
uniform float uTime;
uniform int uKind;
out vec4 colour;
void main() {
    float d = length(v);
    if (uKind == 0) {
        if (d > 1.) discard;
        vec3 n = vec3(v, sqrt(1. - d * d));
        float l = max(dot(n, normalize(vec3(-3., 4., 4.))), 0.), s = pow(max(dot(n, normalize(vec3(-.35, .5, .8))), 0.), 40.);
        vec3 c = vec3(1., .55, .13) * (.35 + l * .8) + vec3(1., .85, .6) * s * .7 + vec3(1., .33, .03) * .25;
        float a = 1. - smoothstep(.96, 1., d);
        colour = vec4(pow(min(c, 1.), vec3(1. / 2.2)) * a, a);
        return;
    }
    vec3 c;
    if (uKind == 1) {
        c = (vec3(1., .72, .3) * exp(-d * 6.) * .9 + vec3(.95, .35, .5) * exp(-d * 3.2) * .16) * max(1. - d, 0.);
    } else {
        float x = v.x * .5 + .5, w = .06 + x * .5, a = 0.;
        for (int i = 0; i < 3; i++) {
            float f = float(i) - 1.;
            a += exp(-pow((v.y - f * x * .42 - .05 * sin(x * 7. - uTime * 2. + f)) / (w * .32), 2.)) * (i == 1 ? 1. : .55);
        }
        c = mix(vec3(1., .72, .3), mix(vec3(.9, .25, .55), vec3(.35, .3, 1.), x), smoothstep(0., .55, x)) * a * pow(1. - x, 1.4) * smoothstep(0., .06, x) * .9 * smoothstep(1., .8, abs(v.y));
    }
    colour = vec4(c, 0.);
}"""
    }
}
