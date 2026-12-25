package me.hassandev.rc247.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Three across on a phone held upright, more when there is room. */
val FolderGrid = GridCells.Adaptive(100.dp)

/** A folder: tap to act on it, long press for its options. Running ones are filled in. */
@Composable
fun FolderCard(
    name: String,
    running: Boolean,
    busy: Boolean,
    onClickLabel: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** A small second line. An empty one keeps the card as tall as its neighbours. */
    detail: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (running) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (running) colors.onPrimaryContainer else colors.onSurface,
        ),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClickLabel = onClickLabel,
                    onClick = onClick,
                    onLongClickLabel = "Options",
                    onLongClick = onLongClick,
                )
                .semantics { if (running) stateDescription = "Running" },
        ) {
            Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 8.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyMedium,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail != null) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (running) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.StartEllipsis,
                    )
                }
                if (action != null) Box(Modifier.align(Alignment.End)) { action() }
            }
            if (busy) {
                CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp), strokeWidth = 2.dp)
            }
        }
    }
}
