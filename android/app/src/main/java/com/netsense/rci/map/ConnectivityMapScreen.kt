package com.netsense.rci.map

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsense.rci.BuildConfig
import com.netsense.rci.R
import com.netsense.rci.privacy.Geohash
import com.netsense.rci.privacy.GeohashBounds
import com.netsense.rci.ui.map.MapViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

enum class MapRenderMode { ISOMETRIC_3D, FLAT_2D, ACCESSIBLE_LIST }

data class ProjectedSlab(
    val cell: ConnectivityCellSummary,
    val bounds: GeohashBounds,
    val topCenter: Offset,
    val topQuad: List<Offset>,
    val extrusionPx: Float
)

object MapProjection {
    fun shouldDefaultTo2D(isLowRamDevice: Boolean): Boolean = isLowRamDevice

    fun projectCells(
        cells: List<ConnectivityCellSummary>,
        canvasWidth: Float,
        canvasHeight: Float,
        is3D: Boolean
    ): List<ProjectedSlab> {
        if (cells.isEmpty() || canvasWidth <= 0f || canvasHeight <= 0f) return emptyList()
        val decoded = cells.map { it to Geohash.decodeBounds(it.cellId) }
        val minLat = decoded.minOf { it.second.latMin }
        val maxLat = decoded.maxOf { it.second.latMax }
        val minLon = decoded.minOf { it.second.lonMin }
        val maxLon = decoded.maxOf { it.second.lonMax }
        val latSpan = (maxLat - minLat).coerceAtLeast(1e-5)
        val lonSpan = (maxLon - minLon).coerceAtLeast(1e-5)

        val padX = canvasWidth * 0.12f
        val padY = canvasHeight * 0.16f
        val usableW = (canvasWidth - 2f * padX).coerceAtLeast(1f)
        val usableH = (canvasHeight - 2f * padY).coerceAtLeast(1f)

        val slabs = decoded.map { (cell, b) ->
            val nx0 = ((b.lonMin - minLon) / lonSpan).toFloat()
            val nx1 = ((b.lonMax - minLon) / lonSpan).toFloat()
            val ny0 = (1.0 - (b.latMax - minLat) / latSpan).toFloat()
            val ny1 = (1.0 - (b.latMin - minLat) / latSpan).toFloat()

            val extrusion = if (!is3D) {
                0f
            } else {
                when (cell.level) {
                    ConnectivityLevel.STRONG -> 34f
                    ConnectivityLevel.MODERATE -> 22f
                    ConnectivityLevel.WEAK -> 12f
                    ConnectivityLevel.UNKNOWN -> 6f
                }
            }

            fun toScreen(nx: Float, ny: Float): Offset {
                if (!is3D) {
                    return Offset(padX + nx * usableW, padY + ny * usableH)
                }
                // Isometric tilt: compress Y and add slight horizontal shear for 2.5D depth
                val isoX = padX + nx * usableW * 0.84f + (1f - ny) * usableW * 0.16f
                val isoY = padY + ny * usableH * 0.72f + usableH * 0.12f - extrusion
                return Offset(isoX, isoY)
            }

            val p0 = toScreen(nx0, ny0)
            val p1 = toScreen(nx1, ny0)
            val p2 = toScreen(nx1, ny1)
            val p3 = toScreen(nx0, ny1)
            val center = Offset((p0.x + p2.x) / 2f, (p0.y + p2.y) / 2f)
            ProjectedSlab(
                cell = cell,
                bounds = b,
                topCenter = center,
                topQuad = listOf(p0, p1, p2, p3),
                extrusionPx = extrusion
            )
        }
        // Painter's algorithm: draw back-to-front by topCenter.y
        return slabs.sortedBy { it.topCenter.y }
    }

