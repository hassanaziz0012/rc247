package me.hassandev.rc247.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.Updater

@Composable
fun App(model: MainViewModel, updater: Updater) {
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

    // Android needs a one-time OK before an app may install updates, even its own.
    val packageName = LocalContext.current.packageName
    val allowInstalls = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (updater.canInstall()) updater.checkAndInstall() else model.say("Updates need that permission to install")
    }
    val update = {
        if (updater.canInstall()) {
            updater.checkAndInstall()
        } else {
            try {
                allowInstalls.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri()))
            } catch (_: ActivityNotFoundException) {
                model.say("Allow rc247 to install unknown apps in Android's settings first")
            }
        }
    }

    Rc247Theme {
        val host = @Composable { SnackbarHost(snackbar) }
        val remote = state.remote
        when {
            state.computer == null || state.pairing -> {
                BackHandler(enabled = state.pairing) { model.showPairing(false) }
                PairScreen(model, canGoBack = state.pairing, snackbar = host)
            }
            state.settings -> {
                BackHandler { model.showSettings(false) }
                SettingsScreen(updater, update, onBack = { model.showSettings(false) }, snackbar = host)
            }
            state.browsing && remote != null -> {
                BackHandler { model.browseUp() }
                BrowseScreen(state, remote, model, host)
            }
            else -> HomeScreen(state, model, updater, update, host)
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
        state.stopRequest?.let { path ->
            AlertDialog(
                onDismissRequest = { model.askStop(null) },
                title = { Text("Stop ${remote?.nameOf(path) ?: path}?") },
                text = { Text("This ends the sessions running in this folder. You can start it again any time.") },
                confirmButton = {
                    TextButton(onClick = { model.stop(path) }, enabled = state.busyPath == null) { Text("Stop") }
                },
                dismissButton = { TextButton(onClick = { model.askStop(null) }) { Text("Cancel") } },
            )
        }
    }
}
