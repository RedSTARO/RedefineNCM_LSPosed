package com.redstar.redefinencm

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.annotation.MainThread
import com.redstar.redefinencm.playback.ClockAnchor
import com.redstar.redefinencm.playback.Media
import com.redstar.redefinencm.playback.Sample
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import com.redstar.redefinencm.playback.Transport
import java.util.concurrent.atomic.AtomicLong

/** Read-only fallback for the 9.6.43 music page. Never infer an ID or transport from its labels. */
internal class HostSong(
    private val decor: View,
    private val rootClass: String = "$HOST_CODE.ui.PlayerContainerRelativeLayout",
    private val labelClass: String = "$HOST_CODE.ui.PlayerPageMarqueeTextView",
    private val timeClass: String = "$HOST_CODE.ui.PlayerPageTextView",
) {
    private companion object {
        // PlaybackConnection uses positive generations. A recreated page must not reuse a selection.
        val sessions = AtomicLong()
    }

    private val session = sessions.decrementAndGet()
    private var occurrence = 0L
    private var previous: TrackSnapshot? = null

    @MainThread
    fun read(): TrackSnapshot? {
        previous = try {
            snapshot()
        } catch (_: RuntimeException) {
            null // A host view may be partway through teardown.
        }
        return previous
    }

    private fun snapshot(): TrackSnapshot? {
        // Only look up the framework content frame recursively. The podcast subtree reuses IDs.
        val content = decor.findViewById<View>(android.R.id.content) as? ViewGroup ?: return null
        if (!content.isShown) return null
        val root = content.songChild(PLAYER_ROOT, allowInvisible = true) as? ViewGroup ?: return null
        if (root.javaClass.name != rootClass) return null
        val controls = root.songControls() ?: return null
        val info = controls.songChild(MUSIC_OP_CONTAINER) as? ViewGroup ?: return null
        val authors = info.songChild(AUTHORS_CONTAINER) as? LinearLayout ?: return null
        val seek = controls.songChild(SEEK_CONTAINER) as? ViewGroup ?: return null
        val title = info.label(SONG_TITLE, labelClass)?.toString()?.trim()?.ifEmpty { null } ?: return null
        val artist = authors.label(AUTHOR_NAME, labelClass)?.toString()?.trim()?.ifEmpty { null } ?: return null
        val position = (seek.label(TIME_NOW, timeClass) ?: return null).millis()
        val duration = (seek.label(TIME_TOTAL, timeClass) ?: return null).millis()?.takeIf { it > 0 }
        val current = position?.takeIf { duration == null || it <= duration }

        val last = previous
        val media = last?.sample?.media
        val changed = media == null || media.title != title || media.artist != artist ||
            (media.durationMs != null && duration != null && media.durationMs != duration)
        if (changed) occurrence++
        if (!changed && media?.durationMs == duration && last?.sample?.clock?.positionMs == current) return last
        val clock = ClockAnchor(current, null, 0f, Transport.UNKNOWN)
        val sample = Sample(Media(null, title, artist, duration), null, clock, emptySet())
        return TrackSnapshot(Selection(session, occurrence, null), sample)
    }

    private fun ViewGroup.label(id: Int, type: String): CharSequence? =
        (songChild(id) as? TextView)?.takeIf { it.javaClass.name == type }?.text

    // Native labels are elapsed / total minutes and seconds, not a running playback clock.
    private fun CharSequence.millis(): Long? {
        val colon = length - 3
        if (colon !in 1..3 || this[colon] != ':') return null
        var minutes = 0L
        for (i in 0 until colon) minutes = minutes * 10 + (this[i].digitToIntOrNull() ?: return null)
        val tens = this[colon + 1].digitToIntOrNull()?.takeIf { it < 6 } ?: return null
        val units = this[colon + 2].digitToIntOrNull() ?: return null
        return (minutes * 60 + tens * 10 + units) * 1_000L
    }
}

internal fun ViewGroup.showsPodcast(): Boolean {
    for (i in 0 until childCount) {
        val child = getChildAt(i)
        if (child.id == PODCAST_CONTAINER && child.visibility == View.VISIBLE) return true
    }
    return false
}

private fun ViewGroup.songControls(): LinearLayout? {
    if (showsPodcast()) return null
    val player = songChild(PLAYER_CONTAINER) as? RelativeLayout ?: return null
    return player.songChild(PLAYER_CONTROLS) as? LinearLayout
}

// PlayerSlot hides only the original album root. isShown() is false on ALL its descendants.
private fun ViewGroup.songChild(id: Int, allowInvisible: Boolean = false): View? {
    var match: View? = null
    for (i in 0 until childCount) {
        val child = getChildAt(i)
        if (child.id != id) continue
        if (match != null || child.width <= 0 || child.height <= 0 || child.alpha <= 0f) return null
        if (child.visibility != View.VISIBLE && !(allowInvisible && child.visibility == View.INVISIBLE)) return null
        match = child
    }
    return match
}
