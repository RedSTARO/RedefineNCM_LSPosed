package com.redstar.redefinencm

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.ImageView
import androidx.annotation.MainThread
import com.redstar.redefinencm.playback.Selection
import com.redstar.redefinencm.playback.TrackSnapshot
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

internal enum class PageAction { FAVORITE, QUEUE, COMMENTS, MODE, SHUFFLE_SETTINGS }

/** Host mode values in 9.6.43, not enum ordinals. Shuffle settings don't change this mode. */
internal enum class PlayMode(val value: Int, val label: String) {
    LIST_LOOP(1, "列表循环"), SHUFFLE(2, "随机播放"), SINGLE_LOOP(3, "单曲循环"),
    AI(4, "心动模式"), FOCUS(5, "专注模式"), SEQUENTIAL(6, "顺序播放"), INFINITE(7, "无限播放");

    companion object {
        fun from(value: Int?) = entries.firstOrNull { it.value == value }
    }
}

/** Only values cross into Compose. Unknown is not an unliked song. */
internal data class PageButtons(
    val selection: Selection,
    val favorite: Boolean?,
    val mode: PlayMode?,
    val canFavorite: Boolean,
    val canOpenQueue: Boolean,
    val canComment: Boolean,
    val canChangeMode: Boolean,
    // When a stopped controller has no metadata the displayed page has its own occurrence.
    val controller: Selection = selection,
    val songId: Long? = null,
    val canOpenShuffleSettings: Boolean = false,
) {
    fun allows(action: PageAction) = when (action) {
        PageAction.FAVORITE -> canFavorite && favorite != null
        PageAction.QUEUE -> canOpenQueue
        PageAction.COMMENTS -> canComment
        PageAction.MODE -> canChangeMode && mode != null
        PageAction.SHUFFLE_SETTINGS -> canChangeMode && mode == PlayMode.SHUFFLE && canOpenShuffleSettings
    }

    fun stillAllows(expected: PageButtons, action: PageAction): Boolean {
        if (action != PageAction.COMMENTS && action != PageAction.FAVORITE) return this == expected
        // Ignore unrelated mode/count changes, but never undo a like committed during verification.
        return songId != null && songId == expected.songId && selection == expected.selection &&
            controller == expected.controller && allows(action) && expected.allows(action) &&
            (action != PageAction.FAVORITE || favorite == expected.favorite)
    }
}

private inline fun <T> resolve(block: () -> T): T? = try {
    block()
} catch (_: Exception) { null } catch (_: LinkageError) { null }

/** A void instance command by name, or null when this build renamed or removed it.
 *  Later builds protect some commands, so declared methods join the public lookup. */
private fun attemptCommand(host: Class<*>, name: String, vararg params: Class<*>): Method? =
    generateSequence<Class<*>>(host) { it.superclass }
        .flatMap { type -> sequenceOf(
            runCatching { type.getMethod(name, *params) }.getOrNull(),
            runCatching { type.getDeclaredMethod(name, *params) }.getOrNull()) }
        .filterNotNull()
        .firstOrNull { !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE }
        ?.also { it.isAccessible = true }

private fun Class<*>.command(name: String, vararg args: Class<*>): Method =
    getMethod(name, *args).also { check(!Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE) }

private fun Class<*>.hostClass(name: String) = checkNotNull(classLoader).loadClass(name)

private class ModeApi(host: Class<*>) {
    // 9.6.43 cycles through P3 and syncs the icon with wf; 9.6.48 removes P3, cycles through
    // the public v3 and syncs with the optional Xe. One confirmed entry is dispatched once;
    // the host owns the asynchronous store change, so no synchronous re-check gates success
    // and a throw is not replayed against the other entry.
    private val cycle = attemptCommand(host, "P3") ?: attemptCommand(host, "v3")
        ?: error("No play mode cycle command on $host")
    private val hint = attemptCommand(host, if (cycle.name == "v3") "Xe" else "wf")

