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
    // Obfuscated command names move between builds; keep the current or previous name.
    private val toggle = attempt { command("tb") ?: command("lb") } // PLAY check / PAUSE
    private val previous = attempt { command("c6") ?: command("ei") } // including canGoPrevious checks
    // Fa only logs the click in later builds; Da owns the operation check and the
    // service message, so it stays the command and Fa stays unusable.
    private val next = attempt { command("o3") ?: command("Da") } // including passOperationCheck
    private val player = attempt { PlayerApi(checkNotNull(host.classLoader)) }
    private val progress = attempt {
        listOf("hg", "Ff").mapNotNull { name ->
            runCatching { host.getMethod(name) }.getOrNull()?.takeIf {
                !Modifier.isStatic(it.modifiers) && SeekBar::class.java.isAssignableFrom(it.returnType)
            }
        }.firstOrNull()
    }
    private val seek = attempt {
        (runCatching { host.getDeclaredMethod("qb", SeekBar::class.java) }.getOrNull()
            ?: runCatching { host.getDeclaredMethod("jb", SeekBar::class.java) }.getOrNull())
            ?.takeIf { it.isCommand() }?.apply { isAccessible = true }
    }

    private fun Method.isCommand() = !Modifier.isStatic(modifiers) && returnType == Void.TYPE

    // Later builds protect the play controls; a public lookup alone misses them.
    private fun command(name: String): Method? = attempt {
        generateSequence<Class<*>>(host) { it.superclass }
            .flatMap { type -> sequenceOf(
                runCatching { type.getMethod(name) }.getOrNull(),
                runCatching { type.getDeclaredMethod(name) }.getOrNull()) }
            .filterNotNull()
            .firstOrNull { it.isCommand() }?.also { it.isAccessible = true }
    }

    // Read the exact same state that sb() branches on, not a view tag or a stale UI snapshot.
    private fun toggleAction(): Action? = attempt {
        if (toggle == null) return@attempt null
        when (player?.paused()) {
            true -> Action.PLAY
            false -> Action.PAUSE
            null -> null
        }
    }

    private fun seekBar(): SeekBar? = attempt {
        if (seek == null) return@attempt null
        val bar = progress?.invoke(activity) as? SeekBar ?: return@attempt null
        // f9.a9 sets max to MusicInfo.getDuration(); f9.ka formats its value in milliseconds.
        // Reject an uninitialized (default 100), stale or scaled range instead of clamping a seek.
        bar.takeIf { it.isEnabled && !it.isIndeterminate && it.min == 0 && it.max > 0 && it.max == player?.duration() }
    }

    // The hidden native page can stop drawing progress until the next service tick. Refresh
    // only its presentation when handing it back, never call qb (which would seek the engine).
    @MainThread
    fun restoreProgress(songId: Long, position: Long) {
        attempt {
            val bar = seekBar() ?: return@attempt
            if (position !in 0L..bar.max.toLong()) return@attempt
            val current = host.getMethod("getCurrentMusic")
            val song = current.invoke(activity) ?: return@attempt
            if (current.returnType.getMethod("getFilterMusicId").invoke(song) != songId) return@attempt
            val label = listOf("ka", "z9").mapNotNull { name ->
                runCatching { host.superclass!!.getDeclaredMethod(name, Integer.TYPE) }.getOrNull()
            }.firstOrNull()?.apply { isAccessible = true } ?: return@attempt
            bar.progress = position.toInt()
            label.invoke(activity, bar.progress)
        }
    }

    @MainThread
    fun supported(): Set<Action> = buildSet {
        toggleAction()?.let { add(it) }
        if (previous != null) add(Action.PREVIOUS)
        if (next != null) add(Action.NEXT)
        if (seekBar() != null) add(Action.SEEK)
    }

    /** True means submitted, not acknowledged. Never replay a call, even on an exception. */
    @MainThread
    fun submit(action: Action, targetMs: Long?): Boolean {
        if ((action == Action.SEEK) != (targetMs != null)) return false
        return attempt {
            if (targetMs != null) {
                val bar = seekBar() ?: return@attempt false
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

    private class PlayerApi(loader: ClassLoader) {
        // The player-state singleton moved between obfuscated packages; identify it by the
        // static self field and the instance state getter, not by one package name.
        private val provider = listOf("vi0.s", "ji0.s").firstNotNullOfOrNull { name ->
            runCatching { loader.loadClass(name) }.getOrNull()?.takeIf { type ->
                val field = type.getDeclaredField("a")
                Modifier.isStatic(field.modifiers) && field.type == type &&
                    runCatching {
                        val getter = type.getMethod("d")
                        !Modifier.isStatic(getter.modifiers) &&
                            getter.returnType.getMethod("isPaused").returnType == Boolean::class.javaPrimitiveType!! &&
                            getter.returnType.getMethod("getDurationMs").returnType == Int::class.javaPrimitiveType!!
                    }.getOrDefault(false)
            }
        } ?: error("No player state provider")
        private val instance = provider.getField("a")
        private val current = provider.getMethod("d")
        private val paused = getter("isPaused", Boolean::class.javaPrimitiveType!!)
        private val duration = getter("getDurationMs", Int::class.javaPrimitiveType!!)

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
