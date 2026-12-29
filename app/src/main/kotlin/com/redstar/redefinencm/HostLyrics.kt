package com.redstar.redefinencm

import android.app.Activity
import android.os.Looper
import android.view.View
import androidx.annotation.MainThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.reflect.Modifier

internal data class HostLyricPayload(
    val lrc: String,
    val yrc: String,
    val lrcTranslation: String,
    val yrcTranslation: String,
    val lrcRoman: String,
    val yrcRoman: String,
)

/** Read only already available lyrics. Never start the native loader or change the page. */
internal class HostLyrics(private val activity: Activity, types: Types? = null) {
    internal data class Types(
        val player: Class<out Activity>,
        val view: Class<out View>,
        val music: Class<*>,
        val info: Class<*>,
        val state: Class<*>,
        val raw: Class<*>,
        val bound: Class<*>,
        val playerView: Class<out View> = view,
        val playerLyric: Class<*> = bound,
        val cache: Class<*>? = null,
    )

    private val api: Api? by lazy(LazyThreadSafetyMode.NONE) {
        tryRead {
            (types ?: resolve(activity.javaClass))?.takeIf { it.player == activity.javaClass }?.let(::Api)
        }
    }

    /** The caller supplies the positive ID for its current, verified playback selection. */
    @MainThread
    fun read(songId: Long): HostLyricPayload? {
        if (songId <= 0 || Looper.myLooper() !== Looper.getMainLooper() || activity.isFinishing || activity.isDestroyed) {
            return null
        }
        return tryRead {
            val decor = activity.window?.peekDecorView()?.takeIf { it.isAttachedToWindow } ?: return@tryRead null
            api?.read(activity, decor, songId)
        }
    }

    // The hidden native view normally stays unbound until the user opens native lyrics.
    // The host also exposes a local-only lookup by ID. Check the page on both sides of I/O.
    @MainThread
    suspend fun readCached(songId: Long, awaitBinding: suspend () -> Unit): HostLyricPayload? {
        if (songId <= 0 || Looper.myLooper() !== Looper.getMainLooper()) return null
        val reader = api ?: return null
        fun current() = !activity.isFinishing && !activity.isDestroyed &&
            activity.window?.peekDecorView()?.isAttachedToWindow == true &&
            tryRead { reader.pageId(activity) } == songId
        if (!current()) {
            awaitBinding()
            if (!current()) return null
        }
        val payload = withContext(Dispatchers.IO) { tryRead { reader.readCached(songId) } }
        return payload?.takeIf { current() }
    }

    private class Api(private val types: Types) {
        // C2 (9.6.43), x2 (9.6.48), z2 (9.6.50). x2 is now the container, not the view.
        private val lyricView = types.player.declaredFields.single {
            !Modifier.isStatic(it.modifiers) && it.type == types.view
        }.apply { isAccessible = true }
        private val current = types.player.getter("getCurrentMusic", types.music)
        private val currentId = types.music.getter("getFilterMusicId", Long::class.javaPrimitiveType!!)
        private val state = types.view.getter("getLrcState", types.state)
        private val info = types.view.getter("getLyricInfo", types.info)
        private val bound = types.view.getter("getLyric", types.bound)
        private val boundInfo = types.bound.field("mLyricInfo", types.info)
        private val intrinsicOffset = types.bound.field("offsetTime", Long::class.javaPrimitiveType!!)
        private val userOffset = types.bound.getter("getUserLyricOffsetTime", Long::class.javaPrimitiveType!!)
        private val unscrolling = types.info.getter("isUnScrolling", Boolean::class.javaPrimitiveType!!)
        private val infoId = types.info.getter("getMusicId", Long::class.javaPrimitiveType!!)
        private val boundId = types.bound.getter("getMusicId", Long::class.javaPrimitiveType!!)
        private val rawId = types.raw.getter("getMusicId", Long::class.javaPrimitiveType!!)
        private val raw = types.info.getter("getRawData", types.raw)
        private val text = listOf("getLrc", "getYrc", "getLrcTranslateLyric", "getYrcTranslateLyric",
            "getLrcRomeLyric", "getYrcRomeLyric").map { types.raw.getter(it, String::class.java) }

