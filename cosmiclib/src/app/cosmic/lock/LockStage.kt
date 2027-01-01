package app.cosmic.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.net.Uri
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.cosmic.core.Globe
import app.cosmic.lock.LockLook.Dust
import app.cosmic.lock.LockLook.Fill
import app.cosmic.lock.LockLook.Style
import app.cosmic.sky.smooth
import app.cosmic.world.Hero
import app.cosmic.world.PhoneTheme
import app.cosmic.world.drawAwayGas
import app.cosmic.world.drawAwayWorld
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pictures of a scene. [far] is what glass is filled with: the picture as it looks through thick glass. */
@Immutable
class ScenePictures(val back: ImageBitmap, val front: ImageBitmap?, val far: Bitmap, val night: ImageBitmap? = null)

/** Reads the pictures of a scene, and gives them back when nobody looks any more. */
object SceneReader {
    private const val TAG = "SceneReader"

    /** What somebody chose as their own picture and what stands out in it. Whoever keeps them answers here. */
    private fun own(user: Int?, name: String): Uri = Uri.parse("content://${if (user == null) "" else "$user@"}com.cosmic.galaxy.scenes/$name")

    /** Reads the scene [id], or only a [small] picture of it to choose by. [user] is whose own picture it is, if not one's own. */
    suspend fun read(context: Context, id: String, small: Boolean = false, user: Int? = null): ScenePictures? = withContext(Dispatchers.IO) {
        val scene = LockScenes.byId(id)
        try {
            val back = decode(if (scene != null) ImageDecoder.createSource(scene.back) else ImageDecoder.createSource(context.contentResolver, own(user, "back")), small, scene?.turn ?: 0f)
            val front = runCatching {
                if (scene != null) scene.front.takeIf { it.exists() }?.let { decode(ImageDecoder.createSource(it), small) } else decode(ImageDecoder.createSource(context.contentResolver, own(user, "front")), small)
            }.getOrNull()
            val night = runCatching { scene?.night?.let { decode(ImageDecoder.createSource(it), small) } }.getOrNull()
            val soft = back.copy(Bitmap.Config.ARGB_8888, false)
            // Small enough that scaling it up again is the blur.
            var far = Bitmap.createScaledBitmap(soft, soft.width / 4, soft.height / 4, true)
            far = Bitmap.createScaledBitmap(far, max(1, far.width / 6), max(1, far.height / 6), true)
            ScenePictures(back.asImageBitmap(), front?.asImageBitmap(), far, night?.asImageBitmap())
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the scene $id", e)
            null
        }
    }

    private fun decode(source: ImageDecoder.Source, small: Boolean, turn: Float = 0f): Bitmap {
        val read = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // A photo can be larger than any screen.
            val much = if (small) info.size.height / 640f else max(info.size.width / 1600f, info.size.height / 3200f)
            if (much > 1) decoder.setTargetSize((info.size.width / much).roundToInt(), (info.size.height / much).roundToInt())
            if (turn != 0f) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        if (turn == 0f) return read
        val turned = Bitmap.createBitmap(read.width, read.height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(turned).drawBitmap(read, 0f, 0f, android.graphics.Paint().apply { colorFilter = ColorMatrixColorFilter(turned(turn)) })
        read.recycle()
        val kept = turned.copy(Bitmap.Config.HARDWARE, false) ?: return turned
        turned.recycle()
        return kept
    }

    /** Turns every colour by [degrees] and keeps how bright it is. */
    private fun turned(degrees: Float): ColorMatrix {
        val c = cos(degrees * PI / 180).toFloat()
        val s = sin(degrees * PI / 180).toFloat()
        return ColorMatrix(
            floatArrayOf(
                0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f, 0f, 0f,
                0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0f, 0f,
                0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }
}

/** The time, told again whenever it changes, and whenever [tick] does: a phone that sleeps isn't told by the system. */
@Composable
fun rememberMoment(clock: LockLook.Clock, tick: Long = 0): State<Moment> {
    val context = LocalContext.current
    val moment = remember(clock, tick) { mutableStateOf(Moment.of(context, clock)) }
    DisposableEffect(clock, tick) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                moment.value = Moment.of(context, clock)
            }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_TICK)
        filter.addAction(Intent.ACTION_TIME_CHANGED)
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        filter.addAction(Intent.ACTION_LOCALE_CHANGED)
        context.registerReceiver(receiver, filter)
        onDispose { context.unregisterReceiver(receiver) }
    }
    if (clock.seconds) {
        LaunchedEffect(clock) {
            while (true) {
                kotlinx.coroutines.delay(1000 - System.currentTimeMillis() % 1000)
                moment.value = Moment.of(context, clock)
            }
        }
    }
    return moment
}

