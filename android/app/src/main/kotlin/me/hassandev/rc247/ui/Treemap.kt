package me.hassandev.rc247.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import me.hassandev.rc247.formatSize

data class Block(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * Splits a rectangle into blocks as big as each weight, keeping them close to square ("squarified").
 * Weights go from big to small.
 */
fun treemap(weights: List<Float>, width: Float, height: Float): List<Block> {
    val sum = weights.sum()
    if (sum <= 0f || width <= 0f || height <= 0f) return weights.map { Block(0f, 0f, 0f, 0f) }
    val areas = weights.map { it / sum * width * height }
    val blocks = mutableListOf<Block>()
    var left = 0f
    var top = 0f
    var w = width
    var h = height
    var next = 0
    while (next < areas.size) {
        val side = minOf(w, h)
        fun worst(row: List<Float>): Float {
            val depth = row.sum() / side
            return row.maxOf { max(depth / (it / depth), it / depth / depth) }
        }
        var end = next + 1
        while (end < areas.size && worst(areas.subList(next, end + 1)) <= worst(areas.subList(next, end))) end++
        val row = areas.subList(next, end)
        val depth = row.sum() / side
        var along = 0f
        row.forEach { area ->
            val length = area / depth
            blocks += if (w >= h) Block(left, top + along, depth, length) else Block(left + along, top, length, depth)
            along += length
        }
        if (w >= h) {
            left += depth
            w -= depth
        } else {
            top += depth
            h -= depth
        }
        next = end
    }
    return blocks
}

/** The colours of the biggest things, in order. The list below the map uses the same ones. */
@Composable
fun rankColors(rank: Int): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (rank) {
        0 -> colors.primary to colors.onPrimary
        1 -> colors.secondary to colors.onSecondary
        2 -> colors.primaryFixedDim to colors.onPrimaryFixed
        3 -> colors.secondaryFixedDim to colors.onSecondaryFixed
        4 -> colors.primaryFixed to colors.onPrimaryFixed
        5 -> colors.secondaryFixed to colors.onSecondaryFixed
        else -> colors.surfaceContainerHighest to colors.onSurface
    }
}

/** How many things get a colour, and a block of their own. */
const val RANKED = 6

data class MapItem(val name: String, val size: Long, val onClick: (() -> Unit)?)

/** Every item as a block whose area is its share of the space. */
@Composable
fun StorageMap(items: List<MapItem>, modifier: Modifier = Modifier) {
    Layout(
        content = {
            items.forEachIndexed { rank, item ->
                val (container, content) = rankColors(rank)
                Surface(shape = RoundedCornerShape(12.dp), color = container, contentColor = content) {
                    val click = item.onClick
                    Column(
                        Modifier.fillMaxSize()
                            .then(if (click != null) Modifier.clickable(onClick = click) else Modifier)
                            .semantics(mergeDescendants = true) { contentDescription = "${item.name}, ${formatSize(item.size)}" },
                    ) { BlockLabel(item) }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val gap = 4.dp.toPx()
        // Every block gives up one gap, so the map is that much bigger.
        val blocks = treemap(items.map { it.size.toFloat() }, constraints.maxWidth + gap, constraints.maxHeight + gap)
        val placed = measurables.zip(blocks).map { (measurable, block) ->
            val width = (block.width - gap).roundToInt().coerceAtLeast(1)
            val height = (block.height - gap).roundToInt().coerceAtLeast(1)
            measurable.measure(Constraints.fixed(width, height)) to block
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEach { (item, block) -> item.place(block.left.roundToInt(), block.top.roundToInt()) }
        }
    }
}

/** The name and size, or as much of them as fits. */
@Composable
private fun BlockLabel(item: MapItem) {
    BoxWithConstraints {
        if (maxWidth < 52.dp || maxHeight < 28.dp) return@BoxWithConstraints
        val big = maxWidth > 140.dp && maxHeight > 88.dp
        Column(Modifier.padding(horizontal = if (big) 14.dp else 8.dp, vertical = if (big) 12.dp else 6.dp)) {
            Text(
                item.name,
                style = if (big) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.labelMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (this@BoxWithConstraints.maxHeight >= 48.dp) {
                Text(
                    formatSize(item.size),
                    style = if (big) MaterialTheme.typography.headlineMediumEmphasized else MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}
