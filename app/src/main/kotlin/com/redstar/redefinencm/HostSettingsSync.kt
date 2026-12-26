package com.redstar.redefinencm

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.ShortcutManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Process-scoped. At cold start wait only briefly for the rule used by startup hooks and
 * navigation; a sleeping or blocked module must never hold up the host indefinitely. */
internal class HostSettingsSync(private val app: Context, private val module: ApplicationInfo) {
    private val worker = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "NcmSettings").apply { isDaemon = true } }
    private val pending = AtomicBoolean()
    private val snapshot = SettingsSnapshot(app)
    private val handler = Handler(Looper.getMainLooper())
    private val resolver = app.contentResolver
    private var observing = false
    private var revision = -1L
    private var needsReport = false
    private var store: SlimStore? = null
    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) = request()
    }
    @Volatile var onChanged: (() -> Unit)? = null

    fun start() {
        val initial = worker.submit { refresh() }
        // On timeout the same request can still update the cache for later pages.
        runCatching { initial.get(150, TimeUnit.MILLISECONDS) }.getOrNull()
    }

    fun attach(live: SlimStore) {
        live.onDiscovery = ::scheduleReport
        live.bottomTabs.onDiscovery = ::scheduleReport
        worker.execute {
            store = live
            if (revision >= 0) {
                live.reload()
                scheduleReport()
            }
        }
    }

    private fun scheduleReport() {
        if (!pending.compareAndSet(false, true)) return
        worker.schedule({
            pending.set(false)
            val live = store ?: return@schedule
            if (revision < 0) return@schedule
            needsReport = true
            safely {
                call("report", snapshot.report(live, revision))
                needsReport = false
            }
        }, 300, TimeUnit.MILLISECONDS)
    }

    fun request() { worker.execute { refresh() } }

    private fun refresh() = safely {
        val data = call("read", null)
        val next = data.getLong("revision", -1)
        if (next < 0) return@safely
        if (next == revision) {
            if (needsReport) scheduleReport()
            return@safely
        }
        snapshot.applyToHost(data)
        revision = next
        store?.let {
            it.reload()
            handler.post { onChanged?.invoke() }
            scheduleReport()
        }
    }

    private fun call(method: String, extras: Bundle?): Bundle {
        // Recheck the authority even after observing: the user might have replaced the module.
        val provider = checkNotNull(app.packageManager.resolveContentProvider(checkNotNull(settingsUri.authority), 0))
        check(module.packageName == BuildConfig.APPLICATION_ID && provider.packageName == module.packageName &&
            !provider.exported && provider.applicationInfo?.uid == module.uid &&
            provider.applicationInfo?.sourceDir == module.sourceDir)
        if (!observing) {
            runCatching { resolver.takePersistableUriPermission(settingsUri, READ_SETTINGS) }.getOrNull()
            observing = runCatching { resolver.registerContentObserver(settingsUri, false, observer) }.isSuccess
        }
        return checkNotNull(resolver.acquireUnstableContentProviderClient(settingsUri)?.use {
            it.call(method, null, extras)
        }) { "Module did not respond" }
    }

    private inline fun safely(block: () -> Unit) {
        try { block() } catch (e: Exception) {
            Log.w(TAG, "Settings unavailable (${e.javaClass.simpleName}); open RedefineNCM or allow auto-start")
        }
    }
}

/** Do not replace the host's list or disable an unrelated shortcut with a colliding ID. */
internal fun removeLegacyShortcut(app: Context) {
    val manager = app.getSystemService(ShortcutManager::class.java) ?: return
    val id = "redefinencm.settings"
    fun retired(shortcut: android.content.pm.ShortcutInfo) = shortcut.id == id && shortcut.isEnabled &&
        !shortcut.isImmutable && shortcut.intent?.action == "${app.packageName}.REDEFINE_SETTINGS" &&
        shortcut.intent?.component?.packageName == app.packageName
    if (manager.dynamicShortcuts.any(::retired)) manager.removeDynamicShortcuts(listOf(id))
    if (manager.pinnedShortcuts.any(::retired)) manager.disableShortcuts(listOf(id), "请打开 RedefineNCM 独立设置")
}
