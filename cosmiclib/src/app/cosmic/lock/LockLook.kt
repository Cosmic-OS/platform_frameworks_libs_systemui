package app.cosmic.lock

import android.content.ContentResolver
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Immutable

/** How the lock screen and the always-on display look. One text in the secure settings holds all of it. */
@Immutable
data class LockLook(
    /** One of [LockScenes], the one of the theme, or [NONE] for the wallpaper with the system's own clock. */
    val scene: String = LockScenes.THEME,
    /** Which picture of somebody's own it is, as its address is always the same. */
    val own: Int = 0,
    val clock: Clock = Clock(),
    /** Whether what stands in front covers the clock. */
    val depth: Boolean = true,
    /** How far the picture and the clock move with the phone, from 0 to 1. */
    val sway: Float = 0.5f,
    val clockSway: Float = 0.3f,
    /** What is done to the picture, each from 0 to 1. */
    val dim: Float = 0f,
    val blur: Float = 0f,
    /** How much of the theme's accent goes into it. */
    val dye: Float = 0f,
    val dust: Dust = Dust.NONE,
    val aod: Aod = Aod(),
) {
    val isOn: Boolean get() = scene != NONE

    enum class Dust { NONE, MOTES, EMBERS, SNOW, STARS }

    @Immutable
    data class Clock(
        val lines: Lines = Lines.ONE,
        /** One of [ClockFaces]. */
        val face: String = ClockFaces.TALL,
        val fill: Fill = Fill.SOLID,
        /** The width of the longest line, as a share of the screen's. */
        val size: Float = 0.62f,
        /** How tall a digit is for its width. 1 is how its letters come. */
        val tall: Float = 1f,
        /** From hairlines to heavy. Only letters that can do it follow. */
        val weight: Float = 0.45f,
        val gap: Float = 0.3f,
        val lead: Float = 0.3f,
        /** Where its middle is, in shares of the screen. */
        val x: Float = 0.5f,
        val y: Float = 0.3f,
        /** In degrees: round, to a side, and into the picture. */
        val turn: Float = 0f,
        val lean: Float = 0f,
        val tilt: Float = 0f,
        val pan: Float = 0f,
        /** A colour, or [LIGHT] or [ACCENT]. */
        val hours: Int = LIGHT,
        val minutes: Int = LIGHT,
        /** The colour each digit runs into, or null for none, and the direction in degrees. */
        val into: Int? = null,
        val angle: Float = 90f,
        /** How much of it dissolves towards its foot. */
        val fade: Float = 0f,
        val opacity: Float = 1f,
        /** The width of its rim, and its colour. */
        val rim: Float = 0f,
        val rimColour: Int = LIGHT,
        val shadow: Float = 0f,
        val shadowColour: Int = BLACK,
        /** A picture of itself in the water below. */
        val mirror: Boolean = false,
        /** Null as the phone is set. */
        val whole: Boolean? = null,
        val zero: Boolean = true,
        val colon: Boolean = false,
        val seconds: Boolean = false,
        val date: DateLine = DateLine.LONG,
        val dateAt: Place = Place.ABOVE,
        val dateSize: Float = 0.4f,
        val dateGap: Float = 0.35f,
        val dateColour: Int = LIGHT,
        val caps: Boolean = true,
        /** A line of somebody's own, under the date. */
        val words: String = "",
    )

    enum class Lines { ONE, TWO, SIDEWAYS }

    enum class Fill { SOLID, OUTLINE, GLASS }

    enum class Place { ABOVE, BELOW, NONE }

    /** The date, as patterns that the phone's language puts in order. */
    enum class DateLine(val pattern: String) { LONG("EEEEdMMMM"), SHORT("EEEdMMM"), YEAR("dMMMy"), NUMBERS("ddMMyyyy"), DAY("EEEE"), WEEK("EEEdMMMw") }

    /** The always-on display. */
    @Immutable
    data class Aod(
        val style: Style = Style.SAME,
        /** How much of the picture stays, from 0 to 1. */
        val picture: Float = 0.35f,
        /** How bright the clock is. */
        val light: Float = 0.75f,
        val size: Float = 0.5f,
        val colour: Int = LIGHT,
        val date: Boolean = true,
        val battery: Boolean = true,
        val music: Music = Music.LINE,
        val notes: Boolean = true,
        /** A line of somebody's own. */
        val words: String = "",
        /** Dims further after so many minutes, or 0 for never. */
        val dimAfter: Int = 0,
        /** Goes dark after so many minutes, or 0 for never. */
        val sleepAfter: Int = 0,
        /** Minutes of the day between which it stays dark. The same twice is never. */
        val darkFrom: Int = 0,
        val darkUntil: Int = 0,
    ) {
        /** Whether it is to be dark at this [minute] of the day. */
        fun isDark(minute: Int): Boolean = when {
            darkFrom == darkUntil -> false
            darkFrom < darkUntil -> minute in darkFrom until darkUntil
            else -> minute >= darkFrom || minute < darkUntil
        }
    }

    /** SAME is the clock of the lock screen, drawn thinner. The others are faces of their own. */
    enum class Style { SAME, THIN, ORBIT, DIAL, EDGE, ARC, WORDS, SMALL }

    enum class Music { NONE, LINE, WAVE }

    /** Only what differs from how it comes. */
    override fun toString(): String {
        val it = Writer()
        val c = clock
        val a = aod
        it.put("scene", scene, LockScenes.THEME)
        it.put("own", own, 0)
        it.put("depth", depth, true)
        it.put("sway", sway, 0.5f)
        it.put("csway", clockSway, 0.3f)
        it.put("dim", dim, 0f)
        it.put("blur", blur, 0f)
        it.put("dye", dye, 0f)
        it.put("dust", dust, Dust.NONE)
        it.put("lines", c.lines, plainClock.lines)
        it.put("face", c.face, plainClock.face)
        it.put("fill", c.fill, plainClock.fill)
        it.put("size", c.size, plainClock.size)
        it.put("tall", c.tall, plainClock.tall)
        it.put("weight", c.weight, plainClock.weight)
        it.put("gap", c.gap, plainClock.gap)
        it.put("lead", c.lead, plainClock.lead)
        it.put("x", c.x, plainClock.x)
        it.put("y", c.y, plainClock.y)
        it.put("turn", c.turn, plainClock.turn)
        it.put("lean", c.lean, plainClock.lean)
        it.put("tilt", c.tilt, plainClock.tilt)
        it.put("pan", c.pan, plainClock.pan)
        it.put("hours", c.hours, plainClock.hours)
        it.put("minutes", c.minutes, plainClock.minutes)
        it.put("into", c.into, null)
        it.put("angle", c.angle, plainClock.angle)
        it.put("fade", c.fade, plainClock.fade)
        it.put("opacity", c.opacity, plainClock.opacity)
        it.put("rim", c.rim, plainClock.rim)
        it.put("rimc", c.rimColour, plainClock.rimColour)
        it.put("shadow", c.shadow, plainClock.shadow)
        it.put("shadowc", c.shadowColour, plainClock.shadowColour)
        it.put("mirror", c.mirror, false)
        it.put("whole", c.whole, null)
        it.put("zero", c.zero, true)
        it.put("colon", c.colon, false)
        it.put("seconds", c.seconds, false)
        it.put("date", c.date, plainClock.date)
        it.put("dateat", c.dateAt, plainClock.dateAt)
        it.put("datesize", c.dateSize, plainClock.dateSize)
        it.put("dategap", c.dateGap, plainClock.dateGap)
        it.put("datec", c.dateColour, plainClock.dateColour)
        it.put("caps", c.caps, true)
        it.put("words", c.words, "")
        it.put("astyle", a.style, plainAod.style)
        it.put("apicture", a.picture, plainAod.picture)
        it.put("alight", a.light, plainAod.light)
        it.put("asize", a.size, plainAod.size)
        it.put("acolour", a.colour, plainAod.colour)
        it.put("adate", a.date, true)
        it.put("abattery", a.battery, true)
        it.put("amusic", a.music, plainAod.music)
        it.put("anotes", a.notes, true)
        it.put("awords", a.words, "")
        it.put("adim", a.dimAfter, 0)
        it.put("asleep", a.sleepAfter, 0)
        it.put("afrom", a.darkFrom, 0)
        it.put("auntil", a.darkUntil, 0)
        return it.parts.joinToString(";")
    }

    private class Writer {
        val parts = mutableListOf<String>()

        fun put(key: String, value: Any?, usual: Any?) {
            if (value == usual) return
            val text = when (value) {
                is Boolean -> if (value) "1" else "0"
                is Enum<*> -> value.name
                is String -> Uri.encode(value)
                else -> value.toString()
            }
            parts += "$key=$text"
        }
    }

    private class Reader(saved: String?) {
        val parts = saved.orEmpty().split(";").map { it.split("=", limit = 2) }.filter { it.size == 2 }.associate { it[0] to it[1] }

        fun share(key: String, usual: Float, from: Float = 0f, to: Float = 1f) = parts[key]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(from, to) ?: usual
        fun yes(key: String, usual: Boolean) = parts[key]?.let { it == "1" } ?: usual
        fun maybe(key: String) = parts[key]?.let { it == "1" }
        fun number(key: String, usual: Int) = parts[key]?.toIntOrNull() ?: usual
        fun within(key: String, to: Int) = number(key, 0).coerceIn(0, to)
        fun text(key: String) = Uri.decode(parts[key].orEmpty()).take(MOST_WORDS)
        inline fun <reified T : Enum<T>> one(key: String, usual: T): T = enumValues<T>().firstOrNull { it.name == parts[key] } ?: usual
    }

    companion object {
        /** The secure setting that holds it. */
        const val SETTING = "cosmic_lock"

        const val NONE = "none"

        /** Colours that follow the scene or the theme. No real colour has these numbers, as all of theirs are opaque. */
        const val LIGHT = 0
        const val ACCENT = 1
        const val BLACK = 0xFF000000.toInt()

        const val MOST_WORDS = 60

        private val plainClock = Clock()
        private val plainAod = Aod()

        /** Never fails: whatever is missing or damaged is how it comes. */
        fun of(saved: String?): LockLook = Reader(saved).run {
            val c = plainClock
            val a = plainAod
            LockLook(
                scene = parts["scene"]?.let(Uri::decode) ?: LockScenes.THEME,
                own = number("own", 0),
                depth = yes("depth", true),
                sway = share("sway", 0.5f),
                clockSway = share("csway", 0.3f),
                dim = share("dim", 0f),
                blur = share("blur", 0f),
                dye = share("dye", 0f),
                dust = one("dust", Dust.NONE),
                clock = Clock(
                    lines = one("lines", c.lines),
                    face = parts["face"] ?: c.face,
                    fill = one("fill", c.fill),
                    size = share("size", c.size, 0.15f, 1.4f),
                    tall = share("tall", c.tall, 0.5f, 3f),
                    weight = share("weight", c.weight),
                    gap = share("gap", c.gap),
                    lead = share("lead", c.lead),
                    x = share("x", c.x),
                    y = share("y", c.y),
                    turn = share("turn", c.turn, -180f, 180f),
                    lean = share("lean", c.lean, -30f, 30f),
                    tilt = share("tilt", c.tilt, -60f, 60f),
                    pan = share("pan", c.pan, -60f, 60f),
                    hours = number("hours", c.hours),
                    minutes = number("minutes", c.minutes),
                    into = parts["into"]?.toIntOrNull(),
                    angle = share("angle", c.angle, 0f, 360f),
                    fade = share("fade", c.fade),
                    opacity = share("opacity", c.opacity, 0.05f),
                    rim = share("rim", c.rim),
                    rimColour = number("rimc", c.rimColour),
                    shadow = share("shadow", c.shadow),
                    shadowColour = number("shadowc", c.shadowColour),
                    mirror = yes("mirror", false),
                    whole = maybe("whole"),
                    zero = yes("zero", true),
                    colon = yes("colon", false),
                    seconds = yes("seconds", false),
                    date = one("date", c.date),
                    dateAt = one("dateat", c.dateAt),
                    dateSize = share("datesize", c.dateSize),
                    dateGap = share("dategap", c.dateGap),
                    dateColour = number("datec", c.dateColour),
                    caps = yes("caps", true),
                    words = text("words"),
                ),
                aod = Aod(
                    style = one("astyle", a.style),
                    picture = share("apicture", a.picture),
                    light = share("alight", a.light, 0.2f),
                    size = share("asize", a.size),
                    colour = number("acolour", a.colour),
                    date = yes("adate", true),
                    battery = yes("abattery", true),
                    music = one("amusic", a.music),
                    notes = yes("anotes", true),
                    words = text("awords"),
                    dimAfter = within("adim", 240),
                    sleepAfter = within("asleep", 720),
                    darkFrom = within("afrom", 1439),
                    darkUntil = within("auntil", 1439),
                ),
            )
        }

        fun read(resolver: ContentResolver): LockLook = of(Settings.Secure.getString(resolver, SETTING))

        fun write(resolver: ContentResolver, look: LockLook) {
            Settings.Secure.putString(resolver, SETTING, look.toString())
        }
    }
}
