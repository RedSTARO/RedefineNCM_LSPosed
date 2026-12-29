package com.redstar.redefinencm

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.Density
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
internal class ModuleLayer(
    private val activity: Activity,
    resources: Resources,
    restored: Bundle? = null,
    onFailure: (Throwable) -> Unit,
) :
    SavedStateRegistryOwner, ViewModelStoreOwner, AutoCloseable {
    override val lifecycle = LifecycleRegistry(this)
    override val viewModelStore = ViewModelStore()
    private val registry = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = registry.savedStateRegistry
    val view = ComposeView(ModuleContext(activity, resources))
    private val recomposer: Recomposer
    private var closed = false
    // The module resource APK belongs to the application, not necessarily to the display hosting
    // this activity. Keep asset resolution private, but use this window's density and font scale.
    private var configuration by mutableStateOf(Configuration(activity.resources.configuration))
    private var density by mutableStateOf(windowDensity())

    private fun windowDensity() = Density(activity.resources.displayMetrics.density, configuration.fontScale)

    fun configurationChanged() {
        if (closed) return
        configuration = Configuration(activity.resources.configuration)
        density = windowDensity()
    }

    init {
        registry.performAttach()
        registry.performRestore(restored)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        // The host can remove the old content during a fold before our next layout callback.
        // Retain its saveable registry until the slot snapshots it and closes this private owner.
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycle))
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
        view.setContent {
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalDensity provides density) {
                RedefineNCMTheme(content = content)
            }
        }
    }

    fun setResumed(resumed: Boolean) {
        if (!closed) lifecycle.currentState = if (resumed) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
    }

    fun saveState(): Bundle? {
        if (closed || !view.hasComposition) return null
        return Bundle().also { registry.performSave(it) }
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
