@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph

/** Shapes with room for two letters in the middle. */
private val Shapes = listOf(
    MaterialShapes.Cookie4Sided,
    MaterialShapes.Sunny,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Pentagon,
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Slanted,
    MaterialShapes.Clover8Leaf,
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Gem,
    MaterialShapes.SoftBurst,
    MaterialShapes.Cookie7Sided,
    MaterialShapes.Circle,
)

/** "cold-outreach" is "CO", "alpha" is "AL". */
fun monogram(name: String): String {
    val words = name.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    return when (words.size) {
        0 -> "~"
        1 -> words[0].take(2)
        else -> "${words[0].first()}${words[1].first()}"
    }.uppercase()
}

/**
 * A folder's own shape, colour and letters, so it can be found without reading. They come from its
 * name, and never change. The shape turns while the folder is [running], morphs through others while it's
 * [busy], and rounds off while it's [pressed]. A running one is lime, or dark when it's [onLime].
 */
@Composable
fun ProjectMark(
    name: String,
    size: Dp,
    running: Boolean = false,
    onLime: Boolean = running,
    busy: Boolean = false,
    pressed: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val hash = name.hashCode().mod(Shapes.size * 3)
    val shape = Shapes[hash % Shapes.size]
    val (container, content) = when {
        onLime -> colors.onTertiaryFixed to colors.tertiaryFixed
        running -> colors.tertiaryFixed to colors.onTertiaryFixed
        hash / Shapes.size == 0 -> colors.primary to colors.onPrimary
        hash / Shapes.size == 1 -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.secondary to colors.onSecondary
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (busy) {
            val shapes = remember(shape) {
                listOf(shape, MaterialShapes.SoftBurst, MaterialShapes.Pill, MaterialShapes.Cookie9Sided, MaterialShapes.Oval)
            }
            // The indicator leaves a margin around its shape: 38 of its 48dp are used.
            LoadingIndicator(Modifier.requiredSize(size * 48 / 38), color = container, polygons = shapes)
        } else {
            val morph = remember(shape) { Morph(shape, MaterialShapes.Circle) }
            val progress by animateFloatAsState(if (pressed) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec())
            val turn = if (running) liveTurn() else null
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = turn?.value ?: 0f }
                    .background(container, MorphShape(morph, progress)),
            )
        }
        Text(
            monogram(name),
            color = content,
            style = MaterialTheme.typography.titleLargeEmphasized,
            // Sized with the shape rather than the phone's font size, or it wouldn't fit.
            fontSize = with(LocalDensity.current) { (size * 0.32f).toSp() },
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** One slow turn after another. Still when the phone's animations are off. */
@Composable
private fun liveTurn(): State<Float> =
    rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)))

private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        // A bouncy spring goes past both ends, which a morph can't.
        val path = morph.toPath(progress.coerceIn(0f, 1f))
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}