    fun hitTest(slabs: List<ProjectedSlab>, tap: Offset): ConnectivityCellSummary? {
        for (slab in slabs.asReversed()) {
            val xs = slab.topQuad.map { it.x }
            val ys = slab.topQuad.map { it.y }
            val minX = xs.minOrNull() ?: continue
            val maxX = xs.maxOrNull() ?: continue
            val minY = ys.minOrNull() ?: continue
            val maxY = (ys.maxOrNull() ?: continue) + slab.extrusionPx
            if (tap.x in minX..maxX && tap.y in minY..maxY) {
                return slab.cell
            }
        }
        // Fallback nearest centroid within 36px
        return slabs.minByOrNull { abs(it.topCenter.x - tap.x) + abs(it.topCenter.y - tap.y) }
            ?.takeIf { abs(it.topCenter.x - tap.x) + abs(it.topCenter.y - tap.y) <= 72f }
            ?.cell
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectivityMapScreen(
    repository: CellSummariesRepository,
    mapViewModel: MapViewModel? = null,
    initialPrefix: String = mapViewModel?.uiState?.collectAsState()?.value?.prefix ?: "tu9k2",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLowRam = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }

    var prefixInput by remember { mutableStateOf(initialPrefix) }
    var activePrefix by remember { mutableStateOf(initialPrefix) }
    var networkFilter by remember { mutableStateOf("all") }
    var renderMode by remember {
        mutableStateOf(if (MapProjection.shouldDefaultTo2D(isLowRam)) MapRenderMode.FLAT_2D else MapRenderMode.ISOMETRIC_3D)
    }
    var loadState by remember { mutableStateOf<MapLoadState>(MapLoadState.Loading) }
    var regions by remember { mutableStateOf<List<RegionSummary>>(emptyList()) }
    var selectedCell by remember { mutableStateOf<ConnectivityCellSummary?>(null) }
    var reloadTick by remember { mutableStateOf(0) }

    val strongColor = colorResource(R.color.level_strong)
    val moderateColor = colorResource(R.color.level_moderate)
    val weakColor = colorResource(R.color.level_weak)
    val unknownColor = colorResource(R.color.level_unknown)

    fun colorFor(level: ConnectivityLevel): Color = when (level) {
        ConnectivityLevel.STRONG -> strongColor
        ConnectivityLevel.MODERATE -> moderateColor
        ConnectivityLevel.WEAK -> weakColor
        ConnectivityLevel.UNKNOWN -> unknownColor
    }

    LaunchedEffect(activePrefix, networkFilter, reloadTick) {
        mapViewModel?.setPrefix(activePrefix)
        mapViewModel?.setNetworkFilter(networkFilter)
        loadState = MapLoadState.Loading
        val result = withContext(Dispatchers.IO) {
            val reg = repository.loadRegions()
            val state = repository.loadPrefix(activePrefix, networkFilter, forceRefresh = true)
            reg to state
        }
        regions = result.first
        loadState = result.second
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.map_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            if (BuildConfig.IS_DEMO_FLAVOR) {
                Text(
                    text = "DEMO DATA",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Region prefix input + region picker (MAP-30)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = prefixInput,
                onValueChange = { prefixInput = it.lowercase().take(5) },
                label = { Text(stringResource(R.string.map_prefix_label)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                activePrefix = prefixInput.trim().lowercase()
                reloadTick++
            }) {
                Text(stringResource(R.string.map_load_button))
            }
        }

        if (regions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                regions.take(4).forEach { reg ->
                    FilterChip(
                        selected = activePrefix == reg.prefix,
                        onClick = {
                            prefixInput = reg.prefix
                            activePrefix = reg.prefix
                            reloadTick++
                        },
                        label = { Text(stringResource(R.string.map_region_chip, reg.prefix, reg.cellCount)) }
                    )
                }
            }
        }

        // View mode + network filter chips (MAP-02, MAP-31)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = renderMode == MapRenderMode.ISOMETRIC_3D,
                onClick = { renderMode = MapRenderMode.ISOMETRIC_3D },
                label = { Text(stringResource(R.string.map_mode_3d)) }
            )
            FilterChip(
                selected = renderMode == MapRenderMode.FLAT_2D,
                onClick = { renderMode = MapRenderMode.FLAT_2D },
                label = { Text(stringResource(R.string.map_mode_2d)) }
            )
            FilterChip(
                selected = renderMode == MapRenderMode.ACCESSIBLE_LIST,
                onClick = { renderMode = MapRenderMode.ACCESSIBLE_LIST },
                label = { Text(stringResource(R.string.map_mode_list)) }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all", "4g", "5g", "wifi").forEach { net ->
                FilterChip(
                    selected = networkFilter == net,
                    onClick = { networkFilter = net },
                    label = { Text(net.uppercase()) }
                )
            }
        }

