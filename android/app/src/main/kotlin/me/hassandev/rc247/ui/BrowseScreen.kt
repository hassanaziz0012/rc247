package me.hassandev.rc247.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.RemoteState
import me.hassandev.rc247.StartRequest
import me.hassandev.rc247.UiState

/** Any folder in the home folder: tap one to go in, or its play button to start there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(state: UiState, remote: RemoteState, model: MainViewModel, snackbar: @Composable () -> Unit) {
    val folders = state.folders
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = model::browseUp) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        folders?.let { remote.shortPath(it.path) }.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.StartEllipsis,
                    )
                },
                actions = {
                    TextButton(onClick = model::toggleHidden) {
                        Text(if (state.showHidden) "Hide hidden" else "Show hidden")
                    }
                },
            )
        },
        bottomBar = {
            if (folders != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    val running = remote.isRunning(folders.path)
                    Button(
                        onClick = { model.start(StartRequest(folders.path)) },
                        enabled = state.busyPath == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        val name = remote.nameOf(folders.path)
                        Text(
                            when {
                                state.busyPath == folders.path -> "Starting…"
                                running -> "Open $name"
                                else -> "Start in $name"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        snackbarHost = snackbar,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                folders == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                folders.names.isEmpty() -> Text(
                    "No folders in here",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
                // A new folder starts at the top of its list.
                else -> key(folders.path) {
                    LazyVerticalGrid(
                        columns = FolderGrid,
                        modifier = Modifier.fillMaxSize(),
                        state = rememberLazyGridState(),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(folders.names, key = { it }) { name ->
                            val path = "${folders.path}/$name"
                            FolderCard(
                                name = name,
                                running = remote.isRunning(path),
                                busy = state.busyPath == path,
                                onClickLabel = "Open folder",
                                onClick = { model.browse(path) },
                                onLongClick = { model.showSheet(path) },
                                action = {
                                    IconButton(onClick = { model.start(StartRequest(path)) }) {
                                        Icon(
                                            painterResource(R.drawable.ic_play),
                                            contentDescription = "Start in $name",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
