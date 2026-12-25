package me.hassandev.rc247.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.Options
import me.hassandev.rc247.R
import me.hassandev.rc247.RemoteState
import me.hassandev.rc247.StartRequest
import me.hassandev.rc247.UiState

private val MODES = mapOf(
    "auto" to ("Auto" to "Works on its own. A safety check reviews each action."),
    "acceptEdits" to ("Accept edits" to "Edits files freely, and asks before other commands."),
    "plan" to ("Plan" to "Only reads and plans until you approve."),
    "default" to ("Ask" to "Asks before edits and commands."),
    "dontAsk" to ("Don't ask" to "Refuses anything you haven't allowed in advance."),
    "bypassPermissions" to ("Bypass" to "Runs everything without asking or checking."),
)

private fun modeLabel(mode: String) = MODES[mode]?.first ?: mode

/** "claude-opus-5-5" reads as "Opus 5.5", "opus" as "Opus". */
fun modelLabel(model: String): String {
    val parts = model.removePrefix("claude-").split('-')
    val name = parts.first().replaceFirstChar { it.uppercase() }
    val version = parts.drop(1).filter { it.length < 3 }.joinToString(".")
    return "$name $version".trim()
}

private fun effortLabel(effort: String) = if (effort == "xhigh") "Extra high" else effort.replaceFirstChar { it.uppercase() }

fun optionsSummary(options: Options): String = listOfNotNull(
    options.mode?.let(::modeLabel),
    options.model?.let(::modelLabel),
    options.effort?.let(::effortLabel),
).joinToString(", ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionsSheet(path: String, state: UiState, remote: RemoteState, model: MainViewModel) {
    val colors = MaterialTheme.colorScheme
    val saved = remote.saved[path]
    val server = remote.running.find { it.path == path }
    val idle = state.busyPath == null
    var options by remember(path) { mutableStateOf(saved ?: Options()) }
    var remember by remember(path) { mutableStateOf(saved != null) }

    ModalBottomSheet(
        onDismissRequest = { model.showSheet(null) },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProjectMark(remote.nameOf(path), 72.dp, running = server != null, onLime = false)
                Column(Modifier.weight(1f)) {
                    Text(remote.nameOf(path), style = MaterialTheme.typography.headlineSmallEmphasized)
                    PathText(remote.shortPath(path), colors.onSurfaceVariant)
                }
            }

            if (server != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Running with ${optionsSummary(server.options)}",
                        Modifier.padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigButton(
                            "New session",
                            { model.newSession(path) },
                            Modifier.weight(1f),
                            enabled = idle,
                            colors = ButtonDefaults.buttonColors(colors.tertiaryFixed, colors.onTertiaryFixed),
                        )
                        BigButton(
                            "Stop",
                            { model.askStop(path) },
                            icon = R.drawable.ic_stop,
                            enabled = idle,
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                val mode = options.mode ?: remote.defaults.mode
                Choices(
                    "Permissions", 0, remote.modes, options.mode, remote.defaults.mode, ::modeLabel,
                    hint = MODES[mode]?.second,
                    warn = mode == "bypassPermissions",
                ) { options = options.copy(mode = it) }
                // "opus" means the newest Opus, which can differ from a default pinned to one version.
                val defaultFamily = remote.defaults.model?.removePrefix("claude-")?.substringBefore('-')
                val label = { it: String -> if (it == defaultFamily && it != remote.defaults.model) "Newest ${modelLabel(it)}" else modelLabel(it) }
                Choices("Model", 1, remote.models, options.model, remote.defaults.model, label) {
                    options = options.copy(model = it)
                }
                Choices("Thinking effort", 2, remote.efforts, options.effort, remote.defaults.effort, ::effortLabel) {
                    options = options.copy(effort = it)
                }
                SegmentedListItem(
                    checked = remember,
                    onCheckedChange = { remember = it },
                    shapes = ListItemDefaults.segmentedShapes(3, SECTIONS),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = colors.surfaceContainerHigh,
                        selectedContainerColor = colors.surfaceContainerHigh,
                        selectedContentColor = colors.onSurface,
                    ),
                    trailingContent = { Switch(checked = remember, onCheckedChange = null) },
                ) { Text("Use these every time I tap this folder", style = MaterialTheme.typography.titleSmallEmphasized) }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BigButton(
                    if (server == null) "Start session" else "Restart with these options",
                    { model.start(StartRequest(path, options, remember = remember, restart = server != null)) },
                    Modifier.fillMaxWidth(),
                    icon = if (server == null) R.drawable.ic_play else R.drawable.ic_refresh,
                    enabled = idle,
                )
                if (server != null) {
                    Text(
                        "Restarting ends the sessions running in this folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (path in remote.recents) {
                    TextButton(onClick = { model.forget(path) }, shapes = ButtonDefaults.shapes(), enabled = idle) {
                        Text("Remove from recent")
                    }
                }
            }
        }
    }
}

/** The options sheet's list: three sets of choices and a switch. */
private const val SECTIONS = 4

/** One option's buttons. The default is marked, and stored as null, so it follows rc247's default. */
@Composable
private fun Choices(
    title: String,
    index: Int,
    values: List<String>,
    selected: String?,
    default: String?,
    label: (String) -> String,
    hint: String? = null,
    warn: Boolean = false,
    onSelect: (String?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, SECTIONS),
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerHigh),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (default in values) values else listOf(default) + values).forEach { value ->
                    val isDefault = value == default
                    val name = value?.let(label)
                    ToggleButton(
                        checked = selected == value || (isDefault && selected == null),
                        onCheckedChange = { onSelect(value.takeUnless { isDefault }) },
                        colors = ToggleButtonDefaults.colors(containerColor = colors.surfaceContainerHighest),
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    ) { Text(if (isDefault) "${name ?: "rc247's"} (default)" else name.orEmpty()) }
                }
            }
            if (hint != null) {
                Text(
                    hint,
                    Modifier.padding(top = 2.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (warn) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}