/** Where the lock screen is on its way. Each is read while drawing, so nothing is worked out again as they change. */
class StageState(
    /** From 0, awake, to 1, always-on display. */
    val doze: () -> Float = { 0f },
    /** From 0 to 1 as the clock makes room for notifications. */
    val aside: () -> Float = { 0f },
    /** From 0 to 1 on the way through to the home screen. */
    val leave: () -> Float = { 0f },
    /** From 0 to 1 as something else needs the place of the clock, such as the keys for a PIN. */
    val away: () -> Float = { 0f },
    /** How far everything is moved on the always-on display, in pixels, to spare the screen. */
    val shift: () -> Offset = { Offset.Zero },
) {
    /** How solid the place itself still is. What stands in it goes at once, but home needs a moment to arrive below. */
    val held: Float get() = 1 - smooth(HOLD, 1f, leave())

    private companion object {
        const val HOLD = 0.74f
    }
}

/**
 * The lock screen itself: something far away, the clock, and something near. The same stage is the always-on display, whose
 * picture sinks into the dark while its clock becomes a line, and the way home, on which you fly through it.
 */
@Composable
fun LockStage(
    look: LockLook,
    theme: PhoneTheme,
    modifier: Modifier = Modifier,
    state: StageState = remember { StageState() },
    news: () -> AodNews = { AodNews() },
    isAlive: Boolean = true,
    isSmall: Boolean = false,
    user: Int? = null,
    tick: Long = 0,
    onReady: () -> Unit = {},
) {
    val context = LocalContext.current
    val worn = remember(look, theme.world.id) { LockScenes.worn(look, theme.world.id) }
    val scene = LockScenes.shown(look, theme.world.id)
    val inks = LockScenes.inks(look, theme.world.id, theme.accent)
    val asleep = LockScenes.inksByNight(look, theme.world.id, theme.accent)
    val pictureId = scene?.id ?: worn.scene
    val pictures by produceState<ScenePictures?>(null, pictureId, if (scene == null) look.own else 0, user) {
        value = SceneReader.read(context, pictureId, isSmall, user)
        onReady()
    }
    val pace = theme.motion.pace
    val lean by rememberLean(isAlive && pace > 0f && (worn.sway > 0.01f || worn.clockSway > 0.01f))
    var time by remember { mutableFloatStateOf(20f) }
    LaunchedEffect(isAlive, pace) {
        if (!isAlive || pace <= 0f) return@LaunchedEffect
        val from = time
        val first = withFrameNanos { it }
        while (true) withFrameNanos { time = from + (it - first) / 1e9f * pace }
    }

    Box(modifier.fillMaxSize().clipToBounds()) {
        val picture = pictures
        val night = picture?.night
        // Night falls over a bright scene for the keys of a PIN too, and it is day again on the way home.
        val fallen = { falling(max(state.doze(), state.away() * (1 - smooth(0f, 0.35f, state.leave())))) }
        // A picture of the night is dark already.
        val shade = { dark: Float -> (1 - dark * (1 - (if (night != null) 0.3f + 0.7f * worn.aod.picture else 0.75f * worn.aod.picture))) }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val gone = state.leave()
                val near = NEAR + 0.05f * state.doze() + 0.12f * gone
                scaleX = near
                scaleY = near
                translationX = -lean.x * worn.sway * size.width * 0.022f + state.shift().x
                translationY = lean.y * worn.sway * size.width * 0.022f + state.shift().y
                alpha = shade(state.doze()) * (1 - worn.dim * 0.8f * (1 - state.doze())) * state.held
            }.then(if (worn.blur > 0.01f) Modifier.blur((worn.blur * 40).dp) else Modifier),
        ) {
            if (picture != null) {
                Living(picture.back, scene?.life?.behind ?: LockScene.Life.STILL) { time }
                if (night != null) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fallen() }) { cover(night) }
            } else if (scene != null) {
                Sky(theme) { time }
            }
            if (worn.dye > 0.01f) Canvas(Modifier.fillMaxSize()) { drawRect(theme.accent, alpha = worn.dye, blendMode = BlendMode.Color) }
        }
        val frontShade = { 1 - shade(state.doze()) * (1 - worn.dim * 0.8f * (1 - state.doze())) }
        val near = @Composable {
            val front = picture?.front
            if (front != null) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val gone = state.leave()
                        // A surface is one with the picture behind it, and so is what was cut out of a photo. What stands free
                        // comes nearer as you pass.
                        val near = NEAR + 0.05f * state.doze() + (if (scene == null || scene.life == LockScene.Life.BOIL) 0.12f * gone else 0.5f * gone * gone)
                        scaleX = near
                        scaleY = near
                        val along = if (scene == null) -0.022f else 0.03f
                        var x = lean.x * worn.sway * size.width * along + state.shift().x
                        var y = -lean.y * worn.sway * size.width * along + state.shift().y
                        if (scene?.life == LockScene.Life.FLOAT) {
                            // Weightless: it never quite comes back to where it was.
                            x += sin(time * 0.31f) * size.width * 0.007f
                            y += sin(time * 0.43f + 1) * size.width * 0.012f
                            rotationZ = sin(time * 0.23f + 2) * 0.7f
                        }
                        translationX = x
                        translationY = y
                        // What is behind it was only made up, so it goes together with that, and dark but never clear.
                        alpha = state.held * if (night != null) 1 - fallen() else 1f
                        if (frontShade() > 0.01f || worn.dye > 0.01f) compositingStrategy = CompositingStrategy.Offscreen
                    },
                ) {
                    Living(front, if (scene?.life == LockScene.Life.BOIL) LockScene.Life.BOIL else LockScene.Life.STILL) { time }
                    Canvas(Modifier.fillMaxSize()) {
                        if (worn.dye > 0.01f) cover(front, theme.accent.copy(alpha = worn.dye), BlendMode.Color)
                        val dark = frontShade()
                        if (dark > 0.01f) drawRect(Color.Black, alpha = dark, blendMode = BlendMode.SrcAtop)
                    }
                }
            }
        }
        if (!worn.depth) near()
        StageClock(worn, picture, inks, asleep, state, { lean }, news, tick)
        if (worn.depth) {
            near()
            // On the always-on display the time has to be read, so it shines through what stands in front of it.
            val isDark by remember(state) { derivedStateOf { state.doze() > 0.05f } }
            if (isDark && picture?.front != null) {
                val much = if (worn.aod.style == Style.SAME) 0.45f else 1f
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = much * state.doze() * state.doze() }) { StageClock(worn, picture, inks, asleep, state, { lean }, news, tick) }
            }
        }
        if (worn.dust != Dust.NONE && pace > 0f) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = (1 - state.doze()) * (1 - state.leave()) }) { dust(worn.dust, time, inks.accent, lean, worn.sway) }
        }
    }
}

