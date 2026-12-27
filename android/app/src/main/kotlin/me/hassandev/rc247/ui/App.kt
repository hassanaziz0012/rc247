package me.hassandev.rc247.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.StorageAlerts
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

    // Once: Android remembers the answer, and its settings can change it.
    val asked = LocalContext.current.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    val allowed = StorageAlerts.allowed(LocalContext.current)
    val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(state.computer != null) {
        if (state.computer != null && !allowed && !asked.getBoolean("asked", false)) {
            asked.edit { putBoolean("asked", true) }
            askToNotify.launch("android.permission.POST_NOTIFICATIONS")
        }
    }

    Rc247Theme {
        val host = @Composable { SnackbarHost(snackbar) }
        val remote = state.remote
        val screen = when {
            state.computer == null || state.pairing -> Screen.Pair
            state.settings -> Screen.Settings
            state.browsing && remote != null -> Screen.Browse
            state.storage != null -> Screen.Storage
            state.stats -> Screen.Stats
            else -> Screen.Home
        }
        BackHandler(enabled = state.pairing || (screen != Screen.Pair && screen != Screen.Home)) {
            when (screen) {
                Screen.Settings -> model.showSettings(false)
                Screen.Browse -> model.browseUp()
                Screen.Storage -> model.storageBack()
                Screen.Stats -> model.showStats(false)
                else -> model.showPairing(false)
            }
        }
        val slide = MaterialTheme.motionScheme.slowSpatialSpec<IntOffset>()
        val fade = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
        AnimatedContent(
            screen,
            // Home is on the left of everything else, and storage on the right.
            transitionSpec = {
                val back = targetState == Screen.Home || (targetState == Screen.Stats && initialState == Screen.Storage)
                val direction = if (back) -1 else 1
                (slideInHorizontally(slide) { direction * it / 4 } + fadeIn(fade)) togetherWith
                    (slideOutHorizontally(slide) { -direction * it / 4 } + fadeOut(fade)) using null
            },
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        ) {
            when (it) {
                Screen.Pair -> PairScreen(model, canGoBack = state.pairing, snackbar = host)
                Screen.Settings -> SettingsScreen(updater, update, onBack = { model.showSettings(false) }, snackbar = host)
                Screen.Browse -> if (remote != null) BrowseScreen(state, remote, model, host)
                Screen.Stats -> StatsScreen(state, model, host)
                Screen.Storage -> state.storage?.let { storage -> StorageScreen(storage, state, model, host) }
                Screen.Home -> HomeScreen(state, model, updater, update, host)
            }
        }

        val sheetPath = state.sheetPath
        if (sheetPath != null && remote != null) OptionsSheet(sheetPath, state, remote, model)

        state.storage?.takeIf { it.confirming }?.let { DeleteDialog(it, model) }

        state.trustRequest?.let { request ->
            AlertDialog(
                onDismissRequest = model::dismissTrust,
                icon = { Icon(painterResource(R.drawable.ic_shield), contentDescription = null, Modifier.size(32.dp)) },
                title = { Text("Trust this folder?") },
                text = {
                    Text(
                        "Claude hasn't been used in ${remote?.shortPath(request.path) ?: request.path} yet. " +
                            "Trusting it lets Claude read, edit and run files there, including any hooks and " +
                            "settings the folder comes with.",
                    )
                },
                confirmButton = {
                    Button(onClick = { model.start(request.copy(trust = true)) }, shapes = ButtonDefaults.shapes()) {
                        Text("Trust and start")
                    }
                },
                dismissButton = {
                    TextButton(onClick = model::dismissTrust, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                },
            )
        }
        state.stopRequest?.let { path ->
            val name = remote?.nameOf(path) ?: path
            AlertDialog(
                onDismissRequest = { model.askStop(null) },
                icon = { ProjectMark(name, 64.dp, running = true, onLime = false) },
                title = { Text("Stop $name?", textAlign = TextAlign.Center) },
                text = { Text("This ends the sessions running in this folder. You can start it again any time.") },
                confirmButton = {
                    Button(
                        onClick = { model.stop(path) },
                        shapes = ButtonDefaults.shapes(),
                        enabled = state.busyPath == null,
                        colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
                    ) { Text("Stop") }
                },
                dismissButton = {
                    TextButton(onClick = { model.askStop(null) }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                },
            )
        }
    }
}

private enum class Screen { Pair, Settings, Browse, Storage, Stats, Home }
