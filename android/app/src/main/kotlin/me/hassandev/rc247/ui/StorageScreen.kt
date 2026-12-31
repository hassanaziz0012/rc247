@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.Entry
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.Storage
import me.hassandev.rc247.UiState
import me.hassandev.rc247.Usage
import me.hassandev.rc247.formatAge
import me.hassandev.rc247.formatMeasured
import me.hassandev.rc247.formatSize

/** What takes up space in a folder, as a map and a list. Tap a folder to look inside, tick things to delete them. */
@Composable
fun StorageScreen(storage: Storage, state: UiState, model: MainViewModel, snackbar: @Composable () -> Unit) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val usage = storage.usage
    val short = { path: String -> state.remote?.shortPath(path) ?: path }
    val title = when (storage.path) {
        "/" -> "System disk"
        state.remote?.home -> "Home"
        else -> storage.path.substringAfterLast('/')
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    if (storage.path == state.remote?.home) Text("Your home folder")
                    else PathText(short(storage.path), MaterialTheme.colorScheme.onSurfaceVariant)
                },
                navigationIcon = { BarButton(R.drawable.ic_back, "Back", Modifier.padding(horizontal = 8.dp), model::storageBack) },
                actions = {
                    BarButton(R.drawable.ic_refresh, "Measure again", Modifier.padding(end = 8.dp), model::measureAgain)
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = { if (storage.selected.isNotEmpty()) DeleteBar(storage, model) },
        snackbarHost = snackbar,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Views(storage, model)
            Box(Modifier.fillMaxSize()) {
                val colors = MaterialTheme.colorScheme
                when {
                    storage.failure != null -> Notice(
                        title = storage.failure,
                        detail = null,
                        modifier = Modifier.align(Alignment.Center),
                        icon = {
                            ShapedIcon(R.drawable.ic_offline, MaterialShapes.SoftBurst.toShape(), 144.dp, colors.errorContainer, colors.onErrorContainer)
                        },
                    ) { BigButton("Try again", model::measureAgain, icon = R.drawable.ic_refresh) }
                    usage == null || (usage.entries.isEmpty() && !usage.done) -> Notice(
                        title = if (storage.large) "Looking for large files" else "Measuring folders",
                        detail = "This can take some minutes. You can leave the app: your computer keeps going.",
                        modifier = Modifier.align(Alignment.Center),
                        icon = { LoadingIndicator(Modifier.size(96.dp)) },
                    )
                    usage.entries.isEmpty() -> Notice(
                        title = if (storage.large) "No files over 100 MB in here" else "Nothing in here",
                        detail = null,
                        modifier = Modifier.align(Alignment.Center),
                        icon = {
                            ShapedIcon(R.drawable.ic_check, MaterialShapes.Cookie9Sided.toShape(), 112.dp, colors.secondaryContainer, colors.onSecondaryContainer)
                        },
                    )
                    // A new folder starts at the top of its list.
                    else -> key(storage.path, storage.large) { Contents(storage, usage, short, model) }
                }
            }
        }
    }
}

@Composable
private fun Views(storage: Storage, model: MainViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        listOf(false to "Everything", true to "Large files").forEach { (large, label) ->
            ToggleButton(
                checked = storage.large == large,
                onCheckedChange = { model.showLargeFiles(large) },
                shapes = if (large) ButtonGroupDefaults.connectedTrailingButtonShapes() else ButtonGroupDefaults.connectedLeadingButtonShapes(),
                enabled = !storage.deleting,
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) { Text(label) }
        }
    }
}