    fun change(activity: Activity): Boolean {
        val failure = runCatching { cycle.invoke(activity) }.exceptionOrNull()
        failure?.let {
            Log.w(TAG, "mode cycle threw", it)
            return false
        }
        // The post-switch icon sync is best effort; the store observer and this module's
        // own UI keep the icon correct when it is absent.
        runCatching { hint?.invoke(activity) }
        return true
    }
}

/** PlayerControlModeButton[New]Plugin.onViewCreated$lambda-2. The host owns
 * the sheet, its experiment flags, and all queue changes. Re-read flags only on long press. */
private class ShuffleSettingsApi(host: Class<*>, modern: Boolean) {
    private val manager = host.getMethod("getSupportFragmentManager").apply {
        check(!Modifier.isStatic(modifiers) && !returnType.isPrimitive)
    }
    // Both history class names exist in both APKs. Select the complete route by the
    // verified page accessor, not by class presence or a failed first invocation.
    private val history = host.hostClass("$HOST_CODE.module.playerlisthistory." + if (modern) "e3" else "d3")
    private val singleton = history.getField("a").apply { check(Modifier.isStatic(modifiers) && type == history) }
    private val options = history.getMethod("a").apply {
        check(!Modifier.isStatic(modifiers) && returnType == host.hostClass(if (modern) "lz0.b" else "a01.b"))
    }
    private val route = host.hostClass(if (modern) "ag0.b" else "kg0.b")
        .getMethod("k", String::class.java, Array<Any>::class.java).apply {
            check(Modifier.isStatic(modifiers) && returnType == Void.TYPE)
        }

    fun open(activity: Activity): Boolean {
        val fragments = manager.invoke(activity) ?: return false
        val flags = options.invoke(singleton.get(null)) ?: return false
        route.invoke(null, "showRandomPlayerlistSettingBottomSheet", arrayOf(activity, fragments, flags))
        return true
    }
}

/** Resolve through the player activity's loader, not the module's copy of
 * AndroidX/Kotlin. Cache method handles per activity, never a song, store, component or view. */
internal class HostPlayerButtons(private val activity: Activity, private val slim: SlimStore? = null) {
    private val api = resolve { Api(activity.javaClass) }
    private fun PageButtons.filtered() = if (canComment && slim?.off(56) == true) copy(canComment = false) else this

    @MainThread
    fun read(item: TrackSnapshot, controller: Selection = item.selection, lyrics: Boolean = false): PageButtons? =
        resolve { api?.read(activity, item, controller, lyrics)?.buttons?.filtered() }

    @MainThread
    fun observeMode(onChanged: () -> Unit): AutoCloseable? = resolve { api?.observeMode(onChanged) }

    // Resolve the live target on Main after the controller recheck. Never dispatch a second
    // time after a failure: the native callback may already have submitted the request.
    @MainThread
    fun request(item: TrackSnapshot, expected: PageButtons, action: PageAction, lyrics: Boolean): Boolean {
        val methods = api ?: return false
        if (item.selection != expected.selection || !expected.allows(action)) {
            Log.d(TAG, "button ${action} mismatch: same=${item.selection == expected.selection} " +
                "allows=${expected.allows(action)}")
            return false
        }
        val live = resolve { methods.read(activity, item, expected.controller, lyrics) } ?: return false
        if (!live.buttons.filtered().stillAllows(expected, action)) {
            Log.d(TAG, "button $action stale")
            return false
        }
        val submitted = resolve {
            when (action) {
                PageAction.FAVORITE -> methods.favorite?.change(activity, checkNotNull(live.heart), lyrics) == true
                PageAction.COMMENTS -> live.comment?.callOnClick() == true
                PageAction.QUEUE -> { checkNotNull(methods.queue).invoke(activity); true }
                PageAction.MODE -> methods.mode?.change(activity) == true
                PageAction.SHUFFLE_SETTINGS -> methods.shuffleSettings?.open(activity) == true
            }
        } == true
        Log.d(TAG, "button $action lyrics=$lyrics submitted=$submitted")
        return submitted // not an acknowledgement
    }