/** How far night has come over a bright scene once the phone is asleep by [doze]. */
private fun falling(doze: Float) = smooth(0f, 0.7f, doze)

/** The picture is this much larger than the screen, so that it has no edges when it moves. */
private const val NEAR = 1.06f

/** How large the picture has become when you have flown through it. The home screen stands in it at this size. */
const val ARRIVED = NEAR + 0.12f

/** Which place of a picture of [wide] by [high] is seen [at] a place of a stage of [size], each from 0 to 1 across and down the picture. */
fun placeInPicture(at: Offset, size: IntSize, wide: Int, high: Int): Offset {
    val scale = max(size.width / wide.toFloat(), size.height / high.toFloat()) * NEAR
    return Offset(((at.x - size.width / 2f) / scale + wide / 2f) / wide, ((at.y - size.height / 2f) / scale + high / 2f) / high)
}

private fun DrawScope.cover(picture: ImageBitmap, filter: ColorFilter?) {
    val scale = max(size.width / picture.width, size.height / picture.height)
    val wide = (picture.width * scale).roundToInt()
    val high = (picture.height * scale).roundToInt()
    val at = IntOffset(((size.width - wide) / 2).roundToInt(), ((size.height - high) / 2).roundToInt())
    drawImage(picture, dstOffset = at, dstSize = IntSize(wide, high), colorFilter = filter)
}

