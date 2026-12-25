@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.RemoteState
import me.hassandev.rc247.StartRequest
import me.hassandev.rc247.UiState

/** Any folder in the home folder: tap one to go in, or its play button to start there. */
@Composable
fun BrowseScreen(state: UiState, remote: RemoteState, model: MainViewModel, snackbar: @Composable () -> Unit) {
    val folders = state.folders
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Text(folders?.let { remote.nameOf(it.path) }.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                subtitle = {
                    when (val path = folders?.path) {
                        null -> {}
                        remote.home -> Text("Your home folder")
                        else -> PathText(remote.shortPath(path), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { BarButton(R.drawable.ic_back, "Back", Modifier.padding(horizontal = 8.dp), model::browseUp) },
                actions = {
                    FilledTonalIconToggleButton(
                        checked = state.showHidden,
                        onCheckedChange = { model.toggleHidden() },
                        shapes = IconButtonDefaults.toggleableShapes(),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(
                            painterResource(if (state.showHidden) R.drawable.ic_visible else R.drawable.ic_hidden),
                            contentDescription = "Show hidden folders",
                        )
                    }
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = { if (folders != null) StartBar(folders.path, state, remote, model) },
        snackbarHost = snackbar,
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val columns = columnsFor(maxWidth)
            when {
                folders == null -> LoadingIndicator(Modifier.align(Alignment.Center).size(96.dp))
                folders.names.isEmpty() -> Notice(
                    title = "No folders in here",
                    detail = null,
                    modifier = Modifier.align(Alignment.Center),
                    icon = {
                        val colors = MaterialTheme.colorScheme
                        ShapedIcon(R.drawable.ic_folder, MaterialShapes.Cookie4Sided.toShape(), 112.dp, colors.secondaryContainer, colors.onSecondaryContainer)
                    },
                )
                // A new folder starts at the top of its list.
                else -> key(folders.path) {
                    LazyVerticalGrid(
                        columns = tileColumns(columns),
                        modifier = Modifier.fillMaxSize(),
                        state = rememberLazyGridState(),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(TileGap),
                        verticalArrangement = Arrangement.spacedBy(TileGap),
                    ) {
                        itemsIndexed(folders.names, key = { _, name -> name }) { index, name ->
                            val path = "${folders.path}/$name"
                            BrowseTile(
                                name = name,
                                running = remote.isRunning(path),
                                busy = state.busyPath == path,
                                shape = tileShape(index, folders.names.size, columns),
                                onOpen = { model.browse(path) },
                                onOptions = { model.showSheet(path) },
                                onStart = { model.start(StartRequest(path)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartBar(path: String, state: UiState, remote: RemoteState, model: MainViewModel) {
    val name = remote.nameOf(path)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        BigButton(
            when {
                state.busyPath == path -> "Starting…"
                remote.isRunning(path) -> "Open $name"
                else -> "Start in $name"
            },
            onClick = { model.start(StartRequest(path)) },
            icon = R.drawable.ic_play,
            enabled = state.busyPath == null,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
        )
    }
}

@Composable
private fun BrowseTile(
    name: String,
    running: Boolean,
    busy: Boolean,
    shape: Shape,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    onStart: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = shape,
        color = if (running) colors.tertiaryFixed else colors.surfaceContainer,
        contentColor = if (running) colors.onTertiaryFixed else colors.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = "Open folder",
                    onClick = onOpen,
                    onLongClickLabel = "Options",
                    onLongClick = onOptions,
                )
                .semantics { if (running) stateDescription = "Running" }
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_folder),
                    contentDescription = null,
                    Modifier.size(28.dp),
                    tint = if (running) colors.onTertiaryFixed else colors.primary,
                )
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (busy) {
                        LoadingIndicator(Modifier.size(40.dp))
                    } else {
                        FilledIconButton(
                            onClick = onStart,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(36.dp),
                            colors = if (running) {
                                IconButtonDefaults.filledIconButtonColors(colors.onTertiaryFixed, colors.tertiaryFixed)
                            } else {
                                IconButtonDefaults.filledIconButtonColors(colors.primaryContainer, colors.onPrimaryContainer)
                            },
                        ) { Icon(painterResource(R.drawable.ic_play), contentDescription = "Start in $name", Modifier.size(22.dp)) }
                    }
                }
            }
            FolderName(name, MaterialTheme.typography.labelLarge, Modifier.padding(end = 8.dp), lines = 2)
        }
    }
}