@Composable
private fun Contents(storage: Storage, usage: Usage, short: (String) -> String, model: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    val now = remember(usage) { System.currentTimeMillis() / 1000 }
    val biggest = usage.entries.first().size.coerceAtLeast(1)
    val elsewhere = (usage.disk.used - usage.total)
        .takeIf { usage.done && !storage.large && usage.path == usage.disk.start && usage.parent != null && it > 0 }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "map") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(formatSize(usage.total), Modifier.weight(1f), style = MaterialTheme.typography.displaySmallEmphasized)
                    Text(
                        if (usage.done) "${formatSize(usage.disk.free)} free on this disk" else if (usage.age != null) "Measuring again…" else "Still measuring…",
                        Modifier.padding(bottom = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (usage.disk.low) colors.error else colors.onSurfaceVariant,
                    )
                }
                if (!usage.done) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                if (usage.age != null) {
                    Text(formatMeasured(usage.age), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                StorageMap(mapItems(usage, model), Modifier.fillMaxWidth().height(280.dp))
            }
        }
        item(key = "title") { SectionTitle(if (storage.large) "Files over 100 MB" else "Biggest first") }
        itemsIndexed(usage.entries, key = { _, it -> it.path }) { index, entry ->
            EntryRow(
                entry, index, usage.entries.size, entry.size.toFloat() / biggest, entry.path in storage.selected,
                detail = "${if (entry.folder) "Changed" else "Used"} ${formatAge(entry.usedAt, now)}",
                folder = if (storage.large) short(entry.path.substringBeforeLast('/')) else null,
                enabled = !storage.deleting,
                onOpen = { if (entry.folder) model.openStorage(entry.path) else model.toggleSelected(entry) },
                onToggle = { model.toggleSelected(entry) },
            )
        }
        if (usage.moreCount > 0) {
            item(key = "more") { Footnote("${usage.moreCount} smaller ones add up to ${formatSize(usage.moreSize)}") }
        }
        if (elsewhere != null) {
            item(key = "elsewhere") {
                TextButton(onClick = { model.openStorage(usage.disk.mount) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
                    Text("${formatSize(elsewhere)} is outside your home folder")
                }
            }
        }
    }
}

@Composable
private fun Footnote(text: String) = Text(
    text,
    Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** The biggest things, and one block for all the others. */
private fun mapItems(usage: Usage, model: MainViewModel): List<MapItem> {
    val ranked = usage.entries.take(RANKED).filter { it.size > 0 }.map { entry ->
        MapItem(entry.name, entry.size) { if (entry.folder) model.openStorage(entry.path) else model.toggleSelected(entry) }
    }
    val rest = usage.entries.drop(RANKED).sumOf { it.size } + usage.moreSize
    return if (rest > 0) ranked + MapItem("Everything else", rest, null) else ranked
}

@Composable
private fun EntryRow(
    entry: Entry,
    index: Int,
    count: Int,
    share: Float,
    selected: Boolean,
    detail: String,
    folder: String?,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = rankColors(index)
    SegmentedListItem(
        onClick = onOpen,
        onLongClick = onToggle,
        onLongClickLabel = "Select",
        shapes = ListItemDefaults.segmentedShapes(index, count),
        enabled = enabled,
        colors = ListItemDefaults.segmentedColors(
            containerColor = if (selected) colors.errorContainer else colors.surfaceContainer,
            contentColor = if (selected) colors.onErrorContainer else colors.onSurface,
            supportingContentColor = if (selected) colors.onErrorContainer else colors.onSurfaceVariant,
        ),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            ShapedIcon(
                if (entry.folder) R.drawable.ic_folder else R.drawable.ic_file,
                MaterialTheme.shapes.medium, 44.dp, container, content,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatSize(entry.size), style = MaterialTheme.typography.titleSmallEmphasized)
                if (entry.locked == null) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onToggle() },
                        enabled = enabled,
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Select ${entry.name}" },
                    )
                } else {
                    Box(Modifier.size(48.dp)) // keeps the sizes lined up
                }
            }
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                if (folder != null) PathText(folder, Color.Unspecified)
                Surface(
                    Modifier.fillMaxWidth(share.coerceIn(0.02f, 1f)).height(4.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                    color = if (index < RANKED) container else colors.outlineVariant,
                ) {}
            }
        },
    ) {
        Text(entry.name, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}

@Composable
private fun DeleteBar(storage: Storage, model: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    val chosen = storage.chosen
    Surface(color = colors.surfaceContainer) {
        BigButton(
            if (storage.deleting) "Deleting…" else "Delete ${chosen.size} · ${formatSize(chosen.sumOf { it.size })}",
            onClick = { model.askDelete(true) },
            icon = R.drawable.ic_delete,
            enabled = !storage.deleting,
            colors = ButtonDefaults.buttonColors(colors.error, colors.onError),
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
        )
    }
}

@Composable
fun DeleteDialog(storage: Storage, model: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    val chosen = storage.chosen
    val size = formatSize(chosen.sumOf { it.size })
    AlertDialog(
        onDismissRequest = { model.askDelete(false) },
        icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, Modifier.size(32.dp), tint = colors.error) },
        title = { Text("Delete $size for good?", textAlign = TextAlign.Center) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chosen.take(6).forEach { entry ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (entry.folder) "${entry.name}/" else entry.name,
                            Modifier.weight(1f), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                        )
                        Text(formatSize(entry.size))
                    }
                }
                if (chosen.size > 6) Text("and ${chosen.size - 6} more")
                Text("This skips the trash, so you can't get it back.", Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = model::deleteSelected,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(colors.error, colors.onError),
            ) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = { model.askDelete(false) }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}