private fun DrawScope.cover(picture: ImageBitmap, tint: Color? = null, mode: BlendMode = BlendMode.SrcAtop) {
    val scale = max(size.width / picture.width, size.height / picture.height)
    val wide = (picture.width * scale).roundToInt()
    val high = (picture.height * scale).roundToInt()
    val at = IntOffset(((size.width - wide) / 2).roundToInt(), ((size.height - high) / 2).roundToInt())
    if (tint == null) {
        drawImage(picture, dstOffset = at, dstSize = IntSize(wide, high))
    } else {
        val filter = androidx.compose.ui.graphics.ColorFilter.tint(tint, BlendMode.SrcIn)
        drawImage(picture, dstOffset = at, dstSize = IntSize(wide, high), colorFilter = filter, blendMode = if (mode == BlendMode.Color) mode else BlendMode.SrcOver)
    }
}

/** What every living picture knows. [uSun] is the middle of the sun, and [uRound] how large it is, if it shows one. */
private const val LIVING = """
uniform shader uPicture;
uniform float2 uSize;
uniform float uTime;
uniform float2 uSun;
uniform float uRound;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}

"""

/** Air that drifts. */
private const val DRIFT = """
half4 main(float2 at) {
    float2 p = at / uSize.x;
    float2 wind = float2(noise(p * float2(2.2, 7.0) - float2(uTime * 0.05, 0.0)), 0.5) - 0.5;
    return uPicture.eval(at + wind * 0.0096 * uSize.x);
}
"""

/** The surface of a sun: gas that flows round in cells and flickers. */
private const val BOILING = """
half4 main(float2 at) {
    // Above the edge there is nothing that could boil.
    float deep = 1.0 - length(at - uSun) / uRound;
    if (deep < 0.0) return uPicture.eval(at);
    float2 p = at / uSize.x;
    float slow = uTime * 0.03;
    // Gas flows round in cells, so it goes along the edges of a cloud and not across them.
    float2 c = p * 7.0 + float2(slow, -slow);
    float n = noise(c);
    float2 flow = float2(noise(c + float2(0.0, 0.12)) - n, n - noise(c + float2(0.12, 0.0))) * 8.0;
    c = p * 19.0 - float2(slow, slow) * 2.0;
    n = noise(c);
    flow += float2(noise(c + float2(0.0, 0.12)) - n, n - noise(c + float2(0.12, 0.0))) * 3.2;
    // At the edge of the sun it stays inside.
    flow *= smoothstep(0.0, 0.12, deep) * 0.030 * uSize.x;
    // Two pictures of the same flow take turns, so that it never has to go back.
    float one = fract(uTime * 0.07);
    float two = fract(uTime * 0.07 + 0.5);
    half4 a = uPicture.eval(at - flow * (one - 0.5));
    half4 b = uPicture.eval(at - flow * (two - 0.5));
    half4 seen = mix(a, b, half(abs(one * 2.0 - 1.0)));
    float light = dot(seen.rgb, half3(0.299, 0.587, 0.114));
    float beat = noise(p * 6.0 + float2(uTime * 0.11, uTime * 0.07)) - 0.5 + 0.7 * (noise(p * 15.0 + float2(-uTime * 0.17, uTime * 0.21)) - 0.5);
    return half4(seen.rgb * half(1.0 + beat * (0.25 + 1.1 * light) * smoothstep(0.01, 0.14, deep)), seen.a);
}
"""

