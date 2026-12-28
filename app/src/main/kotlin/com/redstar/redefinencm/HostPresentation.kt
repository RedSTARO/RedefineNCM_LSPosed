package com.redstar.redefinencm

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ViewFlipper
import com.redstar.redefinencm.playback.Selection
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

private inline fun <T> hostValue(block: () -> T): T? = try {
    block()
} catch (_: Exception) { null } catch (_: LinkageError) { null }

/** Read-only host player presentation. Access on the main thread, like the host's own timer.
 *  Obfuscated utility and accessor names move between builds; resolve each by its signature
 *  from the current or a previous name so one build cannot break the whole adaptation. */
internal class HostPresentation(
    private val activity: Activity,
    service: Class<*>? = hostValue { activity.javaClass.classLoader!!.loadClass("$HOST_CODE.service.MainProcessPlayService") },
    client: Class<*>? = hostValue { resolveClient(activity.javaClass.classLoader) },
    lyricClock: Class<*>? = hostValue { activity.javaClass.classLoader!!.loadClass("$HOST_CODE.module.lyric.j") },
) {
    /** Artwork is borrowed from the host. Copy it before retaining it; never recycle the original. */
    data class Sample(
        val songId: Long,
        val positionMs: Long?,
        val durationMs: Long?,
        val playing: Boolean?,
        val artwork: Bitmap?,
        val title: String? = null,
        val artist: String? = null,
    )

    private val current = hostValue { service?.getMethod("getPlayingMusicInfo") }
    private val id = hostValue { current?.returnType?.getMethod("getFilterMusicId") }
    private val currentId = hostValue { service?.getMethod("getPlayingMusicInfoFilterId") }
    private val duration = hostValue { current?.returnType?.getMethod("getDuration") }
    private val name = hostValue { current?.returnType?.getMethod("getMusicName") }
    private val singer = hostValue { current?.returnType?.getMethod("getSingerName") }
    private val player = hostValue { client?.let(::selfGetter)?.invoke(null) }
    private val uiMusic = hostValue { client?.let(::uiMusicGetter) }
    private val time = hostValue { client?.getMethod("getCurrentTime") }
    private val playing = hostValue { client?.getMethod("isPlaying") }
    private val timer = hostValue { client?.let(::timerGetter) }
    private val cover = hostValue { current?.let { Cover(activity.javaClass, it.returnType) } }
    private val binding by lazy(LazyThreadSafetyMode.NONE) {
        hostValue { if (service != null && current != null) PageBinding(activity.javaClass, service, current.returnType) else null }
    }
    private var bound: Selection? = null

    // A merged-service player can update the shared store without delivering event 51 to
    // this activity. Use the page's own typed receiver, never write its currentMusic field.
    fun bindIfMissing(selection: Selection, sample: Sample) {
        if (bound == selection || selection.session <= 0 || sample.playing == null) return
        val position = sample.positionMs ?: return
        val length = sample.durationMs ?: return
        if (position !in 0L..length || length !in 1L..Int.MAX_VALUE.toLong()) return
        hostValue {
            val api = binding ?: return@hostValue
            val song = current?.invoke(null) ?: return@hostValue
            if (id?.invoke(song) != sample.songId || uiId() != sample.songId || currentId?.invoke(null) != sample.songId) return@hostValue
            if (api.hasSong(activity, sample.songId)) {
                bound = selection
                return@hostValue
            }
            if (!api.matchesStore(activity, song, sample.songId)) return@hostValue
            val event = api.event(song, position.toInt(), length.toInt())
            if (currentId.invoke(null) != sample.songId || uiId() != sample.songId) return@hostValue
            bound = selection
            api.deliver(activity, event)
        }
    }

    private class PageBinding(host: Class<*>, service: Class<*>, music: Class<*>) {
        private val page = host.getMethod("getCurrentMusic")
        private val filterId = music.getMethod("getFilterMusicId")
        private val program = music.getMethod("isRawBizTypeProgram")
        // k0 returned the redux page state; the accessor name moves between builds.
        private val state = host.methods.firstOrNull { it.name == "k0" &&
            it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) }?.takeIf {
            runCatching { it.returnType.getMethod("getMusicInfoState") }.getOrNull() != null
        } ?: host.methods.firstOrNull { it.name == "e0" &&
            it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) }?.takeIf {
            runCatching { it.returnType.getMethod("getMusicInfoState") }.getOrNull() != null
        } ?: host.methods.firstOrNull {
            it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) &&
                runCatching { it.returnType.getMethod("getMusicInfoState") }.getOrNull() != null
        } ?: error("No page state accessor on $host")
        private val info = state.returnType.getMethod("getMusicInfoState")
        private val matchedId = info.returnType.getMethod("getMatchedMusicId")
        private val musicId = info.returnType.getMethod("getMusicId")
        // Same BasePlayerManager method as MainProcessPlayService.isMusicDownloaded.
        // ai0.p0.Q0 also takes MusicInfo but checks isLocalMusic, not the download flag.
        private val downloaded = listOf("un0.j" to "O0", "jo0.j" to "Q0").firstNotNullOfOrNull { (type, name) ->
            slimSignature { host.classLoader!!.loadClass(type).slimMethod(name, java.lang.Boolean.TYPE, music, static = true) }
        }
        private val paused = service.getMethod("isPlayingPausedByUserOrStopped")
        private val playing = service.getMethod("isRealPlaying")
        private val playType = service.getMethod("getPlayType")
        // The typed receiver lives on the page superclass; its obfuscated name is not stable.
        private val receive = generateSequence(host.superclass) { it.superclass }
            .mapNotNull { superclass -> superclass.declaredMethods.firstOrNull {
                it.name == "onTypedMusicInfo" && it.returnType == Void.TYPE &&
                    it.parameterTypes.contentEquals(arrayOf(Integer.TYPE, Integer.TYPE, Any::class.java))
            }?.also { it.isAccessible = true } }.first()

        fun hasSong(activity: Activity, id: Long) = page.invoke(activity)?.let { filterId.invoke(it) } == id

        fun matchesStore(activity: Activity, song: Any, id: Long): Boolean {
            if (program.invoke(song) != false) return false
            val item = info.invoke(state.invoke(activity)) ?: return false
            val matched = matchedId.invoke(item) as Long
            return (if (matched > 0) matched else musicId.invoke(item)) == id
        }

        fun event(song: Any, ms: Int, length: Int) = arrayOf(song, ms, length, downloaded?.invoke(null, song) ?: false,
            paused.invoke(null) == false, playing.invoke(null), SystemClock.elapsedRealtime())

        fun deliver(activity: Activity, event: Array<Any?>) {
            receive.invoke(activity, 0, playType.invoke(null), event)
        }
    }
    private val lyricTicks by lazy(LazyThreadSafetyMode.NONE) { hostValue { lyricClock?.let(::LyricTicks) } }

    fun read(): Sample? = hostValue {
        val song = current?.invoke(null) ?: return null
        val key = id?.invoke(song) as? Long ?: return null
        if (key <= 0) return null
        val length = hostValue { (duration?.invoke(song) as? Int)?.toLong() }?.takeIf { it > 0 }
        val matches = uiId() == key
        val position = if (matches) timerPosition()?.takeIf { length == null || it <= length } else null
        val active = if (matches) hostValue { playing?.invoke(player) as? Boolean } else null
        val bitmap = hostValue { cover?.read(activity, song) }
        val title = hostValue { name?.invoke(song) as? String }
        val artist = hostValue { singer?.invoke(song) as? String }
        if (currentId?.invoke(null) != key) return null
        Sample(key, position, length, active, bitmap, title, artist)
    }

    private fun uiId() = hostValue { uiMusic?.invoke(player)?.let { id?.invoke(it) as? Long } }

    private companion object {
        /** The player client singleton moved between utility names; keep the class that still
         *  exposes the static self getter both builds use. */
        fun resolveClient(loader: ClassLoader): Class<*>? {
            for (name in listOf("$HOST_CODE.utils.wj", "$HOST_CODE.utils.vj")) {
                val type = runCatching { loader.loadClass(name) }.getOrNull() ?: continue
                if (type.declaredMethods.any {
                        Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == type
                    }) {
                    return type
                }
            }
            return null
        }

        fun selfGetter(client: Class<*>): java.lang.reflect.Method =
            client.declaredMethods.firstOrNull {
                Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == client
            } ?: error("No self getter on $client")

        /** h6 returned the UI's current music; the obfuscated name moves with the client.
         *  Identify it by the id accessor both music models expose, not by one model name. */
        fun uiMusicGetter(client: Class<*>): java.lang.reflect.Method {
            val candidates = client.methods.filter {
                it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) && it.returnType != client &&
                    runCatching { it.returnType.getMethod("getFilterMusicId") }.getOrNull()
                        ?.returnType == java.lang.Long.TYPE
            }
            return candidates.firstOrNull { it.name == "h6" } ?: candidates.firstOrNull { it.name == "j6" }
                ?: candidates.singleOrNull() ?: error("No UI music getter on $client")
        }

        /** w returned the progress timer; find the type that still adds and removes one listener. */
        fun timerGetter(client: Class<*>): java.lang.reflect.Method {
            val named = client.methods.firstOrNull {
                it.name == "w" && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers)
            }
            if (named != null) return named
            return client.methods.firstOrNull { candidate ->
                candidate.parameterCount == 0 && !Modifier.isStatic(candidate.modifiers) &&
                    candidate.returnType != Any::class.java &&
                    runCatching {
                        val type = candidate.returnType
                        val add = type.methods.single { it.name == "c" && it.parameterCount == 1 }
                        val listener = add.parameterTypes.single()
                        listener.isInterface && type.getMethod("b", listener) != null &&
                            listener.getMethod("a", Integer.TYPE, Integer.TYPE, java.lang.Boolean.TYPE) != null
                    }.getOrDefault(false)
            } ?: error("No progress timer getter on $client")
        }
    }

    // wj.getCurrentTime reads MainProgressPlayerTimer.f, also used by NetEase's lyric UI.
    // The similarly named static service method can take a native player lock instead.
    private fun timerPosition() = hostValue { (time?.invoke(player) as? Int)?.toLong() }?.takeIf { it >= 0 }

    fun positionMs(songId: Long): Long? = hostValue {
        if (songId <= 0 || uiId() != songId) return null
        timerPosition()?.takeIf { currentId?.invoke(null) == songId }
    }

    /** NetEase's song-keyed lyric updater receives the active clock from the UI timer or
     * directly from the service in the merged-process configuration. No audio lock or timer changes. */
    fun observeLyricPosition(songId: Long, onPosition: (Long) -> Unit): AutoCloseable? =
        observeLyricClock(songId) { ms, _, _ -> onPosition(ms) }

    fun observeLyricClock(songId: Long, onPosition: (Long, Long, Float) -> Unit): AutoCloseable? = hostValue {
        if (songId <= 0 || currentId == null || Looper.myLooper() !== Looper.getMainLooper()) return null
        lyricTicks?.listen(songId) { ms, sampledAt, speed ->
            if (currentId.invoke(null) == songId) onPosition(ms, sampledAt, speed)
        }
    }

    /** mi0.q.c adds a listener, b removes only that listener. Never start or change the timer. */
    fun observePosition(onPosition: (Long, Long) -> Unit): AutoCloseable? = hostValue {
        if (Looper.myLooper() !== Looper.getMainLooper()) return null
        val getter = timer ?: return null
        val source = getter.invoke(player) ?: return null
        val add = getter.returnType.methods.single { it.name == "c" && it.parameterCount == 1 }
        val type = add.parameterTypes.single()
        val remove = getter.returnType.getMethod("b", type)
        val tick = type.getMethod("a", Integer.TYPE, Integer.TYPE, java.lang.Boolean.TYPE)
        val main = Handler(Looper.getMainLooper())
        var callback: ((Long, Long) -> Unit)? = onPosition
        val listener = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "RedefineNCM.Position"
                else -> {
                    if (method == tick && Looper.myLooper() === main.looper && callback != null) hostValue dispatch@{
                        val ms = args!![0] as Int
                        val total = args[1] as Int
                        val key = uiId() ?: return@dispatch
                        if (ms >= 0 && (total <= 0 || ms <= total) && key > 0 && currentId?.invoke(null) == key) {
                            // Do not invoke consumers while the host is iterating its ArrayList.
                            main.post {
                                hostValue {
                                    if (callback != null && uiId() == key && currentId.invoke(null) == key) {
                                        callback?.invoke(key, ms.toLong())
                                    }
                                }
                            }
                        }
                    }
                    null
                }
            }
        }
        add.invoke(source, listener)
        AutoCloseable {
            if (callback != null) {
                callback = null
                hostValue { remove.invoke(source, listener) }
            }
        }
    }

    private class LyricTicks(type: Class<*>) {
        private val callbackType = type.classLoader!!.loadClass("${type.name}\$a").also { check(it.isInterface) }
        private val instance = type.getMethod("c").also {
            check(Modifier.isStatic(it.modifiers) && it.returnType == type)
        }
        private val add = type.getMethod("b", java.lang.Long.TYPE, callbackType).also {
            check(!Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE)
        }
        private val remove = type.getMethod("h", callbackType).also {
            check(!Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE)
        }
        private val tick = callbackType.getMethod("onLrcTimerUpdate", Integer.TYPE, java.lang.Long.TYPE,
            java.lang.Long.TYPE).also { check(it.returnType == Void.TYPE) }
        // 9.6.43 j.k(IJJF) stores rate before posting to main. j.d() only reads that field.
        private val rate = hostValue { type.getMethod("d").takeIf {
            it.returnType == java.lang.Float.TYPE && !Modifier.isStatic(it.modifiers)
        } }
        // Newer builds may deliver the clock without the song-keyed argument; keep both
        // overloads so the keyless delivery still advances the same timeline.
        private val tick3 = callbackType.declaredMethods.firstOrNull {
            it.name == "onLrcTimerUpdate" && it.parameterCount == 3 &&
                it.parameterTypes[0] == Integer.TYPE
        }.also { check(it?.returnType == Void.TYPE) }
        private val tick2 = callbackType.declaredMethods.firstOrNull {
            it.name == "onLrcTimerUpdate" && it.parameterCount == 2 &&
                it.parameterTypes[0] == Integer.TYPE
        }.also { check(it?.returnType == Void.TYPE) }

        fun listen(songId: Long, onPosition: (Long, Long, Float) -> Unit): AutoCloseable? {
            val source = instance.invoke(null) ?: return null
            val main = Looper.getMainLooper()
            var callback: ((Long, Long, Float) -> Unit)? = onPosition
            var lastSampleAt = SystemClock.uptimeMillis()
            // The upstream updater keeps weak listeners and delivers this overload on main.
            val listener = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { proxy, method, args ->
                when (method.name) {
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "RedefineNCM.LyricPosition"
                    else -> {
                        val keyed = method == tick3
                        if ((keyed || method == tick2) && Looper.myLooper() === main && callback != null) hostValue {
                            val ms = args!![0] as Int
                            val sampledAt = if (keyed) args[2] as Long else args[1] as Long
                            if (ms >= 0 && (!keyed || args[1] == songId) && sampledAt >= lastSampleAt) {
                                lastSampleAt = sampledAt
                                val speed = hostValue { rate?.invoke(source) as? Float } ?: 1f
                                callback?.invoke(ms.toLong(), sampledAt, speed)
                            }
                        }
                        null
                    }
                }
            }
            add.invoke(source, songId, listener)
            return AutoCloseable {
                if (callback != null) {
                    callback = null
                    hostValue { remove.invoke(source, listener) }
                }
            }
        }
    }

    private class Cover(host: Class<*>, music: Class<*>) {
        // D4 returned the disc flipper; the accessor name and return type move between builds.
        private val disc = host.methods.filter {
            it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) &&
                ViewFlipper::class.java.isAssignableFrom(it.returnType)
        }.let { flippers ->
            flippers.firstOrNull { it.name == "D4" } ?: flippers.firstOrNull { it.name == "h4" }
                ?: flippers.singleOrNull() ?: error("No disc view accessor on $host")
        }
        private val album = music.getMethod("getAlbumCoverUrl")
        private val local = music.getMethod("getLocalAlbumCoverUrl")
        private val normalize by lazy {
            runCatching { host.classLoader!!.loadClass("lg2.c").getMethod("d", String::class.java) }.getOrNull()
        }

        fun read(activity: Activity, song: Any): Bitmap? {
            // PlayerActivity.a9/Lb → nj: only the current disc, never preloaded siblings.
            val page = (disc.invoke(activity) as? ViewFlipper)?.currentView as? ViewGroup ?: return null
            val image = page.getChildAt(0) as? ImageView ?: return null
            val tag = image.tag as? String ?: return null
            if (tag.isBlank()) return null
            // PlayerActivity$i0 sets this exact key on final bitmap delivery and clears it on
            // failure. A previous song's artwork can remain visible while the next is loading.
            val remote = (album.invoke(song) as? String).orEmpty()
            val path = (local.invoke(song) as? String).orEmpty()
            // The delivery hook keys the tag with the build's own path normalization. When that
            // helper moves between builds, accept the raw suffix and the bare remote as well.
            val keys = buildList {
                add(remote)
                if (path.isNotEmpty()) add(remote + (normalize?.invoke(null, path) as? String ?: path))
            }
            if (tag !in keys) return null
            val hierarchy = image.javaClass.getMethod("getHierarchy").invoke(image) ?: return null
            val actual = hierarchy.javaClass.getMethod("getActualImageDrawable").invoke(hierarchy) ?: return null
            val bitmap = when {
                actual is BitmapDrawable -> actual.bitmap
                actual.javaClass.name == "com.facebook.drawee.drawable.RoundedBitmapDrawable" ->
                    actual.javaClass.getDeclaredField("mBitmap").apply { isAccessible = true }.get(actual) as? Bitmap
                else -> null // Do not capture a placeholder, the player background or a video frame.
            }
            return bitmap?.takeUnless { it.isRecycled }
        }
    }
}
