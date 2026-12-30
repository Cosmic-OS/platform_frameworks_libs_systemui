package com.google.android.material.color

import android.content.Context
import android.content.res.loader.ResourcesLoader

/** Material makes such tables for its own use only, so this stands beside it. */
internal object ColourTable {
    /** Gives the colour resources that are the keys of [colours] their values. Null if it can't be made. */
    fun of(context: Context, colours: Map<Int, Int>): ResourcesLoader? = ColorResourcesLoaderCreator.create(context, colours)
}
