// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit v1
package com.redstar.settings

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.DeadObjectException
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal const val THEME = "redstar.theme"
internal const val LAUNCHER = "redstar.launcher"

internal data class ModuleInfo(
    val pkg: String, val label: String, val version: String, val icon: Bitmap?, val monochrome: Boolean = false,
)

internal fun Context.moduleInfo(app: ApplicationInfo): ModuleInfo {
    val pm = packageManager
    val name = app.loadLabel(pm).toString().lineSequence().first().take(60).ifBlank { app.packageName }
    val drawable = try {
        pm.getDrawable(app.packageName, app.icon, app) ?: app.loadIcon(pm)
    } catch (_: RuntimeException) { null }
    val symbol = if (Build.VERSION.SDK_INT >= 33) (drawable as? AdaptiveIconDrawable)?.monochrome else null
    val icon = try { (symbol ?: drawable)?.toBitmap(128, 128) } catch (_: RuntimeException) { null }
    return ModuleInfo(app.packageName, name, pm.getPackageInfo(app.packageName, 0).versionName.orEmpty(),
        icon, monochrome = symbol != null)
}

internal data class Setting(
    val key: String, val type: String, val group: String, val title: String, val summary: String,
    val value: String, val enabled: Boolean, val options: List<Pair<String, String>>, val limit: Int,
)

internal data class Page(
    val status: String, val summary: String, val guide: String, val rows: List<Setting>, val statusConfirmed: Boolean,
)

internal class ModuleUnavailable(pkg: String) : IllegalStateException("Cannot reach $pkg")

// A synchronous Binder call cannot be interrupted by coroutine cancellation. Bound the wait
// on a separately owned job instead, and keep the per-module lock until the call really ends.
internal suspend fun <T : Any> CoroutineScope.awaitProvider(
    pkg: String, timeoutMs: Long = 5_000, block: suspend () -> T,
): T {
    val pending = async { block() }
    return try {
        withTimeoutOrNull(timeoutMs) { pending.await() } ?: throw ModuleUnavailable(pkg)
    } finally {
        pending.cancel()
    }
}

/** Treat a page as data. No deserialization of app classes, code, links or arbitrary Intents. */
internal fun decodePage(json: String): Page {
    require(json.length <= 200_000)
    val page = JSONObject(json)
    require(page.getInt("api") == 1)
    val keys = mutableSetOf<String>()
    val rows = page.getJSONArray("rows")
    require(rows.length() <= 512)
    val values = List(rows.length()) { i ->
        val row = rows.getJSONObject(i)
        val type = row.getString("type")
        val key = if (type == "note") "#note:$i" else row.getString("key")
        require(key.length in 1..160 && keys.add(key))
        val value = row.optString("value")
        val limit = row.optInt("limit", 0)
        val choices = if (type == "choice") row.getJSONArray("options") else JSONArray()
        require(choices.length() <= 100)
        val options = List(choices.length()) { j ->
            val pair = choices.getJSONArray(j)
            pair.getString(0) to pair.getString(1)
        }
        when (type) {
            "toggle" -> require(value == "true" || value == "false")
            "choice" -> require(options.any { it.first == value } && options.distinctBy { it.first }.size == options.size)
            "text" -> require(limit in 1..4096 && value.length <= limit)
            "note", "reset" -> require(value.isEmpty())
            else -> error("Unknown field")
        }
        Setting(key, type, row.getString("group"), row.getString("title"), row.optString("summary"),
            value, row.optBoolean("enabled", false), options, limit)
    }
    return Page(page.getString("status"), page.getString("summary"), page.getString("guide"), values,
        statusConfirmed = page.opt("statusConfirmed") == true)
}

