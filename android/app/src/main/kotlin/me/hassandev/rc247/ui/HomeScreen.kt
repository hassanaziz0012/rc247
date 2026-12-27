@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.hassandev.rc247.Agent
import me.hassandev.rc247.Failure
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.RemoteState
import me.hassandev.rc247.Server
import me.hassandev.rc247.StartRequest
import me.hassandev.rc247.UiState
import me.hassandev.rc247.Updater

private const val RECENTS_SHOWN = 6
private val SideMargin = 16.dp

@Composable
fun HomeScreen(
    state: UiState,
    model: MainViewModel,
    updater: Updater,
    onUpdate: () -> Unit,
    snackbar: @Composable () -> Unit,
) {
    val update by updater.status.collectAsStateWithLifecycle()
    val remote = state.remote
    val grid = rememberLazyGridState()
    val atTop by remember { derivedStateOf { grid.firstVisibleItemIndex == 0 } }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var menu by remember { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        state.computer?.name.orEmpty(),
                        Modifier.clickable(onClickLabel = "Switch computer") { menu = true },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                subtitle = { Text(summary(state)) },
                navigationIcon = {
                    Box(Modifier.padding(horizontal = 8.dp)) {
                        BarButton(R.drawable.ic_computer, "Switch computer") { menu = true }
                        ComputerMenu(menu, { menu = false }, state, model)
                    }
                },
                actions = {
                    BarButton(R.drawable.ic_stats, "Computer stats", Modifier.padding(end = 8.dp)) { model.showStats(true) }
                    BarButton(R.drawable.ic_settings, "Settings", Modifier.padding(end = 8.dp)) { model.showSettings(true) }
                },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = snackbar,
        floatingActionButton = {
            if (remote != null && state.failure == null) {
                ExtendedFloatingActionButton(
                    text = { Text("Other folder") },
                    // The button leaves its text out of what screen readers see.
                    icon = { Icon(painterResource(R.drawable.ic_folder), contentDescription = "Other folder") },
                    onClick = { model.browse(remote.home) },
                    expanded = atTop,
                    containerColor = MaterialTheme.colorScheme.primary,
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            UpdateBanner(update, onUpdate)
            val low = remote?.disks?.filter { it.low }.orEmpty()
            if (state.failure == null && low.isNotEmpty()) LowStorageBanner(low) { model.openStorage(low.first().start) }
            val pull = rememberPullToRefreshState()
            val refreshing = state.refreshing && remote != null
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = model::refresh,
                state = pull,
                indicator = { PullToRefreshDefaults.LoadingIndicator(pull, refreshing, Modifier.align(Alignment.TopCenter)) },
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.failure != null -> Unreachable(state, state.failure, model)
                    remote != null -> Launcher(state, remote, model, grid)
                    else -> LoadingIndicator(Modifier.align(Alignment.Center).size(96.dp))
                }
            }
        }
    }
}

private fun summary(state: UiState): String {
    val remote = state.remote
    return when {
        state.failure != null -> if (state.failure.code == Agent.OFFLINE) "Offline" else "Not connected"
        remote == null -> "Connecting…"
        remote.running.isEmpty() -> "Nothing running"
        else -> "${remote.running.size} running"
    }
}