/** What is around a sun: heat that shimmers, gas that streams away, and loops of it that rise from the edge and fall apart. */
private const val CORONA = """
float cloud(float2 p) {
    return noise(p) * 0.55 + noise(p * 2.03 + 17.1) * 0.29 + noise(p * 4.11 + 5.3) * 0.16;
}

// Wisps with soft edges and brighter hearts.
float wisps(float2 p) {
    float t = smoothstep(0.42, 0.78, cloud(p));
    return t * (0.55 + 0.45 * t);
}

half4 main(float2 at) {
    float2 from = at - uSun;
    float far = length(from);
    float high = far / uRound - 1.0;
    if (high < -0.03 || high > 0.45) return uPicture.eval(at);
    float along = atan(from.x, -from.y);
    float up = max(high, 0.0);
    float close = exp(-up * 16.0);

    // Heat bends the light that comes from just above the edge.
    float2 dir = from / far;
    float shake = noise(float2(along * 46.0, up * 34.0 - uTime * 0.9)) - 0.5;
    float swell = noise(float2(along * 9.0 + uTime * 0.05, uTime * 0.13)) - 0.5;
    float lift = (shake * 0.008 + swell * 0.02) * close;
    half4 seen = uPicture.eval(at - dir * lift * uRound);

    // Gas streams away from the edge, higher in some places than in others.
    float bend = cloud(float2(along * 6.0 + uTime * 0.02, up * 7.0 - uTime * 0.06)) - 0.5;
    float tall = 0.035 + 0.17 * pow(noise(float2(along * 4.6 + 3.0, uTime * 0.035)), 2.2);
    float reach = clamp(1.0 - up / tall, 0.0, 1.0);
    float gas = 0.0;
    // Most of the sky is higher than any of it, and then there is nothing to work out.
    if (reach > 0.0) {
        float2 q = float2(along * 30.0 + bend * 7.0 * (0.3 + up * 6.0), up * 9.0 - uTime * 0.2);
        gas = wisps(q) * reach * reach * 1.15;
    }
    float veil = cloud(float2(along * 15.0 + bend * 5.0, up * 6.0 - uTime * 0.09));
    veil = max(veil - 0.36, 0.0) * exp(-up * 9.0) * 1.1;

    // Loops of glowing gas that stand on the edge, grow for a while and fall apart.
    float loops = 0.0;
    for (int i = 0; i < 3; i++) {
        if (up >= 0.16) break;
        float n = float(i);
        float turn = uTime / (31.0 + n * 9.0) + n * 0.37;
        float age = fract(turn);
        float seed = hash(float2(floor(turn) + 3.0, n * 7.0 + 1.0));
        float here = -0.5 + (n + 0.15 + 0.7 * seed) * 0.34;
        float grown = smoothstep(0.0, 0.55, age);
        float wide = (0.035 + 0.045 * seed) * (0.65 + 0.35 * grown);
        float top = (0.035 + 0.075 * hash(float2(seed, n))) * grown;
        float2 l = float2((along - here) / wide, up / max(top, 0.001));
        if (abs(l.x) > 2.3 || l.y > 1.6) continue;
        // It leans, and the gas in it is never at rest.
        l.x += l.y * (seed - 0.5) * 0.7 + (noise(float2(up * 38.0 + n, uTime * 0.21 + n * 5.0)) - 0.5) * 0.4;
        float away = length(l);
        float across = away - 0.92;
        float turned = atan(l.x, l.y);
        float strand = cloud(float2(turned * 2.4 + uTime * (seed > 0.5 ? 0.35 : -0.35), away * 11.0 + n * 9.0));
        float arch = exp(-across * across * (across > 0.0 ? 45.0 : 16.0));
        loops += arch * smoothstep(0.3, 0.75, strand) * smoothstep(0.0, 0.2, age) * (1.0 - smoothstep(0.55, 1.0, age));
    }

    float heat = (gas + veil + loops * 1.1) * smoothstep(-0.03, 0.004, high);
    half3 glow = half3(half(1.0), half(0.36), half(0.12)) * half(min(heat, 1.0)) + half3(half(0.25), half(0.42), half(0.3)) * half(clamp(heat - 0.45, 0.0, 1.0));
    return half4(1.0 - (1.0 - seen.rgb) * (1.0 - min(glow, 1.0)), seen.a);
}
"""

