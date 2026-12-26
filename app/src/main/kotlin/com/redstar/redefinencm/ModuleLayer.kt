package com.redstar.redefinencm

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.leejlredstar.redefinencm.kmp.ui.theme.RedefineNCMTheme
import kotlinx.coroutines.CoroutineExceptionHandler

/** The host and the module may both ship AndroidX, but their classes and R values are unrelated. */
private class ModuleContext(base: Context, private val module: Resources) :
    ContextThemeWrapper(base, android.R.style.Theme_Material_NoActionBar) {
    override fun getResources() = module
    override fun getAssets() = module.assets
    override fun getClassLoader(): ClassLoader = checkNotNull(ModuleContext::class.java.classLoader)
    private val ownTheme by lazy {
        module.newTheme().apply { applyStyle(android.R.style.Theme_Material_NoActionBar, true) }
    }
    override fun getTheme(): Resources.Theme = ownTheme
}

/** One composition per visible surface. The host decor never receives an AndroidX owner or tag. */
internal class ModuleLayer(activity: Activity, resources: Resources, onFailure: (Throwable) -> Unit) :
    SavedStateRegistryOwner, ViewModelStoreOwner, AutoCloseable {
    override val lifecycle = LifecycleRegistry(this)
    override val viewModelStore = ViewModelStore()
    private val registry = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = registry.savedStateRegistry
    val view = ComposeView(ModuleContext(activity, resources))
    private val recomposer: Recomposer
    private var closed = false

    init {
        registry.performAttach()
        registry.performRestore(null)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.isSaveEnabled = false
        view.isSaveFromParentEnabled = false
        view.isClickable = true // Empty space within the slot must not activate its parent.
        lifecycle.currentState = Lifecycle.State.CREATED
        val failures = CoroutineExceptionHandler { _, error ->
            // Finish unwinding the composition before removing views. Never handle a later
            // window's failure on the strength of an already disposed recomposer.
            Handler(Looper.getMainLooper()).post { if (!closed) onFailure(error) }
        }
        recomposer = view.createLifecycleAwareWindowRecomposer(failures, lifecycle)
        view.setParentCompositionContext(recomposer)
    }

    fun render(content: @Composable () -> Unit) {
        check(!closed)
        lifecycle.currentState = Lifecycle.State.RESUMED
        view.setContent { RedefineNCMTheme(content = content) }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            lifecycle.currentState = Lifecycle.State.DESTROYED
        } finally {
            recomposer.cancel()
            try {
                view.disposeComposition()
            } finally {
                // Even a failed composition must never leave a clickable transparent layer.
                view.isClickable = false
                try { (view.parent as? ViewGroup)?.removeView(view) } finally { viewModelStore.clear() }
            }
        }
    }
}
