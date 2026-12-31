package app.cosmic.world

import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.runtime.Immutable

/** Which of our own touches somebody wants. Galaxy writes them, and SystemUI follows them. */
@Immutable
data class PhoneChoices(
    /** Whether what is going on shows in the island round the camera. */
    val drops: Boolean = true,
    /** Whether the drawer has a planet beside the time. */
    val planet: Boolean = true,
    val opens: Opens = Opens.SIDES,
    /** Whether the power menu goes round a black hole. */
    val powerSky: Boolean = true,
    /** Whether an eclipse shows when the phone begins to charge. */
    val chargingSky: Boolean = true,
    /** Whether the phone is dark or light as its theme is. */
    val nightOfTheme: Boolean = true,
    val island: Island = Island(),
) {
    /** What a swipe down opens: Alerts on the one side and Controls on the other, or one of them wherever it starts. */
    enum class Opens { SIDES, ALERTS, CONTROLS }

    /** How the island looks, and what it tells. */
    @Immutable
    data class Island(
        /** What it leaves out. */
        val without: Set<News> = emptySet(),
        val fill: Fill = Fill.THEME,
        /** Whether a light goes round it when something is new. */
        val light: Boolean = true,
        /** Whether the cover of what plays turns like a record. */
        val turns: Boolean = true,
        val tap: Tap = Tap.CARD,
        /** How long its card stays open by itself, in seconds, or 0 for as long as nobody touches anything else. */
        val stays: Int = 8,
        /** Apps with a wish of their own. All others are shown while they are busy with something. */
        val always: Set<String> = emptySet(),
        val busy: Set<String> = emptySet(),
        val never: Set<String> = emptySet(),
    ) {
        fun tells(news: News) = news !in without

        /** Whether every ongoing notification of [app] is told, and not only one that counts or fills up. */
        fun isAlways(app: String) = app in always || app in LIVE_APPS && app !in never && app !in busy

        fun wish(app: String) = if (app in never) Wish.NEVER else if (isAlways(app)) Wish.ALWAYS else Wish.BUSY

        fun with(app: String, wish: Wish) = copy(
            always = if (wish == Wish.ALWAYS && app !in LIVE_APPS) always + app else always - app,
            busy = if (wish == Wish.BUSY && app in LIVE_APPS) busy + app else busy - app,
            never = if (wish == Wish.NEVER) never + app else never - app,
        )
    }

    /** MUSIC and LIVE say so themselves. APPS are busy with something, such as an order, a ride or a download. */
    enum class News { MUSIC, LIVE, APPS, NOTES, CHARGING, SOUND, BLUETOOTH }

    enum class Fill { THEME, CLEAR, BLACK }

    /** What a tap opens. Holding opens the other. */
    enum class Tap { CARD, APP }

    enum class Wish { ALWAYS, BUSY, NEVER }

    /** Only what differs from how the phone comes. */
    override fun toString(): String = listOfNotNull(
        "drops=0".takeIf { !drops },
        "planet=0".takeIf { !planet },
        "opens=${opens.name}".takeIf { opens != Opens.SIDES },
        "power=0".takeIf { !powerSky },
        "charging=0".takeIf { !chargingSky },
        "night=0".takeIf { !nightOfTheme },
        "without=${island.without.joinToString(",")}".takeIf { island.without.isNotEmpty() },
        "fill=${island.fill.name}".takeIf { island.fill != Fill.THEME },
        "light=0".takeIf { !island.light },
        "turns=0".takeIf { !island.turns },
        "tap=${island.tap.name}".takeIf { island.tap != Tap.CARD },
        "stays=${island.stays}".takeIf { island.stays != 8 },
        "always=${island.always.sorted().joinToString(",")}".takeIf { island.always.isNotEmpty() },
        "busy=${island.busy.sorted().joinToString(",")}".takeIf { island.busy.isNotEmpty() },
        "never=${island.never.sorted().joinToString(",")}".takeIf { island.never.isNotEmpty() },
    ).joinToString(";")

    companion object {
        /** The secure setting that holds them. */
        const val SETTING = "cosmic_choices"

        /** Apps whose ongoing notification is always worth it: what is on its way to you, or takes you somewhere. */
        val LIVE_APPS = setOf(
            // Food and groceries
            "com.application.zomato", "in.swiggy.android", "in.swiggy.android.instamart", "com.grofers.customerapp", "com.zeptoconsumerapp",
            "com.bigbasket.mobileapp", "com.jpl.jiomart", "com.done.faasos", "com.Dominos", "com.yum.kfc", "com.yum.pizzahut", "com.il.mcdelivery",
            "com.mcdonalds.app", "com.mcdonalds.mobileapp", "com.ubercab.eats", "com.dd.doordash", "com.deliveroo.orderapp", "com.bolt.deliveryclient",
            "com.global.foodpanda.android", "com.instacart.client",
            // Rides
            "com.ubercab", "com.olacabs.customer", "com.rapido.passenger", "in.juspay.nammayatri", "sinet.startup.inDriver", "me.lyft.android",
            "ee.mtakso.client", "com.grabtaxi.passenger", "com.gojek.app",
            // Parcels and services
            "in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping", "com.flipkart.android", "com.myntra.android", "com.meesho.supply",
            "com.theporter.android.customerapp", "com.urbanclap.urbanclap",
            // Trains, buses and flights
            "cris.org.in.prs.ima", "com.whereismytrain.android", "com.ixigo.train.ixitrain", "com.ixigo", "com.makemytrip", "in.redbus.android",
            "in.goindigo.android",
            // Scores
            "com.cricbuzz.android", "com.july.cricinfo", "com.espn.score_center", "in.startv.hotstar",
            // Ways
            "com.google.android.apps.maps", "com.waze", "com.mmi.maps", "com.here.app.maps", "com.citymapper.app.release",
            // Clocks and workouts
            "com.google.android.deskclock", "com.android.deskclock", "com.strava",
        )

        /** Never fails: whatever is missing or damaged is how the phone comes. */
        fun of(saved: String?): PhoneChoices {
            val parts = saved.orEmpty().split(";").map { it.split("=", limit = 2) }.filter { it.size == 2 }.associate { it[0] to it[1] }
            fun names(key: String) = parts[key].orEmpty().split(",").filterTo(mutableSetOf()) { it.isNotEmpty() }
            return PhoneChoices(
                drops = parts["drops"] != "0",
                planet = parts["planet"] != "0",
                opens = Opens.entries.firstOrNull { it.name == parts["opens"] } ?: Opens.SIDES,
                powerSky = parts["power"] != "0",
                chargingSky = parts["charging"] != "0",
                nightOfTheme = parts["night"] != "0",
                island = Island(
                    without = names("without").mapNotNullTo(mutableSetOf()) { name -> News.entries.firstOrNull { it.name == name } },
                    fill = Fill.entries.firstOrNull { it.name == parts["fill"] } ?: Fill.THEME,
                    light = parts["light"] != "0",
                    turns = parts["turns"] != "0",
                    tap = Tap.entries.firstOrNull { it.name == parts["tap"] } ?: Tap.CARD,
                    stays = parts["stays"]?.toIntOrNull()?.coerceIn(0, 60) ?: 8,
                    always = names("always"),
                    busy = names("busy"),
                    never = names("never"),
                ),
            )
        }

        fun read(resolver: ContentResolver): PhoneChoices = of(Settings.Secure.getString(resolver, SETTING))

        fun change(resolver: ContentResolver, how: (PhoneChoices) -> PhoneChoices) {
            Settings.Secure.putString(resolver, SETTING, how(read(resolver)).toString())
        }
    }
}
