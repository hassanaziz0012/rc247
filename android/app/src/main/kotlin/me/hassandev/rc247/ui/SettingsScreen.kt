package me.hassandev.rc247.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.hassandev.rc247.BuildConfig
import me.hassandev.rc247.R
import me.hassandev.rc247.UpdateStatus
import me.hassandev.rc247.Updater

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(updater: Updater, onUpdate: () -> Unit, onBack: () -> Unit, snackbar: @Composable () -> Unit) {
    val status by updater.status.collectAsStateWithLifecycle()
    val automatic by updater.automatic.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = snackbar,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Setting(
                title = if (status is UpdateStatus.Available) "Update now" else "Check for updates",
                detail = statusText(status) ?: "You have version ${BuildConfig.VERSION_NAME}",
                modifier = Modifier.clickable(enabled = !status.working, onClick = onUpdate),
            ) {
                if (status.working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            Setting(
                title = "Update automatically",
                detail = "Installs new versions while the app is closed.",
                modifier = Modifier.toggleable(automatic, role = Role.Switch, onValueChange = updater::setAutomatic),
            ) { Switch(checked = automatic, onCheckedChange = null) }
        }
    }
}

@Composable
private fun Setting(title: String, detail: String, modifier: Modifier, trailing: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

/** Shown on the home screen while there is an update to install. */
@Composable
fun UpdateBanner(status: UpdateStatus, onUpdate: () -> Unit) {
    if (status !is UpdateStatus.Available && status !is UpdateStatus.Downloading && status !is UpdateStatus.Installing) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                statusText(status).orEmpty(),
                Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (status is UpdateStatus.Available) TextButton(onClick = onUpdate) { Text("Update") }
        }
    }
}

private val UpdateStatus.working
    get() = this is UpdateStatus.Checking || this is UpdateStatus.Downloading || this is UpdateStatus.Installing

private fun statusText(status: UpdateStatus): String? = when (status) {
    UpdateStatus.Idle -> null
    UpdateStatus.Checking -> "Checking GitHub…"
    UpdateStatus.UpToDate -> "Version ${BuildConfig.VERSION_NAME} is the newest"
    is UpdateStatus.Available -> "Version ${status.version} is available"
    is UpdateStatus.Downloading -> "Downloading version ${status.version}: ${status.percent}%"
    is UpdateStatus.Installing -> "Installing version ${status.version}. The app closes when it's done."
    is UpdateStatus.Failed -> status.message
}
