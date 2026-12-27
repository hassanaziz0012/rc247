@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import me.hassandev.rc247.Disk
import me.hassandev.rc247.Live
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R
import me.hassandev.rc247.UiState
import me.hassandev.rc247.formatSize

/** How busy the computer is, and how full its disks are. Only asks while it's on screen. */
@Composable
fun StatsScreen(state: UiState, model: MainViewModel, snackbar: @Composable () -> Unit) {
    val computer = state.computer
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(computer, lifecycle) {
        if (computer != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.watchStats(computer) }
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var menu by remember { mutableStateOf(false) }
    val live = state.live
    val failure = state.statsFailure
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(computer?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = { Text(if (failure != null) "Not connected" else if (live == null) "Connecting…" else "Live") },
                navigationIcon = { BarButton(R.drawable.ic_back, "Back", Modifier.padding(horizontal = 8.dp)) { model.showStats(false) } },
                actions = {
                    Box(Modifier.padding(end = 8.dp)) {
                        BarButton(R.drawable.ic_computer, "Switch computer") { menu = true }
                        ComputerMenu(menu, { menu = false }, state, model)
                    }
                },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = snackbar,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val colors = MaterialTheme.colorScheme
            when {
                failure != null -> Notice(
                    title = failure.message,
                    detail = "This keeps trying while it's open.",
                    modifier = Modifier.align(Alignment.Center),
                    icon = {
                        ShapedIcon(R.drawable.ic_offline, MaterialShapes.SoftBurst.toShape(), 144.dp, colors.errorContainer, colors.onErrorContainer)
                    },
                )
                live == null -> LoadingIndicator(Modifier.align(Alignment.Center).size(96.dp))
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Load(live)
                    SectionTitle("Storage")
                    live.stats.disks.forEach { disk -> DiskCard(disk) { model.openStorage(disk.start) } }
                }
            }
        }
    }
}

@Composable
private fun Load(live: Live) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Meter("CPU", live.cpu, "${live.stats.cores} threads", colors.primary, Modifier.weight(1f))
        Meter(
            "Memory", live.memory, "${formatSize(live.stats.memoryUsed)} of ${formatSize(live.stats.memoryTotal)}",
            colors.secondary, Modifier.weight(1f),
        )
    }
}

@Composable
private fun Meter(name: String, history: List<Float>, detail: String, color: Color, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer) {
        Column {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
                Text(name, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurfaceVariant)
                Text(
                    history.lastOrNull()?.let { "${(it * 100).roundToInt()}%" } ?: "–",
                    style = MaterialTheme.typography.displaySmallEmphasized,
                )
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
            History(history, color, Modifier.fillMaxWidth().height(88.dp).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp))
        }
    }
}

/** The last two minutes as a line, newest on the right. The top is always 100%. */
@Composable
private fun History(values: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val stroke = 2.5.dp.toPx()
        val step = size.width / (Live.HISTORY - 1)
        fun point(index: Int) = Offset(
            size.width - (values.lastIndex - index) * step,
            stroke + (1 - values[index]) * (size.height - 2 * stroke),
        )
        val line = Path().apply {
            values.indices.forEach { i -> point(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(point(0).x, size.height)
            close()
        }
        drawPath(area, color.copy(alpha = 0.16f))
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun DiskCard(disk: Disk, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (disk.low) colors.errorContainer else colors.surfaceContainer,
        contentColor = if (disk.low) colors.onErrorContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(disk.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatSize(disk.free)} free", style = MaterialTheme.typography.headlineSmallEmphasized)
                }
                Text("${(disk.fraction * 100).roundToInt()}% full", style = MaterialTheme.typography.titleSmallEmphasized)
            }
            Fullness(disk, Modifier.fillMaxWidth().height(16.dp))
            Text(
                "${formatSize(disk.used)} of ${formatSize(disk.total)} used. Tap to see what's using it",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun Fullness(disk: Disk, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(CircleShape).background(if (disk.low) colors.surface else colors.surfaceContainerHighest)) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(disk.fraction.coerceIn(0.02f, 1f))
                .background(if (disk.low) colors.error else colors.primary, CircleShape),
        )
    }
}

/** Shown on the home screen while a disk is nearly full. */
@Composable
fun LowStorageBanner(low: List<Disk>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_storage), contentDescription = null)
            Column {
                Text("Running out of storage", style = MaterialTheme.typography.titleSmallEmphasized)
                Text(
                    low.joinToString { "${it.name}: ${formatSize(it.free)} left" },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