@Composable
fun ComputerMenu(open: Boolean, onClose: () -> Unit, state: UiState, model: MainViewModel) {
    val current = state.computer ?: return

    @Composable
    fun Item(text: String, icon: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = { onClose(); onClick() },
    )
    DropdownMenu(expanded = open, onDismissRequest = onClose, shape = MaterialTheme.shapes.large) {
        val others = state.computers.filter { it != current }
        others.forEach { Item(it.name, R.drawable.ic_computer) { model.select(it) } }
        if (others.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Item("Refresh", R.drawable.ic_refresh, model::refresh)
        Item("Add a computer", R.drawable.ic_add) { model.showPairing(true) }
        Item("Remove ${current.name}", R.drawable.ic_delete) { model.unpair(current) }
    }
}

@Composable
private fun Unreachable(state: UiState, failure: Failure, model: MainViewModel) {
    val name = state.computer?.name.orEmpty()
    val colors = MaterialTheme.colorScheme
    // Scrollable, so pull to refresh works here too.
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        item {
            Notice(
                title = failure.message,
                detail = "Check that $name is on, and that Tailscale is connected on it and on this phone."
                    .takeIf { failure.code == Agent.OFFLINE },
                icon = {
                    ShapedIcon(R.drawable.ic_offline, MaterialShapes.SoftBurst.toShape(), 144.dp, colors.errorContainer, colors.onErrorContainer)
                },
            ) {
                if (failure.code == "unpaired") {
                    BigButton("Pair again", { model.showPairing(true) }, icon = R.drawable.ic_scan)
                } else {
                    BigButton(
                        if (state.refreshing) "Connecting…" else "Try again",
                        model::refresh,
                        icon = R.drawable.ic_refresh,
                        enabled = !state.refreshing,
                    )
                }
            }
        }
    }
}

@Composable
private fun Launcher(state: UiState, remote: RemoteState, model: MainViewModel, grid: LazyGridState) {
    var filter by rememberSaveable { mutableStateOf("") }
    val projects = remote.projects.filter { it.name.contains(filter.trim(), ignoreCase = true) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = columnsFor(maxWidth)
        LazyVerticalGrid(
            columns = tileColumns(columns),
            modifier = Modifier.fillMaxSize(),
            state = grid,
            contentPadding = PaddingValues(start = SideMargin, end = SideMargin, top = 3.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(TileGap),
            verticalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            // The grid stays where its first visible item is. Without this one, a folder that starts running
            // would be added out of sight, above the projects.
            wide("top") { Spacer(Modifier.height(1.dp)) }
            if (remote.running.isNotEmpty()) wide("running") { Running(state, remote, model) }
            // Running folders are already at the top.
            val recents = remote.recents.filterNot(remote::isRunning).take(RECENTS_SHOWN)
            if (recents.isNotEmpty()) {
                wide("recent") {
                    Column {
                        SectionTitle("Recent")
                        LazyRow(
                            Modifier.bleed(SideMargin),
                            contentPadding = PaddingValues(horizontal = SideMargin),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(recents, key = { it }) { path -> Recent(path, state, remote, model, Modifier.animateItem()) }
                        }
                    }
                }
            }
            wide("projects") { SectionTitle("Projects") }
            if (remote.projects.size > 8) wide("search") { Search(filter) { filter = it } }
            itemsIndexed(projects, key = { _, it -> "project:${it.path}" }) { index, project ->
                val running = remote.isRunning(project.path)
                FolderTile(
                    name = project.name,
                    running = running,
                    busy = state.busyPath == project.path,
                    shape = tileShape(index, projects.size, columns),
                    onClickLabel = if (running) "Open session" else "Start session",
                    onClick = { model.start(StartRequest(project.path)) },
                    onLongClick = { model.showSheet(project.path) },
                    detail = remote.saved[project.path]?.let(::optionsSummary)?.ifEmpty { null },
                )
            }
            if (projects.isEmpty()) {
                wide("none") {
                    Text(
                        "No project matches \"${filter.trim()}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 24.dp),
                    )
                }
            }
        }
    }
}

/** An item across the whole grid. */
private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Lets a row scroll all the way to the edges of the screen, past its parent's margins. */
private fun Modifier.bleed(margin: Dp) = layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val row = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, row.height) { row.place(-extra / 2, 0) }
}

/** What's running, in lime. One folder gets big buttons, several share a list. */
@Composable
private fun Running(state: UiState, remote: RemoteState, model: MainViewModel) {
    val servers = remote.running
    Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
        servers.forEachIndexed { index, server ->
            RunningFolder(server, index, servers.size, state, remote, model)
        }
    }
}

