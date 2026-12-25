package me.hassandev.rc247.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.rc247.MainViewModel

@Composable
fun App(model: MainViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.message) {
        state.message?.let {
            // Cleared first, so the same message can show again later.
            model.messageShown()
            snackbar.currentSnackbarData?.dismiss()
            scope.launch { snackbar.showSnackbar(it) }
        }
    }
    // A message about one computer, or a failed pairing, is out of date once another one is showing.
    LaunchedEffect(state.computer) { snackbar.currentSnackbarData?.dismiss() }

    Rc247Theme {
        val host = @Composable { SnackbarHost(snackbar) }
        val remote = state.remote
        when {
            state.computer == null || state.pairing -> {
                BackHandler(enabled = state.pairing) { model.showPairing(false) }
                PairScreen(model, canGoBack = state.pairing, snackbar = host)
            }
            state.browsing && remote != null -> {
                BackHandler { model.browseUp() }
                BrowseScreen(state, remote, model, host)
            }
            else -> HomeScreen(state, model, host)
        }

        val sheetPath = state.sheetPath
        if (sheetPath != null && remote != null) OptionsSheet(sheetPath, state, remote, model)

        state.trustRequest?.let { request ->
            AlertDialog(
                onDismissRequest = model::dismissTrust,
                title = { Text("Trust this folder?") },
                text = {
                    Text(
                        "Claude hasn't been used in ${remote?.shortPath(request.path) ?: request.path} yet. " +
                            "Trusting it lets Claude read, edit and run files there, including any hooks and " +
                            "settings the folder comes with.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = { model.start(request.copy(trust = true)) }) { Text("Trust and start") }
                },
                dismissButton = { TextButton(onClick = model::dismissTrust) { Text("Cancel") } },
            )
        }
    }
}
