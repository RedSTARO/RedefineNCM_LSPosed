// SPDX-License-Identifier: MIT · RedSTAR_LSPosed / kit v1
package com.redstar.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ModulePanel(
    module: ModuleInfo, model: SettingsModel, back: (() -> Unit)? = null,
    extra: Pair<String, () -> Unit>? = null,
) {
    val pkg = module.pkg
    LifecycleStartEffect(pkg) {
        val stopObserving = model.observe(pkg)
        onStopOrDispose { stopObserving() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (model.target != pkg || !model.busy) model.load(pkg)
    }
    val page = model.page.takeIf { model.target == pkg }
    val error = model.error.takeIf { model.target == pkg }
    val groups = remember(page) { page?.rows.orEmpty().groupBy { it.group } }
    val names = groups.keys.filterNot { it == "更多" }
    val inline = names.take(3).takeWhile { groups.getValue(it).size <= 12 }
    val nested = names.drop(inline.size)
    var group by rememberSaveable(pkg) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(pkg, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val search = query.text
    var showGuide by rememberSaveable(pkg) { mutableStateOf(false) }
    var editing by rememberSaveable(pkg) { mutableStateOf<String?>(null) }
    val selected = group?.takeIf { it in groups }
    val filtered = remember(page, search, selected) {
        val words = search.trim().split(' ', '　')
        page?.rows.orEmpty().filter { row ->
            (selected == null || selected == row.group) && words.all {
                "${row.group} ${row.title} ${row.summary} ${row.key}".contains(it, ignoreCase = true)
            }
        }
    }
    val mainList = rememberLazyListState()
    val categoryList = rememberLazyListState()
    val detailList = rememberLazyListState()
    val overview = rememberLazyListState()
    val detail = search.isNotBlank() || selected != null
    val focus = LocalFocusManager.current
    LaunchedEffect(error) {
        if (error != null) {
            mainList.requestScrollToItem(0)
            categoryList.requestScrollToItem(0)
            if (detail) detailList.requestScrollToItem(0)
        }
    }
    // Reset only on explicit navigation. A LaunchedEffect(search, selected) also fires on
    // recreation and would immediately discard the restored lazy-list anchor.
    fun searchFor(value: TextFieldValue) {
        if (query.text != value.text) detailList.requestScrollToItem(0)
        query = value
    }
    fun select(name: String?) {
        focus.clearFocus()
        if (selected != name || search.isNotEmpty()) detailList.requestScrollToItem(0)
        // The hidden menu has a different ordering. On the first fold or unfold, keep
        // the chosen group within reach without moving the row the user just tapped.
        if (name != null) {
            val index = nested.indexOf(name)
            val row = "group:$name"
            if (index >= 0 && categoryList.layoutInfo.visibleItemsInfo.none { it.key == row }) {
                categoryList.requestScrollToItem(3 + index) // status, section, overview
            }
            if (index >= 0 && mainList.layoutInfo.visibleItemsInfo.none { it.key == row }) {
                mainList.requestScrollToItem(2 + inline.size + index) // status, common groups, section
            }
        }
        query = TextFieldValue()
        group = name
    }
    val goBack: (() -> Unit)? = when {
        search.isNotEmpty() -> ({ focus.clearFocus(); searchFor(TextFieldValue()) })
        selected != null -> ({ select(null) })
        else -> back
    }
    BackHandler(enabled = goBack != null) { goBack?.invoke() }
    fun change(row: Setting, value: String) = model.change(pkg, row.key, value)
    val draw: @Composable (Setting) -> Unit = { row ->
        Field(row, !model.busy && error == null, { change(row, it) }, {
            model.clearSavedKey()
            editing = row.key
        })
    }
    fun LazyListScope.message() {
        if (error != null || page == null) item("message") {
            Card(Modifier.padding(bottom = if (page == null) 0.dp else 12.dp)) {
                if (error != null) ArrowPreference(title = "重新读取设置", summary = error, onClick = { model.load(pkg) })
                else BasicComponent(title = "正在读取设置…")
                if (error != null && page == null && extra != null) {
                    ArrowPreference(title = extra.first, onClick = extra.second)
                }
            }
        }
    }
    fun LazyListScope.status() {
        message()
        if (page != null) item("status") {
            val tone = when {
                error != null -> StatusTone.ERROR
                page.statusConfirmed -> StatusTone.NORMAL
                else -> StatusTone.MUTED
            }
            SettingsStatus(page.status, page.summary, tone, module.version.takeIf { it.isNotBlank() }?.let { "v$it" }) {
                showGuide = true
            }
        }
    }
    fun LazyListScope.common(first: Boolean = false) {
        for (name in inline) item("inline:$name") {
            Column {
                SettingsSection(name, first && name == inline.first())
                Card { groups.getValue(name).forEach { row -> key(row.key) { draw(row) } } }
            }
        }
    }
    fun LazyListScope.more() {
        if (page != null) item("more") {
            Column {
                SettingsSection("更多")
                Card {
                    groups["更多"]?.forEach { row -> key(row.key) { draw(row) } }
                    if (extra != null) ArrowPreference(title = extra.first, onClick = extra.second)
                    ArrowPreference(title = "关于模块", endActions = {
                        if (module.version.isNotBlank()) Text("v${module.version}", style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantActions)
                    }, onClick = { showGuide = true })
                }
            }
        }
    }
    fun LazyListScope.categories(dual: Boolean) {
        if (page == null || nested.isEmpty()) return
        item("groups") { SettingsSection("分组设置") }
        if (dual) item("overview") {
            Category("常用设置", null, !detail, first = true, last = false) { select(null) }
        }
        itemsIndexed(nested, key = { _, name -> "group:$name" }) { index, name ->
            Category(name, groups.getValue(name).count { it.type != "note" }, dual && name == selected,
                first = !dual && index == 0, last = index == nested.lastIndex) { select(name) }
        }
    }
    fun LazyListScope.results() {
        if (page == null) return
        if (filtered.isEmpty()) item { SettingsSection("没有匹配的设置", first = true) }
        // Long, device-dependent feature lists must remain lazy even in a single group.
        itemsIndexed(filtered, key = { _, row -> "row:${row.key}" }) { index, row ->
            val first = filtered.getOrNull(index - 1)?.group != row.group
            val last = filtered.getOrNull(index + 1)?.group != row.group
            Column {
                if (selected == null && first) SettingsSection(row.group, index == 0)
                GroupRow(first, last) { draw(row) }
            }
        }
    }
    val detailTitle = selected ?: "搜索结果"
    val single = if (detail) DashboardPage(detailTitle, detailList) { message(); results() }
    else DashboardPage(module.label, mainList) {
        status(); common(); categories(false); more()
    }
    // These two menus have a different item order. Keep independent anchors, while sharing
    // a single detailList between layouts so a selected result stays put across a fold.
    val start = DashboardPage(module.label, categoryList) {
        status(); categories(true)
        if (nested.isEmpty()) more()
    }
    val end = if (detail) DashboardPage(detailTitle, detailList) { results() }
    else DashboardPage("常用设置", overview) { common(first = true); if (nested.isNotEmpty()) more() }
    val searchBox: (@Composable () -> Unit)? = if ((page?.rows?.size ?: 0) > 20 || search.isNotEmpty()) {
        { SearchField(query, ::searchFor) }
    } else null
    Dashboard(single, start, end, model.busy, { model.load(pkg) }, { showGuide = true }, goBack, searchBox)
    Guide(showGuide, "使用说明", "${module.label} · v${module.version}\n$pkg\n\n${page?.guide.orEmpty()}") {
        showGuide = false
    }
    val field = page?.rows?.firstOrNull { it.key == editing }
    LaunchedEffect(model.savedKey, editing) {
        if (editing != null && model.savedKey == editing) editing = null
    }
    if (field != null && field.enabled && (field.type == "text" || field.type == "reset" || field.type == "choice")) {
        if (field.type == "choice") {
            SettingsDialog(field.title, { editing = null }) {
                if (error != null) Text(error, color = MiuixTheme.colorScheme.error)
                Column {
                    field.options.forEach { (key, label) ->
                        RadioButtonPreference(title = label, selected = field.value == key,
                            enabled = !model.busy && error == null, onClick = {
                                if (key == field.value) editing = null else change(field, key)
                            })
                    }
                }
            }
        } else Editor(field, model.busy, error, dismiss = { editing = null }) { value -> change(field, value) }
    }
}

/** Keep a single card silhouette without eagerly composing a potentially huge group. */
@Composable
private fun GroupRow(first: Boolean, last: Boolean, active: Boolean = false, content: @Composable () -> Unit) {
    val radius = CardDefaults.CornerRadius
    val top = if (first) radius else 0.dp
    val bottom = if (last) radius else 0.dp
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(colors.surfaceContainer)
        .then(if (active) Modifier.background(colors.primary.copy(alpha = 0.12f)) else Modifier)) { content() }
}

@Composable
private fun Category(name: String, count: Int?, active: Boolean, first: Boolean, last: Boolean, click: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    GroupRow(first, last, active) {
        ArrowPreference(title = name, modifier = Modifier.semantics { selected = active },
            titleColor = BasicComponentDefaults.titleColor(if (active) colors.primary else colors.onBackground),
            endActions = {
                if (active || count != null) Text(if (active) "当前" else "$count 项", style = MiuixTheme.textStyles.body2,
                    color = if (active) colors.primary else colors.onSurfaceVariantSummary)
            }, onClick = click)
    }
}

@Composable
private fun Field(row: Setting, ready: Boolean, change: (String) -> Unit, edit: () -> Unit) {
    val enabled = ready && row.enabled
    val summary = row.summary.ifBlank { null }
    when (row.type) {
        "toggle" -> {
            val checked = row.value.toBooleanStrict()
            SwitchPreference(title = row.title, summary = summary, checked = checked, enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = listOfNotNull(row.title, summary).joinToString("，")
                    role = Role.Switch
                    toggleableState = ToggleableState(checked)
                    if (enabled) onClick { change((!checked).toString()); true } else disabled()
                }, onCheckedChange = { change(it.toString()) })
        }
        "choice" -> if (row.options.size <= 6 && row.options.all { it.second.length <= 8 } && LocalDensity.current.fontScale < 1.5f) {
            WindowDropdownPreference(title = row.title, summary = summary, enabled = enabled,
                items = row.options.map { it.second }, selectedIndex = row.options.indexOfFirst { it.first == row.value },
                onSelectedIndexChange = { index ->
                    val value = row.options[index].first
                    if (enabled && value != row.value) change(value)
                })
        } else ArrowPreference(title = row.title, enabled = enabled, onClick = edit,
            summary = listOfNotNull(row.options.first { it.first == row.value }.second, summary).joinToString(" · "))
        "note" -> BasicComponent(title = row.title, summary = summary)
        "text", "reset" -> ArrowPreference(title = row.title, summary = summary, enabled = enabled, onClick = edit)
    }
}

