package com.redstar.redefinencm

import android.app.Activity
import android.widget.SeekBar
import android.util.Log
import androidx.annotation.MainThread
import com.redstar.redefinencm.playback.Action
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Host playback-page business methods. The caller verifies the foreground page and selection.
 * Cache signatures only: the player service and the seek bar can both change on the same page. */
internal class HostTransport(private val activity: Activity) {
    private val host = activity.javaClass
    // Short names collide across releases (e.g. ii/na are unrelated void methods on 9.6.43).
    // Select one family by the typed bar getter, never try a command from another family.
    private enum class Controls(val bar: String, val seek: String, val label: String,
        val toggle: String, val previous: String, val next: String, val provider: String) {
        V943("hg", "qb", "ka", "tb", "c6", "o3", "vi0.s"),
        V948("Ff", "jb", "z9", "lb", "ei", "Da", "ji0.s"),
        V950("Jf", "bb", "S9", "eb", "ii", "na", "rh0.s"),
    }

    private val bars = Controls.entries.mapNotNull { names ->
        attempt { host.getMethod(names.bar) }?.takeIf {
            !Modifier.isStatic(it.modifiers) && SeekBar::class.java.isAssignableFrom(it.returnType)
        }?.let { names to it }
    }
    // No bar is needed to play or skip. Without that discriminator require one complete
    // command set; no single short method name is sufficient to identify a player.
    private val controls = if (bars.isEmpty()) Controls.entries.singleOrNull {
        command(it.toggle) != null && command(it.previous) != null && command(it.next) != null
    } else bars.singleOrNull()?.first
    private val progress = bars.singleOrNull()?.second
    private val toggle = controls?.let { command(it.toggle) }
    private val previous = controls?.let { command(it.previous) }
    private val next = controls?.let { command(it.next) }
    private val player = attempt { controls?.let { PlayerApi(checkNotNull(host.classLoader), it) } }
    private val seek = controls?.let { host.declaredCommand(it.seek, SeekBar::class.java) }
    private val label = controls?.let { host.superclass?.declaredCommand(it.label, Integer.TYPE) }
    private val current = attempt { host.getMethod("getCurrentMusic") }
    private val filterId = attempt { current?.returnType?.getMethod("getFilterMusicId") }
    private val duration = attempt { current?.returnType?.getMethod("getDuration") }

    private fun Method.isCommand() = !Modifier.isStatic(modifiers) && returnType == Void.TYPE

    private fun Class<*>.declaredCommand(name: String, parameter: Class<*>) = attempt {
        getDeclaredMethod(name, parameter).takeIf { it.isCommand() }?.apply { isAccessible = true }
    }

    // Later builds protect the play controls; a public lookup alone misses them.
    private fun command(name: String): Method? = attempt {
        generateSequence<Class<*>>(host) { it.superclass }
            .flatMap { type -> sequenceOf(
                runCatching { type.getMethod(name) }.getOrNull(),
                runCatching { type.getDeclaredMethod(name) }.getOrNull()) }
            .filterNotNull()
            .firstOrNull { it.isCommand() }?.also { it.isAccessible = true }
    }

    // Read the same state as the host toggle, not a view tag or a stale UI snapshot.
    private fun toggleAction(): Action? = attempt {
        if (toggle == null) return@attempt null
        when (player?.paused()) {
            true -> Action.PLAY
            false -> Action.PAUSE
            null -> null
        }
    }

    private fun seekBar(songId: Long?): SeekBar? = attempt {
        if (seek == null) return@attempt null
        val bar = progress?.invoke(activity) as? SeekBar ?: return@attempt null
        // 9.6.50 removed getDurationMs(). j9.C8 sets max from this page's MusicInfo.
        // Only use that duration for the song independently verified by HostPresentation.
        val length = if (controls == Controls.V950) {
            if (songId == null || songId <= 0) return@attempt null
            val song = current?.invoke(activity) ?: return@attempt null
            if (filterId?.invoke(song) != songId) return@attempt null
            duration?.invoke(song) as? Int
        } else player?.duration()
        bar.takeIf { it.isEnabled && !it.isIndeterminate && it.min == 0 && it.max > 0 && it.max == length }
    }

    // The hidden native page can stop drawing progress until the next service tick. Refresh
    // only its presentation when handing it back, never call qb (which would seek the engine).
    @MainThread
    fun restoreProgress(songId: Long, position: Long) {
        attempt {
            val bar = seekBar(songId) ?: return@attempt
            if (position !in 0L..bar.max.toLong()) return@attempt
            val song = current?.invoke(activity) ?: return@attempt
            if (filterId?.invoke(song) != songId || label == null) return@attempt
            bar.progress = position.toInt()
            label.invoke(activity, bar.progress)
        }
    }

    @MainThread
    fun supported(songId: Long? = null): Set<Action> = buildSet {
        toggleAction()?.let { add(it) }
        if (previous != null) add(Action.PREVIOUS)
        if (next != null) add(Action.NEXT)
        if (seekBar(songId) != null) add(Action.SEEK)
    }

    /** True means submitted, not acknowledged. Never replay a call, even on an exception. */
    @MainThread
    fun submit(action: Action, targetMs: Long?, songId: Long? = null): Boolean {
        if ((action == Action.SEEK) != (targetMs != null)) return false
        return attempt {
            if (targetMs != null) {
                val bar = seekBar(songId) ?: return@attempt false
                if (targetMs !in 0L..bar.max.toLong()) return@attempt false
                // qb reads this exact bar and may snap it to a nearby highlight. Preserve the
                // host's audition and operation checks; never dispatch a second seek ourselves.
                bar.progress = targetMs.toInt()
                if (bar.progress.toLong() != targetMs) return@attempt false
                checkNotNull(seek).invoke(activity, bar)
            } else {
                val method = when (action) {
                    Action.PLAY, Action.PAUSE -> toggle?.takeIf { toggleAction() == action }
                    Action.PREVIOUS -> previous
                    Action.NEXT -> next
                    Action.SEEK -> null
                }
                Log.d(TAG, "submit ${action} via ${method?.name ?: "unresolved"}")
                if (method == null) return@attempt false
                method.invoke(activity)
            }
            true
        } == true
    }

    private class PlayerApi(loader: ClassLoader, controls: Controls) {
        private val provider = loader.loadClass(controls.provider)
        private val instance = provider.getField("a").apply { check(Modifier.isStatic(modifiers) && type == provider) }
        private val current = provider.getMethod("d").apply { check(!Modifier.isStatic(modifiers)) }
        private val paused = getter("isPaused", Boolean::class.javaPrimitiveType!!)
        private val duration = if (controls == Controls.V950) null else getter("getDurationMs", Integer.TYPE)

        private fun getter(name: String, type: Class<*>) = attempt {
            current.returnType.getMethod(name).takeIf { !Modifier.isStatic(it.modifiers) && it.returnType == type }
        }

        fun paused() = paused?.invoke(current.invoke(instance.get(null))) as? Boolean
        fun duration() = duration?.invoke(current.invoke(instance.get(null))) as? Int
    }

    private companion object {
        inline fun <T> attempt(read: () -> T): T? = try {
            read()
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        }
    }
}
