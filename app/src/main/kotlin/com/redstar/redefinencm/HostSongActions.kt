package com.redstar.redefinencm

import android.app.Activity
import android.view.View
import android.widget.ImageView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** The same typed page accessor is used for cold binding and for validating a gesture. */
internal fun Class<*>.playerPageState(): Method = methods.single {
    !Modifier.isStatic(it.modifiers) && !it.isBridge && it.parameterCount == 0 &&
        it.returnType.name == "$HOST_CODE.module.player.redux.meta.PlayerPageState"
}

// Never probe zero-argument methods by invoking them: the activity has both a factory
// and a getter returning PlayerStarComponent. A factory would rebind the native controls.
private fun Class<*>.component(name: String): Field = generateSequence(this) { it.superclass }
    .takeWhile { it != Activity::class.java }
    .flatMap { it.declaredFields.asSequence() }
    .single { !Modifier.isStatic(it.modifiers) && it.type.name == "$HOST_CODE.ui.component.$name" }
    .apply { isAccessible = true }

private fun Class<*>.getter(name: String, type: Class<*>) = getMethod(name).apply {
    check(!Modifier.isStatic(modifiers) && type.isAssignableFrom(returnType))
}

// The original album root stays INVISIBLE in PlayerSlot, so isShown() is always false.
// Only use the current component's own enabled button in this activity's attached window.
private fun Any?.buttonOf(activity: Activity): ImageView? = (this as? ImageView)?.takeIf {
    it.isAttachedToWindow && it.rootView === activity.window.peekDecorView() && it.isEnabled &&
        it.isClickable && it.hasOnClickListeners()
}

/** Resolve the source type from IPlayerMusicView, not an obfuscated package, field or ordinal.
 * Both native listeners check the *cover* component's animation lock, even on the lyrics page. */
internal class FavoriteApi(host: Class<*>) {
    private val owner = host.component("PlayerStarComponent")
    private val finished = owner.type.getter("isLikeAnimFinished", java.lang.Boolean.TYPE)
    private val button = owner.type.getter("getLikeBtn", ImageView::class.java)
    private val factory = host.methods.single {
        it.name == "getLikeBtnClickListener" && !Modifier.isStatic(it.modifiers) && !it.isBridge &&
            it.returnType == View.OnClickListener::class.java && it.parameterTypes.singleOrNull()?.isEnum == true
    }
    private val sources = factory.parameterTypes.single().enumConstants!!.filterIsInstance<Enum<*>>()
    private val vinyl = sources.single { it.name == "Vinyl" }
    private val lyric = sources.single { it.name == "Lyric" }

    fun target(activity: Activity): ImageView? {
        val component = owner.get(activity) ?: return null
        if (finished.invoke(component) != true) return null
        return button.invoke(component).buttonOf(activity)
    }

    fun change(activity: Activity, target: ImageView, lyrics: Boolean): Boolean {
        val handler = factory.invoke(activity, if (lyrics) lyric else vinyl) as? View.OnClickListener ?: return false
        handler.onClick(target)
        return true // submitted; read the result from PlayerOperatorState, never setStar()
    }
}

/** The native comment components bind different listeners (cover/lyrics). Their listener
 * already owns debounce, third-party interception, resource checks and the return route. */
internal class CommentsApi(host: Class<*>, lyrics: Boolean) {
    private val owner = host.component(if (lyrics) "LyricCommentComponent" else "PlayerCommentComponent")
    private val button = if (lyrics) null else owner.type.getter("getCommentBtn", ImageView::class.java)
    // The lyrics component exposes no getter. It owns exactly one image, unlike its container.
    private val lyricButton = if (!lyrics) null else owner.type.declaredFields.single {
        !Modifier.isStatic(it.modifiers) && ImageView::class.java.isAssignableFrom(it.type)
    }.apply { isAccessible = true }

    fun target(activity: Activity): ImageView? {
        val component = owner.get(activity) ?: return null
        val view = if (button != null) button.invoke(component) else checkNotNull(lyricButton).get(component)
        return view.buttonOf(activity)
    }
}