/** A picture of a scene that can be drawn anywhere, and lives as its scene does. */
class LivingPicture(val image: ImageBitmap, private val life: LockScene.Life = LockScene.Life.STILL) {
    private val shader = when (life) {
        LockScene.Life.BOIL -> BOILING
        LockScene.Life.BURN -> CORONA
        LockScene.Life.FLOW -> DRIFT
        else -> null
    }?.let { code ->
        runCatching { RuntimeShader(LIVING + code) }.onFailure { Log.w("LivingPicture", "$life stands still", it) }.getOrNull()
    }
    private val source = if (shader == null) null else BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val fit = Matrix()

    private companion object {
        /** In widths of the picture. */
        const val SUN = 0.8f

        /** In heights of the picture. */
        const val SUN_TOP = 0.485f
    }

    /** Fills all there is to draw on, as the lock screen does. */
    fun fill(scope: DrawScope, time: Float, filter: ColorFilter? = null) = with(scope) {
        if (shader == null || source == null || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) return cover(image, filter)
        val scale = max(size.width / image.width, size.height / image.height)
        fit.setScale(scale, scale)
        fit.postTranslate((size.width - image.width * scale) / 2, (size.height - image.height * scale) / 2)
        source.setLocalMatrix(fit)
        shader.setInputShader("uPicture", source)
        shader.setFloatUniform("uSize", size.width, size.height)
        shader.setFloatUniform("uTime", time)
        // Where the sun is in both of its pictures.
        val round = SUN * image.width * scale
        shader.setFloatUniform("uSun", size.width / 2, size.height / 2 + (SUN_TOP - 0.5f) * image.height * scale + round)
        shader.setFloatUniform("uRound", round)
        drawRect(ShaderBrush(shader), colorFilter = filter)
    }
}

@Composable
private fun Living(picture: ImageBitmap, life: LockScene.Life, modifier: Modifier = Modifier, time: () -> Float) {
    val alive = remember(picture) { LivingPicture(picture, life) }
    Canvas(modifier.fillMaxSize()) { alive.fill(this, if (life == LockScene.Life.STILL) 0f else time()) }
}

/** The living sky of the theme, for as long as there is no picture of it. */
@Composable
private fun Sky(theme: PhoneTheme, time: () -> Float) {
    val hour = remember { LocalTime.now().run { hour + minute / 60f } }
    Canvas(Modifier.fillMaxSize()) { drawAwayGas(theme, time(), hour) }
    Canvas(Modifier.fillMaxSize()) { drawAwayWorld(theme, time(), hour, hero = if (theme.world.globe.kind == Globe.Kind.HOLE) Hero(0.5f, 0.66f, 0.5f) else Hero(0.5f, 0.78f, 0.46f)) }
}