@Composable
private fun rememberInputFocus(): Modifier {
    val requester = remember { FocusRequester() }
    var focused by rememberSaveable { mutableStateOf(false) }
    val restore = remember { focused }
    LaunchedEffect(Unit) { if (restore) requester.requestFocus() }
    return Modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused }
}

@Composable
private fun SearchField(query: TextFieldValue, change: (TextFieldValue) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    var active by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(colors.surfaceContainer, shape)
        .then(if (active) Modifier.border(1.dp, colors.primary, shape) else Modifier).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(MiuixIcons.Basic.Search, null, Modifier.size(20.dp), tint = colors.onSurfaceVariantSummary)
        BasicTextField(value = query, onValueChange = { change(it.copy(text = it.text.take(80))) }, singleLine = true,
            textStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.weight(1f).onFocusChanged { active = it.isFocused }.then(rememberInputFocus())
                .semantics { contentDescription = "搜索设置" },
            decorationBox = { input ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.text.isEmpty()) Text("搜索设置", color = colors.onSurfaceVariantSummary)
                    input()
                }
            })
        if (query.text.isNotEmpty()) IconButton(onClick = { change(TextFieldValue()) }, modifier = Modifier.size(48.dp)) {
            Icon(MiuixIcons.Basic.Close, "清空搜索", Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Editor(row: Setting, busy: Boolean, error: String?, dismiss: () -> Unit, submit: (String) -> Unit) {
    val reset = row.type == "reset"
    var draft by rememberSaveable(row.key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(row.value)) }
    // A configuration-triggered provider refresh must not disable a focused input or hide its IME.
    var submitting by rememberSaveable(row.key) { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) submitting = false }
    SettingsDialog(row.title, dismiss) {
        val colors = MiuixTheme.colorScheme
        val summary = error ?: if (reset) "将恢复此项的默认设置，是否继续？" else row.summary
        if (summary.isNotBlank()) Text(summary, style = MiuixTheme.textStyles.body1,
            color = if (error != null) colors.error else colors.onSurfaceSecondary)
        if (!reset) {
            BasicTextField(value = draft, onValueChange = { draft = it.copy(text = it.text.take(row.limit)) }, enabled = !submitting,
                minLines = 3, maxLines = 6, cursorBrush = SolidColor(colors.primary),
                textStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurface),
                modifier = Modifier.fillMaxWidth().then(rememberInputFocus()).background(colors.surface, RoundedCornerShape(14.dp))
                    .padding(14.dp).semantics { contentDescription = row.title })
            Text("${draft.text.length} / ${row.limit}", style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton("取消", dismiss, Modifier.weight(1f), minHeight = 48.dp)
            TextButton(if (reset) "恢复" else "保存", { submitting = true; submit(if (reset) "reset" else draft.text) },
                Modifier.weight(1f), enabled = !busy && (!reset || error == null), minHeight = 48.dp,
                colors = ButtonDefaults.textButtonColorsPrimary())
        }
    }
}