    private class Live(val heart: ImageView?, val comment: ImageView?, val buttons: PageButtons)

    private class Api(host: Class<*>) {
        private val current = host.getMethod("getCurrentMusic")
        private val currentId = current.returnType.getMethod("getFilterMusicId")
        private val page = host.playerPageState()
        private val music = page.returnType.getMethod("getMusicInfoState")
        private val musicId = music.returnType.getMethod("getMusicId")
        private val matchedId = music.returnType.getMethod("getMatchedMusicId")
        private val operator = resolve { page.returnType.getMethod("getPlayerOperatorState") }
        private val star = resolve { operator?.returnType?.getMethod("isStar") }
        private val hidden = resolve { operator?.returnType?.getMethod("getHideLikeAndCountView") }
        private val control = resolve { page.returnType.getMethod("getPlayerControlState") }
        private val playMode = resolve { control?.returnType?.getMethod("getPlayMode") }
        private val online = runCatching { host.getMethod("isNetworkActive") }.getOrNull()
        private val config = host.hostClass("$HOST_CODE.meta.AttachResourceKt")
            .getMethod("getConfig", current.returnType)
        private val hideActions = resolve { config.returnType.getMethod("getOperatorHide") }
        private val hideStar = resolve { config.returnType.getMethod("getStarHide") }
        private val hideComments = resolve { config.returnType.getMethod("getCommitHide") }
        private val disableList = resolve { config.returnType.getMethod("getDisableOpenPlayList") }

        // One unavailable feature must not make the others depend on a particular button plugin.
        val favorite = resolve { FavoriteApi(host) }
        private val comments = resolve { CommentsApi(host, lyrics = false) }
        private val lyricComments = resolve { CommentsApi(host, lyrics = true) }
        // PlayerActivity.l3 → za.showPlayerListDialog; the obfuscated name moves between builds.
        val queue = resolve {
            attemptCommand(host, "showPlayerListDialog") ?: attemptCommand(host, "S2")
        }
        val mode = resolve { ModeApi(host) }
        val shuffleSettings = resolve {
            if (page.name == "k0" || page.name == "e0") ShuffleSettingsApi(host, modern = page.name == "e0") else null
        }
        private val modeStore by lazy(LazyThreadSafetyMode.NONE) {
            resolve {
                if (control != null && playMode != null && operator != null && star != null)
                    ModeStore(host, page, control, playMode, operator, star) else null
            }
        }

        fun observeMode(onChanged: () -> Unit) = modeStore?.listen(onChanged)

        fun read(activity: Activity, item: TrackSnapshot, controller: Selection, lyrics: Boolean): Live? {
            val media = item.sample.media ?: return null
            val local = item.selection.session < 0
            if (controller.session <= 0 || item.selection.mediaId != media.id) return null
            if (local) {
                if (controller.mediaId != null || media.id != null || media.songId != null) return null
            } else if (item.selection != controller) return null
            val song = current.invoke(activity)
            val state = page.invoke(activity) ?: return null
            val info = music.invoke(state) ?: return null
            // Same precedence as MusicInfo.getFilterMusicId(). The store can trail a track change.
            val matched = matchedId.invoke(info) as Long
            val storeId = if (matched > 0) matched else musicId.invoke(info) as Long
            // A page-only snapshot contains no lookup key. The activity and its store must
            // independently name the same song; never infer it from the displayed labels.
            val hostId = song?.let { currentId.invoke(it) as Long }
            val id = (if (local) hostId else media.songId)?.takeIf { it > 0 }
            if (song != null && (id == null || hostId != id || storeId != id)) return null
            if (song == null && id != null && storeId > 0 && id != storeId) return null

            // On a cold start the mini bar may have metadata but PlayerActivity.currentMusic is
            // still null. 9.6.43 getConfig(null) returns NO_ATTACH_RESOURCE_CONFIG. Queue and mode
            // have their own host guards; never treat the empty page's star as a real song state.
            val flags = config.invoke(null, song) ?: return null
            val value = PlayMode.from(resolve { control?.invoke(state)?.let { playMode?.invoke(it) as? Int } })
            val canOpenQueue = queue != null && resolve { disableList?.invoke(flags) } == false
            val canChangeMode = value != null && mode != null
            val connected = song != null && resolve {
                hideActions?.invoke(flags) == false && (online == null || online.invoke(activity) == true)
            } == true
            val liked = resolve {
                val op = if (song != null) operator?.invoke(state) else null
                if (op != null && hidden?.invoke(op) == false) star?.invoke(op) as? Boolean else null
            }
            val heart = resolve {
                if (liked != null && connected && hideStar?.invoke(flags) == false) favorite?.target(activity) else null
            }
            val comment = resolve {
                if (connected && hideComments?.invoke(flags) == false)
                    (if (lyrics) lyricComments else comments)?.target(activity) else null
            }
            return Live(heart, comment, PageButtons(item.selection, liked, value,
                canFavorite = heart != null,
                canOpenQueue = canOpenQueue,
                canComment = comment != null,
                canChangeMode = canChangeMode,
                controller = controller, songId = hostId,
                canOpenShuffleSettings = canChangeMode && value == PlayMode.SHUFFLE && shuffleSettings != null,
            ))
        }
    }
}