@Composable
private fun StageClock(look: LockLook, pictures: ScenePictures?, awake: ClockPainter.Inks, asleep: ClockPainter.Inks, state: StageState, lean: () -> Offset, news: () -> AodNews, tick: Long) {
    val context = LocalContext.current
    val clock = look.clock
    val moment by rememberMoment(clock, tick)
    val painter = remember { ClockPainter(context) }
    val aod = remember { AodPainter(context) }
    var before by remember { mutableStateOf<Moment?>(null) }
    var shown by remember { mutableStateOf(moment) }
    val turned = remember { Animatable(1f) }
    LaunchedEffect(moment) {
        if (moment == shown) return@LaunchedEffect
        before = shown
        shown = moment
        // Asleep there are no frames to spend on it.
        if (state.doze() > 0.5f) return@LaunchedEffect turned.snapTo(1f)
        turned.snapTo(0f)
        turned.animateTo(1f, tween(if (clock.seconds) 260 else 620, easing = FastOutSlowInEasing))
        before = null
    }
    val glass = remember(pictures, clock.fill) {
        if (clock.fill == Fill.GLASS && pictures != null) BitmapShader(pictures.far, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR } else null
    }
    val fit = remember { Matrix() }
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            val gone = state.leave()
            translationX = lean().x * look.clockSway * size.width * 0.02f + state.shift().x
            translationY = -lean().y * look.clockSway * size.width * 0.02f + state.shift().y - (gone + state.away()) * size.height * 0.06f
            alpha = (1 - gone) * (1 - (state.away() * 1.6f).coerceAtMost(1f))
            val far = 1 + 0.1f * gone
            scaleX = far
            scaleY = far
        },
    ) {
        val dark = state.doze()
        val aside = state.aside() * (1 - dark)
        val isSame = look.aod.style == Style.SAME
        if (glass != null && pictures != null) {
            // Glass bends what is behind it: it shows the picture a little larger and from a little beside.
            val scale = max(size.width / pictures.far.width, size.height / pictures.far.height) * 1.12f
            fit.setScale(scale, scale)
            fit.postTranslate((size.width - pictures.far.width * scale) / 2 + size.width * 0.03f, (size.height - pictures.far.height * scale) / 2 + size.width * 0.05f)
            glass.setLocalMatrix(fit)
        }
        val placed = painter.clear(clock, shown, size.width, size.height, CLEAR_TOP * min(size.width, size.height * 0.52f))
        val worn = if (aside > 0f) asideClock(placed, aside, size, painter.fits(clock, shown, size.width, size.height, ::rested)) else placed
        drawIntoCanvas { canvas ->
            // On a bright scene the time goes from ink to light on its way into the night.
            val inks = if (awake.light == asleep.light || dark <= 0f) awake else awake.copy(light = lerp(Color(awake.light), Color(asleep.light), falling(dark)).toArgb())
            val ink = if (dark > 0f && isSame && look.aod.colour != LockLook.LIGHT) inks.copy(light = inks.of(look.aod.colour)) else inks
            val own = if (isSame) 1 - dark * (1 - look.aod.light) else 1 - (dark * 2f).coerceAtMost(1f)
            painter.draw(canvas.nativeCanvas, worn, shown, ink, size.width, size.height, if (isSame) dark else 0f, own, glass, before, turned.value)
            val other = ((dark - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (other > 0f) aod.draw(canvas.nativeCanvas, look.aod, clock, news(), asleep.of(look.aod.colour), asleep.accent, size.width, size.height, other)
        }
    }
}

/** The clock on its way to the top, where it is small and leaves the room below to notifications. */
private fun asideClock(clock: LockLook.Clock, aside: Float, size: Size, rest: LockLook.Clock): LockLook.Clock {
    fun to(from: Float, end: Float) = from + (end - from) * aside
    return clock.copy(
        size = to(clock.size, rest.size), x = to(clock.x, rest.x), y = to(clock.y, rest.y), tall = to(clock.tall, rest.tall),
        turn = to(clock.turn, 0f), tilt = to(clock.tilt, 0f), pan = to(clock.pan, 0f), fade = to(clock.fade, 0f), dateGap = to(clock.dateGap, rest.dateGap),
    )
}

/** The clock at the top. It gets as large as its place allows: tall numerals and two lines fill it sooner than wide ones. */
private fun rested(clock: LockLook.Clock, moment: Moment, width: Float, height: Float, bounds: (LockLook.Clock) -> RectF): LockLook.Clock {
    // On a wide screen the clock is as large as on a phone of that height.
    val wide = min(width, height * 0.52f)
    val from = ASIDE_TOP * wide
    val to = ASIDE_BOTTOM * wide
    var rest = clock.copy(size = ASIDE_SIZE, x = 0.5f, y = 0.3f, tall = clock.tall.coerceAtMost(1f), dateGap = 0.25f)
    // The date keeps its size, so once is not exactly enough.
    repeat(3) {
        val high = bounds(rest).height()
        if (high > to - from) rest = rest.copy(size = rest.size * (to - from) / high)
    }
    val box = bounds(rest)
    return rest.copy(y = rest.y + ((from + to) / 2 - box.centerY()) / height)
}

/** How wide the clock may be above notifications, and between what heights it and its date are, all in widths of the screen. */
private const val ASIDE_SIZE = 0.36f
private const val ASIDE_TOP = 0.16f
private const val ASIDE_BOTTOM = 0.59f

/** What the status bar takes at the top, in widths of the screen. */
private const val CLEAR_TOP = 0.11f

/** How much room the clock takes at the top while notifications are below it, in widths of the screen. */
const val ASIDE_ROOM = 0.66f

private fun rand(i: Int, salt: Int): Float {
    val x = sin(i * 127.1f + salt * 311.7f) * 43758.547f
    return x - kotlin.math.floor(x)
}

/** What is in the air. Every grain has its own way, and the near ones move more as the phone leans. */
private fun DrawScope.dust(kind: Dust, time: Float, accent: Int, lean: Offset, sway: Float) {
    val unit = size.width / 390f
    val count = when (kind) {
        Dust.STARS -> 70
        Dust.SNOW -> 60
        Dust.EMBERS -> 34
        else -> 42
    }
    repeat(count) { i ->
        val near = rand(i, 1)
        val speed = 0.4f + rand(i, 2)
        var x = rand(i, 3)
        var y = rand(i, 4)
        when (kind) {
            Dust.EMBERS -> {
                y = (y - time * 0.028f * speed).mod(1.1f)
                x += sin(time * 0.5f * speed + i) * 0.03f
            }
            Dust.SNOW -> {
                y = (y + time * 0.03f * speed).mod(1.1f)
                x += sin(time * 0.4f * speed + i) * 0.04f
            }
            Dust.MOTES -> {
                x = (x + time * 0.012f * speed).mod(1.1f)
                y += sin(time * 0.3f * speed + i) * 0.015f
            }
            else -> Unit
        }
        val at = Offset(x * size.width + lean.x * sway * near * 26 * unit, y * size.height - lean.y * sway * near * 26 * unit)
        val blink = 0.55f + 0.45f * sin(time * (0.6f + speed) + i * 2f * PI.toFloat() * rand(i, 5))
        val colour = if (kind == Dust.EMBERS) Color(accent) else if (kind == Dust.MOTES) androidx.compose.ui.graphics.lerp(Color.White, Color(accent), 0.5f) else Color.White
        val r = (when (kind) {
            Dust.SNOW -> 0.8f + 2.4f * near
            Dust.STARS -> 0.5f + 0.9f * near
            else -> 0.6f + 1.5f * near * near
        }) * unit
        val seen = blink * (0.25f + 0.6f * near) * if (kind == Dust.SNOW) 0.7f else 1f
        drawCircle(Brush.radialGradient(0f to colour.copy(alpha = seen), 0.4f to colour.copy(alpha = seen * 0.5f), 1f to colour.copy(alpha = 0f), center = at, radius = r * 2.4f), r * 2.4f, at)
    }
}