internal fun request(context: Context, pkg: String, key: String? = null, value: String? = null): Page {
    val authority = "$pkg.redstar.settings"
    val pm = context.packageManager
    val owner = requireNotNull(pm.resolveContentProvider(authority, 0))
    val info = requireNotNull(owner.applicationInfo)
    if (owner.packageName != pkg || !owner.exported ||
        pm.checkSignatures(info.uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
        throw SecurityException("Untrusted settings provider")
    }
    val uri = Uri.parse("content://$authority")
    val resolver = context.contentResolver
    fun call(method: String, arg: String? = null, extras: Bundle? = null): String? {
        // An unstable client keeps a module crash from taking down its caller.
        return try {
            val client = resolver.acquireUnstableContentProviderClient(uri) ?: throw ModuleUnavailable(pkg)
            client.use {
                client.call(method, arg, extras)?.getString("page")
            }
        } catch (_: DeadObjectException) { null }
    }
    fun read() = decodePage(checkNotNull(call("read") ?: call("read")) { "$pkg returned no settings" })
    if (key == null) return read()
    val body = call("write", key, Bundle().apply { putString("value", requireNotNull(value)) })
    if (body != null) return decodePage(body)
    // The write may have been applied. Never replay it (particularly a reset); confirm by reading.
    val current = read()
    check(current.rows.any { it.key == key && it.type != "reset" && it.value == value })
    return current
}

/** Serialize each module's own reads and edits. A stalled module must not block another. */
internal class SettingsModel(private val app: Application) : AndroidViewModel(app) {
    private val gates = mutableMapOf<String, Mutex>()
    private var generation = 0
    private var listening: String? = null
    private var invalidated = false
    var unavailable by mutableStateOf(false)
        private set
    var savedKey by mutableStateOf<String?>(null)
        private set
    var target by mutableStateOf("")
        private set
    var page by mutableStateOf<Page?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    /** Subscribe before reading, so even a fast client ACK cannot fall between the two. */
    fun observe(pkg: String): () -> Unit {
        listening = pkg
        invalidated = false
        var active = true
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (!active || listening != pkg || target != pkg) return
                if (busy) invalidated = true else load(pkg)
            }
        }
        val resolver = app.contentResolver
        val registered = try {
            resolver.registerContentObserver(Uri.parse("content://$pkg.redstar.settings"), false, observer)
            true
        } catch (_: RuntimeException) { false } // Older modules still refresh on resume.
        return {
            active = false
            if (listening == pkg) listening = null
            if (registered) resolver.unregisterContentObserver(observer)
        }
    }

    fun load(pkg: String) {
        if (pkg != target) {
            target = pkg
            page = null
            savedKey = null
        }
        submit(pkg)
    }

    fun change(pkg: String, key: String, value: String) {
        if (pkg != target || busy) return
        savedKey = null
        submit(pkg, key, value)
    }

    fun clearSavedKey() { savedKey = null }

    private fun submit(pkg: String, key: String? = null, value: String? = null) {
        val ticket = ++generation
        val gate = gates.getOrPut(pkg) { Mutex() }
        busy = true
        error = null
        unavailable = false
        invalidated = false
        viewModelScope.launch {
            try {
                val result = viewModelScope.awaitProvider(pkg) {
                    gate.withLock {
                        if (key == null && ticket != generation) throw CancellationException("Superseded read")
                        withContext(Dispatchers.IO) { request(app, pkg, key, value) }
                    }
                }
                if (pkg == target && key != null) savedKey = key
                if (ticket == generation) page = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ticket == generation) {
                    unavailable = key == null && e is ModuleUnavailable
                    error = when {
                        key != null -> "未能确认保存结果，请刷新后核对，勿重复提交。"
                        e is ModuleUnavailable -> "系统未能启动模块。请打开独立设置后返回，或在系统设置中允许该模块自启动。"
                        e is SecurityException -> "无法访问设置。请检查应用签名与授权。"
                        else -> "暂时无法读取设置，请确认模块仍已安装并支持当前接口。"
                    }
                    if (key == null) page = null
                }
            } finally {
                if (ticket == generation) {
                    busy = false
                    if (invalidated && listening == pkg && error == null) load(pkg)
                }
            }
        }
    }
}
