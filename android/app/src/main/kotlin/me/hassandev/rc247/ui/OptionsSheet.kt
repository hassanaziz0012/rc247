package me.hassandev.rc247.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.Options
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
    val saved = remote.saved[path]
    val server = remote.running.find { it.path == path }
    var options by remember(path) { mutableStateOf(saved ?: Options()) }
    var remember by remember(path) { mutableStateOf(saved != null) }

    ModalBottomSheet(
        onDismissRequest = { model.showSheet(null) },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(remote.nameOf(path), style = MaterialTheme.typography.titleLarge)
                Text(
                    remote.shortPath(path),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
            }

            if (server != null) {
                Text(
                    "Running with ${optionsSummary(server.options)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { model.newSession(path) }, enabled = state.busyPath == null) { Text("New session") }
                    OutlinedButton(onClick = { model.askStop(path) }, enabled = state.busyPath == null) { Text("Stop") }
                }
            }

            val mode = options.mode ?: remote.defaults.mode
            Choices("Permissions", remote.modes, options.mode, remote.defaults.mode, ::modeLabel) {
                options = options.copy(mode = it)
            }
            MODES[mode]?.let { (_, hint) ->
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (mode == "bypassPermissions") MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // "opus" means the newest Opus, which can differ from a default pinned to one version.
            val defaultFamily = remote.defaults.model?.removePrefix("claude-")?.substringBefore('-')
            val label = { it: String -> if (it == defaultFamily && it != remote.defaults.model) "Newest ${modelLabel(it)}" else modelLabel(it) }
            Choices("Model", remote.models, options.model, remote.defaults.model, label) {
                options = options.copy(model = it)
            }
            Choices("Thinking effort", remote.efforts, options.effort, remote.defaults.effort, ::effortLabel) {
                options = options.copy(effort = it)
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(remember, role = Role.Switch) { remember = it }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Use these every time I tap this folder", Modifier.weight(1f).padding(end = 12.dp))
                Switch(checked = remember, onCheckedChange = null)
            }

            Button(
                onClick = {
                    model.start(StartRequest(path, options, remember = remember, restart = server != null))
                },
                enabled = state.busyPath == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (server == null) "Start session" else "Restart with these options") }
            if (server != null) {
                Text(
                    "Restarting ends the sessions running in this folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (path in remote.recents) {
                TextButton(onClick = { model.forget(path) }, enabled = state.busyPath == null) {
                    Text("Remove from recent")
                }
            }
        }
    }
}

/** One option's chips. The default is marked, and stored as null, so it follows rc247's default. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(
    title: String,
    values: List<String>,
    selected: String?,
    default: String?,
    label: (String) -> String,
    onSelect: (String?) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (if (default in values) values else listOf(default) + values).forEach { value ->
                val isDefault = value == default
                FilterChip(
                    selected = selected == value || (isDefault && selected == null),
                    onClick = { onSelect(value.takeUnless { isDefault }) },
                    label = {
                        val name = value?.let(label)
                        Text(if (isDefault) "${name ?: "rc247's"} (default)" else name.orEmpty())
                    },
                )
            }
        }
    }
}
