package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Forest
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.DateUtils
import com.example.core.GeoMath
import com.example.data.model.GardenDetailDto
import com.example.data.model.PlantingDto
import com.example.data.model.SpeciesDto
import com.example.ui.components.ErrorBanner
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.TerravePrimaryButton
import com.example.ui.components.TerraveStatusBarEffect
import com.example.ui.theme.ForestDeep
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusFlaggedBg
import com.example.ui.theme.StatusFlaggedBorder
import com.example.ui.theme.StatusFlaggedFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GardenDetailScreen(
    gardenDetail: GardenDetailDto?,
    isLoading: Boolean,
    error: String?,
    actionBusy: Boolean,
    actionError: String?,
    speciesList: List<SpeciesDto>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenBoundary: (String) -> Unit,
    onEditGarden: (gardenId: String, code: String, plantedAt: String?) -> Unit,
    onSearchSpecies: (String) -> Unit,
    onCreatePlanting: (gardenId: String, speciesId: String, plantedAt: String, ageYears: Int, plantedCount: Int, onDone: () -> Unit) -> Unit,
    onCountUpdate: (gardenId: String, plantingId: String, updateType: String, count: Int, recordedAt: String, onDone: () -> Unit) -> Unit,
    onCreateVisit: (gardenId: String, visitedAt: String, notes: String?, onDone: () -> Unit) -> Unit,
    onCreateMonitoring: (gardenId: String, alive: Int, dead: Int, health: Int?, notes: String?, recordedAt: String, onDone: () -> Unit) -> Unit
) {
    TerraveStatusBarEffect(darkIcons = false)
    BackHandler { onBack() }

    var showPlantingSheet by remember { mutableStateOf(false) }
    var showAddAnotherDialog by remember { mutableStateOf(false) }
    var showVisitSheet by remember { mutableStateOf(false) }
    var showMonitoringSheet by remember { mutableStateOf(false) }
    var showEditGardenDialog by remember { mutableStateOf(false) }
    var countUpdateTarget by remember { mutableStateOf<PlantingDto?>(null) }

    val garden = gardenDetail?.garden

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ForestDeep)
                    .statusBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("garden_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = garden?.gardenCode ?: "Garden",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (garden != null) {
                            Text(
                                text = "${garden.unit.name} (${garden.unit.code})",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (garden != null) {
                        IconButton(
                            onClick = { showEditGardenDialog = true },
                            modifier = Modifier.testTag("garden_edit_button")
                        ) {
                            Icon(
                                Icons.Outlined.Edit,
                                contentDescription = "Edit garden",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (isLoading && gardenDetail == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (error != null && gardenDetail == null) {
                Column(modifier = Modifier.padding(20.dp)) { ErrorBanner(message = error, onRetry = onRetry) }
            } else if (gardenDetail != null && garden != null) {
                val poly = garden.polygon
                val isFlagged = poly?.status == "flagged"
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Status badges + metrics
                    item(key = "status_metrics") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusBadge(status = garden.status)
                                if (poly != null) {
                                    StatusBadge(status = poly.status, prefix = "Polygon")
                                } else {
                                    StatusBadge(status = "draft", prefix = "No polygon")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MetricTile(
                                    label = "Area",
                                    value = poly?.let { GeoMath.formatHectares(it.areaHectares) } ?: "—",
                                    monoValue = true,
                                    modifier = Modifier.weight(1.2f)
                                )
                                MetricTile(
                                    label = "Planted",
                                    value = gardenDetail.stats.planted.toString(),
                                    modifier = Modifier.weight(1f)
                                )
                                MetricTile(
                                    label = "Established",
                                    value = gardenDetail.stats.established.toString(),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Flagged warning card
                    if (isFlagged) {
                        item(key = "flagged_banner") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = StatusFlaggedBg,
                                border = BorderStroke(1.dp, StatusFlaggedBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onOpenBoundary(garden.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(Icons.Outlined.Flag, contentDescription = null, tint = StatusFlaggedFg)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "Boundary flagged for redraw",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = StatusFlaggedFg
                                        )
                                        Text(
                                            text = poly?.flagReason ?: stringResource(R.string.boundary_flagged_banner),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusFlaggedFg
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Large 2x2 outdoor action grid (NO Verify button per contract!)
                    item(key = "actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GardenActionTile(
                                    label = when {
                                        poly == null -> "Map boundary"
                                        isFlagged -> "Redraw boundary"
                                        else -> "View boundary"
                                    },
                                    icon = Icons.Outlined.Map,
                                    emphasized = poly == null || isFlagged,
                                    onClick = { onOpenBoundary(garden.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("garden_action_map")
                                )
                                GardenActionTile(
                                    label = stringResource(R.string.garden_add_species),
                                    icon = Icons.Outlined.Forest,
                                    emphasized = false,
                                    onClick = { showPlantingSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("garden_action_species")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GardenActionTile(
                                    label = stringResource(R.string.garden_record_visit),
                                    icon = Icons.Outlined.EventNote,
                                    emphasized = false,
                                    onClick = { showVisitSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("garden_action_visit")
                                )
                                GardenActionTile(
                                    label = stringResource(R.string.garden_record_monitoring),
                                    icon = Icons.Outlined.HealthAndSafety,
                                    emphasized = false,
                                    onClick = { showMonitoringSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("garden_action_monitoring")
                                )
                            }
                        }
                    }

                    // Plantings section
                    item(key = "plantings_header") {
                        Text(
                            text = "Plantings (${gardenDetail.plantings.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (gardenDetail.plantings.isEmpty()) {
                        item(key = "plantings_empty") {
                            SectionCard {
                                Text(
                                    text = "No species recorded yet. Tap Add species above.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(gardenDetail.plantings, key = { it.id }) { p ->
                            SectionCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(p.species.commonName, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = p.species.scientificName,
                                            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${p.plantedCount} planted · ${p.establishedCount} established · ${DateUtils.shortDisplayDate(p.plantedAt)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { countUpdateTarget = p },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Update")
                                    }
                                }
                            }
                        }
                    }

                    // Monitoring section
                    item(key = "monitoring_header") {
                        Text(
                            text = "Monitoring (${gardenDetail.monitoring.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (gardenDetail.monitoring.isEmpty()) {
                        item(key = "monitoring_empty") {
                            SectionCard {
                                Text(
                                    text = "No monitoring checks recorded yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(gardenDetail.monitoring, key = { it.id }) { m ->
                            SectionCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${m.treeCountAlive} alive · ${m.treeCountDead} dead",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        if (m.healthScore != null) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "Health ${m.healthScore}/5",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (!m.notes.isNullOrBlank()) {
                                        Text(m.notes, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Text(
                                        text = DateUtils.shortDisplayDate(m.recordedAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Visits section
                    item(key = "visits_header") {
                        Text(
                            text = "Visits (${gardenDetail.visits.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (gardenDetail.visits.isEmpty()) {
                        item(key = "visits_empty") {
                            SectionCard {
                                Text(
                                    text = "No field visits recorded yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(gardenDetail.visits, key = { it.id }) { v ->
                            SectionCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(v.creator.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = DateUtils.shortDisplayDate(v.visitedAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!v.notes.isNullOrBlank()) {
                                        Text(v.notes, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPlantingSheet && garden != null) {
        AddPlantingSheet(
            speciesList = speciesList,
            isBusy = actionBusy,
            error = actionError,
            onSearchSpecies = onSearchSpecies,
            onDismiss = { showPlantingSheet = false },
            onSubmit = { speciesId, plantedAt, ageYears, count ->
                onCreatePlanting(garden.id, speciesId, plantedAt, ageYears, count) {
                    showPlantingSheet = false
                    showAddAnotherDialog = true
                }
            }
        )
    }

    if (showAddAnotherDialog) {
        AlertDialog(
            onDismissRequest = { showAddAnotherDialog = false },
            title = { Text("Species added") },
            text = { Text("Record another species in this garden now?") },
            confirmButton = {
                TerravePrimaryButton(
                    text = "Add another species",
                    onClick = {
                        showAddAnotherDialog = false
                        showPlantingSheet = true
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showAddAnotherDialog = false }) { Text("Done") }
            }
        )
    }

    if (showVisitSheet && garden != null) {
        RecordVisitSheet(
            isBusy = actionBusy,
            error = actionError,
            onDismiss = { showVisitSheet = false },
            onSubmit = { date, notes ->
                onCreateVisit(garden.id, date, notes) { showVisitSheet = false }
            }
        )
    }

    if (showMonitoringSheet && garden != null) {
        RecordMonitoringSheet(
            defaultAlive = gardenDetail.stats.established,
            isBusy = actionBusy,
            error = actionError,
            onDismiss = { showMonitoringSheet = false },
            onSubmit = { alive, dead, health, notes, date ->
                onCreateMonitoring(garden.id, alive, dead, health, notes, date) { showMonitoringSheet = false }
            }
        )
    }

    countUpdateTarget?.let { target ->
        if (garden != null) {
            CountUpdateSheet(
                planting = target,
                isBusy = actionBusy,
                error = actionError,
                onDismiss = { countUpdateTarget = null },
                onSubmit = { type, count, date ->
                    onCountUpdate(garden.id, target.id, type, count, date) { countUpdateTarget = null }
                }
            )
        }
    }

    if (showEditGardenDialog && garden != null) {
        var code by remember(garden.id) { mutableStateOf(garden.gardenCode) }
        var plantedAt by remember(garden.id) { mutableStateOf(DateUtils.shortDisplayDate(garden.plantedAt).takeIf { it != "—" }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditGardenDialog = false },
            title = { Text("Edit garden") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Garden code") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = plantedAt,
                        onValueChange = { plantedAt = it },
                        label = { Text("Planted date (YYYY-MM-DD)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = code.isNotBlank(),
                    onClick = {
                        onEditGarden(garden.id, code.trim(), plantedAt.ifBlank { null })
                        showEditGardenDialog = false
                    }
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showEditGardenDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun GardenActionTile(
    label: String,
    icon: ImageVector,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = if (emphasized) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (emphasized) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (emphasized) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPlantingSheet(
    speciesList: List<SpeciesDto>,
    isBusy: Boolean,
    error: String?,
    onSearchSpecies: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (speciesId: String, plantedAt: String, ageYears: Int, plantedCount: Int) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<SpeciesDto?>(speciesList.firstOrNull()) }
    var count by remember { mutableStateOf("50") }
    var ageYears by remember { mutableStateOf("0") }
    var plantedAt by remember { mutableStateOf(DateUtils.todayIsoDate()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Add species", style = MaterialTheme.typography.headlineMedium)
            if (error != null) ErrorBanner(message = error)
            OutlinedTextField(
                value = search,
                onValueChange = {
                    search = it
                    onSearchSpecies(it)
                },
                label = { Text("Search species") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().heightIn(max = 170.dp)
            ) {
                LazyColumn {
                    items(speciesList, key = { it.id }) { sp ->
                        val isSel = selected?.id == sp.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { selected = sp }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(sp.commonName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    sp.scientificName,
                                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = sp.plantingUnitForm.replace('_', ' '),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = count,
                    onValueChange = { if (it.all { c -> c.isDigit() }) count = it },
                    label = { Text("Planted count *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = ageYears,
                    onValueChange = { if (it.all { c -> c.isDigit() }) ageYears = it },
                    label = { Text("Age (yrs)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.8f)
                )
            }
            OutlinedTextField(
                value = plantedAt,
                onValueChange = { plantedAt = it },
                label = { Text("Planted date (YYYY-MM-DD)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            TerravePrimaryButton(
                text = "Save planting",
                enabled = selected != null && (count.toIntOrNull() ?: 0) > 0,
                loading = isBusy,
                onClick = {
                    val sp = selected ?: return@TerravePrimaryButton
                    onSubmit(sp.id, plantedAt.ifBlank { DateUtils.todayIsoDate() }, ageYears.toIntOrNull() ?: 0, count.toIntOrNull() ?: 0)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountUpdateSheet(
    planting: PlantingDto,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (updateType: String, count: Int, recordedAt: String) -> Unit
) {
    var updateType by remember { mutableStateOf("established") }
    var count by remember { mutableStateOf(planting.establishedCount.toString()) }
    var recordedAt by remember { mutableStateOf(DateUtils.todayIsoDate()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Update ${planting.species.commonName}", style = MaterialTheme.typography.headlineMedium)
            if (error != null) ErrorBanner(message = error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("established" to "Established", "planted" to "Planted").forEach { (key, label) ->
                    val sel = updateType == key
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                updateType = key
                                count = (if (key == "planted") planting.plantedCount else planting.establishedCount).toString()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            OutlinedTextField(
                value = count,
                onValueChange = { if (it.all { c -> c.isDigit() }) count = it },
                label = { Text("Tree count *") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = recordedAt,
                onValueChange = { recordedAt = it },
                label = { Text("Recorded date (YYYY-MM-DD)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            TerravePrimaryButton(
                text = "Save count update",
                loading = isBusy,
                enabled = count.toIntOrNull() != null,
                onClick = { onSubmit(updateType, count.toIntOrNull() ?: 0, recordedAt.ifBlank { DateUtils.todayIsoDate() }) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordVisitSheet(
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (date: String, notes: String?) -> Unit
) {
    var visitedAt by remember { mutableStateOf(DateUtils.todayIsoDate()) }
    var notes by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.garden_record_visit), style = MaterialTheme.typography.headlineMedium)
            if (error != null) ErrorBanner(message = error)
            OutlinedTextField(
                value = visitedAt,
                onValueChange = { visitedAt = it },
                label = { Text("Visit date (YYYY-MM-DD)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                placeholder = { Text("Farmer present. Fence intact.") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            TerravePrimaryButton(
                text = "Save visit",
                loading = isBusy,
                onClick = { onSubmit(visitedAt.ifBlank { DateUtils.todayIsoDate() }, notes.ifBlank { null }) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordMonitoringSheet(
    defaultAlive: Int,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (alive: Int, dead: Int, health: Int?, notes: String?, date: String) -> Unit
) {
    var alive by remember { mutableIntStateOf(defaultAlive.coerceAtLeast(0)) }
    var dead by remember { mutableIntStateOf(0) }
    var healthScore by remember { mutableStateOf<Int?>(4) }
    var recordedAt by remember { mutableStateOf(DateUtils.todayIsoDate()) }
    var notes by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.garden_record_monitoring), style = MaterialTheme.typography.headlineMedium)
            if (error != null) ErrorBanner(message = error)
            StepperRow(label = "Trees alive", value = alive, onChange = { alive = it.coerceAtLeast(0) })
            StepperRow(label = "Trees dead", value = dead, onChange = { dead = it.coerceAtLeast(0) })

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Health score (1–5)", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    (1..5).forEach { score ->
                        val selected = healthScore == score
                        Surface(
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(CircleShape)
                                .clickable { healthScore = if (selected) null else score }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = score.toString(),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = recordedAt,
                onValueChange = { recordedAt = it },
                label = { Text("Recorded date (YYYY-MM-DD)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                singleLine = false,
                minLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            TerravePrimaryButton(
                text = "Save monitoring",
                loading = isBusy,
                onClick = { onSubmit(alive, dead, healthScore, notes.ifBlank { null }, recordedAt.ifBlank { DateUtils.todayIsoDate() }) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { onChange(value - 1) }) {
                Icon(Icons.Outlined.Remove, contentDescription = "Decrease $label")
            }
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                modifier = Modifier.width(44.dp),
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(onClick = { onChange(value + 1) }) {
                Icon(Icons.Outlined.Add, contentDescription = "Increase $label")
            }
        }
    }
}
