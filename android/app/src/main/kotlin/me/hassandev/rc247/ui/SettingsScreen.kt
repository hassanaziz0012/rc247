@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.hassandev.rc247.BuildConfig
import me.hassandev.rc247.R
import me.hassandev.rc247.UpdateStatus
import me.hassandev.rc247.Updater

@Composable
fun SettingsScreen(updater: Updater, onUpdate: () -> Unit, onBack: () -> Unit, snackbar: @Composable () -> Unit) {
    val status by updater.status.collectAsStateWithLifecycle()
    val automatic by updater.automatic.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Settings") },
                navigationIcon = { BarButton(R.drawable.ic_back, "Back", Modifier.padding(horizontal = 8.dp), onBack) },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = snackbar,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            SectionTitle("Updates")
            SegmentedListItem(
                onClick = onUpdate,
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                enabled = !status.working,
                colors = ListItemDefaults.segmentedColors(
                    containerColor = colors.surfaceContainer,
                    // Off only because it's busy, and what it's doing should stay readable.
                    disabledContainerColor = colors.surfaceContainer,
                    disabledContentColor = colors.onSurface,
                    disabledSupportingContentColor = colors.onSurfaceVariant,
                ),
                leadingContent = {
                    if (status.working) {
                        LoadingIndicator(Modifier.size(48.dp))
                    } else {
                        ShapedIcon(R.drawable.ic_update, MaterialShapes.Cookie9Sided.toShape(), 48.dp, colors.primary, colors.onPrimary)
                    }
                },
                supportingContent = { Text(statusText(status) ?: "You have version ${BuildConfig.VERSION_NAME}") },
            ) {
                Text(
                    if (status is UpdateStatus.Available) "Update now" else "Check for updates",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
            }
            SegmentedListItem(
                checked = automatic,
                onCheckedChange = updater::setAutomatic,
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = colors.surfaceContainer,
                    selectedContainerColor = colors.surfaceContainer,
                    selectedContentColor = colors.onSurface,
                    selectedSupportingContentColor = colors.onSurfaceVariant,
                ),
                leadingContent = {
                    ShapedIcon(R.drawable.ic_refresh, MaterialShapes.Clover4Leaf.toShape(), 48.dp, colors.secondaryContainer, colors.onSecondaryContainer)
                },
                supportingContent = { Text("Installs new versions while the app is closed.") },
                trailingContent = { Switch(checked = automatic, onCheckedChange = null) },
            ) { Text("Update automatically", style = MaterialTheme.typography.titleMediumEmphasized) }
        }
    }
}

/** Shown on the home screen while there is an update to install. */
@Composable
fun UpdateBanner(status: UpdateStatus, onUpdate: () -> Unit) {
    if (status !is UpdateStatus.Available && status !is UpdateStatus.Downloading && status !is UpdateStatus.Installing) return
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_update), contentDescription = null)
                Text(
                    statusText(status).orEmpty(),
                    Modifier.weight(1f).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                if (status is UpdateStatus.Available) {
                    Button(onClick = onUpdate, shapes = ButtonDefaults.shapes()) { Text("Update") }
                }
            }
            if (status is UpdateStatus.Downloading) {
                LinearWavyProgressIndicator(
                    progress = { status.percent / 100f },
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 12.dp),
                    trackColor = MaterialTheme.colorScheme.surface,
                )
            }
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
