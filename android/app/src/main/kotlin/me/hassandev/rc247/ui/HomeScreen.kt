package me.hassandev.rc247.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.Agent
import me.hassandev.rc247.Failure
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.RemoteState
import me.hassandev.rc247.StartRequest
import me.hassandev.rc247.UiState

private const val RECENTS_SHOWN = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: UiState, model: MainViewModel, snackbar: @Composable () -> Unit) {
    val remote = state.remote
    Scaffold(
        topBar = { TopAppBar(title = { ComputerMenu(state, model) }) },
        snackbarHost = snackbar,
        floatingActionButton = {
            if (remote != null && state.failure == null) {
                ExtendedFloatingActionButton(
                    text = { Text("Other folder") },
                    icon = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
                    onClick = { model.browse(remote.home) },
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing && remote != null,
            onRefresh = model::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                state.failure != null -> Unreachable(state, state.failure, model)
                remote != null -> FolderList(state, remote, model)
                else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun ComputerMenu(state: UiState, model: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    val current = state.computer ?: return
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(current.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Icon(
                painterResource(R.drawable.ic_expand),
                contentDescription = "Switch computer",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.computers.filter { it != current }.forEach { computer ->
                DropdownMenuItem(text = { Text(computer.name) }, onClick = { open = false; model.select(computer) })
            }
            if (state.computers.size > 1) HorizontalDivider()
            DropdownMenuItem(text = { Text("Add a computer") }, onClick = { open = false; model.showPairing(true) })
            DropdownMenuItem(
                text = { Text("Remove ${current.name}") },
                onClick = { open = false; model.unpair(current) },
            )
        }
    }
}

@Composable
private fun Unreachable(state: UiState, failure: Failure, model: MainViewModel) {
    val name = state.computer?.name.orEmpty()
    // Scrollable, so pull to refresh works here too.
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(failure.message, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                if (failure.code == Agent.OFFLINE) {
                    Text(
                        "Check that $name is on, and that Tailscale is connected on it and on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (failure.code == "unpaired") {
                    Button(onClick = { model.showPairing(true) }) { Text("Pair again") }
                } else {
                    Button(onClick = model::refresh, enabled = !state.refreshing) {
                        Text(if (state.refreshing) "Connecting…" else "Try again")
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderList(state: UiState, remote: RemoteState, model: MainViewModel) {
    var filter by rememberSaveable { mutableStateOf("") }
    val projects = remote.projects.filter { it.name.contains(filter.trim(), ignoreCase = true) }

    @Composable
    fun Row(path: String, showPath: Boolean) {
        val running = remote.isRunning(path)
        FolderRow(
            name = remote.nameOf(path),
            detail = listOfNotNull(
                remote.shortPath(path).takeIf { showPath },
                remote.saved[path]?.let { optionsSummary(it) },
            ).joinToString("  ").ifEmpty { null },
            running = running,
            busy = state.busyPath == path,
            onClickLabel = if (running) "Open session" else "Start session",
            onClick = { model.start(StartRequest(path)) },
            onLongClick = { model.showSheet(path) },
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (remote.running.isNotEmpty()) {
            item { SectionTitle("Running") }
            items(remote.running, key = { "running:${it.path}" }) { Row(it.path, showPath = true) }
        }
        // Running folders are already at the top.
        val recents = remote.recents.filterNot(remote::isRunning).take(RECENTS_SHOWN)
        if (recents.isNotEmpty()) {
            item { SectionTitle("Recent") }
            items(recents, key = { "recent:$it" }) { Row(it, showPath = true) }
        }
        item { SectionTitle("Projects") }
        if (remote.projects.size > 8) {
            item {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Find a project") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
            }
        }
        items(projects, key = { "project:${it.path}" }) { Row(it.path, showPath = false) }
        if (projects.isEmpty()) {
            item {
                Text(
                    "No project matches \"${filter.trim()}\"",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
    )
}