/** Observe committed state, not the click. 9.6.48 renamed both the page and the store.
 * Keep each provider, store interface and getter together; never bind unrelated obfuscated APIs. */
private class ModeStore(
    host: Class<*>, page: Method, private val control: Method, private val playMode: Method,
    private val operator: Method, private val star: Method,
) {
    private val stateType = page.returnType
    private val modern = page.name == "e0"
    private val provider = host.hostClass(if (modern) "dm0.c" else "pm0.c").getMethod("b").apply {
        check(Modifier.isStatic(modifiers) && returnType.name == (if (modern) "pa2.l" else "wc2.l"))
    }
    private val function = host.hostClass("kotlin.jvm.functions.Function1").also { check(it.isInterface) }
    private val invoke = function.getMethod("invoke", Any::class.java)
    private val unit = host.hostClass("kotlin.Unit").getField("INSTANCE").get(null)
    private val add = provider.returnType.command("a", function)
    private val remove = provider.returnType.command("b", function)
    private val state = provider.returnType.getMethod(page.name).also {
        check(!Modifier.isStatic(it.modifiers) && it.returnType.isAssignableFrom(stateType))
    }

    fun listen(onChanged: () -> Unit): AutoCloseable? {
        val looper = Looper.getMainLooper()
        if (Looper.myLooper() !== looper) return null
        val main = Handler(looper)
        val store = provider.invoke(null) ?: return null
        fun values(root: Any?) = resolve {
            if (!stateType.isInstance(root)) return@resolve null
            val mode = control.invoke(root)?.let { playMode.invoke(it) as? Int }
            val liked = operator.invoke(root)?.let { star.invoke(it) as? Boolean }
            mode to liked
        }
        var previous = values(state.invoke(store)) ?: return null
        var notify: (() -> Unit)? = onChanged
        val refresh = Runnable { notify?.invoke() }
        val listener = Proxy.newProxyInstance(function.classLoader, arrayOf(function)) { proxy, method, args ->
            when {
                method == invoke -> {
                    if (Looper.myLooper() === looper && notify != null) {
                        val next = values(args?.firstOrNull())
                        if (next != null && previous != next) {
                            previous = next
                            main.removeCallbacks(refresh)
                            main.post(refresh)
                        }
                    }
                    unit
                }
                method.name == "equals" -> proxy === args?.firstOrNull()
                method.name == "hashCode" -> System.identityHashCode(proxy)
                method.name == "toString" -> "RedefineNCM.PlayMode"
                else -> null
            }
        }
        add.invoke(store, listener)
        return AutoCloseable {
            if (notify != null) {
                notify = null
                main.removeCallbacks(refresh)
                resolve { remove.invoke(store, listener) }
            }
        }
    }
}