@Composable
private fun RunningFolder(server: Server, index: Int, count: Int, state: UiState, remote: RemoteState, model: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    val name = remote.nameOf(server.path)
    val open = { model.start(StartRequest(server.path)) }
    val stop = { model.askStop(server.path) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val outer = 32.dp
    val inner = 8.dp
    SegmentedListItem(
        onClick = open,
        onLongClick = { model.showSheet(server.path) },
        onLongClickLabel = "Options",
        shapes = ListItemDefaults.shapes(
            shape = RoundedCornerShape(
                topStart = if (index == 0) outer else inner,
                topEnd = if (index == 0) outer else inner,
                bottomStart = if (index == count - 1) outer else inner,
                bottomEnd = if (index == count - 1) outer else inner,
            ),
        ),
        colors = ListItemDefaults.segmentedColors(
            containerColor = colors.tertiaryFixed,
            contentColor = colors.onTertiaryFixed,
            supportingContentColor = colors.onTertiaryFixedVariant,
        ),
        contentPadding = PaddingValues(16.dp),
        interactionSource = interaction,
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = if (count == 1) null else {
            { ProjectMark(name, 52.dp, running = true, busy = state.busyPath == server.path, pressed = pressed) }
        },
        trailingContent = if (count == 1) null else {
            {
                FilledIconButton(
                    onClick = stop,
                    shapes = IconButtonDefaults.shapes(),
                    enabled = state.busyPath == null,
                    colors = IconButtonDefaults.filledIconButtonColors(colors.onTertiaryFixed, colors.tertiaryFixed),
                ) { Icon(painterResource(R.drawable.ic_stop), contentDescription = "Stop $name") }
            }
        },
        supportingContent = if (count == 1) null else {
            { PathText(remote.shortPath(server.path), Color.Unspecified) }
        },
    ) {
        if (count > 1) {
            FolderName(name, MaterialTheme.typography.titleLargeEmphasized)
            return@SegmentedListItem
        }
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ProjectMark(name, 80.dp, running = true, busy = state.busyPath == server.path, pressed = pressed)
                Column(Modifier.weight(1f)) {
                    FolderName(name, MaterialTheme.typography.headlineMediumEmphasized)
                    PathText(remote.shortPath(server.path), colors.onTertiaryFixedVariant)
                    Text(
                        optionsSummary(server.options),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onTertiaryFixedVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(
                    "Open",
                    open,
                    Modifier.weight(1f),
                    enabled = state.busyPath == null,
                    colors = limeButton(colors.onTertiaryFixed, colors.tertiaryFixed),
                )
                BigButton(
                    "Stop",
                    stop,
                    Modifier.semantics { contentDescription = "Stop $name" },
                    icon = R.drawable.ic_stop,
                    enabled = state.busyPath == null,
                    colors = limeButton(colors.tertiaryFixedDim, colors.onTertiaryFixed),
                )
            }
        }
    }
}

/** A button on lime. The usual disabled colours can't be seen there in dark mode. */
@Composable
private fun limeButton(container: Color, content: Color): ButtonColors {
    val ink = MaterialTheme.colorScheme.onTertiaryFixed
    return ButtonDefaults.buttonColors(container, content, ink.copy(alpha = 0.12f), ink.copy(alpha = 0.5f))
}

@Composable
private fun Recent(path: String, state: UiState, remote: RemoteState, model: MainViewModel, modifier: Modifier) {
    val name = remote.nameOf(path)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    SegmentedListItem(
        onClick = { model.start(StartRequest(path)) },
        onLongClick = { model.showSheet(path) },
        onLongClickLabel = "Options",
        shapes = ListItemDefaults.shapes(shape = CircleShape),
        modifier = modifier.widthIn(max = 260.dp),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        contentPadding = PaddingValues(start = 10.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
        interactionSource = interaction,
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { ProjectMark(name, 48.dp, busy = state.busyPath == path, pressed = pressed) },
        supportingContent = { PathText(remote.shortPath(path), Color.Unspecified) },
    ) { FolderName(name, MaterialTheme.typography.titleMediumEmphasized) }
}

@Composable
fun PathText(path: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        path,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.StartEllipsis,
    )
}

@Composable
private fun Search(text: String, onChange: (String) -> Unit) {
    TextField(
        value = text,
        onValueChange = onChange,
        placeholder = { Text("Search projects") },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = if (text.isEmpty()) null else {
            { IconButton(onClick = { onChange("") }) { Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search") } }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}
