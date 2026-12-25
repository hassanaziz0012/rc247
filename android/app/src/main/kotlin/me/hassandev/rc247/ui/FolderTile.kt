package me.hassandev.rc247.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The gap between tiles that belong together. */
val TileGap = 4.dp

/** Three across on a phone held upright, more when there is room. */
fun columnsFor(width: Dp): Int = (width / 128.dp).toInt().coerceAtLeast(3)

fun tileColumns(columns: Int) = GridCells.Fixed(columns)

/** Rounds the outside corners of a group of tiles more than the ones where tiles meet. */
fun tileShape(index: Int, count: Int, columns: Int): Shape {
    val outer = 28.dp
    val inner = 8.dp
    val lastInRow = index % columns == columns - 1 || index == count - 1
    fun corner(outside: Boolean) = if (outside) outer else inner
    return RoundedCornerShape(
        topStart = corner(index == 0),
        topEnd = corner(index < columns && lastInRow),
        bottomStart = corner(index % columns == 0 && index + columns >= count),
        bottomEnd = corner(lastInRow && index + columns >= count),
    )
}

/** A folder: tap to start it, long press for its options. Running ones are lime. */
@Composable
fun FolderTile(
    name: String,
    running: Boolean,
    busy: Boolean,
    shape: Shape,
    onClickLabel: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** A small line under the name, which then gets one line instead of two. */
    detail: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(
        shape = shape,
        color = if (running) colors.tertiaryFixed else colors.surfaceContainer,
        contentColor = if (running) colors.onTertiaryFixed else colors.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    onClickLabel = onClickLabel,
                    onClick = onClick,
                    onLongClickLabel = "Options",
                    onLongClick = onLongClick,
                )
                .semantics { if (running) stateDescription = "Running" }
                .padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProjectMark(name, 60.dp, running, busy = busy, pressed = pressed)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FolderName(name, MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, lines = if (detail == null) 2 else 1)
                if (detail != null) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (running) colors.onTertiaryFixedVariant else colors.onSurfaceVariant,
                        // As tall as the second line of a name.
                        lineHeight = MaterialTheme.typography.labelLarge.lineHeight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A folder's name. A long one wraps after its dashes, dots and underscores. */
@Composable
fun FolderName(
    name: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    textAlign: TextAlign? = null,
    lines: Int = 1,
) {
    Text(
        // Screen readers get the name without the invisible spaces that allow the wrapping.
        if (lines == 1) name else name.replace(Regex("(?<=.)[-_.](?=.)"), "$0\u200B"),
        modifier.clearAndSetSemantics { text = AnnotatedString(name) },
        color = color,
        style = style,
        textAlign = textAlign,
        minLines = lines,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}
