package com.redstar.redefinencm

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle

/** The same three file formats live in different app sandboxes. Only these keys cross the UID
 * boundary; in particular we never hand either process an unfiltered preferences map. */
internal class SettingsSnapshot(context: Context) {
    private val options = Options.preferences(context)
    private val slim = SlimStore.preferences(context)
    private val tabs = BottomTabs.preferences(context)
    private val sync = context.getSharedPreferences("ncm.sync", Context.MODE_PRIVATE)
    val revision get() = sync.getLong("revision", 0)
    val received get() = sync.getLong("received", -1)
    val seen get() = sync.getStringSet("seen", null).orEmpty()
    val disabledOnly get() = sync.getBoolean("disabledOnly", false)

    fun setFilter(disabled: Boolean) = sync.edit().putBoolean("disabledOnly", disabled).apply()
    fun changed() = sync.edit().putLong("revision", revision + 1).apply()

    // The module returns *only explicit settings* until the first successful migration. Editing
    // a single switch before opening NetEase must not reset existing host choices to defaults.
    fun read(): Bundle = Bundle().apply {
        putLong("revision", revision)
        for ((key, value) in options.all) if (key in optionKeys && value is Boolean) putBoolean(key, value)
        val rules = slim.all
        putBoolean("resetSlim", rules["resetSlim"] == true)
        for ((key, value) in rules) {
            if (value is Boolean && key.startsWith("off:") && validId(key.substring(4))) putBoolean(key, value)
        }
        val tabValues = tabs.all
        val allow = tabValues["allow"] as? Boolean
        val selected = tabValues["selected"] as? Set<*>
        if (allow != null && selected != null && selected.size <= 96 &&
            selected.all { it is String && BottomTabs.idPattern.matches(it) }) {
            putBoolean("allow", allow)
            putStringArrayList("selected", selected.filterIsInstanceTo(ArrayList()))
        }
    }

    /** Update host caches before constructing navigation. No remote read is needed in a hook. */
    fun applyToHost(settings: Bundle) {
        require(settings.getLong("revision", -1) >= 0)
        val flags = settings.keySet().filter { it.startsWith("off:") && validId(it.substring(4)) }
        require(flags.size <= slimChoices.size + SlimStore.LIMIT)
        copyFlags(settings, options, optionKeys, false)
        copyFlags(settings, slim, flags, false, settings.getBoolean("resetSlim"))
        copyTabs(settings, false)
    }

    /** Called only by the injected, verified official host. Import legacy choices once and keep
     * updating its bounded catalogue, never letting later reports overwrite module edits. */
    fun acceptReport(report: Bundle) {
        val applied = report.getLong("revision", -1)
        require(applied in 0..revision)
        if (applied < received) return
        val items = report.getBundle("items") ?: error("No catalogue")
        require(items.size() <= SlimStore.LIMIT)
        val known = slim.all.keys.filter { it.startsWith("item:") }.toMutableSet()
        val edit = slim.edit()
        val accepted = mutableSetOf<String>()
        for (id in items.keySet()) {
            val fields = items.getString(id) ?: continue
            if (!detailId.matches(id) || SlimStore.decodeItem(id, fields) == null) continue
            val key = "item:$id"
            if (key !in known && known.size >= SlimStore.LIMIT) continue
            known += key
            accepted += id
            edit.putString(key, fields)
        }
        edit.apply()
        BottomTabs.decode(report.getString("tabs")).takeIf { it.isNotEmpty() }?.let {
            tabs.edit().putString("items", BottomTabs.encode(it)).apply()
        }
        if (received < 0) {
            copyFlags(report, options, optionKeys, true)
            if (!slim.getBoolean("resetSlim", false)) {
                copyFlags(report, slim, (fixedIds + accepted).map { "off:$it" }, true)
            }
            copyTabs(report, true)
        }
        val hits = report.getStringArrayList("seen").orEmpty().take(SlimStore.LIMIT)
            .filterTo(mutableSetOf()) { it in accepted }
        sync.edit().putLong("received", applied).putStringSet("seen", hits).apply()
    }

    fun report(store: SlimStore, applied: Long): Bundle = read().apply {
        putLong("revision", applied)
        val entries = store.entries.value
        putBundle("items", Bundle().also { records ->
            for (item in entries) records.putString(item.id, "${item.group}\n${item.title}\n${item.evidence}")
        })
        putStringArrayList("seen", entries.filter { it.seen }.mapTo(ArrayList()) { it.id })
        putString("tabs", BottomTabs.encode(store.bottomTabs.editor.value.tabs))
    }

    private fun copyFlags(source: Bundle, target: SharedPreferences, keys: Collection<String>,
                          missingOnly: Boolean, reset: Boolean = false) {
        val current = target.all
        val edit = target.edit()
        if (reset) for (key in current.keys) {
            if (key.startsWith("off:") && validId(key.substring(4)) && key !in keys) edit.remove(key)
        }
        for (key in keys) {
            @Suppress("DEPRECATION") // A missing or mistyped flag must never imply false.
            val value = source[key] as? Boolean ?: continue
            if (value != current[key] && (!missingOnly || key !in current)) edit.putBoolean(key, value)
        }
        edit.apply()
    }

    private fun copyTabs(source: Bundle, missingOnly: Boolean) {
        if (missingOnly && tabs.contains("allow")) return
        @Suppress("DEPRECATION")
        val allow = source["allow"] as? Boolean ?: return
        val selected = source.getStringArrayList("selected") ?: return
        if (selected.size > 96 || !selected.all(BottomTabs.idPattern::matches)) return
        tabs.edit().putBoolean("allow", allow).putStringSet("selected", selected.toSet()).apply()
    }

    private companion object {
        val optionKeys = Options().values().keys
        val fixedIds = slimChoices.mapTo(mutableSetOf()) { it.id }
        val detailId = Regex("(?:home|mine|drawer|web|promo|player|search)\\.[a-zA-Z0-9_.-]+")
        fun validId(id: String) = id.length <= 96 && (id in fixedIds || detailId.matches(id))
    }
}
