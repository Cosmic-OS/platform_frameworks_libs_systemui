package app.cosmic.pages

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import app.cosmic.core.Globe
import app.cosmic.sky.Scenery
import app.cosmic.world.PhoneTheme
import app.cosmic.world.fetchAwaySky
import java.util.WeakHashMap
import java.util.concurrent.Executors

/** A page with a planet of its own. [read] says what stands below it, and is asked away from the main thread. */
class Page(val planet: Globe, val read: (Context) -> Reading)

/** What an app knows about its own pages. */
interface PageBook {
    /** The planet of the page that [fragment] is, or null if it has none. */
    fun pageOf(activity: Activity, fragment: Fragment): Page? = null

    /** The planet beside the title of a page that has no [Page] of its own, or of an [activity] without fragments. Null for the theme's own. */
    fun planetOf(activity: Activity, fragment: Fragment?): Globe? = null

    /** Whether [activity] keeps its own looks. */
    fun isPlain(activity: Activity): Boolean = false

    /** Dresses what only the app knows about in [view], the view of [fragment] or of [activity] itself. True if nothing else is to be done to it. */
    fun dress(activity: Activity, fragment: Fragment?, view: View, dresser: Dresser): Boolean = false

    /** The same for the fragments of the system, which older apps still have. What this doesn't dress is left as it is. */
    @Suppress("DEPRECATION")
    fun dressOld(activity: Activity, fragment: android.app.Fragment, view: View, dresser: Dresser) = Unit
}

/** Lets every page of an app wear the theme of the phone, and follow it. */
object CosmicPages {
    private val reader = Executors.newSingleThreadExecutor { Thread(it, "CosmicPages").apply { priority = Thread.MIN_PRIORITY + 2 } }
    private val dressers = WeakHashMap<Activity, Dresser>()

    /** Runs [what] in turn with everything else that pages have to read, away from the main thread. */
    fun read(what: () -> Unit) = reader.execute { runCatching(what).onFailure { Log.w("CosmicPages", "Something can't be read", it) } }

    /** [view] stands on the sky and sees to the colours of its text itself. */
    fun keepInk(view: View) = view.setTag(R.id.cosmic_ink, true)

    /** The one that dresses [activity], or null if it keeps its own looks. */
    @JvmStatic fun of(activity: Activity): Dresser? = dressers[activity]

    @JvmStatic
    fun install(app: Application, book: PageBook) {
        // The pictures of the sky are on their way before the first page is.
        runCatching { fetchAwaySky(PhoneTheme.read(app.contentResolver)) }
        app.registerActivityLifecycleCallbacks(Watcher(book))
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            // The app is only kept in case it is opened again, and the pictures are most of what it takes.
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) Scenery.letGo()
            }

            override fun onConfigurationChanged(config: Configuration) = Unit
            @Deprecated("Deprecated in Java") override fun onLowMemory() = Unit
        })
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = dressers.values.toList().forEach(Dresser::follow)
        }
        // There may be no settings yet, as in a test.
        runCatching { app.contentResolver.registerContentObserver(Settings.Secure.getUriFor(PhoneTheme.WORN), false, observer) }
            .onFailure { Log.w("CosmicPages", "The theme can't be followed", it) }
    }

    private class Watcher(private val book: PageBook) : Application.ActivityLifecycleCallbacks {
        override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (book.isPlain(activity)) return
            // Dialogs have the colours too.
            Dye.wear(activity, PhoneTheme.read(activity.contentResolver))
            if (isDialog(activity)) return
            val dresser = Dresser(activity, book)
            dressers[activity] = dresser
            if (activity is FragmentActivity) activity.supportFragmentManager.registerFragmentLifecycleCallbacks(Fragments(dresser), true)
            @Suppress("DEPRECATION")
            activity.fragmentManager.registerFragmentLifecycleCallbacks(object : android.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(manager: android.app.FragmentManager, fragment: android.app.Fragment, view: View, savedInstanceState: Bundle?) =
                    book.dressOld(activity, fragment, view, dresser)

                override fun onFragmentViewDestroyed(manager: android.app.FragmentManager, fragment: android.app.Fragment) = dresser.forget(fragment.view)
            }, true)
        }

        // It may have finished itself while it was made, and has no content then.
        override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (!activity.isFinishing) dressers[activity]?.dress()
        }

        override fun onActivityResumed(activity: Activity) {
            dressers[activity]?.run {
                follow()
                readAgain()
            }
        }

        override fun onActivityDestroyed(activity: Activity) {
            dressers.remove(activity)
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        /** Whether something else is seen through or beside its window. */
        private fun isDialog(activity: Activity): Boolean {
            // In the order of their numbers, or some are not found.
            val looks = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowIsFloating, android.R.attr.windowIsTranslucent, android.R.attr.windowNoDisplay))
            return try {
                looks.getBoolean(0, false) || looks.getBoolean(1, false) || looks.getBoolean(2, false)
            } finally {
                looks.recycle()
            }
        }
    }

    private class Fragments(private val dresser: Dresser) : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentViewCreated(manager: FragmentManager, fragment: Fragment, view: View, savedInstanceState: Bundle?) = dresser.dress(fragment, view)

        override fun onFragmentStarted(manager: FragmentManager, fragment: Fragment) = dresser.started(fragment)

        override fun onFragmentViewDestroyed(manager: FragmentManager, fragment: Fragment) = dresser.forget(fragment)
    }
}
