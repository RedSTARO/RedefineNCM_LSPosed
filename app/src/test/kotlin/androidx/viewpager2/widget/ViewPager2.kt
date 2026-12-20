package androidx.viewpager2.widget

import android.content.Context
import android.widget.FrameLayout

/** Models only the measured page hierarchy used by the host's ViewPager2. */
class ViewPager2(context: Context) : FrameLayout(context) {
    class RecyclerViewImpl(context: Context) : FrameLayout(context)
}