        // Legend (MAP-20)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ConnectivityLevel.entries.forEach { lvl ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .background(colorFor(lvl), RoundedCornerShape(3.dp))
                            .padding(6.dp)
                    )
                    Text(lvl.displayLabel(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // State rendering (MAP-32)
        when (val state = loadState) {
            is MapLoadState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is MapLoadState.Empty -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.map_empty_title, state.prefix), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.map_empty_body),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            is MapLoadState.Error -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.map_error_banner, state.message), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { reloadTick++ }) { Text(stringResource(R.string.map_retry)) }
                    }
                }
                state.cachedFallback?.let { cached ->
                    MapReadyContent(
                        state = cached,
                        renderMode = renderMode,
                        colorFor = ::colorFor,
                        onSelectCell = { selectedCell = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            is MapLoadState.Ready -> {
                MapReadyContent(
                    state = state,
                    renderMode = renderMode,
                    colorFor = ::colorFor,
                    onSelectCell = { selectedCell = it },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    selectedCell?.let { cell ->
        ModalBottomSheet(onDismissRequest = { selectedCell = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.map_cell_header, cell.cellId, cell.level.displayLabel()),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(stringResource(R.string.map_cell_reason, MixedPrecisionLayering.humanReason(cell.levelReason)))
                Text(stringResource(R.string.map_cell_network_evidence, cell.networkType.uppercase(), cell.evidenceStrength.name.lowercase()))
                Text(stringResource(R.string.map_cell_observations, cell.observationCount, cell.windowCount))
                Text(
                    "RSRP median: ${cell.rsrpMedian?.let { "$it dBm" } ?: "N/A"} | " +
                        "SINR median: ${cell.sinrMedian?.let { "$it dB" } ?: "N/A"}"
                )
                Text(
                    "Drop ratio: ${cell.dropRatio?.let { "%.1f%%".format(it * 100) } ?: "N/A"} " +
                        "(lower bound: ${cell.dropRatioLowerBound?.let { "%.1f%%".format(it * 100) } ?: "N/A"})"
                )
                Text(
                    "Last window: ${cell.lastWindowEnd} • Rules: ${cell.rulesVersion}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun MapReadyContent(
    state: MapLoadState.Ready,
    renderMode: MapRenderMode,
    colorFor: (ConnectivityLevel) -> Color,
    onSelectCell: (ConnectivityCellSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val layered = remember(state.cells) { MixedPrecisionLayering.resolve(state.cells) }
    var lastSlabs by remember { mutableStateOf<List<ProjectedSlab>>(emptyList()) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val statusParts = buildList {
            add("${layered.visibleCells.size} cells shown")
            if (layered.suppressedParentCount > 0) add("${layered.suppressedParentCount} coarse parent(s) hidden")
            state.dataAsOf?.let { add("Data as of $it") }
            if (state.isFromCache) add("Cached")
            if (state.isStale) add("Stale (>24h)")
        }
        Text(
            text = statusParts.joinToString(" • "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (renderMode == MapRenderMode.ACCESSIBLE_LIST) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(layered.visibleCells, key = { "${it.cellId}_${it.networkType}" }) { cell ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectCell(cell) }
                            .semantics {
                                contentDescription = "Cell ${cell.cellId}, connectivity ${cell.level.displayLabel()}, " +
                                    "evidence ${cell.evidenceStrength.name.lowercase()}, ${cell.observationCount} observations"
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.map_cell_row_title, cell.cellId, cell.networkType.uppercase()), fontWeight = FontWeight.SemiBold)
                                Text(
                                    MixedPrecisionLayering.humanReason(cell.levelReason),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = cell.level.displayLabel(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(colorFor(cell.level), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        } else {
            val is3D = renderMode == MapRenderMode.ISOMETRIC_3D
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .pointerInput(layered.visibleCells, is3D) {
                        detectTapGestures { offset ->
                            MapProjection.hitTest(lastSlabs, offset)?.let(onSelectCell)
                        }
                    }
                    .semantics {
                        contentDescription = "Interactive connectivity map showing ${layered.visibleCells.size} cells. Switch to List mode for full screen-reader navigation."
                    }
            ) {
                val slabs = MapProjection.projectCells(
                    cells = layered.visibleCells,
                    canvasWidth = size.width,
                    canvasHeight = size.height,
                    is3D = is3D
                )
                lastSlabs = slabs
                slabs.forEach { slab ->
                    drawProjectedSlab(slab, colorFor(slab.cell.level), is3D)
                }
            }
        }
    }
}

private fun DrawScope.drawProjectedSlab(
    slab: ProjectedSlab,
    baseColor: Color,
    is3D: Boolean
) {
    val q = slab.topQuad
    if (q.size != 4) return

    if (is3D && slab.extrusionPx > 0f) {
        val sidePath = Path().apply {
            moveTo(q[3].x, q[3].y)
            lineTo(q[2].x, q[2].y)
            lineTo(q[2].x, q[2].y + slab.extrusionPx)
            lineTo(q[3].x, q[3].y + slab.extrusionPx)
            close()
        }
        drawPath(sidePath, color = baseColor.copy(alpha = 0.65f))
    }

    val topPath = Path().apply {
        moveTo(q[0].x, q[0].y)
        lineTo(q[1].x, q[1].y)
        lineTo(q[2].x, q[2].y)
        lineTo(q[3].x, q[3].y)
        close()
    }
    drawPath(topPath, color = baseColor.copy(alpha = if (slab.cell.level == ConnectivityLevel.UNKNOWN) 0.45f else 0.88f))
    drawPath(topPath, color = Color.White.copy(alpha = 0.7f), style = Stroke(width = 2f))

    // Non-color pattern cues for color-vision deficiency (MAP-20)
    if (slab.cell.level == ConnectivityLevel.WEAK) {
        drawLine(Color.White.copy(alpha = 0.8f), q[0], q[2], strokeWidth = 2f)
    } else if (slab.cell.level == ConnectivityLevel.UNKNOWN) {
        drawCircle(Color.White.copy(alpha = 0.85f), radius = 4f, center = slab.topCenter)
    }
}
