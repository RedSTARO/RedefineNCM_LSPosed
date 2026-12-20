package com.netease.cloudmusic.dsl.container.view

import android.content.Context
import android.widget.ScrollView

/** Uses a real Android scroll range for the geometry and hit tests. */
class MixContainerRecyclerView(context: Context) : ScrollView(context) {
    var doubleFlow = false
    fun getHasDoubleFlow() = doubleFlow
}
