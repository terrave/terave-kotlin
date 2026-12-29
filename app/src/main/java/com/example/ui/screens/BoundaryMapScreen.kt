package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.EditLocationAlt
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.GeoMath
import com.example.core.LatLngPoint
import com.example.data.model.GardenDetailDto
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.TerraveMapConfig
import com.example.ui.components.TerravePrimaryButton
import com.example.ui.components.TerraveStatusBarEffect
import com.example.ui.theme.ForestDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusFlaggedBg
import com.example.ui.theme.StatusFlaggedBorder
import com.example.ui.theme.StatusFlaggedFg
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.util.Locale

@Composable
fun BoundaryMapScreen(
    gardenDetail: GardenDetailDto?,
    isOnline: Boolean,
    actionBusy: Boolean,
    actionError: String?,
    onBack: () -> Unit,
    onSubmitPolygon: (gardenId: String, points: List<LatLngPoint>, isResubmit: Boolean, onSuccess: () -> Unit) -> Unit
) {
    TerraveStatusBarEffect(darkIcons = false)
    BackHandler { onBack() }

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    remember { TerraveMapConfig.ensureInitialized(context); true }

    val garden = gardenDetail?.garden
    val existingPolygon = garden?.polygon
    val isFlagged = existingPolygon?.status == "flagged"
    val isReadOnly = existingPolygon != null && !isFlagged

    val initialCenter = remember(garden?.id) {
        val cp = garden?.centerpoint?.coordinates
        if (cp != null && cp.size >= 2) GeoPoint(cp[1], cp[0])
        else GeoPoint(0.3476, 32.5825)
    }

    val points = remember(existingPolygon?.id) {
        mutableStateListOf<LatLngPoint>().apply {
            addAll(GeoMath.fromGeoJsonRing(existingPolygon?.geometry?.coordinates?.firstOrNull()))
        }
    }

    var mode by remember { mutableStateOf("draw") } // "draw" | "walk"
    var useSatellite by remember { mutableStateOf(true) }
    var lastGpsFix by remember { mutableStateOf<Location?>(null) }
    var gpsStatus by remember { mutableStateOf("Tap map to drop pins · drag to adjust") }
    var cacheStatus by remember { mutableStateOf<String?>(null) }
    var showLocationRationale by remember { mutableStateOf(false) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var myLocationOverlay by remember { mutableStateOf<MyLocationNewOverlay?>(null) }

    val liveAreaHa = remember(points.size, points.toList()) { GeoMath.calculateAreaHectares(points) }
    val livePerimeterM = remember(points.size, points.toList()) { GeoMath.calculatePerimeterMeters(points) }

    val locPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            mode = "walk"
            gpsStatus = "Listening for GPS fix…"
            mapViewRef?.let { mv ->
                val overlay = MyLocationNewOverlay(GpsMyLocationProvider(context), mv).apply {
                    enableMyLocation()
                }
                myLocationOverlay = overlay
                mv.overlays.add(overlay)
                mv.invalidate()
            }
        } else {
            gpsStatus = "Location denied — tap map to draw corners"
        }
    }

    // Live LocationManager listener in Walk mode
    DisposableEffect(mode, isReadOnly) {
        if (mode != "walk" || isReadOnly) return@DisposableEffect onDispose { }
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return@DisposableEffect onDispose { }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val listener = LocationListener { loc ->
            lastGpsFix = loc
            gpsStatus = String.format(Locale.US, "GPS ±%.0fm · %.5f, %.5f", loc.accuracy, loc.latitude, loc.longitude)
        }
        @SuppressLint("MissingPermission")
        runCatching {
            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let {
                lastGpsFix = it
                gpsStatus = String.format(Locale.US, "GPS ±%.0fm · %.5f, %.5f", it.accuracy, it.latitude, it.longitude)
            }
            lm?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 1f, listener)
        }
        onDispose { runCatching { lm?.removeUpdates(listener) } }
    }

    // Sync osmdroid data-connection flag with offline state
    LaunchedEffect(isOnline, mapViewRef) {
        mapViewRef?.setUseDataConnection(isOnline)
    }

    // Update tile source when toggled between Satellite & Street
    LaunchedEffect(useSatellite, mapViewRef) {
        mapViewRef?.setTileSource(
            if (useSatellite) TerraveMapConfig.EsriSatelliteTileSource
            else TerraveMapConfig.StreetTileSource
        )
        mapViewRef?.invalidate()
    }

    // Helper to redraw polygon + draggable vertex markers on the real MapView
    fun redrawOverlays(mv: MapView) {
        // Remove previous polygon/line/marker overlays while keeping MapEventsOverlay & MyLocationOverlay
        mv.overlays.removeAll { it is Polygon || it is Polyline || it is Marker }

        if (points.size >= 3) {
            val poly = Polygon(mv).apply {
                this.points = points.map { GeoPoint(it.lat, it.lng) } + GeoPoint(points.first().lat, points.first().lng)
                fillPaint.color = if (isFlagged) Color(0x44EF4444).toArgb() else Color(0x4422C55E).toArgb()
                outlinePaint.color = if (isFlagged) Color(0xFFEF4444).toArgb() else Color(0xFF22C55E).toArgb()
                outlinePaint.strokeWidth = 6f
                infoWindow = null
            }
            mv.overlays.add(poly)
        } else if (points.size == 2) {
            val line = Polyline(mv).apply {
                setPoints(points.map { GeoPoint(it.lat, it.lng) })
                outlinePaint.color = if (isFlagged) Color(0xFFEF4444).toArgb() else Color(0xFF22C55E).toArgb()
                outlinePaint.strokeWidth = 6f
            }
            mv.overlays.add(line)
        }

        points.forEachIndexed { idx, pt ->
            val marker = Marker(mv).apply {
                position = GeoPoint(pt.lat, pt.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createVertexDotDrawable(context, isFirst = idx == 0, isFlagged = isFlagged)
                isDraggable = !isReadOnly
                infoWindow = null
                title = "Corner ${idx + 1}"
                setOnMarkerDragListener(object : Marker.OnMarkerDragListener {
                    override fun onMarkerDrag(m: Marker?) {
                        val pos = m?.position ?: return
                        if (idx in points.indices) {
                            points[idx] = LatLngPoint(pos.latitude, pos.longitude)
                        }
                    }
                    override fun onMarkerDragEnd(m: Marker?) {
                        val pos = m?.position ?: return
                        if (idx in points.indices) {
                            points[idx] = LatLngPoint(pos.latitude, pos.longitude)
                        }
                        redrawOverlays(mv)
                    }
                    override fun onMarkerDragStart(m: Marker?) = Unit
                })
            }
            mv.overlays.add(marker)
        }
        mv.invalidate()
    }

    LaunchedEffect(points.size, isFlagged, mapViewRef) {
        mapViewRef?.let { redrawOverlays(it) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Solid ForestDeep status bar + app bar matching Home and all other pages
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ForestDeep)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("boundary_back_button")) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = garden?.gardenCode ?: stringResource(R.string.boundary_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )
                        if (!isOnline) {
                            Icon(
                                Icons.Outlined.CloudOff,
                                contentDescription = "Offline map cache",
                                tint = Color(0xFFFDE68A),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = cacheStatus ?: when {
                            isReadOnly -> "Read-only polygon"
                            isFlagged -> "Flagged · redraw & resubmit"
                            mode == "walk" -> gpsStatus
                            else -> if (isOnline) "Real satellite · tap to drop pins" else "Offline cache · tap to drop pins"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
                if (existingPolygon != null) {
                    StatusBadge(status = existingPolygon.status)
                    Spacer(Modifier.width(8.dp))
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Real interactive osmdroid MapView (Esri Satellite + OpenStreetMap Street + 300 MB offline cache)
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("boundary_real_map"),
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(
                        if (useSatellite) TerraveMapConfig.EsriSatelliteTileSource
                        else TerraveMapConfig.StreetTileSource
                    )
                    setMultiTouchControls(true)
                    setUseDataConnection(isOnline)
                    controller.setZoom(17.5)
                    controller.setCenter(initialCenter)

                    // Tap receiver to drop real lat/lng corner pins
                    val receiver = object : MapEventsReceiver {
                        override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                            if (p == null || isReadOnly || mode != "draw") return false
                            val wasOpen = points.size < 3
                            points.add(LatLngPoint(p.latitude, p.longitude))
                            if (wasOpen && points.size == 3) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            redrawOverlays(this@apply)
                            return true
                        }
                        override fun longPressHelper(p: GeoPoint?): Boolean = false
                    }
                    overlays.add(MapEventsOverlay(receiver))

                    val fineGranted = ContextCompat.checkSelfPermission(
                        ctx, Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (fineGranted) {
                        val locOverlay = MyLocationNewOverlay(GpsMyLocationProvider(ctx), this).apply {
                            enableMyLocation()
                        }
                        myLocationOverlay = locOverlay
                        overlays.add(locOverlay)
                    }

                    mapViewRef = this
                    redrawOverlays(this)
                }
            },
            update = { mv ->
                mv.setUseDataConnection(isOnline)
            }
        )

        DisposableEffect(Unit) {
            onDispose {
                myLocationOverlay?.disableMyLocation()
                mapViewRef?.onDetach()
            }
        }

        // Right-side map utility FABs (Layer toggle, Download offline tiles, Center GPS/Plot)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { useSatellite = !useSatellite },
                containerColor = Color(0xF0FFFFFF),
                contentColor = Color(0xFF1B4332),
                shape = CircleShape,
                modifier = Modifier.testTag("map_toggle_layer_button")
            ) {
                Icon(Icons.Outlined.Layers, contentDescription = if (useSatellite) "Switch to street map" else "Switch to satellite")
            }
            SmallFloatingActionButton(
                onClick = {
                    val mv = mapViewRef ?: return@SmallFloatingActionButton
                    val fix = lastGpsFix
                    val target = if (fix != null) GeoPoint(fix.latitude, fix.longitude)
                    else GeoMath.centroid(points)?.let { GeoPoint(it.lat, it.lng) } ?: initialCenter
                    mv.controller.animateTo(target, 18.0, 400L)
                },
                containerColor = Color(0xF0FFFFFF),
                contentColor = Color(0xFF1B4332),
                shape = CircleShape,
                modifier = Modifier.testTag("map_recenter_button")
            ) {
                Icon(Icons.Outlined.MyLocation, contentDescription = "Center map on plot or GPS")
            }
            SmallFloatingActionButton(
                onClick = {
                    val mv = mapViewRef ?: return@SmallFloatingActionButton
                    if (!isOnline) {
                        cacheStatus = "Reconnect briefly to download offline tiles"
                        return@SmallFloatingActionButton
                    }
                    runCatching {
                        val cm = CacheManager(mv)
                        val bbox = mv.boundingBox
                        cacheStatus = "Caching tiles for offline use…"
                        cm.downloadAreaAsync(
                            context,
                            bbox,
                            15,
                            18,
                            object : CacheManager.CacheManagerCallback {
                                override fun onTaskComplete() {
                                    cacheStatus = "Area cached for offline field work"
                                }
                                override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) = Unit
                                override fun downloadStarted() = Unit
                                override fun setPossibleTilesInArea(total: Int) = Unit
                                override fun onTaskFailed(errors: Int) {
                                    cacheStatus = "Cached with $errors missing tiles"
                                }
                            }
                        )
                    }.onFailure { cacheStatus = "Tile cache unavailable" }
                },
                containerColor = Color(0xF0FFFFFF),
                contentColor = Color(0xFF1B4332),
                shape = CircleShape,
                modifier = Modifier.testTag("map_cache_offline_button")
            ) {
                Icon(Icons.Outlined.CloudDownload, contentDescription = "Download map area for offline use")
            }
        }

        // Bottom floating telemetry + controls panel
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isFlagged) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusFlaggedBg,
                    border = BorderStroke(1.dp, StatusFlaggedBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Flag, contentDescription = null, tint = StatusFlaggedFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = existingPolygon?.flagReason ?: stringResource(R.string.boundary_flagged_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusFlaggedFg
                        )
                    }
                }
            }

            if (isReadOnly) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xF0FFFFFF),
                    border = BorderStroke(1.dp, Color(0xFFD1D8CE)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = Color(0xFF4D5E54), modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.boundary_readonly_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF142019)
                        )
                    }
                }
            }

            if (actionError != null) {
                ErrorBanner(message = actionError)
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xF5FFFFFF),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Live area · ${if (useSatellite) "Satellite" else "Street"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF4D5E54)
                            )
                            Text(
                                text = GeoMath.formatHectares(liveAreaHa),
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = Color(0xFF1B4332)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Perimeter · Vertices", style = MaterialTheme.typography.labelMedium, color = Color(0xFF4D5E54))
                            Text(
                                text = "${livePerimeterM.toInt()} m · ${points.size} pts",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = Color(0xFF142019)
                            )
                        }
                    }

                    if (!isReadOnly) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = mode == "draw",
                                onClick = { mode = "draw" },
                                label = { Text("Draw") },
                                leadingIcon = { Icon(Icons.Outlined.EditLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFD8E9DF))
                            )
                            FilterChip(
                                selected = mode == "walk",
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.ACCESS_FINE_LOCATION
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) mode = "walk" else showLocationRationale = true
                                },
                                label = { Text("Walk GPS") },
                                leadingIcon = { Icon(Icons.Outlined.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFD8E9DF))
                            )
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    if (points.isNotEmpty()) {
                                        points.removeAt(points.lastIndex)
                                        mapViewRef?.let { redrawOverlays(it) }
                                    }
                                },
                                enabled = points.isNotEmpty(),
                                modifier = Modifier.testTag("boundary_undo_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo last point", tint = Color(0xFF142019))
                            }
                            IconButton(
                                onClick = {
                                    points.clear()
                                    mapViewRef?.let { redrawOverlays(it) }
                                },
                                enabled = points.isNotEmpty(),
                                modifier = Modifier.testTag("boundary_clear_button")
                            ) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear boundary", tint = Color(0xFFB91C1C))
                            }
                        }

                        if (mode == "walk") {
                            OutlinedButton(
                                onClick = {
                                    val fix = lastGpsFix
                                    if (fix != null) {
                                        val pt = LatLngPoint(fix.latitude, fix.longitude)
                                        points.add(pt)
                                        mapViewRef?.let { mv ->
                                            mv.controller.animateTo(GeoPoint(pt.lat, pt.lng))
                                            redrawOverlays(mv)
                                        }
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else {
                                        gpsStatus = "Waiting for satellite fix — or switch to Draw"
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Drop current GPS point")
                            }
                        }

                        TerravePrimaryButton(
                            text = if (isFlagged) stringResource(R.string.boundary_resubmit) else stringResource(R.string.boundary_submit),
                            enabled = points.size >= 3 && garden != null,
                            loading = actionBusy,
                            onClick = {
                                val id = garden?.id ?: return@TerravePrimaryButton
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSubmitPolygon(id, points.toList(), isFlagged, onBack)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("boundary_submit_button")
                        )
                    }
                }
            }
        }
        }
    }

    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            title = { Text("Location access") },
            text = { Text(stringResource(R.string.permission_location_rationale)) },
            confirmButton = {
                TextButton(onClick = {
                    showLocationRationale = false
                    locPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

private fun createVertexDotDrawable(context: Context, isFirst: Boolean, isFlagged: Boolean): BitmapDrawable {
    val sizePx = (24 * context.resources.displayMetrics.density).toInt().coerceAtLeast(36)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.argb(110, 0, 0, 0)
    canvas.drawCircle(cx, cy + 2f, sizePx * 0.42f, paint)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(cx, cy, sizePx * 0.38f, paint)
    paint.color = when {
        isFirst -> android.graphics.Color.parseColor("#1B4332")
        isFlagged -> android.graphics.Color.parseColor("#EF4444")
        else -> android.graphics.Color.parseColor("#22C55E")
    }
    canvas.drawCircle(cx, cy, sizePx * 0.24f, paint)
    return BitmapDrawable(context.resources, bmp)
}