        // f.x0 (9.6.48/50) and f.w0 (9.6.43) return a local LyricData or Lyric_Local_Miss.
        // Other overloads start loaders or accept paths; neither is a valid alternative.
        fun readCached(songId: Long): HostLyricPayload? {
            val cache = types.cache ?: return null
            val lookup = listOf("x0", "w0").mapNotNull { name ->
                tryRead { cache.getMethod(name, java.lang.Long.TYPE) }?.takeIf {
                    Modifier.isStatic(it.modifiers) && it.returnType == types.raw
                }
            }.singleOrNull() ?: return null
            val data = lookup.invoke(null, songId) ?: return null
            if (data.javaClass != types.raw || rawId.invoke(data) != songId) return null
            val kind = types.raw.getter("getLyricInfoType", types.state).invoke(data) as? Enum<*>
            // LyricInfo normalizes the raw unset sentinel (-1) to zero. Do not present
            // a cache entry with a nonzero offset on an unshifted playback timeline.
            if (kind?.name !in setOf("Lyric_Loaded_Or_Update", "Lyric_In_Local") ||
                types.raw.getter("isLyricValid", java.lang.Boolean.TYPE).invoke(data) != true ||
                types.raw.getter("getLyricUserOffset", java.lang.Long.TYPE).invoke(data) !in setOf(-1L, 0L)) return null
            val local = payload(data) ?: return null
            if (hasOffset(local.lrc) || hasOffset(local.yrc)) return null
            return local
        }

        private fun payload(data: Any): HostLyricPayload? {
            val lines = text.map { (it.invoke(data) as? String).orEmpty() }
            if (lines.sumOf { it.length.toLong() } > MAX_CHARS || (lines[0].isBlank() && lines[1].isBlank())) return null
            return HostLyricPayload(lines[0], lines[1], lines[2], lines[3], lines[4], lines[5])
        }

        fun read(activity: Activity, decor: View, songId: Long): HostLyricPayload? {
            val view = lyricView.get(activity) as? View ?: return null
            if (view.javaClass != types.view && view.javaClass != types.playerView) return null
            // The original root may be INVISIBLE in PlayerSlot; it must still belong to this window.
            if (!view.isAttachedToWindow || view.rootView !== decor || !showing(view) || pageId(activity) != songId) return null
            val lyric = bound.invoke(view) ?: return null
            if (lyric.javaClass != types.bound && lyric.javaClass != types.playerLyric) return null
            val metadata = info.invoke(view) ?: return null
            // The loader sets LyricView.mLyricInfo before binding; a previous render may remain.
            if (metadata.javaClass != types.info || boundInfo.get(lyric) !== metadata ||
                boundId.invoke(lyric) != songId || infoId.invoke(metadata) != songId || unscrolling.invoke(metadata) != false) {
                return null
            }
            val offset = intrinsicOffset.getLong(lyric)
            // CommonLyric adds both offsets to player time; AMLL currently projects unshifted text.
            if (offset == Long.MIN_VALUE || userOffset.invoke(lyric) != -offset) return null
            val data = raw.invoke(metadata) ?: return null
            if (data.javaClass != types.raw || rawId.invoke(data) != songId) return null
            val payload = payload(data) ?: return null
            if (lyricView.get(activity) !== view || !showing(view) || bound.invoke(view) !== lyric ||
                info.invoke(view) !== metadata || pageId(activity) != songId) return null
            return payload
        }

        fun pageId(activity: Activity) = current.invoke(activity)?.let { currentId.invoke(it) as? Long }

        private fun showing(view: View) = (state.invoke(view) as? Enum<*>)?.name == "Lyric_Showing"
    }

    private companion object {
        const val MAX_CHARS = 512 * 1024L // Total UTF-16 code units handed to the decoder, including sidecars.
        val offsetTag = Regex("""\[offset\s*:\s*([^]\r\n]*)]""", RegexOption.IGNORE_CASE)
        fun hasOffset(text: String) = offsetTag.findAll(text).any { it.groupValues[1].trim().toLongOrNull() != 0L }

        fun resolve(player: Class<out Activity>): Types? {
            if (player.name != "$HOST_CODE.activity.PlayerActivity") return null
            val loader = checkNotNull(player.classLoader)
            fun type(name: String) = loader.loadClass("$HOST_CODE.$name")
            return Types(player, type("ui.LyricView").asSubclass(View::class.java), type("meta.MusicInfo"),
                type("meta.LyricInfo"), type("meta.LyricInfo\$LyricInfoType"), type("meta.LyricData"),
                type("meta.CommonLyric"), type("module.lyric.view.PlayerLyricView").asSubclass(View::class.java),
                type("module.lyric.meta.PlayerLyric"), tryRead { type("module.lyric.f") })
        }

        fun Class<*>.getter(name: String, result: Class<*>) = getMethod(name).apply {
            check(!Modifier.isStatic(modifiers) && returnType == result)
        }

        fun Class<*>.field(name: String, result: Class<*>) = getDeclaredField(name).apply {
            check(!Modifier.isStatic(modifiers) && type == result)
            isAccessible = true
        }

        inline fun <T> tryRead(read: () -> T): T? = try {
            read()
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        }
    }
}
